<script setup lang="ts">
import { computed, ref, watch } from 'vue';

export type HelpTab = 'remote' | 'system';

const props = defineProps<{ initialTab?: HelpTab; version: string }>();
const emit = defineEmits<{
  'open-settings': [section: 'sync' | 'profile'];
  'open-export': [];
  'open-notes': [];
}>();

type DocBlock =
  | { kind: 'p'; text: string }
  | { kind: 'steps'; items: string[] }
  | { kind: 'list'; items: string[] }
  | { kind: 'table'; head: string[]; rows: string[][] }
  | { kind: 'note'; text: string; tone?: 'info' | 'warn' | 'good' }
  | { kind: 'faq'; items: { q: string; a: string }[] }
  | { kind: 'actions'; items: { label: string; action: 'sync' | 'profile' | 'export' | 'notes' }[] };
type DocSection = { id: string; title: string; subtitle?: string; blocks: DocBlock[] };

const tab = ref<HelpTab>(props.initialTab ?? 'remote');

const guideSections: DocSection[] = [
  {
    id: 'start',
    title: '第一次打开：三步就能用起来',
    subtitle: '不需要注册、不需要联网，打开就能写',
    blocks: [
      {
        kind: 'steps',
        items: [
          '直接点左侧「笔记」→「新建笔记」，在中间白色区域打字即可。写的时候会自动保存到这台电脑。',
          '想分类就建一个「目录」（比如工作、生活、读书），给笔记贴几个「标签」，以后找起来更快。',
          '写完想留个备份，点「导出笔记」，选 Markdown 或 Word 可打开的 HTML，一键下载到电脑。',
        ],
      },
      { kind: 'note', tone: 'good', text: '只用这台电脑记笔记的话，到这一步就已经够用了，下面关于账号和同步的内容可以以后再看。' },
      { kind: 'actions', items: [{ label: '去写第一篇笔记', action: 'notes' }, { label: '打开导出中心', action: 'export' }] },
    ],
  },
  {
    id: 'layout',
    title: '界面认识：每个位置是干什么的',
    subtitle: '花一分钟认路，后面就顺手了',
    blocks: [
      {
        kind: 'table',
        head: ['位置', '作用'],
        rows: [
          ['最上方标题栏', '切换页面、新建笔记、看同步状态、调整三栏宽窄'],
          ['左侧竖条导航', '首页看板、笔记、AI 助手、分享、多平台发布、使用与系统说明，以及「数据与同步 / 智能与开放 / 系统与管理」三组配置页；管理员另见「管理员中心」'],
          ['目录与标签栏', '按文件夹和标签筛选笔记；顶栏三个小按钮可以把它收起，给正文留更多空间'],
          ['笔记列表', '所有笔记按最近修改排序，可以勾选多篇批量导出'],
          ['中间编辑区', '左边写字、右边实时预览；也可以切回只看编辑或只看预览'],
          ['左下角头像 / 昵称', '修改昵称和密码、打开「账号与权益」系统设置、退出登录'],
        ],
      },
      { kind: 'note', text: '第一次进来默认显示「首页看板」，能看到最近写了什么、写了多少。想直接写笔记，在左侧菜单「系统与管理 → 界面与服务」里可把启动页改回「笔记工作台」。' },
    ],
  },
  {
    id: 'writing',
    title: '写笔记、贴图片、排版',
    subtitle: '常用操作都在这里',
    blocks: [
      {
        kind: 'list',
        items: [
          '保存：边写边自动保存，也可以按 Ctrl + S（Mac 是 Command + S）立即保存；顶部会提示「已保存到本地」。',
          '贴图片：直接 Ctrl + V 粘贴截图，或把图片拖进编辑区。图片会自动压缩，正文里只显示一行简短标记，不会把后面要写的内容顶到很下面。',
          '看效果：预览区上方可切换「桌面端 / 平板 / 微信」三种宽度，检查在不同设备上读起来是否舒服。',
          '一键复制排版：预览区右侧有「复制到公众号」「复制到知乎」，点一下就会带上对应平台的样式，去公众号后台直接粘贴即可。',
          '快捷键：按 Esc 退出全屏；编辑器支持加粗、标题、列表、代码块等常用 Markdown 写法。',
        ],
      },
      { kind: 'note', text: '不会 Markdown 也没关系：先当普通记事本写，再用工具栏按钮加标题或加粗就行。' },
    ],
  },
  {
    id: 'export',
    title: '导出与备份',
    subtitle: '把笔记变成文件，存到自己电脑或发给我别人',
    blocks: [
      {
        kind: 'steps',
        items: [
          '导一篇：打开笔记后点「导出笔记」；导多篇：在笔记列表勾选后点「批量导出」；导全部：首页看板点「多格式导出」。',
          '选范围（当前这一篇 / 当前列表 / 全部笔记），再选格式：Markdown、网页 HTML、纯文本 TXT、JSON，或已经排好版的公众号 / 知乎 / 掘金 / CSDN 样式。',
          '选输出方式：「下载 ZIP 包」最省事；「合并成一个文件」方便一次发给别人；「保存到电脑文件夹」需要登录并指定目录。',
        ],
      },
      { kind: 'note', tone: 'warn', text: '重要提醒：笔记默认保存在当前浏览器里。换电脑、换浏览器、清理浏览器数据前，请先导出一份备份，或按下节配置远程同步。' },
      { kind: 'actions', items: [{ label: '打开导出中心', action: 'export' }] },
    ],
  },
  {
    id: 'sync',
    title: '登录与多设备同步',
    subtitle: '只在「想让多台设备看到同一批笔记」时才需要',
    blocks: [
      { kind: 'p', text: '同步配置入口在左侧「设置 → 云同步与备份」（开发者模式下也可从「数据与同步 → 云同步与备份」进入）。左侧「同步与本地」页只显示当前状态，并提供直达按钮。' },
      {
        kind: 'steps',
        items: [
          '点左下角头像，选「登录 / 注册」，先有一个自己的账号。',
          '点左侧「设置」→「云同步与备份」，选一个放笔记的地方：推荐的 Gitee 免费仓库，或展开「高级存储与自定义同步」选网盘 / 对象存储 / 代码库备份。',
          '按页面里「填写步骤」把每一项填好，点「保存配置并启用」。',
          '再点「测试连接」：下方会出现一张醒目的结果卡。显示绿色「连接成功」才算配好；显示红色就把卡里的「修复建议」逐条对照改一遍，再测一次。',
          '看到顶栏变成「远端已连接」后，笔记就会自动在多台设备之间同步了。',
        ],
      },
      {
        kind: 'table',
        head: ['顶栏状态', '是什么意思'],
        rows: [
          ['离线可用 · 存在本机', '还没登录，笔记只在这台电脑上，一切功能照常用'],
          ['同步未配置', '已登录，但还没选放笔记的远端；不会拉取也不会报错'],
          ['同步中', '正在上传或下载改动'],
          ['远端已连接', '已配好并连通，多台设备会自动保持一致'],
          ['远端连接失败', '填错或网络不通，点「测试连接」看具体原因'],
        ],
      },
      { kind: 'actions', items: [{ label: '打开数据与同步 → 远程同步', action: 'sync' }] },
    ],
  },
  {
    id: 'sync-help',
    title: '同步一直连不上？按这个顺序查',
    subtitle: '绝大多数问题出在填错地址或令牌权限',
    blocks: [
      {
        kind: 'faq',
        items: [
          { q: 'Gitee 的「API 根地址」该填什么？', a: '填 https://gitee.com/api/v5。不要填 https://gitee.com/xxx/yyy.git 这种克隆地址，也不要填仓库网页地址。填错会被直接拦下并提示。' },
          { q: '「仓库」怎么填？', a: '填「用户名/仓库名」，例如 gaoshuai0419/vault-flow，中间是英文斜杠，不带 .git，且必须和 Gitee 网页地址上的用户名、仓库名完全一致。仓库要提前建好（可以是私有仓库）。' },
          { q: '「分支」怎么填？', a: '和 Gitee 仓库页面显示的分支一致，通常是 master 或 main。不确定就打开仓库页面看一眼左上角分支名。' },
          { q: '「私人令牌」去哪里拿？', a: '用【仓库所属的那个 Gitee 账号】打开 gitee.com/profile/personal_access_tokens → 生成新令牌 → 勾选 repo（仓库读写）权限 → 复制填进来。令牌只提交一次，之后留空表示沿用已保存的令牌。' },
          { q: '仓库页面明明存在，却提示「不存在或没有访问权限」？', a: '两个常见原因：① 仓库填成了页面左上角显示的昵称，应填浏览器地址栏 gitee.com/空间地址/仓库名 里的「空间地址/仓库名」（昵称和空间地址可能不同，结果卡会给出建议路径）；② 私有仓库令牌账号不对或没勾 repo 权限时，Gitee 也返回 404，对照结果卡里的「当前令牌属于 Gitee 账号 X」检查。' },
          { q: '点「测试连接」还是失败？', a: '看结果卡里的红色原因和检测目标：401 一般是令牌不对或权限没勾；404 一般是仓库名、分支或 API 地址写错；连不上一般是网络问题。按「修复清单」改完再测。' },
          { q: '两台设备同时改了同一篇笔记会怎样？', a: '不会把任何一方悄悄覆盖。系统会另存一份「冲突副本」，两篇都保留，由你自己决定怎么合并。' },
          { q: '不想用远程同步可以吗？', a: '可以，什么都不用配。默认就是只用本机，全部功能照常可用。' },
        ],
      },
      { kind: 'actions', items: [{ label: '去测试连接', action: 'sync' }] },
    ],
  },
  {
    id: 'more',
    title: 'AI、分享与发布',
    subtitle: '这些都是可选功能，按需使用',
    blocks: [
      {
        kind: 'list',
        items: [
          'AI 助手：在「设置 → 自定义 AI 账号」选服务商、填密钥并测试连接后即可使用；之后可以让它总结、扩写、润色、翻译，也可以直接问「我的笔记里关于 XX 写了什么」，回答会标出出自哪篇笔记，点一下就能跳回去。',
          '分享：选中一篇笔记点「分享」，可以生成公开链接或带密码的链接，把链接发给别人就能阅读和留言；不想让人看了可以随时删除链接。',
          '多平台发布：在「多平台发布」里选公众号 / 知乎 / 掘金 / CSDN 预览排版，满意后复制内容去对应平台粘贴，或保存为草稿。',
          '本地文件：登录后可在左侧菜单「数据与同步 → 本地文件」设定一个电脑文件夹，把笔记直接存成 .md 文件。',
          '手机 / 网页版：手机端可以随手速记、拍照识别文字、录音转文字、看分享链接；浏览器打开网页版后还可以「安装为应用」，像普通 App 一样使用。',
        ],
      },
      { kind: 'note', text: '没有配置 AI 密钥时，AI 功能会给出明确提示，不影响记笔记、导出和同步。' },
    ],
  },
];

