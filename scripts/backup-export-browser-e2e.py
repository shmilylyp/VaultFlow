import sys
from playwright.sync_api import sync_playwright

with sync_playwright() as p:
    browser = p.chromium.launch(executable_path=sys.argv[2], args=["--no-sandbox"])
    page = browser.new_page()
    page.goto(sys.argv[1])
    result = page.evaluate("""async () => {
      const { buildFullBackupFiles } = await import('/src/stores/fullExport.ts');
      const notes = [null, 'one', 'two'].map((folderId, i) =>
        ({ id: String(i), title: '笔记' + i, folderId,
           contentMd: '![图](/api/upload/abc/file) ![缺失](/api/upload/def/file)' }));
      const files = buildFullBackupFiles(notes, { one:'一级', two:'一级/二级' },
        [{id:'abc',filename:'测试 图.png'},{id:'def',filename:'missing.png'}],
        new Map([['abc',new Uint8Array([1,2,3])]]));
      return files.map(f=>({path:f.path,content:f.content,bytes:f.data?.length}));
    }""")
    notes = [x for x in result if "笔记" in x["path"]]
    assert len(notes) == 3
    for depth, note in enumerate(notes):
        assert f"({ '../' * depth }attachments/abc-%E6%B5%8B%E8%AF%95%20%E5%9B%BE.png)" in note["content"], note
        assert "(/api/upload/def/file)" in note["content"], note
    manifest = next(x for x in result if x["path"] == "manifest.json")
    assert "missing.png" in manifest["content"]
    assert len([x for x in result if x["bytes"]]) == 1
    browser.close()
print("真实 Chromium：根目录、一级、二级附件导出及缺失项记录通过")
