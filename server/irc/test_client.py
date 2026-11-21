"""Smoke test for the IRC relay: two clients join, one chats, both must see it. Stdlib only.
Usage: python test_client.py [wss://edmoonlight.store/irc]"""
import base64
import json
import os
import socket
import ssl
import struct
import sys
from urllib.parse import urlparse

URL = sys.argv[1] if len(sys.argv) > 1 else "wss://edmoonlight.store/irc"


class WS:
    def __init__(self, url):
        u = urlparse(url)
        port = u.port or (443 if u.scheme == "wss" else 80)
        s = socket.create_connection((u.hostname, port), timeout=10)
        if u.scheme == "wss":
            s = ssl.create_default_context().wrap_socket(s, server_hostname=u.hostname)
        key = base64.b64encode(os.urandom(16)).decode()
        s.sendall((f"GET {u.path} HTTP/1.1\r\nHost: {u.hostname}\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                   f"Sec-WebSocket-Key: {key}\r\nSec-WebSocket-Version: 13\r\nUser-Agent: EdMoonlight-IRC-test\r\n\r\n").encode())
        buf = b""
        while b"\r\n\r\n" not in buf:
            buf += s.recv(1)
        assert b" 101 " in buf.split(b"\r\n")[0], buf
        self.s = s

    def send(self, obj):
        data = json.dumps(obj).encode()
        mask = os.urandom(4)
        n = len(data)
        head = bytes([0x81]) + (bytes([0x80 | n]) if n < 126 else bytes([0x80 | 126]) + struct.pack("!H", n))
        self.s.sendall(head + mask + bytes(b ^ mask[i & 3] for i, b in enumerate(data)))

    def _read(self, n):
        out = b""
        while len(out) < n:
            chunk = self.s.recv(n - len(out))
            if not chunk:
                raise EOFError
            out += chunk
        return out

    def recv(self):
        while True:
            h = self._read(2)
            n = h[1] & 0x7F
            if n == 126:
                n = struct.unpack("!H", self._read(2))[0]
            elif n == 127:
                n = struct.unpack("!Q", self._read(8))[0]
            data = self._read(n)
            if h[0] & 0x0F == 1:
                return json.loads(data)


if len(sys.argv) > 3 and sys.argv[2] == "--stay":
    # stay online as a named user and print what arrives (for the in-game "irc" gametest)
    import threading
    import time
    c = WS(URL)
    c.s.settimeout(None)
    c.send({"t": "hello", "name": sys.argv[3], "server": "test", "ver": "test"})

    def pinger():
        while True:
            time.sleep(20)
            c.send({"t": "ping"})

    threading.Thread(target=pinger, daemon=True).start()
    end = time.time() + float(sys.argv[4]) if len(sys.argv) > 4 else None
    while end is None or time.time() < end:
        print(c.recv(), flush=True)
    sys.exit(0)

a, b = WS(URL), WS(URL)
a.send({"t": "hello", "name": "TestAlice", "server": "test", "ver": "test"})
print("A", a.recv())
b.send({"t": "hello", "name": "TestBob", "server": "test", "ver": "test"})
print("B", b.recv())
print("A", a.recv())  # join of Bob
a.send({"t": "chat", "msg": "hello from alice §c"})
print("A", a.recv())
print("B", b.recv())
b.send({"t": "ping"})
print("B", b.recv())
print("OK")
