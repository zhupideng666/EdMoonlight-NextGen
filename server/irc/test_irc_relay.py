"""IRC relay + website sign-in: a private relay on 127.0.0.1:8791 verifies tokens against the test API.
Relay script: $IRC_SERVER (default /opt/edmoonlight-irc/irc_server.py)."""

import base64
import json
import os
import socket
import struct
import subprocess
import sys
import time

import pytest
import requests

from conftest import BASE, PYTHON, TEST_DIR, new_user, random_ip

RELAY = os.environ.get("IRC_SERVER", "/opt/edmoonlight-irc/irc_server.py")
PORT = 8791


class WS:
    def __init__(self):
        self.s = socket.create_connection(("127.0.0.1", PORT), timeout=10)
        key = base64.b64encode(os.urandom(16)).decode()
        self.s.sendall((f"GET /irc HTTP/1.1\r\nHost: x\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                        f"Sec-WebSocket-Key: {key}\r\nSec-WebSocket-Version: 13\r\nCF-Connecting-IP: {random_ip()}\r\n\r\n").encode())
        buf = b""
        while b"\r\n\r\n" not in buf:
            buf += self.s.recv(1)
        assert b" 101 " in buf.split(b"\r\n")[0]

    def send(self, obj):
        data = json.dumps(obj).encode()
        mask = os.urandom(4)
        n = len(data)
        head = bytes([0x81]) + (bytes([0x80 | n]) if n < 126 else bytes([0x80 | 126]) + struct.pack("!H", n))
        self.s.sendall(head + mask + bytes(b ^ mask[i & 3] for i, b in enumerate(data)))

    def read(self, n):
        out = b""
        while len(out) < n:
            chunk = self.s.recv(n - len(out))
            assert chunk
            out += chunk
        return out

    def recv(self):
        h = self.read(2)
        n = h[1] & 0x7F
        if n == 126:
            n = struct.unpack("!H", self.read(2))[0]
        return json.loads(self.read(n))


@pytest.fixture(scope="module")
def relay():
    log = open(TEST_DIR / "relay.log", "w")
    env = {**os.environ, "IRC_PORT": str(PORT), "IRC_VERIFY_URL": BASE + "/api/irc/verify",
           "IRC_DISPLAY_REFRESH": "1", "IRC_CHAT_REFRESH": "0"}
    proc = subprocess.Popen([sys.executable, "-u", RELAY], env=env, stdout=log, stderr=subprocess.STDOUT)
    for _ in range(50):
        try:
            socket.create_connection(("127.0.0.1", PORT), timeout=1).close()
            break
        except OSError:
            time.sleep(0.1)
    yield proc
    proc.terminate()
    proc.wait(5)
    log.close()


def irc_token(browser):
    h = {"CF-Connecting-IP": random_ip()}
    s = requests.post(BASE + "/api/irc/auth/start", json={}, headers=h).json()
    assert browser.post("/api/irc/auth/approve", {"code": s["code"]}).status_code == 200
    return requests.post(BASE + "/api/irc/auth/poll", json={"requestId": s["requestId"]}, headers=h).json()["token"]


def test_signed_in_uses_site_name(relay):
    browser = new_user()
    token = irc_token(browser)
    a = WS()
    a.send({"t": "hello", "name": "SomeMcName", "server": "x", "ver": "t", "token": token})
    w = a.recv()
    name = browser.user["username"]
    assert w["nick"] == name and w["auth"] == {"ok": True, "username": name}
    me = [u for u in w["users"] if u["nick"] == name][0]
    assert me["auth"] is True and me["name"] == "SomeMcName" and me["account"] == name
    a.send({"t": "chat", "msg": "hi"})
    m = a.recv()
    assert m["name"] == "SomeMcName" and m["auth"] is True and m["account"] == name

    # second client of the same account gets a "#2" suffix, a guest gets "~"
    b = WS()
    b.send({"t": "hello", "name": "OtherMc", "server": "x", "ver": "t", "token": token})
    assert b.recv()["nick"] == name + "#2"
    g = WS()
    g.send({"t": "hello", "name": name, "server": "x", "ver": "t"})
    wg = g.recv()
    assert wg["nick"] == "~" + name and "auth" not in wg
    # guests may not talk
    g.send({"t": "chat", "msg": "guest says hi"})
    err = g.recv()
    assert err["t"] == "error" and err["code"] == "login_required"


def test_bad_token_is_guest(relay):
    c = WS()
    c.send({"t": "hello", "name": "Guesty", "server": "x", "ver": "t", "token": "not-a-token"})
    w = c.recv()
    assert w["nick"] == "~Guesty" and w["auth"] == {"ok": False, "error": "unauthorized"}


def recv_until(ws, kind, timeout=8.0):
    deadline = time.time() + timeout
    ws.s.settimeout(timeout)
    while time.time() < deadline:
        m = ws.recv()
        if m.get("t") == kind:
            return m
    raise AssertionError(f"no {kind} message")


def test_title_display_in_relay(relay):
    import uuid
    from conftest import give_points
    browser = new_user()
    give_points(browser, 1)
    token = irc_token(browser)
    acct = browser.user["username"]
    a = WS()
    a.send({"t": "hello", "name": "TitleMc", "server": "x", "ver": "t", "token": token})
    me = [u for u in a.recv()["users"] if u["nick"] == acct][0]
    assert me["display"] == {"account": acct, "name": "TitleMc", "original": f"[{acct}]TitleMc", "title": None,
                             "final": f"[{acct}]TitleMc"}

    # buy (auto-equips): the next chat line already carries the title
    r = browser.post("/api/titles/purchase", {"text": "大神", "color": "red", "requestId": str(uuid.uuid4())})
    assert r.status_code == 200, r.text
    a.send({"t": "chat", "msg": "hello"})
    m = recv_until(a, "chat")
    assert m["display"]["final"] == "[大神]TitleMc" and m["display"]["original"] == f"[{acct}]TitleMc"
    assert m["display"]["title"]["text"] == "大神" and m["display"]["title"]["color"] == "red"
    assert m["account"] == acct and m["name"] == "TitleMc"  # old fields are unchanged for old clients

    # take it off: the periodic refresh broadcasts an update and the name falls back
    browser.post("/api/titles/equip", {"titleId": None})
    up = recv_until(a, "update")
    assert up["user"]["display"]["title"] is None and up["user"]["display"]["final"] == f"[{acct}]TitleMc"

    # guests get the same shape
    g = WS()
    g.send({"t": "hello", "name": "GuestMc", "server": "x", "ver": "t"})
    guest = [u for u in g.recv()["users"] if u["nick"] == "~GuestMc"][0]
    assert guest["display"]["final"] == guest["display"]["original"] == "[EdMoonlight user]GuestMc"


def test_revoked_token_drops_to_guest(relay):
    browser = new_user()
    token = irc_token(browser)
    a = WS()
    a.send({"t": "hello", "name": "Revokee", "server": "x", "ver": "t", "token": token})
    a.recv()
    requests.post(BASE + "/api/irc/logout", json={"token": token}, timeout=10)
    e = recv_until(a, "error")
    assert e["code"] == "login_required"
    a.send({"t": "chat", "msg": "still here?"})
    assert recv_until(a, "error")["code"] == "login_required"
