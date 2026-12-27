import base64
import io
import json
import pathlib
import posixpath
import sys
import urllib.request
import urllib.parse
import uuid
import zipfile

base = sys.argv[1].rstrip("/")
def call(path, token=None, data=None, method=None, content_type="application/json"):
    headers = {"Content-Type": content_type}
    if token:
        headers["Authorization"] = "Bearer " + token
    body = json.dumps(data).encode() if isinstance(data, dict) else data
    with urllib.request.urlopen(urllib.request.Request(base + path, data=body, headers=headers, method=method)) as response:
        raw = response.read()
        if response.headers.get_content_type() != "application/json":
            return raw
        result = json.loads(raw)
        assert result["code"] == 0, result
        return result["data"]

def account():
    return call("/api/auth/register", data={"email": uuid.uuid4().hex + "@example.test", "password": "Roundtrip123!"})["token"]

def zip_upload(path, token, data):
    boundary = uuid.uuid4().hex
    body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"backup.zip\"\r\nContent-Type: application/zip\r\n\r\n".encode()
            + data + f"\r\n--{boundary}--\r\n".encode())
    return call(path + "?source=MARKDOWN", token, body, content_type=f"multipart/form-data; boundary={boundary}")

img = base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Y9Zc1sAAAAASUVORK5CYII=")
def backup_fixture(own_backup, attachment_path, notes):
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w") as z:
        if own_backup:
            z.writestr("README.md", "# 说明")
            z.writestr("manifest.json", json.dumps({"product": "VaultFlow", "format": "markdown-folder-zip"}))
        z.writestr(attachment_path, img)
        for path, content in notes.items():
            z.writestr(path, content)
    return buf.getvalue()

def get_notes(token):
    return call("/api/notes?page=1&size=20", token)["records"]

def assert_import(token, archive, expected_folders):
    expected_count = len(expected_folders)
    preview = zip_upload("/api/import/preview", token, archive)
    assert (preview["totalNotes"], preview["totalAttachments"]) == (expected_count, 1), preview
    result = zip_upload("/api/import/commit", token, archive)
    assert (result["imported"], result["attachments"]) == (expected_count, 1), result
    notes = get_notes(token)
    assert {note["title"]: note["folderId"] for note in notes} == expected_folders, notes
    for note in notes:
        link = note["contentMd"].rsplit("![图](", 1)[1].split(")", 1)[0]
        assert "/api/upload/" in link, (note["title"], link)
        assert call(urllib.parse.urlsplit(link).path, token) == img, note["title"]

def assert_roundtrip(archive, expected_folders):
    source, target = account(), account()
    assert_import(source, archive, expected_folders)
    exported = call("/api/export/full", source)
    with zipfile.ZipFile(io.BytesIO(exported)) as z:
        paths = [name for name in z.namelist() if name.endswith(".md") and name != "README.md"]
        assert len(paths) == len(expected_folders), paths
        for name in paths:
            body = z.read(name).decode()
            link = body.rsplit("![图](", 1)[1].split(")", 1)[0]
            resolved = posixpath.normpath(posixpath.join(posixpath.dirname(name), urllib.parse.unquote(link)))
            assert z.read(resolved) == img, (name, resolved)
    assert_import(target, exported, expected_folders)

folders = ["", "一级/", "一级/二级/"]
expected = {"笔记0": "inbox", "笔记1": "一级", "笔记2": "一级/二级"}
standard = backup_fixture(True, "attachments/sample.png", {
    folder + f"笔记{i}.md": f'---\ntitle: "笔记{i}"\n---\n正文\n![图](' + "../" * i + "attachments/sample.png)"
    for i, folder in enumerate(folders)
})
assert_roundtrip(standard, expected)
print("新版备份回导通过：根目录、一级及二级目录，附件字节一致")

legacy_link = "![图](../attachments/ABC123-sample.png)"
legacy = pathlib.Path(__file__).with_name("fixtures").joinpath("vaultflow-1.3.2-backup.zip").read_bytes()
assert_roundtrip(legacy, {
    "旧版根目录": "inbox", "旧版一级": "一级", "旧版二级": "一级/二级", "真实同名目录": "未命名笔记",
})
print("v1.3.2 实际导出 ZIP 回导通过：三层目录、同名真实目录、附件字节一致")

legacy_root = backup_fixture(True, "attachments/ABC123-sample.png", {"根目录.md": legacy_link})
assert_import(account(), legacy_root, {"根目录": "inbox"})

def assert_unresolved(own_backup, attachment_path):
    token = account()
    archive = backup_fixture(own_backup, attachment_path, {"根目录.md": legacy_link})
    result = zip_upload("/api/import/commit", token, archive)
    assert (result["imported"], result["attachments"]) == (1, 1), result
    assert get_notes(token)[0]["contentMd"] == legacy_link

assert_unresolved(False, "attachments/ABC123-sample.png")
assert_unresolved(True, "other/ABC123-sample.png")
print("旧版根目录兼容及安全边界通过：第三方归档、同名非根目录附件不错误匹配")
