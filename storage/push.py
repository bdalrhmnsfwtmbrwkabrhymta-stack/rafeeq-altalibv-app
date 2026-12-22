#!/usr/bin/env python3
"""إرسال تنبيهات FCM من سيرفر اللابتوب — من غير أي مكتبات خارجية.

المفتاح: ~/rafiq-server/fcm-service-account.json (ملف الـservice account اللي
بيتنزّل من Firebase console → Project settings → Service accounts).
الاستخدام:
    python3 push.py --title "طلب انضمام" --body "محمد عايز ينضم لدفعة ٣" --route dofaati
    python3 push.py --uids UID1,UID2 --title .. --body ..
    python3 push.py --selftest          # يفحص التوقيع من غير ما يبعت حاجة
"""

import argparse
import base64
import hashlib
import json
import os
import sys
import time
import urllib.parse
import urllib.request

KEY_PATH = os.environ.get("RAFIQ_FCM_KEY") or os.path.expanduser("~/rafiq-server/fcm-service-account.json")
# قاعدة Firestore المسماة (مش (default)) — نفس اللي التطبيق بيستخدمها
DB_ID = os.environ.get("RAFIQ_FIRESTORE_DB") or "ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d"
SCOPES = "https://www.googleapis.com/auth/firebase.messaging https://www.googleapis.com/auth/datastore"
_token_cache = {"value": None, "exp": 0}


# ---------- توقيع JWT بـRS256 على البايظ بس (PKCS#1 v1.5) ----------

def b64url(raw):
    return base64.urlsafe_b64encode(raw).rstrip(b"=").decode("ascii")


def _der_tlv(data, pos):
    """يقرا عنصر DER واحد ويرجّع (tag, value, next_pos)."""
    tag = data[pos]
    pos += 1
    length = data[pos]
    pos += 1
    if length & 0x80:
        count = length & 0x7F
        length = int.from_bytes(data[pos:pos + count], "big")
        pos += count
    return tag, data[pos:pos + length], pos + length


def _der_int(data, pos):
    tag, value, nxt = _der_tlv(data, pos)
    if tag != 0x02:
        raise ValueError("مش عدد صحيح في المفتاح")
    return int.from_bytes(value, "big"), nxt


def _pem_to_der(pem):
    body = "".join(line for line in pem.strip().splitlines() if "-----" not in line)
    return base64.b64decode(body)


def parse_private_key(pem):
    """يرجّع (n, d) من PKCS#8 أو PKCS#1."""
    der = _pem_to_der(pem)
    tag, inner, _ = _der_tlv(der, 0)
    if tag != 0x30:
        raise ValueError("مفتاح مش معروف الشكل")
    _, pos = _der_int(inner, 0)                    # version
    if inner[pos] == 0x30:                         # PKCS#8: جواه AlgorithmIdentifier
        _, _, pos = _der_tlv(inner, pos)           # algorithm
        tag2, octets, _ = _der_tlv(inner, pos)     # privateKey OCTET STRING
        if tag2 != 0x04:
            raise ValueError("مفتاح مش معروف الشكل")
        tag3, inner, _ = _der_tlv(octets, 0)
        if tag3 != 0x30:
            raise ValueError("PKCS#1 مش سليم")
        _, pos = _der_int(inner, 0)                # version
    n, pos = _der_int(inner, pos)                  # modulus
    _, pos = _der_int(inner, pos)                  # publicExponent
    d, _ = _der_int(inner, pos)                    # privateExponent
    return n, d


_DIGEST_INFO = bytes.fromhex("3031300d060960864801650304020105000420")


def sign_rs256(pem, message):
    n, d = parse_private_key(pem)
    k = (n.bit_length() + 7) // 8
    digest = hashlib.sha256(message).digest()
    t = _DIGEST_INFO + digest
    padding = b"\xff" * (k - len(t) - 3)
    em = b"\x00\x01" + padding + b"\x00" + t
    signature = pow(int.from_bytes(em, "big"), d, n)
    return signature.to_bytes(k, "big")


# ---------- توكن الوصول ----------

def service_account():
    with open(KEY_PATH, encoding="utf-8") as handle:
        return json.load(handle)


