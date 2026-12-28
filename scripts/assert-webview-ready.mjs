const port = Number(process.argv[2]);
if (!Number.isInteger(port) || port < 1 || port > 65535) throw new Error('调试端口无效');
const endpoint = `http://127.0.0.1:${port}/json/list`;
const delay = ms => new Promise(resolve => setTimeout(resolve, ms));
const deadline = Date.now() + 30000;
const observations = new Set();
let reachable = false;
function report(label, value) {
  const line = label + ': ' + JSON.stringify(value);
  if (!observations.has(line)) {
    observations.add(line);
    console.log(line);
  }
}
async function evaluate(target) {
  const ws = new WebSocket(target.webSocketDebuggerUrl);
  try {
    return await new Promise((resolve, reject) => {
      const timer = setTimeout(() => reject(new Error('WebView2 调试协议超时')), 3000);
      function finish(callback, value) {
        clearTimeout(timer);
        callback(value);
      }
      ws.addEventListener('error', event => finish(reject, new Error(event.message || 'WebSocket 连接失败')));
      ws.addEventListener('close', event => finish(reject, new Error(`WebSocket 关闭 ${event.code}: ${event.reason}`)));
      ws.addEventListener('open', () => ws.send(JSON.stringify({ id: 1, method: 'Runtime.evaluate', params: {
        expression: '({url:location.href, ready:document.readyState, title:document.title, text:document.querySelector("#app")?.innerText || "", body:document.body?.innerText?.slice(0,500) || "", appChildren:document.querySelector("#app")?.childElementCount ?? -1})',
        returnByValue: true
      }})));
      ws.addEventListener('message', event => {
        const response = JSON.parse(event.data);
        if (response.id !== 1) return;
        if (response.error || response.result?.exceptionDetails) {
          finish(reject, new Error(JSON.stringify(response.error || response.result.exceptionDetails)));
          return;
        }
        finish(resolve, response.result?.result?.value);
      });
    });
  } finally {
    ws.close();
  }
}
while (Date.now() < deadline) {
  try {
    const response = await fetch(endpoint, { signal: AbortSignal.timeout(2000) });
    if (!response.ok) throw new Error('HTTP ' + response.status);
    const pages = await response.json();
    reachable = true;
    report('CDP targets', pages.map(p => ({ type: p.type, id: p.id, url: p.url, title: p.title, websocket: Boolean(p.webSocketDebuggerUrl) })));
    for (const target of pages.filter(p => p.type === 'page' && p.webSocketDebuggerUrl)) {
      try {
        const result = await evaluate(target);
        report('Runtime.evaluate', result);
        if (result?.ready === 'complete' && result.appChildren > 0 &&
            result.text.includes('VaultFlow') && result.text.includes('新建笔记') &&
            (result.text.includes('全部笔记') || result.text.includes('今日待办'))) {
          console.log('已读取冷启动工作台的真实 DOM');
          process.exit(0);
        }
      } catch (error) {
        report('Runtime.evaluate error', error.message);
      }
    }
  } catch (error) {
    report('CDP endpoint error', {name:error.name, message:error.message, cause:error.cause?.code || error.cause?.message || null});
  }
  await delay(1000);
}
console.error(reachable ? 'CDP 可访问但尚未验证首启 DOM' : 'CDP 调试端口不可访问，需另以 UI Automation 证明首启页面');
process.exit(reachable ? 3 : 2);
