#!/usr/bin/env python3
"""Privremeni prijemnik webhook-a PSP-a (Z4) dok parking-backend nema endpoint.

Slusa na https://localhost:8443/api/v1/payments/notifications sa sertifikatom parking-backend-a,
proverava potpis (X-Signature = hex(HMAC-SHA256(sharedSecret, X-Timestamp + "." + rawBody))) i ispisuje telo.
Pokrece se SAMO kada parking-backend ne radi (isti port).

Upotreba (iz foldera psp-backend): python scripts/webhook-receiver.py
"""
import hashlib
import hmac
import json
import os
import ssl
import sys
from http.server import BaseHTTPRequestHandler, HTTPServer

CERTS_DIR = os.environ.get("CERTS_DIR", os.path.join("..", "infra", "certs", "out"))
PORT = int(os.environ.get("PARKING_BACKEND_PORT", "8443"))
SECRET = os.environ.get("MERCHANT_SHARED_SECRET", "dev-parking-shared-secret-0123456789")
PATH = "/api/v1/payments/notifications"


class WebhookHandler(BaseHTTPRequestHandler):
    def do_POST(self):
        if self.path != PATH:
            self.send_response(404)
            self.end_headers()
            return
        length = int(self.headers.get("Content-Length", "0"))
        raw = self.rfile.read(length).decode("utf-8")
        timestamp = self.headers.get("X-Timestamp", "")
        signature = self.headers.get("X-Signature", "")
        expected = hmac.new(SECRET.encode(), (timestamp + "." + raw).encode(), hashlib.sha256).hexdigest()
        valid = hmac.compare_digest(expected, signature.lower())
        print("--- webhook X-Event-Id=%s potpis=%s" % (self.headers.get("X-Event-Id"), "ISPRAVAN" if valid else "NEISPRAVAN"))
        try:
            print(json.dumps(json.loads(raw), indent=2, ensure_ascii=False))
        except ValueError:
            print(raw)
        sys.stdout.flush()
        self.send_response(200 if valid else 401)
        self.end_headers()

    def log_message(self, fmt, *args):
        pass


def main():
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    context.load_cert_chain(os.path.join(CERTS_DIR, "parking-backend.crt"), os.path.join(CERTS_DIR, "parking-backend.key"))
    server = HTTPServer(("0.0.0.0", PORT), WebhookHandler)
    server.socket = context.wrap_socket(server.socket, server_side=True)
    print("Webhook prijemnik slusa na https://localhost:%d%s (Ctrl+C za kraj)" % (PORT, PATH))
    sys.stdout.flush()
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
