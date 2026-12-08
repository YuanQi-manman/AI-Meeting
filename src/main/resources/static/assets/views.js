import {
  state,
  $,
  esc,
  icon,
  api,
  tags,
  tagLabel,
  diffTag,
  scoreTier,
  date,
  difficulty,
  modeChip,
  statusHtml,
  heading,
  footer,
  getTheme,
  getMasteryMap,
  radarChartSvg,
  trendChartSvg,
} from './api.js';

export const PRESETS = [
  {
    id: 'campus',
    label: '校招后端热身',
    desc: 'Java · 并发 · MySQL · 基础 4 题',
    title: 'Java 校招后端模拟面试',
    tags: ['java', 'concurrency', 'mysql'],
    difficulty: 'JUNIOR',
    questionCount: 4,
  },
  {
    id: 'mid-core',
    label: '社招中级核心',
    desc: 'Java · Spring · MySQL · Redis · 进阶 5 题',
    title: 'Java 后端核心技术面试',
    tags: ['java', 'spring', 'mysql', 'redis'],
    difficulty: 'MID',
    questionCount: 5,
  },
  {
    id: 'distributed',
    label: '高并发与分布式',
    desc: '并发 · Redis · 消息队列 · 分布式 · 挑战 6 题',
    title: '高并发与分布式架构专项',
    tags: ['concurrency', 'redis', 'mq', 'distributed'],
    difficulty: 'SENIOR',
    questionCount: 6,
  },
  {
    id: 'deep-dive',
    label: '底层原理深挖',
    desc: 'JVM · 并发 · 网络与 Netty · 挑战 5 题',
    title: 'JVM 与网络底层深度面试',
    tags: ['jvm', 'concurrency', 'network'],
    difficulty: 'SENIOR',
    questionCount: 5,
  },
];

export const projectCard = (p) => `
  <article class="panel project-card" data-project-card="${esc(p.id)}">
    <div class="section-heading">
      <div>
        <h2 class="section-title">${icon('folder')} ${esc(p.name)}</h2>
        <p>${p.fileCount} 个文本文件 · ${p.totalChars.toLocaleString()} 个字符 · ${date(p.createdAt)}</p>
      </div>
      <div class="row-actions">
        <a class="button small" href="#/new?projectId=${esc(p.id)}">用此项目面试 ${icon('arrow')}</a>
        <button class="button secondary small" type="button" data-action="view-project-files" data-project-id="${esc(p.id)}">${icon('eye')} 文件清单</button>
        <button class="button ghost small danger-text" type="button" data-action="delete-project" data-project-id="${esc(p.id)}">删除</button>
      </div>
    </div>
    <p class="field-note">${esc((p.description || '已导入项目源码上下文，创建面试时绑定即可围绕真实文件与实现细节提问。').slice(0, 220))}</p>
    <div class="project-files-box" id="project-files-${esc(p.id)}" hidden></div>
  </article>`;

