package com.vaultflow.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 公开分享 Web 页（第 13 周）：单页 HTML，前端 JS 调用 /api/share/view 与评论接口。
 * 静态资源内联，便于私有化部署后直接外网访问。
 */
@Controller
public class ShareWebController {

    @GetMapping(value = "/s/{shareId}", produces = "text/html;charset=UTF-8")
    public void page(@PathVariable String shareId, HttpServletResponse response) throws IOException {
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("text/html;charset=UTF-8");
        PrintWriter out = response.getWriter();
        out.print(PAGE.replace("__SHARE_ID__", shareId == null ? "" : shareId.replace("\"", "")));
        out.flush();
    }

    private static final String PAGE = """
<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>VaultFlow 分享</title>
<style>
body{font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif;max-width:760px;margin:0 auto;padding:20px;color:#1f2937;line-height:1.7}
.card{background:#fff;border:1px solid #e5e7eb;border-radius:12px;padding:20px;margin-bottom:16px}
.title{font-size:22px;font-weight:700;margin-bottom:12px}
.meta{font-size:12px;color:#9ca3af}
.md{white-space:pre-wrap;font-size:14px}
input,textarea{width:100%;box-sizing:border-box;padding:8px;border:1px solid #d1d5db;border-radius:6px;font-size:14px;margin:6px 0}
button{padding:8px 16px;border:0;border-radius:6px;background:#2563eb;color:#fff;cursor:pointer;font-size:14px}
.comment{border-top:1px solid #f3f4f6;padding:10px 0;font-size:14px}
.comment .author{font-weight:600;color:#2563eb;margin-right:8px}
.reply{margin-left:24px;color:#4b5563}
.err{color:#dc2626;font-size:13px}
</style>
</head>
<body>
<div class="card">
  <div class="title" id="title">加载中…</div>
  <div class="meta" id="meta"></div>
  <div class="md" id="md"></div>
</div>
<div class="card" id="gate" style="display:none">
  <input id="pwd" type="password" placeholder="请输入访问密码">
  <button onclick="load()">解锁阅读</button>
  <div class="err" id="gateErr"></div>
</div>
<div class="card">
  <strong>评论</strong>
  <textarea id="content" rows="3" placeholder="发表你的看法…"></textarea>
  <input id="parentId" type="hidden" value="">
  <button onclick="postComment()">提交</button>
  <div class="err" id="err"></div>
  <div id="comments"></div>
</div>
<script>
const SHARE_ID = "__SHARE_ID__";
let password = sessionStorage.getItem("vf_pwd_" + SHARE_ID) || "";

function esc(s){return (s||"").replace(/[&<>]/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;"}[c]));}
function simpleMd(s){
  return esc(s)
    .replace(/^### (.*)$/gm,'<h3>$1</h3>')
    .replace(/^## (.*)$/gm,'<h2>$1</h2>')
    .replace(/^# (.*)$/gm,'<h1>$1</h1>')
    .replace(/```([\\s\\S]*?)```/g,'<pre><code>$1</code></pre>')
    .replace(/\\*\\*(.+?)\\*\\*/g,'<strong>$1</strong>')
    .replace(/^- (.*)$/gm,'<li>$1</li>');
}
function api(path, opts){
  return fetch(path, opts).then(r=>r.json().then(b=>({status:r.status, body:b})));
}
function load(){
  const q = password ? ("?password=" + encodeURIComponent(password)) : "";
  api("/api/share/view/" + encodeURIComponent(SHARE_ID) + q).then(({status,body})=>{
    if(body.code!==0){document.getElementById("gate").style.display="block";document.getElementById("gateErr").textContent=body.message||"需要访问密码";return;}
    document.getElementById("gate").style.display="none";
    document.getElementById("title").textContent=body.data.title;
    document.getElementById("meta").textContent="更新于 "+(body.data.updatedAt||"") + (body.data.passwordProtected?" · 密码保护":"");
    document.getElementById("md").innerHTML=simpleMd(body.data.contentMd||"");
    if(password) sessionStorage.setItem("vf_pwd_"+SHARE_ID, password);
  }).catch(e=>{document.getElementById("gate").style.display="block";document.getElementById("gateErr").textContent=String(e);});
}
function loadComments(){
  api("/api/share/" + encodeURIComponent(SHARE_ID) + "/comments").then(({body})=>{
    const list = body.data||[];
    const root = list.filter(c=>!c.parentId);
    document.getElementById("comments").innerHTML = root.map(c=>renderComment(c,list)).join("");
  }).catch(()=>{});
}
function renderComment(c,list){
  const kids = list.filter(x=>x.parentId===c.id).map(x=>'<div class="comment reply"><span class="author">'+esc(x.author)+'</span>'+esc(x.content)+'</div>').join("");
  return '<div class="comment"><span class="author">'+esc(c.author)+'</span>'+esc(c.content)+
    '<button style="padding:2px 8px;font-size:12px;margin-left:8px" onclick="reply(\''+c.id+'\')">回复</button>'+kids+'</div>';
}
function reply(id){document.getElementById("parentId").value=id;document.getElementById("content").focus();}
function postComment(){
  const content=document.getElementById("content").value.trim();
  if(!content)return;
  const parentId=document.getElementById("parentId").value||undefined;
  api("/api/share/"+encodeURIComponent(SHARE_ID)+"/comments",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({content,parentId})})
    .then(({body})=>{if(body.code===0){document.getElementById("content").value="";document.getElementById("parentId").value="";document.getElementById("err").textContent="";loadComments();}else document.getElementById("err").textContent=body.message;})
    .catch(e=>document.getElementById("err").textContent=String(e));
}
document.getElementById("pwd").addEventListener("keydown",e=>{if(e.key==="Enter"){password=document.getElementById("pwd").value;load();}});
load();loadComments();
</script>
</body>
</html>
""";
}
