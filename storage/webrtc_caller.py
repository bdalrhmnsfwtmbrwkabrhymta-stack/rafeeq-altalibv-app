import asyncio, base64, glob, json, os, sys, time, urllib.request, urllib.error
from fractions import Fraction

ME = "jNR9v0cLA3NQcEcycJco4YmfvS33"
CALLEE = "NeDTMIDomyc5BjElwYX3Jp6zoA52"
ROOM = "Hd3AunIPAwx24BCi3og0"
BASES = ["http://127.0.0.1:8088", "http://127.0.0.1:8000", "http://127.0.0.1:8080",
         "http://127.0.0.1:5000", "https://2009.tail8bfb3b.ts.net"]
TOK_PATHS = ["~/rafiq-server/token", "~/rafiq-server/.token", "~/rafiq-server/token.txt",
             "~/rafiq-server/secret", "/home/et/rafiq-server/token", "~/.config/rafiq/token"]
BASE = None
TOKEN = None


def log(*a):
    print(time.strftime("[%H:%M:%S]"), *a, flush=True)


def find_token():
    for p in TOK_PATHS:
        f = os.path.expanduser(p)
        if os.path.isfile(f):
            try:
                t = open(f).read().strip()
                if t:
                    return t, f
            except Exception:
                pass
    for f in glob.glob(os.path.expanduser("~/rafiq-server/*token*")) + glob.glob(os.path.expanduser("~/rafiq*/*token*")):
        if os.path.isfile(f):
            try:
                t = open(f).read().strip()
                if t:
                    return t, f
            except Exception:
                pass
    return None, None


def api(path, body=None, method=None, timeout=40):
    h = {"Content-Type": "application/json"}
    if TOKEN:
        h["X-Token"] = TOKEN
    d = None if body is None else json.dumps(body).encode()
    r = urllib.request.Request(BASE + path, data=d, headers=h, method=method)
    try:
        with urllib.request.urlopen(r, timeout=timeout) as x:
            return x.status, json.loads(x.read().decode())
    except urllib.error.HTTPError as e:
        try:
            return e.code, json.loads(e.read().decode())
        except Exception:
            return e.code, {"raw": "http error"}
    except Exception as e:
        return 0, {"error": str(e)[:160]}


def pick_base():
    for b in BASES:
        try:
            with urllib.request.urlopen(b + "/health", timeout=6) as x:
                j = json.loads(x.read().decode())
            if j.get("ok"):
                return b, j
        except Exception:
            continue
    return None, None


