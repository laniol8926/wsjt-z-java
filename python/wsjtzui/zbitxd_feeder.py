"""Python port of com.wsjtz.app.ZbitxdFeeder.

Sends a decoded message to zbitxd's local, no-auth remote-command port
via a plaintext "FT8CONTINUE <message>\\r\\n" line (confirmed generic for
both FT4 and FT8 -- no FT4CONTINUE variant exists). One fresh TCP
connection per message, same reasoning as jt9_bridge.py's own
send_ft8continue: avoids the receiving side's documented
first-line-only recv() truncation.
"""

import socket

DEFAULT_HOST = "127.0.0.1"
DEFAULT_PORT = 8081
_TIMEOUT_SECONDS = 5.0


class ZbitxdFeeder:
    def __init__(self, host: str = DEFAULT_HOST, port: int = DEFAULT_PORT):
        self.host = host
        self.port = port

    def send(self, message: str) -> bool:
        try:
            with socket.create_connection((self.host, self.port), timeout=_TIMEOUT_SECONDS) as sock:
                sock.sendall(f"FT8CONTINUE {message}\r\n".encode("ascii"))
            return True
        except OSError:
            return False
