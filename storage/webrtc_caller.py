"""webrtc_caller.py - one-shot real WebRTC call check for the rafiq call server.

Run it on the machine that hosts the server:

    pip3 install -q aiortc
    python3 webrtc_caller.py

It finds the server on localhost, reads the server's own token from disk,
places one call to the configured callee, sends a real offer, exchanges ICE,
applies the answer, measures RTP for a few seconds and hangs up.

All output is plain printable ASCII on purpose: no raw SDP, no raw candidate
lines, no binary can reach the terminal.
"""

import asyncio
import glob
import json
import os
import struct
import sys
import time
import urllib.error
import urllib.request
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
MAX_LINES = 80
_printed = 0


def clean(value):
    """Printable ASCII only, control characters and NULs removed."""
    text = str(value)
    out = []
    for ch in text:
        o = ord(ch)
        if 32 <= o < 127:
            out.append(ch)
        elif ch in "\n\t":
            out.append(" ")
        else:
            out.append("?")
    return "".join(out)[:400]


def log(*parts):
    global _printed
    if _printed >= MAX_LINES:
        return
    _printed += 1
    sys.stdout.write(clean(time.strftime("[%H:%M:%S]") + " " + " ".join(clean(p) for p in parts)) + "\n")
    sys.stdout.flush()


def find_token():
    for path in TOK_PATHS:
        full = os.path.expanduser(path)
        if os.path.isfile(full):
            try:
                text = open(full).read().strip()
                if text:
                    return text, full
            except Exception:
                pass
    patterns = glob.glob(os.path.expanduser("~/rafiq-server/*token*"))
    patterns += glob.glob(os.path.expanduser("~/rafiq*/*token*"))
    for full in patterns:
        if os.path.isfile(full):
            try:
                text = open(full).read().strip()
                if text:
                    return text, full
            except Exception:
                pass
    return None, None


def api(path, body=None, method=None, timeout=40):
    headers = {"Content-Type": "application/json"}
    if TOKEN:
        headers["X-Token"] = TOKEN
    data = None if body is None else json.dumps(body).encode()
    request = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            return response.status, json.loads(response.read().decode())
    except urllib.error.HTTPError as error:
        try:
            return error.code, json.loads(error.read().decode())
        except Exception:
            return error.code, {"raw": "http error"}
    except Exception as error:
        return 0, {"error": str(error)[:160]}


def pick_base():
    for base in BASES:
        try:
            with urllib.request.urlopen(base + "/health", timeout=6) as response:
                payload = json.loads(response.read().decode())
            if payload.get("ok"):
                return base, payload
        except Exception:
            continue
    return None, None


def build_candidate(sdp_mid, sdp_mline_index, raw):
    """Build an aiortc RTCIceCandidate whatever the installed aiortc signature is.

    aiortc <= 1.9:  RTCIceCandidate(sdpMid, sdpMLineIndex, candidate)
    aiortc >= 1.10: RTCIceCandidate(component, foundation, ip, port, priority,
                                    protocol, type, sdpMid=..., sdpMLineIndex=...)
    """
    from aiortc import RTCIceCandidate

    mid = sdp_mid if isinstance(sdp_mid, str) and sdp_mid else ""
    index = sdp_mline_index if isinstance(sdp_mline_index, int) else 0

    # old positional form
    try:
        candidate = RTCIceCandidate(mid, index, raw)
        if getattr(candidate, "candidate", None) == raw:
            return candidate
    except Exception:
        pass

    # new dataclass form: parse the candidate line ourselves
    try:
        parts = raw.split()
        foundation = parts[0].split(":", 1)[1] if parts[0].startswith("candidate:") else parts[0]
        component = int(parts[1])
        protocol = parts[2]
        priority = int(parts[3])
        ip = parts[4]
        port = int(parts[5])
        ctype = parts[7] if len(parts) > 7 and parts[6] == "typ" else "host"
        return RTCIceCandidate(component, foundation, ip, port, priority, protocol, ctype,
                               sdpMid=mid, sdpMLineIndex=index)
    except Exception:
        return None


