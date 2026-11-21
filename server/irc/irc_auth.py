"""EdMoonlight IRC sign-in: the game client gets an IRC token for a website account.

Flow (like a device code, but approved with the browser's existing session):
  1. client  POST /api/irc/auth/start            -> requestId (secret, kept by the client), code, url
  2. client opens url (/authorize/?code=XXXX-XXXX) in the user's browser. Signed in (em_session cookie):
     the page shows the account and an Authorize button; signed out: /login/ first, then back.
  3. page    POST /api/irc/auth/approve {code}   (session + Origin check)
  4. client  POST /api/irc/auth/poll {requestId}  -> pending | token + username (once)
  5. IRC relay POST /api/irc/verify {token}       -> username (the website account name shown in IRC)
     client  POST /api/irc/logout {token}         -> token revoked

IRC tokens are separate from client_tokens: no subscription and no HWID binding are needed to chat.
Only SHA-256 hashes of tokens, request ids and codes are stored.
"""

import os
import re
import secrets
import sqlite3
import time
from typing import Any

from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse
from starlette.concurrency import run_in_threadpool

import app as core
import dashboard
import titles

router = APIRouter()

IRC_TOKEN_TTL = int(os.getenv("IRC_TOKEN_TTL", str(90 * 86400)))
IRC_AUTH_TTL = int(os.getenv("IRC_AUTH_TTL", "600"))
IRC_POLL_INTERVAL = 2
IRC_TOKENS_PER_USER = 10
CODE_ALPHABET = dashboard.KEY_ALPHABET

SCHEMA = """
CREATE TABLE IF NOT EXISTS irc_auth_requests (
    id INTEGER PRIMARY KEY,
    request_hash TEXT NOT NULL UNIQUE,
    code_hash TEXT NOT NULL UNIQUE,
    created_at INTEGER NOT NULL,
    expires_at INTEGER NOT NULL,
    approved_by TEXT REFERENCES users(id) ON DELETE CASCADE,
    approved_at INTEGER,
    consumed_at INTEGER
);
CREATE TABLE IF NOT EXISTS irc_tokens (
    id INTEGER PRIMARY KEY,
    user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash TEXT NOT NULL UNIQUE,
    created_at INTEGER NOT NULL,
    expires_at INTEGER NOT NULL,
    last_used_at INTEGER,
    revoked_at INTEGER
);
CREATE INDEX IF NOT EXISTS irc_tokens_user_idx ON irc_tokens(user_id);
"""


def init_schema() -> None:
    connection = core.connect_db()
    try:
        connection.executescript(SCHEMA)
    finally:
        connection.close()


sha256 = dashboard.sha256
error = dashboard.error


def secret_arg(body: dict[str, Any], key: str) -> str | None:
    value = body.get(key)
    return value if isinstance(value, str) and 0 < len(value) <= 200 else None


def _start(connection: sqlite3.Connection):
    now = int(time.time())
    connection.execute("DELETE FROM irc_auth_requests WHERE expires_at <= ?", (now - 86400,))
    for _ in range(5):
        request_id = secrets.token_urlsafe(32)
        code = "".join(secrets.choice(CODE_ALPHABET) for _ in range(8))
        try:
            connection.execute(
                "INSERT INTO irc_auth_requests(request_hash, code_hash, created_at, expires_at) VALUES (?, ?, ?, ?)",
                (sha256(request_id), sha256(code), now, now + IRC_AUTH_TTL),
            )
        except sqlite3.IntegrityError:
            continue
        shown = f"{code[:4]}-{code[4:]}"
        return {"ok": True, "requestId": request_id, "code": shown,
                "url": f"{core.APP_BASE_URL}/authorize/?code={shown}",
                "expiresIn": IRC_AUTH_TTL, "interval": IRC_POLL_INTERVAL}
    raise dashboard.ApiError(503, "server_error")


@router.post("/api/irc/auth/start")
async def irc_auth_start(request: Request):
    if not core.consume_rate_limit(f"irc_start:ip:{core.request_ip(request)}"):
        return error(429, "rate_limited")
    try:
        return JSONResponse(await run_in_threadpool(dashboard.run_tx, _start))
    except dashboard.ApiError as exc:
        return exc.response()


def _approve(connection: sqlite3.Connection, user_id: str, code: str):
    now = int(time.time())
    updated = connection.execute(
        "UPDATE irc_auth_requests SET approved_by = ?, approved_at = ? "
        "WHERE code_hash = ? AND expires_at > ? AND approved_at IS NULL AND consumed_at IS NULL",
        (user_id, now, sha256(code), now),
    ).rowcount
    if updated != 1:
        return 400, {"ok": False, "error": "invalid_token"}
    return 200, {"ok": True}


