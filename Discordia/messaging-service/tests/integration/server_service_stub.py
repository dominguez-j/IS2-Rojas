import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlsplit

CHANNEL_ID = "11111111-1111-4111-8111-111111111111"
SERVER_ID = "22222222-2222-4222-8222-222222222222"


class ServerServiceStub(BaseHTTPRequestHandler):
    def do_GET(self) -> None:
        url = urlsplit(self.path)
        if url.path == "/ready":
            self._respond(204)
        elif (
            self.headers.get("Authorization")
            != "Internal dev-internal-service-secret-change-me-32b"
        ):
            self._respond(401)
        elif url.path == "/internal/users/ana.lopez/exists":
            self._respond(200, b'{"exists":true}')
        elif url.path.startswith("/internal/servers/users/") and url.path.endswith("/channels"):
            username = url.path.split("/")[-2]
            channels = (
                [{"channelId": CHANNEL_ID, "serverId": SERVER_ID}]
                if username in {"channel-observer", "channel-both"}
                else []
            )
            self._respond(200, json.dumps(channels).encode())
        elif url.path == f"/internal/servers/channels/{CHANNEL_ID}/authorization":
            if parse_qs(url.query).get("username", [None])[0] in {
                "channel-subscriber",
                "channel-both",
                "push-author",
            }:
                self._respond(
                    200,
                    json.dumps(
                        {
                            "channelId": CHANNEL_ID,
                            "serverId": SERVER_ID,
                            "type": "TEXT",
                            "permissions": ["view_channels", "send_messages"]
                            if parse_qs(url.query).get("username") == ["push-author"]
                            else ["view_channels"],
                        }
                    ).encode(),
                )
            else:
                self._respond(403)
        elif url.path.startswith("/internal/servers/") and url.path.endswith(
            "/watch-authorization"
        ):
            self._respond(204 if parse_qs(url.query).get("username") == ["observer"] else 403)
        else:
            self._respond(404)

    def _respond(self, status: int, body: bytes = b"") -> None:
        self.send_response(status)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        if body:
            self.wfile.write(body)


if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", 8080), ServerServiceStub).serve_forever()