export function renderAuth() {
  const register = state.authTab === 'register';
  const totalQ = state.meta?.totalQuestions || 90;
  const tagNum = state.meta?.tags?.length || 9;
  const dark = getTheme() === 'dark';
  $('#app').innerHTML = `<div class="auth-screen">
    <section class="auth-story">
      <div class="auth-story-top">
        <a class="brand" href="#/home"><span class="brand-symbol">a<span>i</span></span><span>AI Meeting</span></a>
        <button type="button" class="icon-button theme-btn" data-action="toggle-theme" title="${dark ? '切换浅色模式' : '切换深色模式'}" aria-label="${dark ? '切换浅色模式' : '切换深色模式'}">${icon(dark ? 'sun' : 'moon')}</button>
      </div>
      <div class="auth-story-content">
        <div class="eyebrow">YOUR NEXT OPPORTUNITY STARTS HERE</div>
        <h1>好机会，<br>留给<span>准备好的你。</span></h1>
        <p>把面试前的不确定，变成一次次有方向的练习。<br>结合 ${totalQ} 道大厂高频题库与真实项目源码，让每次复盘都有据可查。</p>
        <div class="auth-points">
          <div class="auth-point">${icon('target')}覆盖 ${tagNum} 大核心方向（含 MQ / 分布式 / 网络）与项目 ZIP 导入</div>
          <div class="auth-point">${icon('message')}针对回答薄弱点流式追问，练习“原理 → 场景 → 边界”表达</div>
          <div class="auth-point">${icon('shield')}评分逐项公开要点，服务端强制核验回答原文证据</div>
        </div>
      </div>
      <div class="auth-story-foot">PRACTICE WITH PURPOSE. GROW WITH EVIDENCE.<br>练习有方向，进步有迹可循。</div>
    </section>
    <section class="auth-form-wrap">
      <div class="auth-form-box">
        <div class="auth-mode">${modeChip()}</div>
        <h2>${register ? '开始你的成长旅程' : '欢迎回到练习空间'}</h2>
        <p>${register ? '创建一个账号，保存每一次面试、题库掌握度与能力趋势。' : '一次专注的练习，就是向目标 Offer 迈进一步。'}</p>
        <div class="auth-tabs">
          <button type="button" data-action="auth-tab" data-tab="login" class="${!register ? 'active' : ''}">登录</button>
          <button type="button" data-action="auth-tab" data-tab="register" class="${register ? 'active' : ''}">创建账号</button>
        </div>
        <form id="auth-form">
          <div class="field"><label for="username">用户名</label><input id="username" name="username" required minlength="3" maxlength="24" pattern="[a-zA-Z0-9_]{3,24}" placeholder="3–24 位字母、数字或下划线" autocomplete="username"></div>
          ${register ? '<div class="field"><label for="displayName">昵称</label><input id="displayName" name="displayName" required minlength="2" maxlength="30" placeholder="希望怎么称呼你" autocomplete="nickname"></div>' : ''}
          <div class="field"><label for="password">密码</label><input id="password" name="password" type="password" required minlength="8" maxlength="64" placeholder="至少 8 位，建议使用字母、数字和符号" autocomplete="${register ? 'new-password' : 'current-password'}"></div>
          <div id="auth-error" class="inline-error" role="alert"></div>
          <button class="button" type="submit">${register ? '创建账号并进入' : '进入我的练习空间'} ${icon('arrow')}</button>
        </form>
        <div class="privacy-note">账号与记录保存在当前服务数据库中。演示模式不调用外部模型；真实模式会在开始前明确提示数据发送范围。</div>
      </div>
    </section>
  </div>`;
}

const navItems = [
  ['home', 'home', '练习概览'],
  ['new', 'plus', '开始面试'],
  ['bank', 'book', '面试题库'],
  ['history', 'history', '面试记录'],
  ['projects', 'code', '我的项目'],
];

export function shell(active, title) {
  const dark = getTheme() === 'dark';
  const totalQ = state.meta?.totalQuestions || 90;
  if (!$('#page-content'))
    $('#app').innerHTML = `<div class="shell">
      <aside class="sidebar">
        <a class="brand" href="#/home" aria-label="AI Meeting 首页"><span class="brand-symbol">a<span>i</span></span><span class="brand-name">AI Meeting</span></a>
        <div class="brand-caption">PRACTICE & GROW</div>
        <div class="nav-group-label">我的练习空间</div>
        <nav class="nav" aria-label="主导航">
          ${navItems
            .map(
              ([id, ico, text]) =>
                `<a href="#/${id}" data-nav="${id}" title="${text}">${icon(ico)}<span class="nav-label">${text}</span>${id === 'bank' ? `<span class="nav-pill">${totalQ}</span>` : '<span class="nav-indicator"></span>'}</a>`,
            )
            .join('')}
        </nav>
        <div class="sidebar-note">${icon('spark')}<strong>准备充分一点，从容就多一点。</strong>每天 15 分钟结构化表达，<br>让下一次面试更有把握。</div>
        <div class="sidebar-bottom">
          <span class="avatar">${esc(state.user.displayName.slice(0, 1))}</span>
          <div class="user-details"><div class="user-name">${esc(state.user.displayName)}</div><div class="user-role">Java 后端练习者</div></div>
          <button class="icon-button" data-action="logout" title="退出登录" aria-label="退出登录">${icon('logout')}</button>
        </div>
      </aside>
      <div class="main-shell">
        <header class="topbar">
          <div class="breadcrumb"><span>我的工作台</span>${icon('chevron')}<strong id="breadcrumb-current"></strong></div>
          <div class="topbar-right">
            <span class="today">${new Intl.DateTimeFormat('zh-CN', { dateStyle: 'long', timeZone: state.meta.timezone }).format(new Date())}</span>
            ${modeChip()}
            <button type="button" class="icon-button theme-btn" data-action="toggle-theme" title="${dark ? '切换浅色模式' : '切换深色模式'}" aria-label="${dark ? '切换浅色模式' : '切换深色模式'}">${icon(dark ? 'sun' : 'moon')}</button>
            <button class="icon-button mobile-logout" data-action="logout" aria-label="退出登录" title="退出登录">${icon('logout')}</button>
          </div>
        </header>
        <main class="content" id="page-content"></main>
      </div>
    </div>`;
  document.querySelectorAll('[data-nav]').forEach((el) => {
    el.classList.toggle('active', el.dataset.nav === active);
    if (el.dataset.nav === active) el.setAttribute('aria-current', 'page');
    else el.removeAttribute('aria-current');
  });
  $('#breadcrumb-current').textContent = title;
}