const systemSections: DocSection[] = [
  {
    id: 'where',
    title: '我的笔记存在哪里？会不会丢？',
    subtitle: '用大白话说清楚数据的事',
    blocks: [
      { kind: 'p', text: '你写的笔记首先保存在当前这台设备的浏览器本地存储里，不经过任何服务器，关掉软件再打开还在。只有当你主动登录并配置好远程同步后，才会额外把副本上传到远端。' },
      {
        kind: 'table',
        head: ['内容', '放在哪里', '换个电脑还在吗'],
        rows: [
          ['笔记正文、目录、标签', '当前浏览器本地；配好同步后另有远端副本', '没配同步：不在；配好同步：在'],
          ['登录状态、界面排版、导出偏好', '当前浏览器本地', '不在，新设备重新登录即可'],
          ['账号、同步设置、分享链接、草稿', '服务端保存；密钥加密后存储', '在，登录同一账号即可'],
        ],
      },
      { kind: 'note', tone: 'warn', text: '清理浏览器缓存 / 换浏览器 / 换电脑，本地笔记不会被自动带过去。请养成习惯：定期点「导出」留一份文件，或配好远程同步。' },
      { kind: 'actions', items: [{ label: '立刻导出备份', action: 'export' }, { label: '配置远程同步', action: 'sync' }] },
    ],
  },
  {
    id: 'network',
    title: '需要联网吗？',
    blocks: [
      {
        kind: 'table',
        head: ['在做的事', '需要联网吗'],
        rows: [
          ['写笔记、建目录、贴图片、看首页看板', '不需要，断网也能用'],
          ['导出 Markdown / HTML / TXT / JSON / ZIP 下载', '不需要'],
          ['注册登录、多设备同步、保存到电脑文件夹', '需要（要连到服务端）'],
          ['AI 对话、拍照识别、录音转文字', '需要（并且要联网访问你配置的模型服务）'],
          ['生成分享链接、发布到内容平台', '需要'],
        ],
      },
    ],
  },
  {
    id: 'account',
    title: '账号、密码与隐私',
    blocks: [
      {
        kind: 'list',
        items: [
          '账号用来区分不同人的笔记，也用来在多台设备间同步。左下角头像里可以改昵称、改密码、退出登录。',
          '同步用的令牌、AI 模型密钥在服务端加密保存，页面上不会完整显示，别人看不到明文。',
          '分享链接等同于「把这一篇给别人看」：公开链接谁拿到都能打开；加了密码的链接需要输入密码。删除分享后链接即失效。',
          'AI 密钥由你自己提供并按次调用模型服务；官方托管 AI 默认关闭，不会擅自消耗你的额度。',
          '软件不会把你的笔记正文打包上传做统计分析；导出 ZIP 时内容只在本地生成。',
        ],
      },
      { kind: 'actions', items: [{ label: '修改个人信息与密码', action: 'profile' }] },
    ],
  },
  {
    id: 'how-sync',
    title: '同步是怎么工作的',
    blocks: [
      {
        kind: 'list',
        items: [
          '只传改动过的部分，不是每次把全部笔记重传一遍，所以速度较快、流量也省。',
          '在 A 电脑写完，稍等片刻会自动同步；在 B 电脑打开就能看到。也可以点顶栏「立即同步」。',
          '两端同时改了同一篇笔记时，会生成「冲突副本」保留两边内容，不静默覆盖。',
          '网络不通或远端出错时，本地内容不会丢，恢复连接后可以再点「立即同步」。',
        ],
      },
      { kind: 'note', text: '同步是「稍后自动对齐」，不是多人同时编辑同一个文档的实时协作。' },
    ],
  },
  {
    id: 'boundary',
    title: '它能做什么、不能做什么',
    blocks: [
      {
        kind: 'table',
        head: ['能', '不能 / 注意'],
        rows: [
          ['本地写作、目录标签、导出备份', '不提供多人实时共同编辑一篇笔记'],
          ['可选同步到免费代码仓库 / 网盘 / 对象存储（高级）', '需要先自己注册对应服务并生成访问令牌'],
          ['自带密钥的 AI 对话与知识库问答', '不内置免费模型额度，需自备密钥'],
          ['生成分享链接与评论', '公开链接拿到即可访问，敏感内容请加密码'],
          ['多平台排版预览与草稿', '最终发布仍需到对应平台确认操作'],
        ],
      },
    ],
  },
  {
    id: 'faq',
    title: '常见问题',
    blocks: [
      {
        kind: 'faq',
        items: [
          { q: '写着写着，笔记会不会突然不见？', a: '正常不会。笔记自动保存在本地，按 Ctrl + S 可立即保存。如果发现不见了，先看是不是切了浏览器、清了缓存，或筛选条件把笔记过滤掉了。' },
          { q: '顶栏显示「同步未配置」，是不是出错了？', a: '不是。这说明你还没设置云同步，笔记都好好保存在本机。想多设备同步时，在「设置 → 云同步与备份」配置即可。' },
          { q: '提示「读取同步配置失败」怎么办？', a: '先确认服务端已启动、账号已登录；如果服务端是自己部署的，请检查配置密钥是否更换过。' },
          { q: '图片贴进来之后正文被撑得很长？', a: '图片已经自动压缩并收成一行简短标记，不会撑开正文；导出和发布时会自动还原成完整图片。' },
          { q: '怎么把笔记发给不用这个软件的人？', a: '两种办法：点「导出」下载 Markdown / HTML / TXT 文件发给他；或点「分享」生成一个网页链接。' },
        ],
      },
    ],
  },
  {
    id: 'about',
    title: '关于版本与更多资料',
    blocks: [
      { kind: 'p', text: `VaultFlow · 墨流 —— 离线可用 · 存在本机的 AI 笔记工作台。当前版本 v${props.version}。` },
      { kind: 'note', text: '这份说明面向日常使用者。开发者需要的技术架构、接口清单与部署文档，放在项目仓库的 docs/ 目录中。' },
      { kind: 'actions', items: [{ label: '打开账号与权益设置', action: 'profile' }] },
    ],
  },
];

