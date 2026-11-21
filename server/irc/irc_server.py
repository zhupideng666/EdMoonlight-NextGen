#!/usr/bin/env python3
"""EdMoonlight IRC relay.

Small chat relay for EdMoonlight clients. Stdlib only (no pip): a minimal RFC 6455 WebSocket server
that sits behind nginx (TLS is terminated there, nginx forwards /irc to 127.0.0.1:PORT).

Protocol: one JSON object per text frame.
  client -> server
    {"t":"hello","name":"<mc name>","server":"<mc server host>","ver":"<client version>","token":"<irc token, optional>"}
    {"t":"update","name":"...","server":"..."}      account or server changed
    {"t":"chat","msg":"..."}
    {"t":"ping"}
  server -> client
    {"t":"welcome","nick":"...","users":[user...],"history":[chat...],"auth":{"ok":bool,"username"|"error"}}
    {"t":"join","user":user}  {"t":"leave","nick":"..."}  {"t":"update","user":user}
    {"t":"chat","from":"<nick>","msg":"...","ts":<ms>}
    {"t":"error","msg":"..."}  {"t":"pong"}
  user = {"nick":"...","name":"<mc name>","server":"...","auth":bool,"account":"<website username or empty>",
          "display":{"account","name","original":"[account]name","title":{"id","text","color"}|null,"final":"[title]name"}}
  chat also carries name/auth/account/display of the sender.
  display comes from the backend (/api/irc/verify, see titles.py): renderers show "[title.text]name: msg" with
  title.color and a hover on the title showing `original`; with no title, final == original. Guests:
  original == final == "[EdMoonlight user]name". Displays are refreshed every REFRESH seconds and before a
  chat line when older than CHAT_REFRESH, so a title change shows up within REFRESH seconds.

Only signed-in users may chat; guests receive messages and appear in the user list.
Signed-in users (token from the website account, see /opt/edmoonlight-api/irc_auth.py) use their website username
as nick. Guests get "~<mc name>": website usernames can't contain "~", so a guest never looks like an account.
"""

import asyncio
import base64
import collections
import hashlib
import json
import logging
import os
import re
import struct
import time
import urllib.error
import urllib.request

HOST = os.environ.get("IRC_HOST", "127.0.0.1")
PORT = int(os.environ.get("IRC_PORT", "8790"))
WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"

MAX_FRAME = 4096            # bytes per frame from a client
MAX_MSG = 256               # chat message characters
MAX_PER_IP = 6              # simultaneous connections per IP
RATE_COUNT, RATE_WINDOW = 5, 5.0   # chat messages per window (seconds)
HELLO_TIMEOUT = 10.0
IDLE_TIMEOUT = 90.0         # no frame at all for this long -> drop (client pings every 20 s)
HISTORY = 30
VERIFY_URL = os.environ.get("IRC_VERIFY_URL", "http://127.0.0.1:8787/api/irc/verify")
REFRESH = float(os.environ.get("IRC_DISPLAY_REFRESH", "30"))     # seconds between display refreshes
CHAT_REFRESH = float(os.environ.get("IRC_CHAT_REFRESH", "10"))   # refresh before chatting if older than this

NAME_RE = re.compile(r"^[A-Za-z0-9_]{1,16}$")
CONTROL_RE = re.compile(r"[\x00-\x1f\x7f§]")   # control chars and the Minecraft colour sign

log = logging.getLogger("irc")