function historyTable(items) {
  if (!items.length)
    return `<div class="empty">${icon('history')}<strong>还没有匹配的面试记录</strong>选择熟悉的技术方向，给自己一次轻松的热身。<br><a class="button small secondary" href="#/new">开始一次模拟面试 ${icon('arrow')}</a></div>`;
  return `<div class="table-wrap"><table class="history-table">
    <thead><tr><th>面试主题</th><th>技能方向</th><th>进度</th><th>状态</th><th>得分</th><th>操作</th></tr></thead>
    <tbody>${items
      .map(
        (i) => `<tr>
          <td>
            <span class="history-title">${esc(i.title)}</span>
            <div class="history-meta">${date(i.createdAt)} · ${difficulty[i.difficulty]} · ${i.aiMode === 'demo' ? '规则演示' : '真实 AI'}${i.projectName ? ` · <span class="project-inline-badge">项目：${esc(i.projectName)}</span>` : ''}</div>
          </td>
          <td>${tags(i.tags.slice(0, 2))}${i.tags.length > 2 ? `<span class="tag">+${i.tags.length - 2}</span>` : ''}</td>
          <td><span class="progress-text">${i.answeredCount} / ${i.questionCount}</span></td>
          <td>${statusHtml(i.status)}</td>
          <td>${i.score == null ? '<span class="text-muted">—</span>' : `<span class="score-small tier-${scoreTier(i.score)}">${i.score}</span>`}</td>
          <td><a class="button ghost small" href="#/${i.status === 'COMPLETED' ? 'report' : 'interview'}/${esc(i.id)}">${i.status === 'COMPLETED' ? '查看报告' : i.status === 'CANCELLED' ? '查看记录' : '继续面试'} ${icon('chevron')}</a></td>
        </tr>`,
      )
      .join('')}</tbody>
  </table></div>`;
}