def access_token(force=False):
    if not force and _token_cache["value"] and _token_cache["exp"] > time.time() + 60:
        return _token_cache["value"]
    account = service_account()
    now = int(time.time())
    header = b64url(json.dumps({"alg": "RS256", "typ": "JWT"}).encode())
    claims = b64url(json.dumps({
        "iss": account["client_email"],
        "scope": SCOPES,
        "aud": account.get("token_uri", "https://oauth2.googleapis.com/token"),
        "iat": now,
        "exp": now + 3600,
    }).encode())
    signing_input = (header + "." + claims).encode("ascii")
    assertion = signing_input + b"." + b64url(sign_rs256(account["private_key"], signing_input)).encode()
    body = urllib.parse.urlencode({
        "grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer",
        "assertion": assertion.decode(),
    }).encode()
    request = urllib.request.Request(
        account.get("token_uri", "https://oauth2.googleapis.com/token"),
        data=body,
        headers={"Content-Type": "application/x-www-form-urlencoded"},
    )
    with urllib.request.urlopen(request, timeout=30) as response:
        payload = json.loads(response.read().decode())
    _token_cache["value"] = payload["access_token"]
    _token_cache["exp"] = now + int(payload.get("expires_in", 3600))
    return _token_cache["value"]


# ---------- قراءة أجهزة المستخدمين ----------

def _get_json(url, token):
    request = urllib.request.Request(url, headers={"Authorization": "Bearer " + token})
    with urllib.request.urlopen(request, timeout=30) as response:
        return json.loads(response.read().decode())


def devices(uids=None, token=None):
    """كل التوكنات المسجّلة، أو توكنات ناس معيّنين."""
    account = service_account()
    project = account["project_id"]
    token = token or access_token()
    base = ("https://firestore.googleapis.com/v1/projects/%s/databases/%s/documents/push_tokens"
            % (project, DB_ID))
    found, page = [], None
    while True:
        url = base + "?pageSize=300" + ("&pageToken=" + page if page else "")
        payload = _get_json(url, token)
        for document in payload.get("documents", []):
            fields = document.get("fields", {})
            device_token = fields.get("token", {}).get("stringValue")
            uid = fields.get("uid", {}).get("stringValue")
            if not device_token:
                continue
            if uids and uid not in uids:
                continue
            found.append({"token": device_token, "uid": uid})
        page = payload.get("nextPageToken")
        if not page:
            break
    return found


# ---------- الإرسال ----------

def send(tokens, title, body, data=None, token=None):
    account = service_account()
    token = token or access_token()
    url = "https://fcm.googleapis.com/v1/projects/%s/messages:send" % account["project_id"]
    sent, failed = 0, []
    for item in tokens:
        message = {
            "message": {
                "token": item if isinstance(item, str) else item["token"],
                "notification": {"title": title, "body": body},
                "data": data or {},
                "android": {"priority": "high", "notification": {"channel_id": "mutaalim_push_v1"}},
            }
        }
        request = urllib.request.Request(
            url,
            data=json.dumps(message).encode(),
            headers={"Authorization": "Bearer " + token, "Content-Type": "application/json"},
        )
        try:
            with urllib.request.urlopen(request, timeout=30) as response:
                response.read()
            sent += 1
        except Exception as error:  # noqa: BLE001 - بنكمّل باقي الأجهزة
            failed.append(str(error)[:200])
    return sent, failed


def selftest():
    """فحص حقيقي: يوقّع، ويجيب توكن OAuth من جوجل، ويتأكد إن Firestore بترد."""
    account = service_account()
    signature = sign_rs256(account["private_key"], b"selftest")
    print("١) المفتاح اتفك: توقيع %d بايت، client=%s" % (len(signature), account["client_email"]))
    token = access_token(force=True)
    print("٢) توكن OAuth اتجاب من جوجل (طوله %d حرف)" % len(token))
    devices(None, token)
    print("٣) Firestore ردّت على قراءة الأجهزة")
    print("OK — التنبيهات جاهزة")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--title", default="متعلم")
    parser.add_argument("--body", default="")
    parser.add_argument("--route", default="dofaati")
    parser.add_argument("--batch-id", default="")
    parser.add_argument("--uids", default="")
    parser.add_argument("--selftest", action="store_true")
    args = parser.parse_args()
    if args.selftest:
        selftest()
        return 0
    uids = [part.strip() for part in args.uids.split(",") if part.strip()] or None
    token = access_token()
    targets = devices(uids, token)
    if not targets:
        print("مفيش أجهزة مسجّلة")
        return 1
    sent, failed = send(targets, args.title, args.body,
                        {"route": args.route, "batchId": args.batch_id}, token)
    print("اتبعت لـ%d جهاز، فشل %d" % (sent, len(failed)))
    for line in failed[:5]:
        print("FAIL " + line)
    return 0 if sent else 1


if __name__ == "__main__":
    sys.exit(main())
