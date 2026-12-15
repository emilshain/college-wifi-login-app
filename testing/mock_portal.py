"""Mock captive portal + connectivity probe for sandbox testing (Android emulator).

Run on the host:  python testing/mock_portal.py
Requests are logged to testing/mock_portal.log.

- GET  /generate_204    -> 503 (simulates "no normal internet")
- GET  /httpclient.html -> 200 (portal reachable)
- POST /login.xml       -> 200 with a success body if the form fields look right

The debug build points its connectivity probe at http://10.0.2.2:8090/generate_204
(10.0.2.2 is the host machine from inside the emulator) and allows cleartext
traffic to 10.0.2.2 via app/src/debug/res/xml/network_security_config.xml.
Release builds probe the real connectivity check and only allow cleartext to
172.16.16.16.
"""
import os
from http.server import BaseHTTPRequestHandler, HTTPServer
from urllib.parse import parse_qs

LOG = os.path.join(os.path.dirname(os.path.abspath(__file__)), "mock_portal.log")


class Handler(BaseHTTPRequestHandler):
    def _send(self, code, body=b""):
        self.send_response(code)
        self.send_header("Content-Type", "text/plain")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        with open(LOG, "a", encoding="utf-8") as f:
            f.write(f"GET {self.path}\n")
        if self.path.startswith("/generate_204"):
            self._send(503)
        elif self.path.startswith("/httpclient.html"):
            self._send(200, b"<html><body>mock portal</body></html>")
        else:
            self._send(404)

    def do_POST(self):
        length = int(self.headers.get("Content-Length", 0))
        raw = self.rfile.read(length).decode("utf-8", "replace")
        fields = {k: v[0] for k, v in parse_qs(raw).items()}
        with open(LOG, "a", encoding="utf-8") as f:
            f.write(f"POST {self.path} content-type={self.headers.get('Content-Type')} fields={fields}\n")
        if self.path.startswith("/login.xml"):
            ok = (
                fields.get("mode") == "191"
                and fields.get("username")
                and fields.get("password")
                and fields.get("producttype") == "0"
            )
            self._send(200, b"<status>LIVE</status>" if ok else b"<status>FAILED</status>")
        else:
            self._send(404)

    def log_message(self, *args):
        pass


if __name__ == "__main__":
    HTTPServer(("127.0.0.1", 8090), Handler).serve_forever()