export async function homePage(version) {
  const [history, quota, stats] = await Promise.all([
    api('/interviews?size=6'),
    api('/quota'),
    api('/interviews/stats'),
  ]);
  if (version !== state.version) return;
  const masteryCount = Object.values(getMasteryMap()).filter((v) => v === 'mastered').length;
  const totalQuestions = state.meta?.totalQuestions || 90;
  const avg = stats.averageScore == null ? '—' : stats.averageScore;
  const hasAnalytics = stats.recentScores && stats.recentScores.length > 0;
  const radar = radarChartSvg(stats.skillDimensions);
  const analyticsSection = hasAnalytics
    ? `<section class="analytics-grid">
        <div class="panel">
          <div class="section-heading"><div><h2 class="section-title">近期得分走势</h2><p>记录最近 ${stats.recentScores.length} 场已完成面试的得分变化。</p></div>${icon('chart')}</div>
          ${trendChartSvg(stats.recentScores)}
        </div>
        <div class="panel">
          <div class="section-heading"><div><h2 class="section-title">技能维度画像</h2><p>按已完成面试的各方向加权得分汇总。</p></div>${icon('target')}</div>
          ${radar ? `<div class="radar-wrap">${radar}</div>` : ''}
          <div class="mini-dims">${stats.skillDimensions
            .slice(0, 5)
            .map(
              (d) =>
                `<div class="mini-dim"><span>${esc(tagLabel(d.tag))}</span><progress value="${d.score}" max="100"></progress><strong>${d.score}</strong></div>`,
            )
            .join('')}</div>
        </div>
      </section>`
    : '';
  const quickDirections = [
    ['01', 'Java 基础', '集合、泛型、反射与虚拟线程', 'java'],
    ['02', '并发编程', 'AQS、线程池、JMM 与锁优化', 'concurrency'],
    ['03', 'Spring 生态', '自动装配、事务、AOP 与循环依赖', 'spring'],
    ['04', 'MySQL 与 Redis', 'MVCC、日志、缓存一致性与集群', 'mysql'],
    ['05', '消息队列', 'Kafka / RocketMQ 幂等、顺序与积压', 'mq'],
    ['06', '分布式与网络', '限流熔断、分布式事务与 Netty', 'distributed'],
  ];
  $('#page-content').innerHTML =
    heading(
      'A LITTLE PRACTICE, A LOT OF PROGRESS',
      `${esc(state.user.displayName)}，今天也向前一步。`,
      '把每一次练习，变成下一次面试的底气。',
    ) +
    `<section class="hero">
      <div class="hero-text">
        <div class="eyebrow">YOUR NEXT CHAPTER STARTS WITH PRACTICE</div>
        <h2>每一次练习，<br>都离理想 Offer 近一点。</h2>
        <p>覆盖 ${state.meta.tags.length} 大后端技术方向、${totalQuestions} 道带评分要点的精选题目，支持导入真实项目代码定向深挖。</p>
        <div class="hero-actions">
          <a class="button" href="#/new">开始一场模拟面试 ${icon('arrow')}</a>
          <a class="button secondary" href="#/bank">浏览 ${totalQuestions} 道题库</a>
          <a class="button secondary" href="#/projects">${icon('folder')} 导入项目</a>
        </div>
      </div>
      <div class="hero-art" aria-hidden="true">
        <div class="art-card">
          <div class="art-card-top"><span>YOUR INTERVIEW</span>${icon('code')}</div>
          <div class="big-code">{ java }</div>
          <div class="art-line"></div>
          <div class="art-line short"></div>
          <div class="art-line"></div>
          <div class="art-foot"><span class="dot"></span> ${totalQuestions} QUESTIONS READY</div>
        </div>
        <div class="art-badge">${icon('check')}</div>
      </div>
    </section>
    <section class="stats" aria-label="练习统计">${[
      [stats.totalCount, '场', '累计模拟面试', stats.activeCount ? `当前 ${stats.activeCount} 场进行中` : '每一次开始都值得记录', 'message'],
      [stats.completedCount, '场', '已完成复盘', `题库已掌握 ${masteryCount} / ${totalQuestions} 题`, 'check'],
      [avg, '分', '近期平均得分', state.meta.aiMode === 'demo' ? '演示分数仅用于体验流程' : '最近 20 场加权均值', 'chart'],
      [quota.remaining, `/ ${quota.limit}`, '今日剩余额度', '每日 00:00 自动重置', 'clock'],
    ]
      .map(
        ([v, u, l, n, i]) =>
          `<div class="stat"><div class="stat-top"><span>${l}</span><span class="stat-icon">${icon(i)}</span></div><div class="stat-value">${v}<span>${u}</span></div><div class="stat-note">${n}</div></div>`,
      )
      .join('')}</section>
    ${analyticsSection}
    <div class="two-columns">
      <section class="panel">
        <div class="section-heading"><div><h2 class="section-title">最近的面试</h2><p>回看回答，也看见自己的进步。</p></div><a class="button ghost small" href="#/history">全部记录 ${icon('arrow')}</a></div>
        ${historyTable(history.items.slice(0, 5))}
      </section>
      <section class="panel">
        <div class="section-heading"><div><h2 class="section-title">热门方向快速开始</h2><p>按专题循序渐进，建立完整后端知识脉络。</p></div>${icon('spark')}</div>
        <div class="focus-list">${quickDirections
          .map(
            ([n, l, d, t]) =>
              `<a class="focus-item" href="#/new?tag=${t}"><span class="focus-number">${n}</span><div class="focus-body"><div class="focus-title">${l}</div><div class="focus-desc">${d}</div></div><span class="focus-count">${state.meta.tagCounts?.[t] || 10} 题</span></a>`,
          )
          .join('')}</div>
        <div class="tip">小建议：先用自己的话讲清原理，再给一个真实项目例子，最后补上适用边界与取舍。</div>
      </section>
    </div>` +
    footer();
}

