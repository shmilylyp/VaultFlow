import json
import ssl
import sys
import urllib.request
import uuid
from urllib.parse import urlsplit
from playwright.sync_api import sync_playwright, expect

page_url, server, chromium = sys.argv[1:]
assert urlsplit(server).hostname in {"127.0.0.1", "localhost"}
assert urlsplit(page_url).hostname in {"127.0.0.1", "localhost"}
email = uuid.uuid4().hex + "@example.test"
password = uuid.uuid4().hex + "!"
context = ssl._create_unverified_context()


def call(path, body, token=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    request = urllib.request.Request(server + path, headers=headers, data=json.dumps(body).encode())
    with urllib.request.urlopen(request, context=context) as response:
        result = json.load(response)
        assert result["code"] == 0, result
        return result["data"]


user = call("/api/auth/register", {"email": email, "password": password})
call("/api/notes", {"title": "移动端真实验收笔记", "contentMd": "真实服务端创建", "folderId": "inbox"}, user["token"])

with sync_playwright() as playwright:
    browser = playwright.chromium.launch(executable_path=chromium, headless=True)
    mobile = browser.new_context(viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True, ignore_https_errors=True)
    page = mobile.new_page()
    page.goto(page_url, wait_until="networkidle")
    expect(page.get_by_text("登录同步", exact=True)).to_be_visible(timeout=20000)
    page.get_by_text("登录同步", exact=True).click()
    expect(page.get_by_text("连接墨流服务端", exact=True)).to_be_visible()
    server_field = page.locator("#mobile-server-url input, input#mobile-server-url")
    server_field.fill("http://127.0.0.1:18200")
    page.get_by_text("验证并连接", exact=True).click()
    expect(page.get_by_text("请输入完整 HTTPS 服务地址（含域名及可选端口）", exact=True)).to_be_visible()
    server_field.fill(server)
    page.get_by_text("验证并连接", exact=True).click()
    expect(page.locator("#mobile-account input, input#mobile-account")).to_be_visible(timeout=20000)
    page.locator("#mobile-account input, input#mobile-account").fill(email)
    page.locator("#mobile-password input, input#mobile-password").fill(password)
    page.locator("#mobile-accept-terms .agree-box").click()
    page.get_by_text("登录同步", exact=True).last.click()
    expect(page.get_by_text("移动端真实验收笔记", exact=True)).to_be_visible(timeout=20000)
    registration = page.evaluate('async()=>{const r=await Promise.race([navigator.serviceWorker.ready,new Promise((_,reject)=>setTimeout(()=>reject(new Error("SW timeout")),10000))]);return {scope:r.scope,script:r.active.scriptURL}}')
    assert registration["scope"] == page_url, registration
    manifest = page.evaluate("async()=>await (await fetch('manifest.webmanifest')).json()")
    assert manifest["scope"] == "./" and manifest["start_url"] == "./", manifest
    page.get_by_text("账号与服务端", exact=True).click()
    page.get_by_text("更换服务端", exact=True).click()
    alternate = server.replace("127.0.0.1", "localhost")
    page.locator("#mobile-server-url input, input#mobile-server-url").fill(alternate)
    page.get_by_text("验证并连接", exact=True).click()
    expect(page.locator("#mobile-account input, input#mobile-account")).to_be_visible(timeout=20000)
    assert page.evaluate("localStorage.getItem('vaultflow.apiBase.v1')") == alternate
    print("PWA 安装清单、独立子路径、安全服务端配置、登录、真实笔记查询和更换服务端清除旧登录态通过")
    browser.close()
