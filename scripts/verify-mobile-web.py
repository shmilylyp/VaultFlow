import json
import sys
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import urlsplit, urljoin


class Assets(HTMLParser):
    def __init__(self):
        super().__init__()
        self.urls = []

    def handle_starttag(self, tag, attrs):
        values = dict(attrs)
        if tag in ('script', 'link'):
            url = values.get('src') or values.get('href')
            if url:
                self.urls.append(url)


def verify(folder, base):
    parser = Assets()
    parser.feed((folder / 'index.html').read_text(encoding='utf-8'))
    assert any(url.endswith('.js') for url in parser.urls), '缺少应用入口 JS'
    assert any(url.endswith('.css') for url in parser.urls), '缺少 CSS'
    assert base + 'manifest.webmanifest' in parser.urls, '安装清单路径错误'
    for url in parser.urls:
        path = urlsplit(url).path
        assert path.startswith(base), f'构建资源路径错误：{url}，预期 {base}'
        asset = folder / path[len(base):]
        assert asset.is_file() and asset.stat().st_size, f'缺少构建资源：{asset}'
        if asset.suffix in ('.js', '.css'):
            assert not asset.read_bytes().lstrip().lower().startswith(b'<!doctype html'), asset
    manifest = json.loads((folder / 'manifest.webmanifest').read_text(encoding='utf-8'))
    for key in ('id', 'scope', 'start_url'):
        assert urljoin(base, manifest[key]) == base, (key, manifest[key])
    for icon in manifest['icons']:
        icon_path = urljoin(base, icon['src'])
        assert icon_path.startswith(base) and (folder / icon_path[len(base):]).is_file(), icon_path
    assert (folder / 'sw.js').is_file(), '缺少 Service Worker'
    print(f'移动端构建资源及安装清单验证通过：{base}')


if __name__ == '__main__':
    verify(Path(sys.argv[1]), sys.argv[2])