export async function newPage(version) {
  const [quota, projectData] = await Promise.all([api('/quota'), api('/projects')]);
  if (version !== state.version) return;
  const projects = projectData.items || [];
  const params = new URLSearchParams(location.hash.split('?')[1] || '');
  const selectedTag = params.get('tag') || 'java';
  const selectedProjectId = params.get('projectId') || '';
  $('#page-content').innerHTML =
    heading(
      'MAKE ROOM FOR YOUR NEXT OPPORTUNITY',
      '为下一次机会，先练习一次。',
      '选择技能方向、快捷模板，或绑定本地项目与简历，定制专属模拟面试。',
    ) +
    `<section class="preset-bar" aria-label="快捷面试模板">
      <div class="preset-title">${icon('zap')} <span>一键套用常见面试组合</span></div>
      <div class="preset-grid">${PRESETS.map(
        (p) =>
          `<button type="button" class="preset-chip" data-action="apply-preset" data-preset="${p.id}"><strong>${esc(p.label)}</strong><small>${esc(p.desc)}</small></button>`,
      ).join('')}</div>
    </section>
    <div class="form-grid">
      <form id="new-form" class="panel">
        <section class="form-section">
          <label for="interview-title" class="form-label">面试主题 <span class="optional">选填</span></label>
          <input id="interview-title" name="title" type="text" maxlength="80" placeholder="例如：Java 后端社招 · 并发与分布式专项">
        </section>
        <section class="form-section">
          <div class="form-label-row">
            <div class="form-label no-margin">01 <span>选择技能方向</span></div>
            <div class="mini-actions">
              <button type="button" class="link-btn" data-action="select-core-tags">核心 4 项</button>
              <button type="button" class="link-btn" data-action="clear-tags">清空</button>
            </div>
          </div>
          <div class="skill-grid">${state.meta.tags
            .map(
              (t) =>
                `<label class="skill-option"><input type="checkbox" name="tags" value="${t.id}" ${selectedTag === t.id ? 'checked' : ''}><span class="skill-tile"><span class="skill-name">${esc(t.label)}</span><small class="skill-count">${state.meta.tagCounts?.[t.id] || 0} 题</small></span></label>`,
            )
            .join('')}</div>
          <p class="field-note">支持多选（最多 9 项），也会自动从简历文本识别技能方向，按标签均衡抽题。</p>
        </section>
        <section class="form-section">
          <div class="form-label">02 <span>设置练习难度与题量</span></div>
          <div class="choice-grid">${[
            ['JUNIOR', '基础', '概念、常见用法与高频基础'],
            ['MID', '进阶', '底层原理、并发与项目实践'],
            ['SENIOR', '挑战', '架构设计、调优与复杂故障'],
          ]
            .map(
              ([id, l, n]) =>
                `<label class="choice"><input type="radio" name="difficulty" value="${id}" ${id === 'MID' ? 'checked' : ''}><span class="choice-body"><strong>${l}</strong><small>${n}</small></span></label>`,
            )
            .join('')}</div>
          <p class="field-note">优先匹配所选难度；同难度不足时自动补充同方向相邻难度题目。</p>
        </section>
        <section class="form-section form-row">
          <div class="field">
            <label for="question-count">主问题数量</label>
            <select id="question-count" name="questionCount">
              <option value="3">3 道 · 轻量热身（约 10 分钟）</option>
              <option value="4">4 道 · 日常练习（约 15 分钟）</option>
              <option value="5">5 道 · 系统复盘（约 20 分钟）</option>
              <option value="6">6 道 · 完整模拟（约 25 分钟）</option>
              <option value="8">8 道 · 深度加练（约 35 分钟）</option>
            </select>
          </div>
          <div class="field">
            <label for="follow-ups">回答追问</label>
            <label class="switch-row"><input id="follow-ups" type="checkbox" name="followUps" checked>开启针对回答薄弱点的追问</label>
            <span class="field-note no-margin">每道主问题最多追问一次，得分低于 80 且回答 ≥ 20 字触发</span>
          </div>
        </section>
        <section class="form-section">
          <label for="project-id" class="form-label">03 <span>绑定导入项目</span> <span class="optional">选填</span></label>
          <select id="project-id" name="projectId">
            <option value="">不绑定项目，按技能方向与简历练习</option>
            ${projects
              .map(
                (p) =>
                  `<option value="${esc(p.id)}" ${selectedProjectId === p.id ? 'selected' : ''}>${esc(p.name)} · ${p.fileCount} 个文件 (${p.totalChars.toLocaleString()} 字符)</option>`,
              )
              .join('')}
          </select>
          <p class="field-note">绑定后，AI 会结合真实源码路径与实现细节提问，并保存快照（删除原项目不影响历史记录）。${!projects.length ? '<a class="inline-link" href="#/projects">去导入 ZIP 项目 →</a>' : '<a class="inline-link" href="#/projects">管理我的项目 →</a>'}</p>
        </section>
        <section class="form-section">
          <label for="resume" class="form-label">04 <span>补充简历或项目经历</span> <span class="optional">选填</span></label>
          <textarea id="resume" name="resume" maxlength="12000" rows="5" placeholder="例如：使用 Spring Boot、MySQL、Redis、Kafka 开发高并发订单系统，负责缓存一致性与分布式事务治理……"></textarea>
          <div id="resume-detected" class="detected-tags"></div>
          <p class="field-note">请去除姓名、电话、邮箱、身份证和公司机密。输入关键词后将实时识别匹配方向。</p>
        </section>
        ${
          state.meta.aiMode === 'live'
            ? '<div class="notice">真实 AI 模式：简历、选中的项目源码片段、题目及回答将发送至服务端配置的模型服务，请先确认服务方的数据政策。</div><label class="switch-row"><input type="checkbox" name="consentToAi" required>我已知悉，并同意发送本次面试所需的文本与项目上下文</label>'
            : '<div class="notice info">演示模式采用题库与关键词规则体验完整流程，不发送数据至外部模型。分数仅用于熟悉流程，不代表真实技术能力。</div>'
        }
        <div id="new-error" class="inline-error" role="alert"></div>
        <div class="answer-actions">
          <span class="field-note">今日剩余 ${quota.remaining} / ${quota.limit} 次</span>
          <button class="button" type="submit" ${quota.remaining === 0 ? 'disabled' : ''}>准备好了，开始面试 ${icon('arrow')}</button>
        </div>
      </form>
      <aside class="form-aside">
        <div class="panel">
          <div class="eyebrow">A FOCUSED PRACTICE</div>
          <h2 class="section-title">一场练习，三个收获</h2>
          <ul class="check-list">
            <li>${icon('target')}<span><strong>有针对性的问题</strong><br>结合 9 大后端题库、简历与项目文件。</span></li>
            <li>${icon('message')}<span><strong>贴着回答的追问</strong><br>针对没答透的要点继续深挖实现取舍。</span></li>
            <li>${icon('file')}<span><strong>可核查的复盘报告</strong><br>逐项对照评分标准与回答原文证据。</span></li>
          </ul>
          <div class="tip">回答建议采用「核心原理 → 业务场景 → 项目实例 → 边界与取舍」四段式结构。</div>
        </div>
        <div class="notice">创建消耗 1 次今日额度。取消或失败不返还，任务重试不额外扣额；最多同时进行 ${state.meta.maxActiveSessions} 场。</div>
      </aside>
    </div>` +
    footer();
}

