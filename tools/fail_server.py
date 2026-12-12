#!/usr/bin/env python3
"""سيرفر صغير بيقطع التحميل في نصه، عشان نختبر حالة الفشل على المحاكي.

المحاكي مايقدرش ينزّل من يوتيوب (يوتيوب بيرفض IP السيرفرات)، فالتحميل عمره ما
بيبدأ هناك، وبالتالي شاشة «التحميل فشل» عمرها ما ظهرت في أي مشي. السيرفر ده
بيبعت ٤ ميجا بسرعة بطيئة ويقفل الاتصال عند ٢ ميجا: التحميل بيبدأ، بيوصل نص،
وبعدين بيفشل — ودي بالظبط الحالة اللي عايزين نصوّرها.

    python3 tools/fail_server.py --port 8099

ويتم توصيله بالجهاز بـ: adb reverse tcp:8099 tcp:8099
"""

import argparse
import http.server
import socketserver
import time

SIZE = 4 * 1024 * 1024
CUT_AT = 2 * 1024 * 1024
CHUNK = 16 * 1024


class Handler(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        print("[fail-server] " + fmt % args, flush=True)

    def do_HEAD(self):
        self.send_response(200)
        self.send_header("Content-Type", "video/mp4")
        self.send_header("Content-Length", str(SIZE))
        self.send_header("Accept-Ranges", "none")
        self.end_headers()

    def do_GET(self):
        # بنتجاهل Range عمدًا: كل محاولة تبدأ من الصفر وتتقطع في نفس المكان،
        # فالحالة اللي بنصوّرها هي نفسها في كل محاولة.
        self.send_response(200)
        self.send_header("Content-Type", "video/mp4")
        self.send_header("Content-Length", str(SIZE))
        self.send_header("Accept-Ranges", "none")
        self.end_headers()
        sent = 0
        try:
            while sent < CUT_AT:
                self.wfile.write(b"\0" * CHUNK)
                self.wfile.flush()
                sent += CHUNK
                time.sleep(0.02)  # حوالي ٨٠٠ ك.ب/ث
        except Exception:
            pass
        print("[fail-server] قطع الاتصال عند %d بايت" % sent, flush=True)
        try:
            self.close_connection = True
            self.connection.close()
        except Exception:
            pass


class Server(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--port", type=int, default=8099)
    args = ap.parse_args()
    with Server(("127.0.0.1", args.port), Handler) as httpd:
        print("[fail-server] بيسمع على 127.0.0.1:%d" % args.port, flush=True)
        httpd.serve_forever()


if __name__ == "__main__":
    main()