@router.post("/api/irc/auth/approve")
async def irc_auth_approve(request: Request):
    ctx, err = await dashboard.browser_post(request)
    if err:
        return err
    user, body = ctx
    if not core.consume_rate_limit(f"irc_approve:user:{user['id']}"):
        return error(429, "rate_limited")
    code = dashboard.normalize_key(body.get("code"))
    if len(code) != 8:
        return error(400, "invalid_token")
    status, payload = await run_in_threadpool(dashboard.run_tx, _approve, user["id"], code)
    if status == 200:
        payload["user"] = core.user_payload(user)
    return JSONResponse(payload, status_code=status)


def _poll(connection: sqlite3.Connection, request_id: str):
    now = int(time.time())
    row = connection.execute(
        "SELECT r.*, u.username, u.disabled FROM irc_auth_requests r LEFT JOIN users u ON u.id = r.approved_by "
        "WHERE r.request_hash = ? AND r.consumed_at IS NULL AND r.expires_at > ?",
        (sha256(request_id), now),
    ).fetchone()
    if row is None:
        return 400, {"ok": False, "error": "invalid_token"}
    if row["approved_by"] is None:
        return 200, {"ok": True, "status": "pending", "interval": IRC_POLL_INTERVAL}
    connection.execute("UPDATE irc_auth_requests SET consumed_at = ? WHERE id = ?", (now, row["id"]))
    if row["disabled"]:
        return 403, {"ok": False, "error": "account_disabled"}
    user_id = row["approved_by"]
    connection.execute(
        "DELETE FROM irc_tokens WHERE user_id = ? AND (expires_at <= ? OR revoked_at IS NOT NULL)", (user_id, now))
    # keep the newest tokens only, so old installs drop off instead of piling up
    connection.execute(
        "DELETE FROM irc_tokens WHERE user_id = ? AND id NOT IN "
        "(SELECT id FROM irc_tokens WHERE user_id = ? ORDER BY id DESC LIMIT ?)",
        (user_id, user_id, IRC_TOKENS_PER_USER - 1),
    )
    token = secrets.token_urlsafe(32)
    expires_at = now + IRC_TOKEN_TTL
    connection.execute(
        "INSERT INTO irc_tokens(user_id, token_hash, created_at, expires_at) VALUES (?, ?, ?, ?)",
        (user_id, sha256(token), now, expires_at),
    )
    return 200, {"ok": True, "status": "approved", "token": token, "username": row["username"],
                 "expiresAt": dashboard.iso(expires_at)}


@router.post("/api/irc/auth/poll")
async def irc_auth_poll(request: Request):
    body = await core.json_body(request)
    request_id = secret_arg(body or {}, "requestId")
    if request_id is None:
        return error(400, "invalid_token")
    status, payload = await run_in_threadpool(dashboard.run_tx, _poll, request_id)
    return JSONResponse(payload, status_code=status)


MC_NAME_RE = re.compile(r"^[A-Za-z0-9_]{1,16}$")


def _verify(connection: sqlite3.Connection, token: str, mc_name: str = ""):
    now = int(time.time())
    row = connection.execute(
        "SELECT t.id, t.user_id, u.username, u.disabled FROM irc_tokens t JOIN users u ON u.id = t.user_id "
        "WHERE t.token_hash = ? AND t.revoked_at IS NULL AND t.expires_at > ?",
        (sha256(token), now),
    ).fetchone()
    if row is None:
        return 401, {"ok": False, "error": "unauthorized"}
    if row["disabled"]:
        return 403, {"ok": False, "error": "account_disabled"}
    connection.execute("UPDATE irc_tokens SET last_used_at = ? WHERE id = ?", (now, row["id"]))
    # display: structured name for the relay ([title]name, hover = [account]name); see titles.display()
    return 200, {"ok": True, "id": row["user_id"], "username": row["username"],
                 "display": titles.display_for(connection, row["user_id"], row["username"], mc_name)}


@router.post("/api/irc/verify")
async def irc_verify(request: Request):
    body = await core.json_body(request)
    token = secret_arg(body or {}, "token")
    if token is None:
        return error(401, "unauthorized")
    name = body.get("name") if isinstance(body.get("name"), str) else ""
    name = name if MC_NAME_RE.fullmatch(name) else ""
    status, payload = await run_in_threadpool(dashboard.run_tx, _verify, token, name)
    return JSONResponse(payload, status_code=status)


def _logout(connection: sqlite3.Connection, token: str):
    connection.execute("UPDATE irc_tokens SET revoked_at = ? WHERE token_hash = ? AND revoked_at IS NULL",
                       (int(time.time()), sha256(token)))
    return 200, {"ok": True}


@router.post("/api/irc/logout")
async def irc_logout(request: Request):
    body = await core.json_body(request)
    token = secret_arg(body or {}, "token")
    if token is None:
        return error(400, "invalid_token")
    status, payload = await run_in_threadpool(dashboard.run_tx, _logout, token)
    return JSONResponse(payload, status_code=status)