const sections = computed(() => (tab.value === 'remote' ? guideSections : systemSections));
const activeId = ref(guideSections[0].id);
function selectTab(next: HelpTab): void {
  tab.value = next;
  activeId.value = (next === 'remote' ? guideSections : systemSections)[0].id;
}
watch(() => props.initialTab, (value) => {
  if (value) selectTab(value);
});
function handleAction(action: 'sync' | 'profile' | 'export' | 'notes'): void {
  if (action === 'export') emit('open-export');
  else if (action === 'notes') emit('open-notes');
  else emit('open-settings', action);
}
</script>

<template>
  <div class="help-page">
    <div class="page-header">
      <div>
        <span class="eyebrow">06 / HELP & GUIDE</span>
        <h2>使用与系统说明</h2>
        <p>从第一次打开到多设备同步，照着做就会用；不会技术术语也能看懂。</p>
      </div>
      <span class="version-badge">v{{ version }}</span>
    </div>

    <div v-if="tab === 'remote'" class="welcome-strip">
      <div class="welcome-icon">1</div>
      <div class="welcome-text">
        <strong>第一次来？先做这一件事就够了</strong>
        <span>点「去写第一篇笔记」，直接打字，内容会自动保存在本机；账号和同步可以以后再配。</span>
      </div>
      <button class="welcome-btn" @click="handleAction('notes')">去写笔记</button>
    </div>

    <div class="help-tabs">
      <button class="help-tab" :class="{ active: tab === 'remote' }" @click="selectTab('remote')">新手使用说明</button>
      <button class="help-tab" :class="{ active: tab === 'system' }" @click="selectTab('system')">系统说明（数据与隐私）</button>
    </div>

    <div class="help-layout">
      <aside class="help-toc">
        <div class="toc-title">{{ tab === 'remote' ? '按场景查找' : '系统说明目录' }}</div>
        <button
          v-for="(section, index) in sections"
          :key="section.id"
          class="toc-item"
          :class="{ active: activeId === section.id }"
          @click="activeId = section.id"
        >
          <span class="toc-num">{{ String(index + 1).padStart(2, '0') }}</span>
          <span>{{ section.title }}</span>
        </button>
      </aside>

      <div class="help-content">
        <section
          v-for="(section, index) in sections"
          :id="`help-${section.id}`"
          :key="section.id"
          class="help-section"
          @mouseenter="activeId = section.id"
        >
          <div class="section-head">
            <span class="section-index">{{ String(index + 1).padStart(2, '0') }}</span>
            <div>
              <h3>{{ section.title }}</h3>
              <p v-if="section.subtitle" class="section-sub">{{ section.subtitle }}</p>
            </div>
          </div>
          <template v-for="(block, blockIndex) in section.blocks" :key="blockIndex">
            <p v-if="block.kind === 'p'" class="doc-p">{{ block.text }}</p>
            <ol v-else-if="block.kind === 'steps'" class="doc-steps">
              <li v-for="(item, itemIndex) in block.items" :key="itemIndex">
                <span class="step-num">{{ itemIndex + 1 }}</span>
                <span>{{ item }}</span>
              </li>
            </ol>
            <ul v-else-if="block.kind === 'list'" class="doc-list">
              <li v-for="(item, itemIndex) in block.items" :key="itemIndex">{{ item }}</li>
            </ul>
            <div v-else-if="block.kind === 'table'" class="doc-table-wrap">
              <table class="doc-table">
                <thead><tr><th v-for="cell in block.head" :key="cell">{{ cell }}</th></tr></thead>
                <tbody>
                  <tr v-for="(row, rowIndex) in block.rows" :key="rowIndex">
                    <td v-for="(cell, cellIndex) in row" :key="cellIndex">{{ cell }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
            <div v-else-if="block.kind === 'faq'" class="doc-faq">
              <div v-for="(item, itemIndex) in block.items" :key="itemIndex" class="faq-item">
                <div class="faq-q"><span class="faq-mark">问</span>{{ item.q }}</div>
                <div class="faq-a"><span class="faq-mark answer">答</span>{{ item.a }}</div>
              </div>
            </div>
            <div v-else-if="block.kind === 'note'" class="doc-note" :class="`tone-${block.tone || 'info'}`">{{ block.text }}</div>
            <div v-else-if="block.kind === 'actions'" class="doc-actions">
              <button
                v-for="item in block.items"
                :key="item.label"
                class="doc-action-btn"
                @click="handleAction(item.action)"
              >{{ item.label }}</button>
            </div>
          </template>
        </section>
      </div>
    </div>
  </div>
</template>

<style scoped>
.help-page { flex: 1; min-height: 0; display: flex; flex-direction: column; padding: 28px 36px 40px; overflow: hidden; }
.help-page .page-header { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; }
.version-badge { padding: 5px 12px; border-radius: 20px; background: var(--sea-soft); border: 1px solid #cbe6eb; color: var(--sea-deep); font-family: var(--font-mono); font-size: 11px; }
.welcome-strip {
  display: flex; align-items: center; gap: 14px; margin-top: 18px; padding: 14px 18px;
  border: 1px solid #c9e6d4; border-radius: var(--radius-lg);
  background: linear-gradient(100deg, var(--leaf-soft), var(--sky-1));
}
.welcome-icon {
  flex: none; display: grid; place-items: center; width: 34px; height: 34px; border-radius: 50%;
  background: var(--leaf); color: #fff; font-family: var(--font-display); font-size: 17px; font-weight: 700;
}
.welcome-text { flex: 1; display: flex; flex-direction: column; gap: 3px; min-width: 0; }
.welcome-text strong { font-size: 13.5px; color: var(--ink); }
.welcome-text span { font-size: 12px; color: var(--ink-2); line-height: 1.6; }
.welcome-btn {
  flex: none; height: 34px; padding: 0 16px; border: 0; border-radius: 8px;
  background: var(--leaf); color: #fff; font-size: 12px; cursor: pointer; transition: background .15s ease;
}
.welcome-btn:hover { background: var(--leaf-deep); }
.help-tabs { display: flex; gap: 8px; margin: 16px 0 14px; }
.help-tab {
  height: 36px; padding: 0 18px; border: 1px solid var(--line); border-radius: 9px;
  background: var(--sheet); color: var(--ink-2); font-size: 12.5px; cursor: pointer;
  transition: all .15s ease;
}
.help-tab:hover:not(.active) { border-color: var(--sea); color: var(--sea-deep); }
.help-tab.active { border-color: transparent; background: linear-gradient(135deg, #3aa6b8, #2b90a3); color: #fff; font-weight: 600; box-shadow: 0 3px 10px rgba(43, 144, 163, .22); }
.help-layout { flex: 1; min-height: 0; display: grid; grid-template-columns: 210px minmax(0, 1fr); gap: 18px; }
.help-toc {
  align-self: start; position: sticky; top: 0; max-height: calc(100vh - 250px); overflow-y: auto;
  padding: 14px 10px; border: 1px solid var(--line); border-radius: var(--radius-lg);
  background: rgba(255, 255, 255, .82); box-shadow: var(--shadow-1);
}
.toc-title { padding: 2px 10px 10px; font-size: 10.5px; letter-spacing: .06em; color: var(--ink-3); }
.toc-item {
  display: flex; align-items: center; gap: 9px; width: 100%; padding: 8px 10px;
  border: 0; border-radius: 8px; background: transparent; color: var(--ink-2);
  font-size: 12px; text-align: left; cursor: pointer;
}
.toc-item:hover { background: var(--sky-1); color: var(--sea-deep); }
.toc-item.active { background: var(--sea-soft); color: var(--sea-deep); font-weight: 600; }
.toc-num { font-family: var(--font-mono); font-size: 10px; color: var(--ink-4); }
.toc-item.active .toc-num { color: var(--sea); }
.help-content { overflow-y: auto; padding-right: 8px; }
.help-section { margin-bottom: 20px; padding: 20px 24px 22px; border: 1px solid var(--line); border-radius: var(--radius-lg); background: var(--sheet); box-shadow: var(--shadow-1); }
.section-head { display: flex; align-items: baseline; gap: 10px; margin-bottom: 14px; padding-bottom: 10px; border-bottom: 1px solid var(--line-soft); }
.section-index { font-family: var(--font-mono); font-size: 11px; color: var(--sea); letter-spacing: .1em; }
.section-head h3 { margin: 0; font-family: var(--font-display); font-size: 16px; font-weight: 600; color: var(--ink); }
.section-sub { margin: 4px 0 0; font-size: 11.5px; color: var(--ink-3); }
.doc-p { margin: 0 0 10px; font-size: 13px; color: var(--ink-2); line-height: 1.8; }
.doc-steps { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 10px; }
.doc-steps li { display: flex; gap: 10px; align-items: flex-start; font-size: 12.8px; color: var(--ink-2); line-height: 1.75; }
.step-num {
  flex: none; display: grid; place-items: center; width: 22px; height: 22px; margin-top: 1px;
  border-radius: 50%; background: var(--sea-soft); color: var(--sea-deep); font-size: 11.5px; font-weight: 700;
}
.doc-list { margin: 0; padding-left: 18px; color: var(--ink-2); font-size: 12.8px; line-height: 1.85; }
.doc-list li { margin-bottom: 6px; }
.doc-table-wrap { overflow-x: auto; border: 1px solid var(--line-soft); border-radius: 9px; }
.doc-table { width: 100%; border-collapse: collapse; font-size: 12.3px; }
.doc-table th { padding: 9px 12px; background: var(--sky-1); color: var(--ink); font-weight: 600; text-align: left; white-space: nowrap; }
.doc-table td { padding: 9px 12px; border-top: 1px solid var(--line-soft); color: var(--ink-2); line-height: 1.65; vertical-align: top; }
.doc-table tr:nth-child(even) td { background: var(--sheet-soft); }
.doc-faq { display: flex; flex-direction: column; gap: 10px; }
.faq-item { padding: 12px 14px; border: 1px solid var(--line-soft); border-radius: 9px; background: var(--sheet-soft); }
.faq-q, .faq-a { display: flex; gap: 8px; font-size: 12.6px; line-height: 1.7; }
.faq-q { color: var(--ink); font-weight: 600; }
.faq-a { margin-top: 6px; color: var(--ink-2); }
.faq-mark {
  flex: none; display: grid; place-items: center; width: 20px; height: 20px; margin-top: 1px;
  border-radius: 6px; background: var(--sea-soft); color: var(--sea-deep); font-size: 10.5px; font-weight: 700;
}
.faq-mark.answer { background: var(--leaf-soft); color: var(--leaf-deep); }
.doc-note { margin-top: 12px; padding: 10px 13px; border-left: 3px solid var(--sea); border-radius: 0 8px 8px 0; background: var(--sea-soft); color: var(--sea-deep); font-size: 12.2px; line-height: 1.7; }
.doc-note.tone-warn { border-left-color: #e0a356; background: #fdf5e8; color: #8a5a1c; }
.doc-note.tone-good { border-left-color: var(--leaf); background: var(--leaf-soft); color: var(--leaf-deep); }
.doc-actions { display: flex; flex-wrap: wrap; gap: 9px; margin-top: 14px; }
.doc-action-btn { height: 34px; padding: 0 14px; border: 1px solid #c9e4ec; border-radius: 8px; background: var(--sky-1); color: var(--sea-deep); font-size: 12px; cursor: pointer; transition: all .15s ease; }
.doc-action-btn:hover { background: var(--sea-soft); border-color: var(--sea); }
@media (max-width: 980px) {
  .help-page { padding: 20px 18px 30px; }
  .help-layout { grid-template-columns: 1fr; }
  .help-toc { display: flex; gap: 6px; overflow-x: auto; max-height: none; position: static; padding: 8px; }
  .toc-title { display: none; }
  .toc-item { width: auto; white-space: nowrap; }
  .welcome-strip { flex-wrap: wrap; }
}
</style>