class Client:
    def __init__(self, reader, writer, ip):
        self.reader = reader
        self.writer = writer
        self.ip = ip
        self.nick = None
        self.name = ""
        self.server = ""
        self.auth = False
        self.account = ""
        self.token = None
        self.display = None          # backend display dict for signed-in users
        self.refreshed = 0.0
        self.sent = collections.deque()
        self.lock = asyncio.Lock()
        self.closed = False

    def shown(self):
        if self.auth and self.display:
            return self.display
        original = "[EdMoonlight user]" + self.name
        return {"account": "", "name": self.name, "original": original, "title": None, "final": original}

    def user(self):
        return {"nick": self.nick, "name": self.name, "server": self.server, "auth": self.auth,
                "account": self.account, "display": self.shown()}

    async def send_frame(self, opcode, payload):
        if self.closed:
            return
        header = bytes([0x80 | opcode])
        n = len(payload)
        if n < 126:
            header += bytes([n])
        elif n < 65536:
            header += bytes([126]) + struct.pack("!H", n)
        else:
            header += bytes([127]) + struct.pack("!Q", n)
        async with self.lock:
            try:
                self.writer.write(header + payload)
                await asyncio.wait_for(self.writer.drain(), 10)
            except Exception:
                self.closed = True

    async def send(self, obj):
        await self.send_frame(0x1, json.dumps(obj, ensure_ascii=False, separators=(",", ":")).encode("utf-8"))

    async def read_message(self):
        """Returns the next text message, or None when the connection ends. Handles ping/close/fragments."""
        parts = []
        while True:
            head = await self.reader.readexactly(2)
            fin, opcode = head[0] & 0x80, head[0] & 0x0F
            masked, n = head[1] & 0x80, head[1] & 0x7F
            if n == 126:
                n = struct.unpack("!H", await self.reader.readexactly(2))[0]
            elif n == 127:
                n = struct.unpack("!Q", await self.reader.readexactly(8))[0]
            if not masked or n > MAX_FRAME or sum(len(p) for p in parts) + n > MAX_FRAME:
                return None
            mask = await self.reader.readexactly(4)
            data = bytearray(await self.reader.readexactly(n))
            for i in range(n):
                data[i] ^= mask[i & 3]
            if opcode == 0x8:               # close
                await self.send_frame(0x8, bytes(data[:2]))
                return None
            if opcode == 0x9:               # ping
                await self.send_frame(0xA, bytes(data))
                continue
            if opcode == 0xA:               # pong
                continue
            if opcode in (0x1, 0x0):
                parts.append(bytes(data))
                if fin:
                    return b"".join(parts).decode("utf-8", "replace")
                continue
            return None                     # binary or unknown


clients = set()
history = collections.deque(maxlen=HISTORY)
per_ip = collections.Counter()


def clean_name(value):
    value = str(value or "")[:16]
    return value if NAME_RE.match(value) else ""


def clean_server(value):
    return CONTROL_RE.sub("", str(value or ""))[:64].strip().lower()


def verify_token(token, name=""):
    """Website account for an IRC token: ("ok", username, display) | ("unauthorized"/"account_disabled", None, None)
    | ("unavailable", None, None)."""
    req = urllib.request.Request(VERIFY_URL, data=json.dumps({"token": token, "name": name}).encode(),
                                 headers={"Content-Type": "application/json"}, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=5) as r:
            data = json.loads(r.read())
            uname = data.get("username") if data.get("ok") else None
            if not (isinstance(uname, str) and uname):
                return ("unavailable", None, None)
            return ("ok", uname, clean_display(data.get("display"), uname, name))
    except urllib.error.HTTPError as e:
        try:
            code = json.loads(e.read()).get("error")
        except Exception:
            code = None
        return (code, None, None) if e.code in (401, 403) and code else ("unavailable", None, None)
    except Exception:
        return ("unavailable", None, None)


COLORS = {"white", "gray", "yellow", "red", "dark_red", "green", "dark_green", "aqua", "dark_aqua", "blue",
          "light_purple", "dark_purple"}
TITLE_BAD = set('[]{}<>"\\')


