from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from html.parser import HTMLParser
from functools import partial
from pathlib import Path
from tempfile import TemporaryDirectory
from threading import Thread
from urllib.parse import urljoin, urlsplit, urldefrag
from urllib.request import build_opener, ProxyHandler
import sys


class SiteLinks(HTMLParser):
    def __init__(self):
        super().__init__()
        self.links = set()

    def handle_starttag(self, tag, attrs):
        self.links.update(value for key, value in attrs if key in {"href", "src"} and value)


class QuietHandler(SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass


def verify(site):
    with TemporaryDirectory() as folder:
        Path(folder, "VaultFlow").symlink_to(site.resolve(), target_is_directory=True)
        with ThreadingHTTPServer(("127.0.0.1", 0), partial(QuietHandler, directory=folder)) as server:
            thread = Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                base = f"http://127.0.0.1:{server.server_port}/VaultFlow/"
                opener = build_opener(ProxyHandler({}))
                origin = urlsplit(base).netloc
                links = {base}
                pages = sorted(site.rglob("*.html"))
                assert pages and (site / "index.html").is_file()
                for page in pages:
                    url = urljoin(base, page.relative_to(site).as_posix())
                    with opener.open(url, timeout=10) as response:
                        assert response.status == 200, url
                        parser = SiteLinks()
                        parser.feed(response.read().decode("utf-8"))
                    for target in parser.links:
                        resolved = urldefrag(urljoin(url, target))[0]
                        parsed = urlsplit(resolved)
                        if parsed.netloc != origin or parsed.scheme != "http":
                            continue
                        assert parsed.path.startswith("/VaultFlow/"), (url, target)
                        links.add(resolved)
                for target in sorted(links):
                    with opener.open(target, timeout=10) as response:
                        assert response.status == 200 and response.read(1), target
                print(f"GitHub Pages 子路径验收通过：{len(pages)} 个 HTML 页面，{len(links)} 个站内地址")
            finally:
                server.shutdown()
                thread.join()


if __name__ == "__main__":
    verify(Path(sys.argv[1]))
