import {
  state,
  $,
  esc,
  icon,
  api,
  tags,
  date,
  difficulty,
  modeChip,
  statusHtml,
  heading,
  footer,
} from './api.js';
export const projectCard = (p) => '<article class="panel project-card"><div class="section-heading"><div><h2 class="section-title">' + esc(p.name) + '</h2><p>' + p.fileCount + ' 个文件 · ' + p.totalChars + ' 个字符</p></div><button class="button ghost small" data-action="delete-project" data-project-id="' + esc(p.id) + '">删除</button></div><p class="field-note">' + esc((p.description || '').slice(0, 180)) + '</p></article>';
export function renderAuth() {
  const register = state.authTab === 'register';
  $('#app').innerHTML =
    `<div class="auth-screen"><section class="auth-story"><a class="brand" href="#/home"><span class="brand-symbol">a<span>i</span></span><span>AI Meeting</span></a><div class="auth-story-content"><div class="eyebrow">YOUR NEXT OPPORTUNITY STARTS HERE</div><h1>好机会，<br>留给<span>准备好的你。</span></h1><p>把面试前的不确定，变成一次次有方向的练习。<br>从你的真实回答出发，找到下一步成长的线索。</p><div class="auth-points"><div class="auth-point">${icon('target')}基于 Java 技能与简历，准备面试问题</div><div class="auth-point">${icon('message')}循着回答继续追问，练习完整表达</div><div class="auth-point">${icon('shield')}评分有要点，反馈有原文依据</div></div></div><div class="auth-story-foot">PRACTICE WITH PURPOSE. GROW WITH EVIDENCE.<br>练习有方向，进步有迹可循。</div></section><section class="auth-form-wrap"><div class="auth-form-box"><div class="auth-mode">${modeChip()}</div><h2>${register ? '开始你的成长旅程' : '欢迎回到练习空间'}</h2><p>${register ? '创建一个账号，保存每一次面试与复盘。' : '一次专注的练习，就是向目标迈进一步。'}</p><div class="auth-tabs"><button type="button" data-action="auth-tab" data-tab="login" class="${!register ? 'active' : ''}">登录</button><button type="button" data-action="auth-tab" data-tab="register" class="${register ? 'active' : ''}">创建账号</button></div><form id="auth-form"><div class="field"><label for="username">用户名</label><input id="username" name="username" required minlength="3" maxlength="24" pattern="[a-zA-Z0-9_]{3,24}" placeholder="3–24 位字母、数字或下划线" autocomplete="username"></div>${register ? '<div class="field"><label for="displayName">昵称</label><input id="displayName" name="displayName" required minlength="2" maxlength="30" placeholder="希望怎么称呼你" autocomplete="nickname"></div>' : ''}<div class="field"><label for="password">密码</label><input id="password" name="password" type="password" required minlength="8" maxlength="64" placeholder="至少 8 位，建议使用字母、数字和符号" autocomplete="${register ? 'new-password' : 'current-password'}"></div><div id="auth-error" class="inline-error" role="alert"></div><button class="button" type="submit">${register ? '创建账号并进入' : '进入我的练习空间'} ${icon('arrow')}</button></form><div class="privacy-note">账号与记录保存在当前服务数据库中。演示模式不调用外部模型；真实模式会在开始前提示数据发送范围。</div></div></section></div>`;
}
const navItems = [
  ['home', 'home', '练习概览'],
  ['new', 'plus', '开始面试'],
  ['bank', 'book', '面试题库'],
  ['history', 'history', '面试记录'],
  ['projects', 'code', '我的项目'],
];
export function shell(active, title) {
  if (!$('#page-content'))
    $('#app').innerHTML =
      `<div class="shell"><aside class="sidebar"><a class="brand" href="#/home" aria-label="AI Meeting 首页"><span class="brand-symbol">a<span>i</span></span><span class="brand-name">AI Meeting</span></a><div class="brand-caption">PRACTICE & GROW</div><div class="nav-group-label">我的练习空间</div><nav class="nav" aria-label="主导航">${navItems.map(([id, ico, text]) => `<a href="#/${id}" data-nav="${id}" title="${text}">${icon(ico)}<span class="nav-label">${text}</span><span class="nav-indicator"></span></a>`).join('')}</nav><div class="sidebar-note">${icon('spark')}<strong>准备充分一点，从容就多一点。</strong>每天留一点时间，<br>让下一次表达更有把握。</div><div class="sidebar-bottom"><span class="avatar">${esc(state.user.displayName.slice(0, 1))}</span><div class="user-details"><div class="user-name">${esc(state.user.displayName)}</div><div class="user-role">Java 面试练习者</div></div><button class="icon-button" data-action="logout" title="退出登录" aria-label="退出登录">${icon('logout')}</button></div></aside><div class="main-shell"><header class="topbar"><div class="breadcrumb"><span>我的工作台</span>${icon('chevron')}<strong id="breadcrumb-current"></strong></div><div class="topbar-right"><span class="today">${new Intl.DateTimeFormat('zh-CN', { dateStyle: 'long', timeZone: state.meta.timezone }).format(new Date())}</span>${modeChip()}<button class="icon-button mobile-logout" data-action="logout" aria-label="退出登录" title="退出登录">${icon('logout')}</button></div></header><main class="content" id="page-content"></main></div></div>`;
  document.querySelectorAll('[data-nav]').forEach((el) => {
    el.classList.toggle('active', el.dataset.nav === active);
    if (el.dataset.nav === active) el.setAttribute('aria-current', 'page');
    else el.removeAttribute('aria-current');
  });
  $('#breadcrumb-current').textContent = title;
}
function historyTable(items) {
  if (!items.length)
    return `<div class="empty">${icon('history')}<strong>你的第一份面试记录，从这里开始</strong>选择熟悉的方向，给自己一次轻松的热身。<br><a class="button small secondary" href="#/new">开始第一次面试 ${icon('arrow')}</a></div>`;
  return `<div class="table-wrap"><table class="history-table"><thead><tr><th>面试主题</th><th>技能方向</th><th>状态</th><th>得分</th><th>操作</th></tr></thead><tbody>${items.map((i) => `<tr><td><span class="history-title">${esc(i.title)}</span><div class="history-meta">${date(i.createdAt)} · ${difficulty[i.difficulty]} · ${i.aiMode === 'demo' ? '规则演示' : '真实 AI'}</div></td><td>${tags(i.tags.slice(0, 2))}${i.tags.length > 2 ? `<span class="tag">+${i.tags.length - 2}</span>` : ''}</td><td>${statusHtml(i.status)}</td><td>${i.score == null ? '<span class="text-muted">—</span>' : `<span class="score-small">${i.score}</span>`}</td><td><a class="button ghost small" href="#/${i.status === 'COMPLETED' ? 'report' : 'interview'}/${esc(i.id)}">${i.status === 'COMPLETED' ? '查看报告' : i.status === 'CANCELLED' ? '查看记录' : '继续面试'} ${icon('chevron')}</a></td></tr>`).join('')}</tbody></table></div>`;
}
export async function homePage(version) {
  const [history, quota] = await Promise.all([api('/interviews?size=50'), api('/quota')]);
  if (version !== state.version) return;
  const done = history.items.filter((i) => i.status === 'COMPLETED'),
    avg = done.length ? Math.round(done.reduce((n, i) => n + i.score, 0) / done.length) : '—';
  $('#page-content').innerHTML =
    heading(
      'A LITTLE PRACTICE, A LOT OF PROGRESS',
      `${esc(state.user.displayName)}，今天也向前一步。`,
      '把每一次练习，变成下一次面试的底气。',
    ) +
    `<section class="hero"><div class="hero-text"><div class="eyebrow">YOUR NEXT CHAPTER STARTS WITH PRACTICE</div><h2>每一次练习，<br>都离理想 Offer 近一点。</h2><p>从你的技能与经历出发，在真实问答中发现盲点。<br>让反馈有依据，让下一步更清晰。</p><a class="button" href="#/new">开始一场模拟面试 ${icon('arrow')}</a></div><div class="hero-art" aria-hidden="true"><div class="art-card"><div class="art-card-top"><span>YOUR INTERVIEW</span>${icon('code')}</div><div class="big-code">{ java }</div><div class="art-line"></div><div class="art-line short"></div><div class="art-line"></div><div class="art-foot"><span class="dot"></span> READY FOR YOUR NEXT STEP</div></div><div class="art-badge">${icon('check')}</div></div></section><section class="stats" aria-label="练习统计">${[
      [history.total, '场', '累计模拟面试', '每一次开始都值得记录', 'message'],
      [done.length, '场', '近期已完成', '统计最近 50 场面试', 'check'],
      [avg, '分', '近期平均得分', '演示分数仅用于体验流程', 'chart'],
      [quota.remaining, `/ ${quota.limit}`, '今日剩余额度', '每日 00:00 重置', 'clock'],
    ]
      .map(
        ([v, u, l, n, i]) =>
          `<div class="stat"><div class="stat-top"><span>${l}</span><span class="stat-icon">${icon(i)}</span></div><div class="stat-value">${v}<span>${u}</span></div><div class="stat-note">${n}</div></div>`,
      )
      .join(
        '',
      )}</section><div class="two-columns"><section class="panel"><div class="section-heading"><div><h2 class="section-title">最近的面试</h2><p>回看回答，也看见自己的进步。</p></div><a class="button ghost small" href="#/history">全部记录 ${icon('arrow')}</a></div>${historyTable(history.items.slice(0, 5))}</section><section class="panel"><div class="section-heading"><div><h2 class="section-title">从这三个方向开始</h2><p>循序渐进，建立自己的知识脉络。</p></div>${icon('spark')}</div><div class="focus-list">${[
      ['01', 'Java 基础', '集合、泛型与异常处理', 'java'],
      ['02', '并发编程', '线程池、可见性与锁', 'concurrency'],
      ['03', 'Spring 实践', '依赖注入、事务与工程设计', 'spring'],
    ]
      .map(
        ([n, l, d, t]) =>
          `<a class="focus-item" href="#/new?tag=${t}"><span class="focus-number">${n}</span><div><div class="focus-title">${l}</div><div class="focus-desc">${d}</div></div></a>`,
      )
      .join(
        '',
      )}</div><div class="tip">小建议：先用自己的话解释原理，再加一个项目例子，最后说清楚适用边界。</div></section></div>` +
    footer();
}
export async function newPage(version) {
  const [quota, projectData] = await Promise.all([api('/quota'), api('/projects')]);
  const projects = projectData.items || [];
  const projectPicker = '<section class="panel project-picker"><label for="project-id" class="form-label">01 <span>选择项目经历</span> <span class="optional">选填</span></label><select id="project-id" name="projectId"><option value="">不绑定项目，按技能与简历练习</option>' + projects.map((p) => '<option value="' + esc(p.id) + '">' + esc(p.name) + ' · ' + p.fileCount + ' 个文件</option>').join('') + '</select><p class="field-note">绑定后，AI 会根据项目文件和实现细节提问。还没有项目？<a href="#/projects">先导入项目</a></p></section>';
  if (version !== state.version) return;
  const selected = new URLSearchParams(location.hash.split('?')[1] || '').get('tag') || 'java';
  $('#page-content').innerHTML =
    heading(
      'MAKE ROOM FOR YOUR NEXT OPPORTUNITY',
      '为下一次机会，先练习一次。',
      '选择技能方向，或粘贴简历中的项目经历，准备属于你的面试。',
    ) +
    projectPicker +
    `<div class="form-grid"><form id="new-form" class="panel"><section class="form-section"><label for="interview-title" class="form-label">面试主题 <span class="optional">选填</span></label><input id="interview-title" name="title" type="text" maxlength="80" placeholder="例如：Java 后端实习 · 第一次热身"></section><section class="form-section"><div class="form-label">01 <span>选择技能方向</span></div><div class="skill-grid">${state.meta.tags.map((t) => `<label class="skill-option"><input type="checkbox" name="tags" value="${t.id}" ${selected === t.id ? 'checked' : ''}><span>${esc(t.label)}</span></label>`).join('')}</div><p class="field-note">可多选，也会从简历识别这些方向，按标签均衡选题。</p></section><section class="form-section"><div class="form-label">02 <span>设置练习难度</span></div><div class="choice-grid">${[
      ['JUNIOR', '基础', '概念与常见用法'],
      ['MID', '进阶', '原理与项目实践'],
      ['SENIOR', '挑战', '设计与复杂场景'],
    ]
      .map(
        ([id, l, n]) =>
          `<label class="choice"><input type="radio" name="difficulty" value="${id}" ${id === 'MID' ? 'checked' : ''}><span class="choice-body"><strong>${l}</strong><small>${n}</small></span></label>`,
      )
      .join(
        '',
      )}</div><p class="field-note">优先匹配所选难度；同难度不足时补充该方向其他难度。</p></section><section class="form-section form-row"><div class="field"><label for="question-count">主问题数量</label><select id="question-count" name="questionCount"><option value="3">3 道 · 轻量热身</option><option value="4">4 道 · 日常练习</option><option value="5">5 道 · 系统复盘</option><option value="6">6 道 · 深入练习</option></select></div><div class="field"><label for="follow-ups">回答追问</label><label class="switch-row"><input id="follow-ups" type="checkbox" name="followUps" checked>开启针对回答的追问</label><span class="field-note no-margin">每道主问题最多追问一次</span></div></section><section class="form-section"><label for="resume" class="form-label">03 <span>补充简历或项目经历</span> <span class="optional">选填</span></label><textarea id="resume" name="resume" maxlength="12000" rows="5" placeholder="例如：使用 Spring Boot、MySQL、Redis 开发订单服务，负责缓存优化与事务管理……"></textarea><p class="field-note">请去除姓名、电话、邮箱、身份证和公司机密。当前版本支持文本输入。</p></section>${state.meta.aiMode === 'live' ? '<div class="notice">真实 AI 模式：简历、题目及回答将发送至服务端配置的模型服务，请先确认服务方的数据政策。</div><label class="switch-row"><input type="checkbox" name="consentToAi" required>我已知悉，并同意发送本次面试所需的文本</label>' : '<div class="notice info">演示模式采用题库与关键词规则体验完整流程，不发送数据至外部模型。分数不能代表真实技术能力。</div>'}<div id="new-error" class="inline-error" role="alert"></div><div class="answer-actions"><span class="field-note">今日剩余 ${quota.remaining} / ${quota.limit} 次</span><button class="button" type="submit" ${quota.remaining === 0 ? 'disabled' : ''}>准备好了，开始面试 ${icon('arrow')}</button></div></form><aside class="form-aside"><div class="panel"><div class="eyebrow">A FOCUSED PRACTICE</div><h2 class="section-title">一场练习，三个收获</h2><ul class="check-list"><li>${icon('target')}有针对性的问题<br>从技能标签和项目经历出发。</li><li>${icon('message')}贴着回答的追问<br>找出还没解释清楚的地方。</li><li>${icon('file')}可以核对的复盘<br>逐项评分，并保留回答原文。</li></ul><div class="tip">回答尽量包含原理、场景和例子。暂时不清楚也没关系，诚实记录正是复盘的开始。</div></div><div class="notice">创建消耗一次额度。取消或失败不返还创建额度，任务重试不额外扣除；最多同时进行 ${state.meta.maxActiveSessions} 场。</div></aside></div>` +
    footer();
}
function pagination(data, action) {
  const pages = Math.max(1, Math.ceil(data.total / data.size));
  return `<div class="pagination"><button class="button small secondary" data-action="${action}" data-page="${data.page - 1}" ${data.page === 0 ? 'disabled' : ''}>上一页</button><span>第 ${data.page + 1} / ${pages} 页</span><button class="button small secondary" data-action="${action}" data-page="${data.page + 1}" ${data.page + 1 >= pages ? 'disabled' : ''}>下一页</button></div>`;
}
export async function projectsPage(version) {
  const data = await api('/projects');
  if (version !== state.version) return;
  const items = data.items || [];
  $('#page-content').innerHTML = heading('YOUR PROJECTS, YOUR QUESTIONS', '导入项目，让面试更贴近真实经历。', '上传 ZIP 项目包后，AI 会围绕你的文件、设计取舍和实现细节提问。') + '<section class="panel"><form id="project-form" class="form-row" enctype="multipart/form-data"><div class="field"><label for="project-name">项目名称 <span class="optional">选填</span></label><input id="project-name" name="name" maxlength="120" placeholder="例如：订单服务"></div><div class="field"><label for="project-file">ZIP 项目包</label><input id="project-file" name="file" type="file" accept=".zip,application/zip" required><span class="field-note">最大 5 MB；只索引文本源码和说明文件，自动跳过依赖、构建产物和隐藏目录。</span></div><div class="answer-actions"><span class="field-note">真实 AI 模式会把选中的项目文本发送到已配置的模型服务。</span><button class="button" type="submit">导入项目</button></div><div id="project-error" class="inline-error" role="alert"></div></form></section><div class="two-columns">' + (items.length ? items.map(projectCard).join('') : '<section class="panel empty"><strong>还没有导入项目</strong>导入一个练习项目，再开始针对项目的模拟面试。</section>') + '</div>' + footer();
}
export async function bankPage(version, page = 0) {
  const filter = state.bankFilter || { q: '', tag: '', difficulty: '' };
  const data = await api(`/questions?${new URLSearchParams({ ...filter, page, size: 12 })}`);
  if (version !== state.version) return;
  $('#page-content').innerHTML =
    heading(
      'BUILD YOUR KNOWLEDGE, ONE QUESTION AT A TIME',
      '先看懂问题，再练好表达。',
      `共 ${data.total} 道匹配题目，每道题都公开评分要点，方便有方向地准备。`,
    ) +
    `<form id="bank-filter" class="filter-bar"><label class="search-field"><span class="sr-only">搜索题目</span><input type="search" name="q" maxlength="100" value="${esc(filter.q)}" placeholder="搜索题干关键词，例如：线程池、事务、索引"></label><label><span class="sr-only">技能方向</span><select name="tag"><option value="">全部方向</option>${state.meta.tags.map((t) => `<option value="${t.id}" ${filter.tag === t.id ? 'selected' : ''}>${esc(t.label)}</option>`).join('')}</select></label><label><span class="sr-only">难度</span><select name="difficulty"><option value="">全部难度</option>${Object.entries(
      difficulty,
    )
      .map(([id, l]) => `<option value="${id}" ${filter.difficulty === id ? 'selected' : ''}>${l}</option>`)
      .join(
        '',
      )}</select></label><button type="submit" class="button secondary">筛选题目</button></form><div class="bank-grid">${data.items.map((q) => `<article class="question-card"><div>${tags([q.tag])}<span class="tag">${difficulty[q.difficulty]}</span></div><h2>${esc(q.title)}</h2><p>${esc(q.text)}</p><details><summary>查看评分要点 · 共 100 分</summary><ul class="rubric-list">${q.rubric.map((r) => `<li>${esc(r.point)}<span>${r.weight} 分</span></li>`).join('')}</ul></details></article>`).join('')}</div>${!data.items.length ? '<div class="panel empty"><strong>没有找到匹配的题目</strong>换个关键词或减少筛选条件试试。</div>' : ''}` +
    pagination(data, 'bank-page') +
    footer();
}
export async function historyPage(version, page = 0) {
  const data = await api(`/interviews?page=${page}&size=10`);
  if (version !== state.version) return;
  $('#page-content').innerHTML =
    heading(
      'LOOK BACK. MOVE FORWARD.',
      '每一份记录，都是成长的坐标。',
      `共 ${data.total} 场面试。继续未完成的练习，或回看一次值得复盘的回答。`,
      '<a class="button" href="#/new">' + icon('plus') + '新建面试</a>',
    ) +
    `<section class="panel">${historyTable(data.items)}</section>` +
    pagination(data, 'history-page') +
    footer();
}
