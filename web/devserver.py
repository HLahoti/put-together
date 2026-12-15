"""Serves the built browser version for local testing, the way Cloudflare Pages will:
the app's own addresses (/r/CODE, /play/ID, /together, ...; see _redirects) get index.html. With --emulator, /config.js points the page at
the Firebase emulators on whichever machine served it. Standard library only."""
import argparse
import functools
import http.server

APP_PREFIXES = ("/r/", "/play/")
APP_PATHS = ("/together", "/settings", "/new", "/sound-lab")
EMULATOR_CONFIG = b"window.putTogetherConfig = { emulatorHost: location.hostname };\n"


class Handler(http.server.SimpleHTTPRequestHandler):
    emulator = False
    extensions_map = {**http.server.SimpleHTTPRequestHandler.extensions_map, ".ogg": "audio/ogg"}

    def do_GET(self):
        path = self.path.split("?", 1)[0]
        if self.emulator and path == "/config.js":
            self.send_response(200)
            self.send_header("Content-Type", "text/javascript")
            self.send_header("Cache-Control", "no-cache")
            self.end_headers()
            self.wfile.write(EMULATOR_CONFIG)
            return
        if path.startswith(APP_PREFIXES) or path in APP_PATHS:
            self.path = "/index.html"
        super().do_GET()


def main():
    p = argparse.ArgumentParser()
    p.add_argument("directory")
    p.add_argument("--port", type=int, default=8138)
    p.add_argument("--emulator", action="store_true")
    a = p.parse_args()
    Handler.emulator = a.emulator
    handler = functools.partial(Handler, directory=a.directory)
    http.server.ThreadingHTTPServer(("0.0.0.0", a.port), handler).serve_forever()


if __name__ == "__main__":
    main()
