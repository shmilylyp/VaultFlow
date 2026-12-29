import sys
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from tempfile import TemporaryDirectory
from threading import Thread
from urllib.parse import urljoin
from playwright.sync_api import sync_playwright, expect


class QuietHandler(SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass


def verify(site, h5, site_base, mobile_base, executable):
    with TemporaryDirectory() as folder:
        root = Path(folder)
        if site_base == '/':
            for entry in site.iterdir():
                if entry.name != 'app':
                    (root / entry.name).symlink_to(entry.resolve(), target_is_directory=entry.is_dir())
            (root / 'app').symlink_to(h5.resolve(), target_is_directory=True)
        else:
            (root / site_base.strip('/')).symlink_to(site.resolve(), target_is_directory=True)
        with ThreadingHTTPServer(('127.0.0.1', 0), partial(QuietHandler, directory=folder)) as server:
            thread = Thread(target=server.serve_forever, daemon=True)
            thread.start()
            origin = f'http://127.0.0.1:{server.server_port}'
            try:
                with sync_playwright() as p:
                    browser = p.chromium.launch(executable_path=executable or None, headless=True)
                    context = browser.new_context(viewport={'width': 390, 'height': 844}, is_mobile=True, has_touch=True, user_agent='Mozilla/5.0 (HarmonyOS; Mobile) AppleWebKit/537.36 Chrome/120.0.0.0 ArkWeb/4.1')
                    page = context.new_page()
                    errors = []
                    page.on('pageerror', lambda err: errors.append(str(err)))
                    page.goto(origin + site_base, wait_until='networkidle')
                    expect(page.locator('#topAppBtn')).to_have_attribute('href', mobile_base + '#/pages/auth/index')
                    expect(page.locator('#autoDownloadBtn')).to_have_attribute('href', mobile_base + '#/pages/auth/index')
                    # 同一入口在顶栏、设备检测和文档导航中必须保持一致。
                    document = context.new_page()
                    document.goto(origin + site_base + 'docs/API.html', wait_until='networkidle')
                    expect(document.locator('.top-cloud')).to_have_attribute('href', mobile_base + '#/pages/auth/index')
                    document.close()
                    page.locator('#topAppBtn').click()
                    if site_base == '/':
                        expect(page.locator('#mobile-account input, input#mobile-account')).to_be_visible(timeout=20000)
                    else:
                        expect(page.get_by_text('连接墨流服务端', exact=True)).to_be_visible(timeout=20000)
                    registration = page.evaluate('async () => {const r=await Promise.race([navigator.serviceWorker.ready,new Promise((_,reject)=>setTimeout(()=>reject(Error("SW timeout")),10000))]);return {scope:r.scope,script:r.active.scriptURL}}')
                    assert registration == {'scope': origin + mobile_base, 'script': origin + mobile_base + 'sw.js'}, registration
                    manifest = page.evaluate('async () => await (await fetch("manifest.webmanifest")).json()')
                    assert manifest['start_url'] == './' and manifest['scope'] == './', manifest
                    installed_start = urljoin(origin + mobile_base, manifest['start_url'])
                    # 模拟已安装桌面图标从 manifest start_url 启动，并复验缓存生效后的重载。
                    page.goto(installed_start, wait_until='networkidle')
                    expect(page.get_by_text('登录同步', exact=True)).to_be_visible(timeout=20000)
                    page.reload(wait_until='networkidle')
                    expect(page.get_by_text('登录同步', exact=True)).to_be_visible(timeout=20000)
                    page.get_by_text('登录同步', exact=True).click()
                    if site_base == '/':
                        expect(page.locator('#mobile-account input, input#mobile-account')).to_be_visible(timeout=20000)
                    else:
                        expect(page.get_by_text('连接墨流服务端', exact=True)).to_be_visible(timeout=20000)
                    assert not errors, errors
                    browser.close()
                    print(f'官网鸿蒙按钮、登录页面、安装入口与重载验收通过：{mobile_base}')
            finally:
                server.shutdown()
                thread.join()


if __name__ == '__main__':
    site, h5, site_base, mobile_base = sys.argv[1:5]
    verify(Path(site), Path(h5), site_base, mobile_base, sys.argv[5] if len(sys.argv) > 5 else None)