def clean_display(disp, account, name):
    """Re-check what the backend sent before passing it to every client (defence in depth)."""
    original = f"[{account}]{name}"
    title = disp.get("title") if isinstance(disp, dict) else None
    if (isinstance(title, dict) and isinstance(title.get("text"), str) and title.get("color") in COLORS
            and 0 < len(title["text"]) <= 16 and not CONTROL_RE.search(title["text"])
            and not TITLE_BAD.intersection(title["text"])):
        title = {"id": title.get("id") if isinstance(title.get("id"), int) else 0,
                 "text": title["text"], "color": title["color"]}
        return {"account": account, "name": name, "original": original, "title": title,
                "final": f"[{title['text']}]{name}"}
    return {"account": account, "name": name, "original": original, "title": None, "final": original}


async def refresh(client, force=False):
    """Re-ask the backend for this client's display. Returns True when it changed (caller broadcasts)."""
    if not client.auth or not client.token:
        return False
    now = time.monotonic()
    if not force and now - client.refreshed < CHAT_REFRESH:
        return False
    client.refreshed = now
    status, username, disp = await asyncio.to_thread(verify_token, client.token, client.name)
    if status == "ok":
        changed = disp != client.display or username != client.account
        client.display, client.account = disp, username
        return changed
    if status in ("unauthorized", "account_disabled"):
        # token revoked or account disabled: drop to guest (keeps the nick for this session)
        client.auth, client.account, client.display, client.token = False, "", None, None
        await client.send({"t": "error", "code": "login_required", "msg": "Your IRC sign-in is no longer valid"})
        return True
    return False  # backend unavailable: keep the last known display


async def refresher():
    while True:
        await asyncio.sleep(REFRESH)
        for c in [c for c in clients if c.auth]:
            try:
                if await refresh(c, force=True):
                    await broadcast({"t": "update", "user": c.user()})
            except Exception:
                log.exception("refresh failed")


def unique_nick(base):
    taken = {c.nick.lower() for c in clients if c.nick}
    base = base or "Guest"
    nick = base
    i = 1
    while nick.lower() in taken:
        i += 1
        nick = f"{base}#{i}"  # "#" is not allowed in website or MC names, so a duplicate never looks like another account
    return nick


async def broadcast(obj, skip=None):
    for c in list(clients):
        if c is not skip and c.nick:
            await c.send(obj)


async def handshake(reader, writer):
    """Reads the HTTP upgrade request. Returns (ip, ok)."""
    raw = await asyncio.wait_for(reader.readuntil(b"\r\n\r\n"), HELLO_TIMEOUT)
    if len(raw) > 8192:
        return None, False
    lines = raw.decode("latin-1").split("\r\n")
    headers = {}
    for line in lines[1:]:
        if ":" in line:
            k, v = line.split(":", 1)
            headers[k.strip().lower()] = v.strip()
    ip = headers.get("cf-connecting-ip") or headers.get("x-real-ip") or \
        (headers.get("x-forwarded-for", "").split(",")[0].strip()) or \
        (writer.get_extra_info("peername") or ("?",))[0]
    key = headers.get("sec-websocket-key")
    if not lines[0].startswith("GET ") or "websocket" not in headers.get("upgrade", "").lower() or not key:
        writer.write(b"HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
        await writer.drain()
        return ip, False
    accept = base64.b64encode(hashlib.sha1((key + WS_GUID).encode()).digest()).decode()
    writer.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                  f"Sec-WebSocket-Accept: {accept}\r\n\r\n").encode())
    await writer.drain()
    return ip, True


