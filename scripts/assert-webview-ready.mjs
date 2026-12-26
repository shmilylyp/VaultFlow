const port = Number(process.argv[2]);
if (!Number.isInteger(port) || port < 1 || port > 65535) throw new Error('调试端口无效');
const endpoint = `http://127.0.0.1:${port}/json/list`;
const delay = ms => new Promise(resolve => setTimeout(resolve, ms));
const until = Date.now() + 45000;
async function evaluate(target) {
  const ws = new WebSocket(target.webSocketDebuggerUrl);
  try {
    return await new Promise((resolve, reject) => {
      const timer = setTimeout(() => reject(new Error('WebView2 调试协议超时')), 3000);
      ws.addEventListener('error', () => { clearTimeout(timer); reject(new Error('WebView2 调试协议连接失败')); });
      ws.addEventListener('open', () => ws.send(JSON.stringify({ id: 1, method: 'Runtime.evaluate', params: {
        expression: '({ready:document.readyState, text:document.querySelector("#app")?.innerText || ""})',
        returnByValue: true
      }})));
      ws.addEventListener('message', event => {
        const response = JSON.parse(event.data);
        if (response.id !== 1) return;
        clearTimeout(timer);
        resolve(response.result?.result?.value);
      });
    });
  } finally {
    ws.close();
  }
}
while (Date.now() < until) {
  try {
    const pages = await (await fetch(endpoint)).json();
    for (const target of pages.filter(p => p.type === 'page' && p.webSocketDebuggerUrl)) {
      const result = await evaluate(target);
      if (result?.ready === 'complete' && result.text.includes('纯本地使用') && result.text.includes('选择使用方式')) {
        console.log('已读取首次启动页面的真实渲染文本');
        process.exit(0);
      }
    }
  } catch {}
  await delay(1000);
}
throw new Error('WebView2 未显示首次启动页面');
