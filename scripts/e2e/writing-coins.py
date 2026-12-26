import argparse
from playwright.sync_api import expect, sync_playwright


def balance(page, value):
    expect(page.get_by_test_id("coin-balance")).to_have_text(f"{value:,}")


def open_notes(page):
    page.get_by_role("button", name="笔记工作台", exact=False).first.click()
    expect(page.get_by_test_id("writing-coins")).to_be_visible()
    expect(page.locator("textarea.vditor-sv")).to_have_attribute("wrap", "off")


def edit(page, text):
    editor = page.locator("textarea.vditor-sv")
    editor.fill(text)


def observe_audio(page):
    audio = page.locator(".writing-coins audio")
    audio.evaluate("""el => {
        el.dataset.plays = '0';
        el.addEventListener('playing', () => el.dataset.plays = String(Number(el.dataset.plays) + 1));
    }""")
    return audio


def run(base_url, chromium):
    with sync_playwright() as playwright:
        browser = playwright.chromium.launch(executable_path=chromium, headless=True)
        try:
            context = browser.new_context(viewport={"width": 1440, "height": 900})
            page = context.new_page()
            page.goto(base_url)
            page.get_by_role("button", name="纯本地使用", exact=False).click()
            open_notes(page)
            balance(page, 0)
            page.get_by_title("新建笔记", exact=True).click()
            expect(page.locator("textarea.vditor-sv")).to_have_value("")
            observe_audio(page)
            edit(page, "文" * 99)
            balance(page, 99)
            expect(page.get_by_test_id("coin-remaining")).to_have_text("再写 1 字")
            expect(page.locator(".writing-coins audio")).to_have_attribute("data-plays", "0")
            edit(page, "文" * 100)
            balance(page, 100)
            expect(page.get_by_role("status").filter(has_text="每个字都值得记录")).to_be_visible()
            expect(page.locator(".writing-coins audio")).to_have_attribute("data-plays", "1")
            page.wait_for_function("document.querySelector('.writing-coins audio').ended")
            edit(page, "文" * 92 + "，。\n ")
            balance(page, 92)
            expect(page.locator(".writing-coins audio")).to_have_attribute("data-plays", "1")

            page.get_by_role("button", name="写作反馈", exact=True).click()
            field = page.get_by_role("spinbutton", name="金币音效字数")
            expect(field).to_have_value("100")
            field.fill("50")
            page.get_by_role("button", name="保存字数").click()
            page.get_by_text("金币掉落音效", exact=True).locator("..").get_by_role("checkbox").uncheck()
            page.get_by_title("关闭（Esc）").click()
            expect(page.get_by_test_id("coin-remaining")).to_have_text("再写 8 字")
            edit(page, "文" * 100)
            balance(page, 100)
            expect(page.locator(".writing-coins audio")).to_have_attribute("data-plays", "1")
            expect(page.locator(".coin-shower i").first).to_be_visible()

            page.get_by_title("新建笔记", exact=True).click()
            expect(page.locator("textarea.vditor-sv")).to_have_value("")
            edit(page, "新文,")
            balance(page, 102)
            edit(page, "新文,\n![图片][vf-img-1]\n\n[vf-img-1]: data:image/jpeg;base64,QUJDRA==")
            balance(page, 102)
            page.wait_for_timeout(900)
            page.reload()
            page.get_by_role("button", name="以本地模式继续（不登录）").click()
            open_notes(page)
            balance(page, 102)
            expect(page.get_by_test_id("coin-remaining")).to_have_text("再写 48 字")
            page.get_by_role("button", name="写作反馈", exact=True).click()
            expect(page.get_by_role("spinbutton", name="金币音效字数")).to_have_value("50")
            expect(page.get_by_text("金币掉落音效", exact=True).locator("..").get_by_role("checkbox")).not_to_be_checked()
            page.get_by_title("关闭（Esc）").click()

            page.on("dialog", lambda dialog: dialog.accept())
            page.get_by_title("删除当前笔记", exact=True).click()
            balance(page, 100)
            print("写作金币端到端验收通过：首次启动、累加、音频播放、扣减、自定义阈值、静音、跨笔记、重启持久化和删除笔记。")
        finally:
            browser.close()


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--url", required=True)
    parser.add_argument("--chromium", required=True)
    args = parser.parse_args()
    run(args.url, args.chromium)
