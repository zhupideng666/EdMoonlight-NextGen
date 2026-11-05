#!/usr/bin/env bash
# Standalone compile check of src/client/java against the 26.2 classpath (no Gradle, safe to run in parallel).
# Usage: port/check.sh <name> [path-prefix-filter...]
#   prints "<file>:<line>: error" lines (English javac messages); with filters, only errors in files whose
#   path (relative to src/client/java) starts with one of the filters. Exit code 0 = no errors in the filtered files.
# Re-run `./gradlew writeClasspath --no-configuration-cache` after changing the class tweaker or injected interfaces.
set -u
here="$(cd "$(dirname "$0")/.." && pwd)"
name="${1:-check}"; shift || true
out="$here/build/check/$name"
rm -rf "$out"; mkdir -p "$out/classes"
JAVAC="C:/Users/Admin/.gradle/jdks/eclipse_adoptium-25-amd64-windows.2/bin/javac.exe"
src="$here/src/client/java"
python - "$here" "$out" "$src" <<'EOF'
import sys, os
here, out, src = sys.argv[1:4]
def win(p):
    if len(p) > 2 and p[0] == '/' and p[2] == '/':
        p = p[1] + ':' + p[2:]
    return p.replace('\\', '/')
files = []
for dp, _, fns in os.walk(win(src)):
    files += [win(os.path.join(dp, f)) for f in fns if f.endswith('.java')]
q = lambda s: '"' + s + '"'
open(os.path.join(win(out), 'sources.txt'), 'w', encoding='utf-8').write('\n'.join(q(f) for f in files) + '\n')
cp = open(os.path.join(win(here), 'build', 'client-classpath.txt'), encoding='utf-8').read().strip().replace('\\', '/')
args = ['-encoding', 'UTF-8', '--release', '25', '-proc:none', '-nowarn', '-Xmaxerrs', '100000',
        '-d', q(win(os.path.join(out, 'classes'))), '-cp', q(cp)]
open(os.path.join(win(out), 'args.txt'), 'w', encoding='utf-8').write('\n'.join(args) + '\n')
EOF
"$JAVAC" -J-Duser.language=en -J-Dfile.encoding=UTF-8 @"$out/args.txt" @"$out/sources.txt" > "$out/javac.log" 2>&1
python - "$out/javac.log" "$src" "$@" <<'EOF'
import sys, re, os
log, src, filters = sys.argv[1], sys.argv[2], sys.argv[3:]
if len(src) > 2 and src[0] == '/' and src[2] == '/':
    src = src[1] + ':' + src[2:]
src = os.path.abspath(src)
lines = open(log, encoding='utf-8', errors='replace').read().split('\n')
errs = [l for l in lines if l.startswith('error:')]
for i, l in enumerate(lines):
    m = re.match(r'^(.*\.java):(\d+): error: (.*)$', l)
    if not m:
        continue
    rel = os.path.relpath(os.path.abspath(m.group(1)), src).replace('\\', '/')
    if filters and not any(rel.lower().startswith(f.replace('\\', '/').lower()) for f in filters):
        continue
    ctx = ' | '.join(x.strip() for x in lines[i + 1:i + 6] if x.strip().startswith(('symbol', 'location', 'required', 'found', 'reason')))
    errs.append(f'{rel}:{m.group(2)}: {m.group(3)}' + (f'  [{ctx}]' if ctx else ''))
for e in errs:
    print(e)
files = len({e.split(':')[0] for e in errs})
print(f'== {len(errs)} errors in {files} files' + (f' (filter {" ".join(filters)})' if filters else ''))
sys.exit(1 if errs else 0)
EOF
