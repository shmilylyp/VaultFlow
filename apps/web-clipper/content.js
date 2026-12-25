/* VaultFlow Web Clipper · 页面内容提取（公众号 / X / 即刻 / 通用网页） */
(function () {
  function clean(text) {
    return (text || '').replace(/\u00a0/g, ' ').replace(/[ \t]+\n/g, '\n').replace(/\n{3,}/g, '\n\n').trim();
  }

  function htmlToMarkdown(root, baseUrl) {
    const clone = root.cloneNode(true);
    clone.querySelectorAll('script,style,noscript,iframe,svg,button,input,form,nav,footer,aside').forEach((n) => n.remove());
    const out = [];
    function walk(node) {
      if (node.nodeType === Node.TEXT_NODE) {
        out.push(node.nodeValue || '');
        return;
      }
      if (node.nodeType !== Node.ELEMENT_NODE) return;
      const tag = node.tagName.toLowerCase();
      if (/^h[1-6]$/.test(tag)) {
        out.push('\n\n' + '#'.repeat(Number(tag[1])) + ' ' + clean(node.innerText) + '\n\n');
      } else if (tag === 'a') {
        const href = node.getAttribute('href') || '';
        let abs = href;
        try { abs = new URL(href, baseUrl).href; } catch (_) { /* ignore */ }
        out.push('[' + clean(node.innerText) + '](' + abs + ')');
      } else if (tag === 'img') {
        const src = node.getAttribute('data-src') || node.getAttribute('src') || '';
        let abs = src;
        try { abs = new URL(src, baseUrl).href; } catch (_) { /* ignore */ }
        if (abs) out.push('\n\n![' + (node.getAttribute('alt') || '图片') + '](' + abs + ')\n\n');
      } else if (tag === 'blockquote') {
        const lines = clean(node.innerText).split('\n').map((l) => '> ' + l).join('\n');
        out.push('\n\n' + lines + '\n\n');
      } else if (tag === 'li') {
        out.push('\n- ' + clean(node.innerText));
      } else if (tag === 'br' || tag === 'p' || tag === 'div' || tag === 'section' || tag === 'tr') {
        if (tag !== 'br') out.push('\n\n');
        node.childNodes.forEach(walk);
        if (tag !== 'br') out.push('\n\n');
      } else if (tag === 'pre' || tag === 'code') {
        out.push('\n```\n' + clean(node.innerText) + '\n```\n');
      } else if (tag === 'strong' || tag === 'b') {
        out.push('**' + clean(node.innerText) + '**');
      } else {
        node.childNodes.forEach(walk);
      }
    }
    walk(clone);
    return clean(out.join('').replace(/[ \t]+\n/g, '\n').replace(/\n{3,}/g, '\n\n'));
  }

  function extractWeChat() {
    const title = clean(document.querySelector('#activity-name')?.innerText || document.title);
    const author = clean(document.querySelector('#js_name')?.innerText || '');
    const body = document.querySelector('#js_content') || document.querySelector('.rich_media_content');
    return { title, author, markdown: body ? htmlToMarkdown(body, location.href) : '' };
  }

  function extractX() {
    const tweets = [...document.querySelectorAll('[data-testid="tweetText"]')];
    const main = document.querySelector('article') || document.querySelector('[data-testid="primaryColumn"]');
    const texts = (tweets.length ? tweets : main ? [main] : []).map((el) => clean(el.innerText)).filter(Boolean);
    const author = clean(document.querySelector('[data-testid="User-Name"]')?.innerText || '');
    const title = (texts[0] || document.title).replace(/\s+/g, ' ').slice(0, 60);
    return {
      title, author,
      markdown: texts.map((t) => '> ' + t.replace(/\n/g, '\n> ')).join('\n\n'),
    };
  }

  function extractJike() {
    const body = document.querySelector('.post-content') || document.querySelector('.content') || document.querySelector('article');
    const title = clean(document.querySelector('.post-title')?.innerText || document.title);
    const author = clean(document.querySelector('.user-name')?.innerText || '');
    return { title, author, markdown: body ? htmlToMarkdown(body, location.href) : '' };
  }

  function extractGeneric() {
    const title = clean(document.querySelector('h1')?.innerText || document.title || location.hostname);
    const authorMeta = document.querySelector('meta[name="author"]')?.getAttribute('content') || '';
    const root = document.querySelector('article') || document.querySelector('main')
      || document.querySelector('[role="main"]') || document.querySelector('.post-content')
      || document.body;
    return { title, author: clean(authorMeta), markdown: htmlToMarkdown(root, location.href) };
  }

  function extract() {
    const host = location.hostname.toLowerCase();
    let site = '网页';
    let data;
    if (host.includes('mp.weixin.qq.com')) { site = '微信公众号'; data = extractWeChat(); }
    else if (host === 'x.com' || host.endsWith('.x.com') || host.includes('twitter.com')) { site = 'X'; data = extractX(); }
    else if (host.includes('okjike.com')) { site = '即刻'; data = extractJike(); }
    else data = extractGeneric();
    const markdown = clean(data.markdown || '');
    return {
      title: data.title || '未命名剪藏',
      author: data.author || '',
      site,
      url: location.href,
      markdown: markdown.slice(0, 100000),
      excerpt: markdown.slice(0, 180),
    };
  }

  if (typeof chrome !== 'undefined' && chrome.runtime && chrome.runtime.onMessage) {
    chrome.runtime.onMessage.addListener((msg, _sender, sendResponse) => {
      if (msg && msg.type === 'VF_EXTRACT') {
        try { sendResponse({ ok: true, data: extract() }); }
        catch (e) { sendResponse({ ok: false, error: String(e) }); }
      }
    });
  }
})();