function pagination(data, action) {
  const pages = Math.max(1, Math.ceil(data.total / data.size));
  return `<div class="pagination">
    <button class="button small secondary" data-action="${action}" data-page="${data.page - 1}" ${data.page === 0 ? 'disabled' : ''}>上一页</button>
    <span>第 ${data.page + 1} / ${pages} 页 · 共 ${data.total} 条</span>
    <button class="button small secondary" data-action="${action}" data-page="${data.page + 1}" ${data.page + 1 >= pages ? 'disabled' : ''}>下一页</button>
  </div>`;
}

export async function projectsPage(version) {
  const data = await api('/projects');
  if (version !== state.version) return;
  const items = data.items || [];
  $('#page-content').innerHTML =
    heading(
      'YOUR PROJECTS, YOUR QUESTIONS',
      '导入项目，让面试更贴近真实经历。',
      '拖拽或选择 ZIP 项目包，AI 会围绕你的真实源码路径、设计取舍和边界条件提问。',
    ) +
    `<section class="panel">
      <form id="project-form" enctype="multipart/form-data">
        <div class="project-upload-grid">
          <div class="field">
            <label for="project-name">项目名称 <span class="optional">选填，默认取压缩包名</span></label>
            <input id="project-name" name="name" maxlength="120" placeholder="例如：高并发订单服务 / AI Meeting">
            <span class="field-note">自动跳过 node_modules、target、.git、隐藏目录及二进制文件，并对常见密钥字段脱敏。</span>
          </div>
          <div class="field">
            <label for="project-file">ZIP 项目压缩包</label>
            <label id="project-dropzone" class="dropzone" for="project-file">
              ${icon('upload')}
              <strong id="project-file-label">点击选择或拖拽 ZIP 文件到此处</strong>
              <span>最大 5 MB · 最多索引 200 个文本文件 / 10 万字符</span>
              <input id="project-file" name="file" type="file" accept=".zip,application/zip" required>
            </label>
          </div>
        </div>
        <div id="project-error" class="inline-error" role="alert"></div>
        <div class="answer-actions">
          <span class="field-note">安全承诺：ZIP 仅在服务端内存顺序解析，绝不解压落盘；删除项目不影响已有面试快照。</span>
          <button class="button" type="submit">${icon('upload')} 导入项目</button>
        </div>
      </form>
    </section>
    <div class="project-list mt-20">${
      items.length
        ? items.map(projectCard).join('')
        : '<section class="panel empty"><strong>还没有导入项目</strong>导入一个自己的 Java / 后端练习项目，即可体验基于真实源码的深度面试。</section>'
    }</div>` +
    footer();
}

