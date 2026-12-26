import io
import json
import pathlib
import posixpath
import sys
import urllib.request
import urllib.parse
import uuid
import zipfile
import base64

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

source, target = account(), account()
img = base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Y9Zc1sAAAAASUVORK5CYII=")
buf = io.BytesIO()
with zipfile.ZipFile(buf, "w") as z:
    z.writestr("README.md", "# 说明")
    z.writestr("manifest.json", json.dumps({"product":"VaultFlow","format":"markdown-folder-zip"}))
    z.writestr("attachments/sample.png", img)
    for i, folder in enumerate(["", "一级/", "一级/二级/"]):
        z.writestr(folder + f"笔记{i}.md", "---\ntitle: \"笔记"+str(i)+"\"\n---\n正文\n![图](" + "../"*i + "attachments/sample.png)")
assert zip_upload("/api/import/preview", source, buf.getvalue())["totalNotes"] == 3
assert zip_upload("/api/import/commit", source, buf.getvalue())["imported"] == 3
export = call("/api/export/full", source)
with zipfile.ZipFile(io.BytesIO(export)) as z:
    paths = [name for name in z.namelist() if name.endswith(".md") and name != "README.md"]
    assert len(paths) == 3
    for name in paths:
        body = z.read(name).decode()
        link = body.rsplit("![图](", 1)[1].split(")", 1)[0]
        resolved = posixpath.normpath(posixpath.join(posixpath.dirname(name), urllib.parse.unquote(link)))
        assert z.read(resolved) == img, (name, resolved)
preview = zip_upload("/api/import/preview", target, export)
assert (preview["totalNotes"], preview["totalAttachments"]) == (3, 1), preview
assert zip_upload("/api/import/commit", target, export)["imported"] == 3
notes = call("/api/notes?page=1&size=10", target)["records"]
assert {x["folderId"] for x in notes} == {"inbox", "一级", "一级/二级"}
for note in notes:
    link = note["contentMd"].rsplit("![图](", 1)[1].split(")", 1)[0]
    assert "/api/upload/" in link
    assert call(urllib.parse.urlsplit(link).path, target) == img
print("备份恢复端到端通过：三篇笔记、三级路径、一张附件、两账号隔离")
