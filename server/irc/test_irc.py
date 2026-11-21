"""IRC sign-in: start -> approve with the browser session -> poll -> verify -> logout."""

import requests

from conftest import BASE, Client, db, new_user, random_ip


def post(path, body, ip=None, origin=None):
    headers = {"CF-Connecting-IP": ip or random_ip()}
    if origin:
        headers["Origin"] = origin
    return requests.post(BASE + path, json=body, headers=headers, timeout=30)


def test_full_flow():
    browser = new_user()
    start = post("/api/irc/auth/start", {})
    assert start.status_code == 200, start.text
    s = start.json()
    assert s["url"].endswith("/authorize/?code=" + s["code"])

    pending = post("/api/irc/auth/poll", {"requestId": s["requestId"]})
    assert pending.status_code == 200 and pending.json()["status"] == "pending"

    r = browser.post("/api/irc/auth/approve", {"code": s["code"].lower()})
    assert r.status_code == 200, r.text
    assert r.json()["user"]["username"] == browser.user["username"]
    # a code is approved once
    assert browser.post("/api/irc/auth/approve", {"code": s["code"]}).status_code == 400

    got = post("/api/irc/auth/poll", {"requestId": s["requestId"]})
    assert got.status_code == 200, got.text
    g = got.json()
    assert g["status"] == "approved" and g["username"] == browser.user["username"] and g["token"]
    # the token is handed out once
    assert post("/api/irc/auth/poll", {"requestId": s["requestId"]}).status_code == 400

    v = post("/api/irc/verify", {"token": g["token"]})
    assert v.status_code == 200 and v.json()["username"] == browser.user["username"]
    with db() as c:
        row = c.execute("SELECT token_hash FROM irc_tokens WHERE user_id = ?", (browser.user["id"],)).fetchone()
        assert row["token_hash"] != g["token"]

    assert post("/api/irc/logout", {"token": g["token"]}).status_code == 200
    assert post("/api/irc/verify", {"token": g["token"]}).status_code == 401


def test_approve_needs_session_and_origin():
    s = post("/api/irc/auth/start", {}).json()
    anon = Client()
    assert anon.post("/api/irc/auth/approve", {"code": s["code"]}).status_code == 401
    browser = new_user()
    r = browser.post("/api/irc/auth/approve", {"code": s["code"]}, headers={"Origin": "https://evil.example"})
    assert r.status_code == 403
    assert post("/api/irc/auth/poll", {"requestId": s["requestId"]}).json()["status"] == "pending"


def test_bad_inputs():
    assert post("/api/irc/verify", {"token": "nope"}).status_code == 401
    assert post("/api/irc/verify", {}).status_code == 401
    assert post("/api/irc/auth/poll", {"requestId": "nope"}).status_code == 400
    browser = new_user()
    assert browser.post("/api/irc/auth/approve", {"code": "AAAA-AAAA"}).status_code == 400


def test_disabled_account_token_rejected():
    browser = new_user()
    s = post("/api/irc/auth/start", {}).json()
    assert browser.post("/api/irc/auth/approve", {"code": s["code"]}).status_code == 200
    token = post("/api/irc/auth/poll", {"requestId": s["requestId"]}).json()["token"]
    with db() as c:
        c.execute("UPDATE users SET disabled = 1 WHERE id = ?", (browser.user["id"],))
    assert post("/api/irc/verify", {"token": token}).status_code == 403


def test_start_rate_limited():
    ip = random_ip()
    codes = [post("/api/irc/auth/start", {}, ip=ip).status_code for _ in range(12)]
    assert 429 in codes and codes[0] == 200
