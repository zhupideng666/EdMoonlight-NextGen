"""Windows regression: a running mod allows readers but blocks overwrites, deletion and replacement."""
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import zipfile


def main():
    if os.name != "nt":
        raise SystemExit("This regression requires Windows file sharing semantics.")
    project = Path(__file__).resolve().parents[1]
    java_home = Path(os.environ["JAVA_HOME"])
    with tempfile.TemporaryDirectory(prefix="jar-guard-", dir=project / "build") as temporary:
        work = Path(temporary)
        classes = work / "classes"
        classes.mkdir()
        subprocess.run([
            str(java_home / "bin" / "javac.exe"), "-encoding", "UTF-8", "-d", str(classes),
            str(project / "src/client/java/wtf/moonlight/core/RuntimeJarGuard.java"),
            str(project / "test-scripts/java/RuntimeJarGuardProbe.java"),
        ], check=True)
        target = work / "mod.jar"
        replacement = work / "replacement.jar"
        for path, content in ((target, "original"), (replacement, "replacement")):
            with zipfile.ZipFile(path, "w", compression=zipfile.ZIP_DEFLATED) as archive:
                archive.writestr("lazy-class.bin", content)
        expected = hashlib.sha256(target.read_bytes()).digest()
        process = subprocess.Popen([
            str(java_home / "bin" / "java.exe"), "-cp", str(classes),
            "RuntimeJarGuardProbe", str(target),
        ], stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
        try:
            ready = process.stdout.readline().strip()
            if ready != "READY":
                raise AssertionError("Guard failed to start: " + ready + process.stdout.read())
            operations = {
                "truncate": lambda: target.write_bytes(b"broken"),
                "copy overwrite": lambda: shutil.copyfile(replacement, target),
                "atomic replacement": lambda: os.replace(replacement, target),
                "delete": target.unlink,
            }
            for name, operation in operations.items():
                try:
                    operation()
                except PermissionError:
                    print("PASS: blocked " + name, flush=True)
                else:
                    raise AssertionError("Runtime jar permitted " + name)
                assert hashlib.sha256(target.read_bytes()).digest() == expected, name
            # Exercise the exact PowerShell overwrite that originally corrupted running clients.
            environment = dict(os.environ, EDMOONLIGHT_GUARD_SOURCE=str(replacement),
                               EDMOONLIGHT_GUARD_TARGET=str(target))
            copy = subprocess.run([
                "powershell.exe", "-NoProfile", "-NonInteractive", "-Command",
                "$ErrorActionPreference = 'Stop'; "
                "Copy-Item -LiteralPath $env:EDMOONLIGHT_GUARD_SOURCE "
                "-Destination $env:EDMOONLIGHT_GUARD_TARGET -Force",
            ], env=environment, capture_output=True, timeout=20)
            assert copy.returncode != 0, "PowerShell Copy-Item -Force bypassed the guard"
            assert hashlib.sha256(target.read_bytes()).digest() == expected
            print("PASS: blocked PowerShell Copy-Item -Force without changing the jar", flush=True)
            # All entries remain readable by another process, not just the existing ZipFile handle.
            with zipfile.ZipFile(target) as archive:
                assert archive.testzip() is None
                assert archive.read("lazy-class.bin") == b"original"
            process.stdin.write("\n")
            process.stdin.flush()
            output = process.communicate(timeout=20)[0]
            assert process.returncode == 0, output
            assert "PASS: lazy jar read remained intact" in output, output
            print(output.strip(), flush=True)
        finally:
            if process.poll() is None:
                process.kill()
                process.communicate()
        # Closing Minecraft must release the protection so normal deployment works again.
        shutil.copyfile(replacement, target)
        os.replace(replacement, target)
        target.unlink()
        print("PASS: copy, replacement and delete succeed after JVM exit", flush=True)


if __name__ == "__main__":
    main()