async def main():
    global BASE, TOKEN
    try:
        import aiortc  # noqa
    except Exception:
        log("FAIL: aiortc is not installed. Run the install part of the command again.")
        return 2
    from aiortc import (RTCPeerConnection, RTCSessionDescription, RTCIceServer,
                        RTCConfiguration, RTCIceCandidate, MediaStreamTrack)

    BASE, health = pick_base()
    if not BASE:
        log("FAIL: no reachable server on", ", ".join(BASES))
        return 2
    log("server:", BASE)
    log("features:", ",".join(health.get("features") or []))

    TOKEN, tpath = find_token()
    if not TOKEN:
        log("FAIL: server token file not found. Looked in:", "; ".join(TOK_PATHS))
        log("Find it with:  find ~ -maxdepth 3 -name '*token*' 2>/dev/null | head")
        return 2
    log("server token: found at", tpath)

    st, started = api("/call/start", {"room": ROOM, "to": CALLEE, "sender": ME,
                                      "client_id": "webrtc-" + str(int(time.time()))}, method="POST")
    log("call/start ->", st, json.dumps(started)[:180])
    cid = started.get("call_id")
    if not cid:
        log("FAIL: the server did not return a call_id")
        return 2
    log("call_id:", cid, "callee:", CALLEE)

    st, ice = api("/call/ice")
    servers = []
    for s in (ice.get("ice_servers") or []):
        urls = s.get("urls") or s.get("url") or []
        if isinstance(urls, str):
            urls = [urls]
        if urls:
            servers.append(RTCIceServer(urls=urls, username=s.get("username"), credential=s.get("credential")))
    log("ice servers:", len(servers))

    class Tone(MediaStreamTrack):
        kind = "audio"

        def __init__(self):
            super().__init__()
            self.n = 0

        async def recv(self):
            import numpy as np
            from av import AudioFrame
            await asyncio.sleep(0.02)
            k = 960
            t = (np.arange(k) + self.n) / 48000.0
            self.n += k
            data = (0.05 * np.sin(2 * 3.14159265 * 440 * t) * 32767).astype("int16")
            fr = AudioFrame(format="s16", layout="mono", samples=k)
            fr.planes[0].update(data.tobytes())
            fr.sample_rate = 48000
            fr.pts = self.n
            fr.time_base = Fraction(1, 48000)
            return fr

    pc = RTCPeerConnection(RTCConfiguration(iceServers=servers))
    pc.addTrack(Tone())
    inbound = {"n": 0}

    @pc.on("track")
    def on_track(track):
        async def rd():
            while True:
                try:
                    await track.recv()
                    inbound["n"] += 1
                except Exception:
                    break
        asyncio.ensure_future(rd())

    @pc.on("icecandidate")
    def on_ice(c):
        if c:
            api("/call/signal", {"call_id": cid, "sender": ME, "type": "ice",
                                 "payload": {"candidate": c.candidate, "sdpMid": c.sdpMid or "",
                                             "sdpMLineIndex": c.sdpMLineIndex or 0}}, method="POST")
            log("local ICE sent:", c.candidate[:50])

    @pc.on("connectionstatechange")
    def on_cs():
        log("pc.connectionState =", pc.connectionState, "| iceConnectionState =", pc.iceConnectionState)

    offer = await pc.createOffer()
    await pc.setLocalDescription(offer)
    api("/call/signal", {"call_id": cid, "sender": ME, "type": "offer",
                         "payload": {"type": "offer", "sdp": pc.localDescription.sdp}}, method="POST")
    log("offer sent, sdp bytes:", len(pc.localDescription.sdp))
    log("NOW: answer the call on the phone")

    since = 0
    t0 = time.time()
    answered = False
    answer_seen = False
    remote_ice = 0
    state = None
    while time.time() - t0 < 75:
        st, j = api("/call/poll?call_id=%s&sender=%s&since_id=%s&wait=5" % (cid, ME, since), timeout=20)
        c = (j or {}).get("call") or {}
        if c.get("state") != state:
            state = c.get("state")
            log("state =", state, "| answered_at =", c.get("answered_at"), "| reason =", c.get("ended_reason"))
        if state == "ACTIVE":
            answered = True
        for s in (j or {}).get("signals") or []:
            p = s.get("payload") or {}
            log("signal:", s.get("type"), "from", str(s.get("sender"))[:8])
            if s.get("type") == "answer" and p.get("sdp") and not answer_seen:
                await pc.setRemoteDescription(RTCSessionDescription(sdp=p["sdp"], type="answer"))
                answer_seen = True
                log("answer applied, sdp bytes:", len(p["sdp"]))
            elif s.get("type") == "ice" and p.get("candidate"):
                try:
                    await pc.addIceCandidate(RTCIceCandidate(sdpMid=p.get("sdpMid") or "",
                                                             sdpMLineIndex=int(p.get("sdpMLineIndex") or 0),
                                                             candidate=p["candidate"]))
                    remote_ice += 1
                    log("remote ICE added:", remote_ice)
                except Exception as e:
                    log("remote ICE rejected:", str(e)[:80])
        if (j or {}).get("last_id"):
            since = int(j["last_id"])
        if state in ("ENDED", "DECLINED"):
            break
        if answer_seen and pc.connectionState == "connected" and inbound["n"] > 40:
            break
        await asyncio.sleep(0.2)

    log("measuring audio for 12 seconds ...")
    await asyncio.sleep(12)

    out_p = in_p = 0
    out_b = in_b = 0
    try:
        stats = await pc.getStats()
        for r in stats.values():
            d = r.__dict__
            if r.type == "outbound-rtp" and d.get("kind") == "audio":
                out_p = d.get("packetsSent") or 0
                out_b = d.get("bytesSent") or 0
            if r.type == "inbound-rtp" and d.get("kind") == "audio":
                in_p = d.get("packetsReceived") or 0
                in_b = d.get("bytesReceived") or 0
    except Exception as e:
        log("stats error:", str(e)[:80])

    log("RTP out: packets=%s bytes=%s" % (out_p, out_b))
    log("RTP in : packets=%s bytes=%s decoded_frames=%s" % (in_p, in_b, inbound["n"]))
    log("final connectionState =", pc.connectionState, "| iceConnectionState =", pc.iceConnectionState)
    log("accept signal seen:", answered, "| answer SDP applied:", answer_seen, "| remote ICE:", remote_ice)

    api("/call/signal", {"call_id": cid, "sender": ME, "type": "hangup", "payload": {}}, method="POST")
    await pc.close()

    if in_p > 0 and out_p > 0 and inbound["n"] > 0:
        log("RESULT: AUDIO FLOWED BOTH WAYS")
        return 0
    if pc.connectionState == "connected" and out_p > 0 and in_p == 0:
        log("RESULT: CONNECTED BUT NO AUDIO FROM THE PHONE")
        return 1
    if not answered:
        log("RESULT: CALL WAS NEVER ANSWERED")
        return 1
    if not answer_seen:
        log("RESULT: ANSWERED BUT NO ANSWER SDP CAME BACK")
        return 1
    log("RESULT: NO CONNECTION (ICE DID NOT COMPLETE)")
    return 1


if __name__ == "__main__":
    try:
        rc = asyncio.run(main())
    except KeyboardInterrupt:
        rc = 130
    sys.exit(rc or 0)