async def handle(reader, writer):
    client = None
    ip = "?"
    counted = False
    try:
        ip, ok = await handshake(reader, writer)
        if not ok:
            return
        client = Client(reader, writer, ip)
        if per_ip[ip] >= MAX_PER_IP:
            await client.send({"t": "error", "msg": "Too many connections from your IP"})
            return
        per_ip[ip] += 1
        counted = True

        text = await asyncio.wait_for(client.read_message(), HELLO_TIMEOUT)
        if text is None:
            return
        hello = json.loads(text)
        if not isinstance(hello, dict) or hello.get("t") != "hello":
            await client.send({"t": "error", "msg": "Expected hello"})
            return
        client.name = clean_name(hello.get("name"))
        client.server = clean_server(hello.get("server"))
        auth = None
        token = hello.get("token")
        if isinstance(token, str) and 0 < len(token) <= 200:
            status, username, disp = await asyncio.to_thread(verify_token, token, client.name)
            auth = {"ok": True, "username": username} if status == "ok" else {"ok": False, "error": status}
            if status == "ok":
                client.auth = True
                client.account = username
                client.token = token
                client.display = disp
                client.refreshed = time.monotonic()
        base = auth["username"] if client.auth else "~" + (client.name or "Guest")
        client.nick = unique_nick(base)
        clients.add(client)
        log.info("join %s (%s) auth=%s ip=%s server=%s ver=%s online=%d", client.nick, client.name, client.auth, ip,
                 client.server, str(hello.get("ver", ""))[:20], len(clients))
        welcome = {"t": "welcome", "nick": client.nick,
                   "users": [c.user() for c in clients if c.nick], "history": list(history)}
        if auth is not None:
            welcome["auth"] = auth
        await client.send(welcome)
        await broadcast({"t": "join", "user": client.user()}, skip=client)

        while True:
            text = await asyncio.wait_for(client.read_message(), IDLE_TIMEOUT)
            if text is None:
                return
            try:
                msg = json.loads(text)
            except ValueError:
                continue
            if not isinstance(msg, dict):
                continue
            kind = msg.get("t")
            if kind == "ping":
                await client.send({"t": "pong"})
            elif kind == "update":
                name = clean_name(msg.get("name"))
                server = clean_server(msg.get("server"))
                if name != client.name or server != client.server:
                    client.name, client.server = name, server
                    await refresh(client, force=True)
                    await broadcast({"t": "update", "user": client.user()})
            elif kind == "chat":
                if not client.auth:
                    # guests can read and count as IRC users, but only website accounts may talk
                    await client.send({"t": "error", "code": "login_required",
                                       "msg": "Sign in with .irc login to chat in IRC"})
                    continue
                body = CONTROL_RE.sub("", str(msg.get("msg", ""))).strip()[:MAX_MSG]
                if not body:
                    continue
                now = time.monotonic()
                while client.sent and now - client.sent[0] > RATE_WINDOW:
                    client.sent.popleft()
                if len(client.sent) >= RATE_COUNT:
                    await client.send({"t": "error", "msg": "Slow down"})
                    continue
                client.sent.append(now)
                if await refresh(client):
                    await broadcast({"t": "update", "user": client.user()})
                if not client.auth:
                    continue
                # name/auth/account let clients show "[account]mcname" or "[EdMoonlight user]mcname", also in history
                out = {"t": "chat", "from": client.nick, "name": client.name, "auth": client.auth,
                       "account": client.account, "display": client.shown(), "msg": body,
                       "ts": int(time.time() * 1000)}
                history.append(out)
                log.info("chat <%s> %s", client.nick, body)
                await broadcast(out)
    except (asyncio.IncompleteReadError, asyncio.TimeoutError, ConnectionError, asyncio.LimitOverrunError, ValueError):
        pass
    except Exception:
        log.exception("client error ip=%s", ip)
    finally:
        if counted:
            per_ip[ip] -= 1
            if per_ip[ip] <= 0:
                del per_ip[ip]
        if client is not None:
            client.closed = True
            if client in clients:
                clients.discard(client)
                log.info("leave %s online=%d", client.nick, len(clients))
                await broadcast({"t": "leave", "nick": client.nick})
        try:
            writer.close()
        except Exception:
            pass


async def main():
    server = await asyncio.start_server(handle, HOST, PORT, limit=16384)
    log.info("EdMoonlight IRC listening on %s:%d", HOST, PORT)
    asyncio.create_task(refresher())
    async with server:
        await server.serve_forever()


if __name__ == "__main__":
    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(message)s")
    asyncio.run(main())