class Tone:
    """A quiet 440 Hz tone so the peer sends real audio RTP. No numpy needed."""

    kind = "audio"

    def __init__(self):
        self.samples = 0

    async def recv(self):
        from aiortc.mediastreams import MediaStreamTrack
        from av import AudioFrame

        await asyncio.sleep(0.02)
        count = 960
        payload = bytearray()
        for i in range(count):
            n = self.samples + i
            value = int(0.05 * 32767 * __import__("math").sin(2 * 3.141592653589793 * 440 * n / 48000.0))
            payload += struct.pack("<h", value)
        self.samples += count
        frame = AudioFrame(format="s16", layout="mono", samples=count)
        frame.planes[0].update(bytes(payload))
        frame.sample_rate = 48000
        frame.pts = self.samples
        frame.time_base = Fraction(1, 48000)
        return frame


async def main():
    global BASE, TOKEN
    try:
        import aiortc  # noqa: F401
    except Exception:
        log("FAIL: aiortc is not installed. Run: pip3 install -q aiortc")
        return 2
    from aiortc import (RTCPeerConnection, RTCSessionDescription, RTCIceServer,
                        RTCConfiguration, MediaStreamTrack)

    BASE, health = pick_base()
    if not BASE:
        log("FAIL: no reachable server on:", ", ".join(BASES))
        return 2
    log("server:", BASE)
    log("features:", ",".join(health.get("features") or []))

    TOKEN, token_path = find_token()
    if not TOKEN:
        log("FAIL: server token file not found. Looked in:", "; ".join(TOK_PATHS))
        log("Find it with: find ~ -maxdepth 3 -name '*token*' 2>/dev/null | head")
        return 2
    log("server token: found at", token_path)

    status, started = api("/call/start", {"room": ROOM, "to": CALLEE, "sender": ME,
                                          "client_id": "webrtc-" + str(int(time.time()))},
                          method="POST")
    log("call/start ->", status, json.dumps(started)[:150])
    call_id = started.get("call_id")
    if not call_id:
        log("FAIL: the server did not return a call_id")
        return 2
    log("call_id:", call_id, "callee:", CALLEE)

    status, ice = api("/call/ice")
    servers = []
    for entry in (ice.get("ice_servers") or []):
        urls = entry.get("urls") or entry.get("url") or []
        if isinstance(urls, str):
            urls = [urls]
        if urls:
            servers.append(RTCIceServer(urls=urls, username=entry.get("username"),
                                        credential=entry.get("credential")))
    log("ice servers:", len(servers))

    class LocalTone(Tone, MediaStreamTrack):
        def __init__(self):
            MediaStreamTrack.__init__(self)
            Tone.__init__(self)

    pc = RTCPeerConnection(RTCConfiguration(iceServers=servers))
    pc.addTrack(LocalTone())
    inbound = {"frames": 0, "candidates": 0, "rejected": 0}

    @pc.on("track")
    def on_track(track):
        async def reader():
            while True:
                try:
                    await track.recv()
                    inbound["frames"] += 1
                except Exception:
                    break
        asyncio.ensure_future(reader())

    @pc.on("icecandidate")
    def on_ice(candidate):
        if not candidate:
            return
        api("/call/signal", {"call_id": call_id, "sender": ME, "type": "ice",
                             "payload": {"candidate": candidate.candidate,
                                         "sdpMid": candidate.sdpMid or "",
                                         "sdpMLineIndex": candidate.sdpMLineIndex or 0}},
            method="POST")
        inbound["candidates"] += 1
        log("local ICE sent:", inbound["candidates"])

    @pc.on("connectionstatechange")
    def on_state():
        log("pc.connectionState =", pc.connectionState, "| iceConnectionState =", pc.iceConnectionState)

    offer = await pc.createOffer()
    await pc.setLocalDescription(offer)
    api("/call/signal", {"call_id": call_id, "sender": ME, "type": "offer",
                         "payload": {"type": "offer", "sdp": pc.localDescription.sdp}}, method="POST")
    log("offer sent, sdp bytes:", len(pc.localDescription.sdp))
    log("NOW: answer the call on the phone")

    since = 0
    started_at = time.time()
    answered = False
    answer_seen = False
    state = None
    while time.time() - started_at < 75:
        status, poll = api("/call/poll?call_id=%s&sender=%s&since_id=%s&wait=5" % (call_id, ME, since),
                           timeout=20)
        call = (poll or {}).get("call") or {}
        if call.get("state") != state:
            state = call.get("state")
            log("state =", state, "| answered_at =", call.get("answered_at"),
                "| reason =", call.get("ended_reason"))
        if state == "ACTIVE":
            answered = True
        for signal in (poll or {}).get("signals") or []:
            payload = signal.get("payload") or {}
            kind = signal.get("type")
            log("signal:", kind, "from", str(signal.get("sender"))[:8])
            if kind == "answer" and payload.get("sdp") and not answer_seen:
                await pc.setRemoteDescription(RTCSessionDescription(sdp=payload["sdp"], type="answer"))
                answer_seen = True
                log("answer applied, sdp bytes:", len(payload["sdp"]))
            elif kind == "ice" and payload.get("candidate"):
                candidate = build_candidate(payload.get("sdpMid"), payload.get("sdpMLineIndex"),
                                            payload["candidate"])
                if candidate is None:
                    inbound["rejected"] += 1
                    log("remote ICE could not be built, skipped:", inbound["rejected"])
                else:
                    try:
                        await pc.addIceCandidate(candidate)
                        log("remote ICE added:", inbound["candidates"] and "ok")
                    except Exception as error:
                        inbound["rejected"] += 1
                        log("remote ICE rejected:", str(error)[:80])
        if (poll or {}).get("last_id"):
            since = int(poll["last_id"])
        if state in ("ENDED", "DECLINED"):
            break
        if answer_seen and pc.connectionState == "connected" and inbound["frames"] > 40:
            break
        await asyncio.sleep(0.2)

    log("measuring audio for 12 seconds ...")
    await asyncio.sleep(12)

    out_packets = out_bytes = in_packets = in_bytes = 0
    try:
        stats = await pc.getStats()
        for report in stats.values():
            fields = report.__dict__
            if report.type == "outbound-rtp" and fields.get("kind") == "audio":
                out_packets = fields.get("packetsSent") or 0
                out_bytes = fields.get("bytesSent") or 0
            if report.type == "inbound-rtp" and fields.get("kind") == "audio":
                in_packets = fields.get("packetsReceived") or 0
                in_bytes = fields.get("bytesReceived") or 0
    except Exception as error:
        log("stats error:", str(error)[:80])

    log("RTP out: packets=%s bytes=%s" % (out_packets, out_bytes))
    log("RTP in : packets=%s bytes=%s decoded_frames=%s" % (in_packets, in_bytes, inbound["frames"]))
    log("final connectionState =", pc.connectionState, "| iceConnectionState =", pc.iceConnectionState)
    log("accept seen:", answered, "| answer applied:", answer_seen,
        "| remote ICE rejected:", inbound["rejected"])

    api("/call/signal", {"call_id": call_id, "sender": ME, "type": "hangup", "payload": {}}, method="POST")
    await pc.close()

    if in_packets > 0 and out_packets > 0 and inbound["frames"] > 0:
        log("RESULT: AUDIO FLOWED BOTH WAYS")
        return 0
    if pc.connectionState == "connected" and out_packets > 0 and in_packets == 0:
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
        code = asyncio.run(main())
    except KeyboardInterrupt:
        code = 130
    sys.exit(code or 0)
