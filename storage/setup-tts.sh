#!/bin/bash
# setup-tts: warm sherpa-onnx TTS service on the laptop (loads the voice once)
set -u
V="$HOME/rafiq-server/voice"
VOICE="$V/sherpa/vits-piper-ar_JO-kareem-medium-int8"
say() { echo "[$(date +%H:%M:%S)] $*"; }
say "== setup-tts start =="
python3 -V 2>&1
python3 -m pip --version 2>&1 | head -1
say "-- sherpa_onnx import --"
if python3 -c "import sherpa_onnx; print('already installed')" 2>&1 | tail -2; then :; else
  say "-- installing sherpa-onnx --"
  python3 -m pip install --user --quiet sherpa-onnx 2>&1 | tail -5
  python3 -c "import sherpa_onnx; print('import ok')" 2>&1 | tail -2
fi
say "-- voice files --"
ls -l "$VOICE/ar_JO-kareem-medium.onnx" "$VOICE/tokens.txt" 2>&1 | head -3
say "-- write tts-server.py --"
cat > "$V/tts-server.py" <<'PY'
#!/usr/bin/env python3
import io, os, wave
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse
import numpy as np
import sherpa_onnx

VOICE = os.path.expanduser("~/rafiq-server/voice/sherpa/vits-piper-ar_JO-kareem-medium-int8")
TTS = sherpa_onnx.OfflineTts(sherpa_onnx.OfflineTtsConfig(
    model=sherpa_onnx.OfflineTtsModelConfig(
        vits=sherpa_onnx.OfflineTtsVitsModelConfig(
            model=os.path.join(VOICE, "ar_JO-kareem-medium.onnx"),
            tokens=os.path.join(VOICE, "tokens.txt"),
            data_dir=os.path.join(VOICE, "espeak-ng-data"),
        ),
        num_threads=2,
    ),
    max_num_sentences=1,
))

class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        url = urlparse(self.path)
        if url.path != "/tts":
            self.send_error(404); return
        text = (parse_qs(url.query).get("text") or [""])[0].strip()
        if not text:
            self.send_error(400); return
        audio = TTS.generate(text[:400], sid=0, speed=0.95)
        samples = np.asarray(audio.samples)
        if samples.dtype != np.int16:
            samples = np.clip(samples * 32767, -32768, 32767).astype(np.int16)
        buf = io.BytesIO()
        with wave.open(buf, "wb") as handle:
            handle.setnchannels(1); handle.setsampwidth(2)
            handle.setframerate(audio.sample_rate)
            handle.writeframes(samples.tobytes())
        body = buf.getvalue()
        self.send_response(200)
        self.send_header("Content-Type", "audio/wav")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)
    def log_message(self, *args):
        pass

if __name__ == "__main__":
    ThreadingHTTPServer(("127.0.0.1", 9932), Handler).serve_forever()
PY
say "-- start the service --"
pkill -f "tts-server.py" 2>/dev/null
sleep 1
nohup python3 "$V/tts-server.py" > "$V/tts-server.log" 2>&1 < /dev/null &
for i in $(seq 1 15); do sleep 2; curl -s -m 3 -o /dev/null "http://127.0.0.1:9932/tts?text=test" && break; done
say "-- warm test --"
for i in 1 2; do
  curl -s -m 30 -o /tmp/tts-warm-$i.wav -w "call$i http=%{http_code} bytes=%{size_download} time=%{time_total}\n" -G "http://127.0.0.1:9932/tts" --data-urlencode "text=أهلاً يا عبد الرحمن، أنا رفيق. تحب أساعدك في إيه؟"
done
say "-- log tail --"
tail -6 "$V/tts-server.log" 2>/dev/null; echo "(end)"
say "-- cron keepalive --"
( crontab -l 2>/dev/null | grep -v "tts-server.py"; echo "*/2 * * * * pgrep -f tts-server.py >/dev/null || nohup python3 $V/tts-server.py >> $V/tts-server.log 2>&1 &" ) | crontab -
crontab -l 2>/dev/null | tail -2
say "SETUP_TTS_DONE"