export async function bankPage(version, page = 0) {
  const filter = state.bankFilter || { q: '', tag: '', difficulty: '', mastery: '' };
  const masteryMap = getMasteryMap();
  const queryParams = new URLSearchParams({
    q: filter.q || '',
    tag: filter.tag || '',
    difficulty: filter.difficulty || '',
    page: filter.mastery ? 0 : page,
    size: filter.mastery ? 50 : 12,
  });
  const data = await api(`/questions?${queryParams}`);
  if (version !== state.version) return;
  let items = data.items;
  let total = data.total;
  let effectivePage = data.page;
  let effectiveSize = data.size;
  if (filter.mastery) {
    const filtered = items.filter((q) => {
      const m = masteryMap[q.id] || '';
      return filter.mastery === 'unmarked' ? m === '' : m === filter.mastery;
    });
    total = filtered.length;
    effectivePage = page;
    effectiveSize = 12;
    items = filtered.slice(page * 12, page * 12 + 12);
  }
  state.bankItems = items;
  const masteredTotal = Object.values(masteryMap).filter((v) => v === 'mastered').length;
  const reviewTotal = Object.values(masteryMap).filter((v) => v === 'review').length;
  const totalQ = state.meta?.totalQuestions || data.total;
  const tagPills = `<div class="tag-pills" role="tablist" aria-label="按技能方向快速筛选">
    <button type="button" class="pill ${!filter.tag ? 'active' : ''}" data-action="bank-tag-pill" data-tag="">全部方向 <span>${totalQ}</span></button>
    ${state.meta.tags
      .map(
        (t) =>
          `<button type="button" class="pill ${filter.tag === t.id ? 'active' : ''}" data-action="bank-tag-pill" data-tag="${t.id}">${esc(t.label)} <span>${state.meta.tagCounts?.[t.id] || 0}</span></button>`,
      )
      .join('')}
  </div>`;
  $('#page-content').innerHTML =
    heading(
      'BUILD YOUR KNOWLEDGE, ONE QUESTION AT A TIME',
      '先看懂问题，再练好表达。',
      `共 ${total} 道匹配题目 · 已掌握 ${masteredTotal} 题 · 待复习 ${reviewTotal} 题 · 支持关键词检索与自测对照。`,
    ) +
    tagPills +
    `<form id="bank-filter" class="filter-bar">
      <label class="search-field"><span class="sr-only">搜索题目</span><input type="search" name="q" maxlength="100" value="${esc(filter.q)}" placeholder="搜索题干、要点或关键词，例如：AQS、MVCC、零拷贝、限流"></label>
      <label><span class="sr-only">技能方向</span><select name="tag"><option value="">全部方向</option>${state.meta.tags
        .map((t) => `<option value="${t.id}" ${filter.tag === t.id ? 'selected' : ''}>${esc(t.label)}</option>`)
        .join('')}</select></label>
      <label><span class="sr-only">难度</span><select name="difficulty"><option value="">全部难度</option>${Object.entries(
        difficulty,
      )
        .map(([id, l]) => `<option value="${id}" ${filter.difficulty === id ? 'selected' : ''}>${l}</option>`)
        .join('')}</select></label>
      <label><span class="sr-only">复习状态</span><select name="mastery">
        <option value="" ${!filter.mastery ? 'selected' : ''}>全部状态</option>
        <option value="review" ${filter.mastery === 'review' ? 'selected' : ''}>待复习</option>
        <option value="mastered" ${filter.mastery === 'mastered' ? 'selected' : ''}>已掌握</option>
        <option value="unmarked" ${filter.mastery === 'unmarked' ? 'selected' : ''}>未标记</option>
      </select></label>
      <button type="submit" class="button secondary">筛选题目</button>
    </form>
    <div class="bank-grid">${items
      .map((q) => {
        const m = masteryMap[q.id] || '';
        const mLabel = m === 'mastered' ? '已掌握' : m === 'review' ? '待复习' : '标记状态';
        return `<article class="question-card mastery-${m || 'none'}">
          <div class="question-card-top">
            <div>${tags([q.tag])}${diffTag(q.difficulty)}</div>
            <button type="button" class="mastery-btn ${m}" data-action="toggle-mastery" data-question-id="${esc(q.id)}" title="点击切换：未标记 → 待复习 → 已掌握">${icon('bookmark')} ${mLabel}</button>
          </div>
          <h2>${esc(q.title)}</h2>
          <p>${esc(q.text)}</p>
          <details>
            <summary>查看评分要点与核心关键词 · 共 100 分</summary>
            <ul class="rubric-list">${q.rubric
              .map(
                (r) =>
                  `<li><div><strong>${esc(r.point)}</strong><div class="kw-list">${(r.keywords || []).map((k) => `<span class="kw">${esc(k)}</span>`).join('')}</div></div><span>${r.weight} 分</span></li>`,
              )
              .join('')}</ul>
          </details>
          <div class="card-foot">
            <button type="button" class="link-btn" data-action="practice-question" data-question-id="${esc(q.id)}">${icon('zap')} 独立自测</button>
            <a class="link-btn" href="#/new?tag=${esc(q.tag)}">按此方向模拟面试 →</a>
          </div>
        </article>`;
      })
      .join('')}</div>
    ${!items.length ? '<div class="panel empty"><strong>没有找到匹配的题目</strong>换个关键词或重置筛选条件试试。</div>' : ''}` +
    pagination({ total, page: effectivePage, size: effectiveSize }, 'bank-page') +
    footer();
}

export async function historyPage(version, page = 0) {
  const filter = state.historyFilter || { status: '', q: '' };
  const params = new URLSearchParams({ page, size: 10 });
  if (filter.status) params.set('status', filter.status);
  if (filter.q) params.set('q', filter.q);
  const data = await api(`/interviews?${params}`);
  if (version !== state.version) return;
  $('#page-content').innerHTML =
    heading(
      'LOOK BACK. MOVE FORWARD.',
      '每一份记录，都是成长的坐标。',
      `共 ${data.total} 场面试记录。继续未完成的练习，或回看一次值得复盘的回答。`,
      '<a class="button" href="#/new">' + icon('plus') + '新建面试</a>',
    ) +
    `<form id="history-filter" class="filter-bar">
      <label class="search-field"><span class="sr-only">搜索面试主题</span><input type="search" name="q" maxlength="80" value="${esc(filter.q)}" placeholder="按面试主题搜索，例如：高并发、Spring、项目"></label>
      <label><span class="sr-only">按状态筛选</span><select name="status">
        <option value="" ${!filter.status ? 'selected' : ''}>全部状态</option>
        <option value="IN_PROGRESS" ${filter.status === 'IN_PROGRESS' ? 'selected' : ''}>进行中</option>
        <option value="COMPLETED" ${filter.status === 'COMPLETED' ? 'selected' : ''}>已完成</option>
        <option value="CANCELLED" ${filter.status === 'CANCELLED' ? 'selected' : ''}>已取消</option>
      </select></label>
      <button type="submit" class="button secondary">筛选记录</button>
    </form>
    <section class="panel">${historyTable(data.items)}</section>` +
    pagination(data, 'history-page') +
    footer();
}
