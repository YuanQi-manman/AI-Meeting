export const state = {
  user: null,
  meta: null,
  csrf: null,
  authTab: 'login',
  version: 0,
  stream: null,
  poller: null,
  timerInterval: null,
  timerQuestionId: null,
  timerStartedAt: 0,
  detail: null,
  report: null,
  signature: '',
  streamJob: null,
  bankFilter: { q: '', tag: '', difficulty: '', mastery: '' },
  bankItems: [],
  historyFilter: { status: '', q: '' },
};
export const $ = (selector, root = document) => root.querySelector(selector);
export const esc = (value) => String(value ?? '').replace(/[&<>"']/g, (c) => '&#' + c.charCodeAt(0) + ';');
export const difficulty = { JUNIOR: '基础', MID: '进阶', SENIOR: '挑战' };
export const statuses = {
  PREPARING: '准备中',
  ACTIVE: '面试中',
  EVALUATING: '评估中',
  REPORT_PENDING: '生成报告',
  COMPLETED: '已完成',
  PREPARE_FAILED: '准备失败',
  ANSWER_FAILED: '评估失败',
  REPORT_FAILED: '报告失败',
  CANCELLED: '已取消',
};
export const busy = (status) => ['PREPARING', 'EVALUATING', 'REPORT_PENDING'].includes(status);
export const terminal = (status) => ['COMPLETED', 'CANCELLED'].includes(status);
export const tagLabel = (id) => state.meta?.tags.find((t) => t.id === id)?.label || id;
export const tags = (ids) => ids.map((id) => `<span class="tag">${esc(tagLabel(id))}</span>`).join('');
export const diffTag = (d) =>
  `<span class="tag diff-${esc(d)}">${esc(difficulty[d] || d)}</span>`;
export const scoreTier = (score) => (score >= 80 ? 'high' : score >= 60 ? 'mid' : 'low');
export const date = (value) =>
  new Intl.DateTimeFormat('zh-CN', {
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    timeZone: state.meta?.timezone || 'Asia/Shanghai',
    hour12: false,
  }).format(new Date(value));
export const shortDate = (value) =>
  new Intl.DateTimeFormat('zh-CN', {
    month: '2-digit',
    day: '2-digit',
    timeZone: state.meta?.timezone || 'Asia/Shanghai',
  }).format(new Date(value));

const paths = {
  home: 'M3 10l9-7 9 7M5 9v11h5v-6h4v6h5V9',
  plus: 'M12 5v14M5 12h14',
  book: 'M4 3h13a2 2 0 0 1 2 2v16H6a3 3 0 0 1 0-6h13M4 3v15M8 7h7M8 10h5',
  history: 'M3 11a9 9 0 1 1 3 8M3 4v7h7M12 7v5l3 2',
  arrow: 'M4 12h15m-6-6 6 6-6 6',
  check: 'M5 12l4 4L19 6',
  logout: 'M9 5H5v14h4M9 12h12m-4-4 4 4-4 4',
  spark: 'M12 3l2.5 6.5L21 12l-6.5 2.5L12 21l-2.5-6.5L3 12l6.5-2.5L12 3',
  target: 'M21 12a9 9 0 1 1-9-9M17 12a5 5 0 1 1-5-5M12 12l9-9M16 3h5v5',
  chart: 'M4 20h16M7 16v-4M12 16V8M17 16V4',
  clock: 'M21 12a9 9 0 1 1-18 0 9 9 0 0 1 18 0M12 7v5l3 2',
  code: 'M8 7l-5 5 5 5m8-10 5 5-5 5M14 4l-4 16',
  shield: 'M12 3l8 3v6c0 5-8 9-8 9s-8-4-8-9V6l8-3m-4 9 3 3 5-6',
  file: 'M14 3H5v18h14V8l-5-5v5h5M8 12h8M8 16h6',
  download: 'M12 3v12m-5-5 5 5 5-5M4 16v5h16v-5',
  message: 'M21 15a3 3 0 0 1-3 3H8l-5 3V6a3 3 0 0 1 3-3h12a3 3 0 0 1 3 3v9M7 8h10M7 12h6',
  chevron: 'M9 5l7 7-7 7',
  sun: 'M12 4V2m0 20v-2M4.93 4.93l1.41 1.41m11.32 11.32 1.41 1.41M2 12h2m16 0h2M4.93 19.07l1.41-1.41m11.32-11.32 1.41-1.41M16 12a4 4 0 1 1-8 0 4 4 0 0 1 8 0',
  moon: 'M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z',
  copy: 'M9 9h10v10H9zM5 15H4a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1h10a1 1 0 0 1 1 1v1',
  printer: 'M6 9V3h12v6M6 18H4a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2h-2M6 14h12v7H6z',
  upload: 'M12 16V4m-5 5 5-5 5 5M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2',
  folder: 'M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z',
  zap: 'M13 2L3 14h7l-1 8 10-12h-7l1-8',
  bookmark: 'M6 3h12a1 1 0 0 1 1 1v17l-7-4-7 4V4a1 1 0 0 1 1-1z',
  eye: 'M2 12s4-7 10-7 10 7 10 7-4 7-10 7-10-7-10-7zm10 3a3 3 0 1 0 0-6 3 3 0 0 0 0 6z',
  layers: 'M12 2L2 7l10 5 10-5-10-5zM2 12l10 5 10-5M2 17l10 5 10-5',
};
export const icon = (name) =>
  `<svg class="icon" viewBox="0 0 24 24" aria-hidden="true"><path d="${paths[name] || paths.code}"/></svg>`;
export const modeChip = (mode = state.meta?.aiMode) =>
  `<span class="mode-chip"><span class="dot"></span>${mode === 'live' ? '真实 AI 模型' : '演示模式 · 无需密钥'}</span>`;
export const statusHtml = (status) =>
  `<span class="status-pill ${status.includes('FAILED') ? 'failed' : status === 'CANCELLED' ? 'cancelled' : status !== 'COMPLETED' ? 'pending' : ''}">${esc(statuses[status] || status)}</span>`;
export const footer = () =>
  '<footer class="footer"><span>AI Meeting · 让成长有迹可循</span><span>Java 技术模拟面试 · 90 道结构化题库 / 反馈供学习参考</span></footer>';
export const heading = (eyebrow, title, subtitle, action = '') =>
  `<div class="page-heading"><div><div class="eyebrow">${eyebrow}</div><h1 class="page-title" tabindex="-1">${title}</h1><p class="page-subtitle">${subtitle}</p></div>${action}</div>`;
export const loading = () =>
  '<div class="loading-panel"><div class="loader"></div><span>正在准备内容…</span></div>';

export function getTheme() {
  try {
    return localStorage.getItem('ai-meeting:theme') || 'light';
  } catch {
    return 'light';
  }
}
export function applyTheme(theme) {
  const next = theme === 'dark' ? 'dark' : 'light';
  document.documentElement.dataset.theme = next;
  try {
    localStorage.setItem('ai-meeting:theme', next);
  } catch {
    /* ignore */
  }
  const btn = $('[data-action="toggle-theme"]');
  if (btn) {
    btn.innerHTML = icon(next === 'dark' ? 'sun' : 'moon');
    btn.title = next === 'dark' ? '切换浅色模式' : '切换深色模式';
    btn.setAttribute('aria-label', btn.title);
  }
}
export function initTheme() {
  applyTheme(getTheme());
}
export function toggleTheme() {
  applyTheme(getTheme() === 'dark' ? 'light' : 'dark');
}

function masteryKey() {
  return `ai-meeting:mastery:${state.user?.id || 'guest'}`;
}
export function getMasteryMap() {
  try {
    return JSON.parse(localStorage.getItem(masteryKey()) || '{}');
  } catch {
    return {};
  }
}
export function cycleMastery(questionId) {
  const map = getMasteryMap();
  const cur = map[questionId] || '';
  const next = cur === '' ? 'review' : cur === 'review' ? 'mastered' : '';
  if (next) map[questionId] = next;
  else delete map[questionId];
  try {
    localStorage.setItem(masteryKey(), JSON.stringify(map));
  } catch {
    /* ignore */
  }
  return next;
}

export function radarChartSvg(dimensions) {
  if (!dimensions || dimensions.length < 3) return '';
  const dims = dimensions.slice(0, 8);
  const cx = 130, cy = 122, r = 82, n = dims.length;
  const pt = (i, ratio) => {
    const angle = -Math.PI / 2 + (2 * Math.PI * i) / n;
    return [cx + r * ratio * Math.cos(angle), cy + r * ratio * Math.sin(angle)];
  };
  const rings = [0.25, 0.5, 0.75, 1]
    .map((ratio) => {
      const pts = dims.map((_, i) => pt(i, ratio).map((v) => v.toFixed(1)).join(',')).join(' ');
      return `<polygon class="radar-grid" points="${pts}"/>`;
    })
    .join('');
  const axes = dims
    .map((_, i) => {
      const [x, y] = pt(i, 1);
      return `<line class="radar-axis" x1="${cx}" y1="${cy}" x2="${x.toFixed(1)}" y2="${y.toFixed(1)}"/>`;
    })
    .join('');
  const dataPts = dims.map((d, i) => pt(i, Math.max(0.08, Math.min(1, d.score / 100))));
  const poly = dataPts.map((p) => p.map((v) => v.toFixed(1)).join(',')).join(' ');
  const dots = dataPts
    .map(([x, y]) => `<circle class="radar-dot" cx="${x.toFixed(1)}" cy="${y.toFixed(1)}" r="3.5"/>`)
    .join('');
  const labels = dims
    .map((d, i) => {
      const [x, y] = pt(i, 1.24);
      const anchor = Math.abs(x - cx) < 10 ? 'middle' : x > cx ? 'start' : 'end';
      return `<text class="radar-label" x="${x.toFixed(1)}" y="${(y + 4).toFixed(1)}" text-anchor="${anchor}">${esc(tagLabel(d.tag))}</text>`;
    })
    .join('');
  return `<svg class="radar-svg" viewBox="0 0 260 245" role="img" aria-label="技能维度雷达图">${rings}${axes}<polygon class="radar-area" points="${poly}"/>${dots}${labels}</svg>`;
}

export function trendChartSvg(points) {
  if (!points || !points.length) return '';
  const w = 380, h = 155, padL = 32, padR = 16, padT = 18, padB = 26;
  const innerW = w - padL - padR, innerH = h - padT - padB;
  const coords = points.map((p, i) => {
    const x = points.length === 1 ? padL + innerW / 2 : padL + (innerW * i) / (points.length - 1);
    const y = padT + innerH - (Math.max(0, Math.min(100, p.score)) / 100) * innerH;
    return { x, y, ...p };
  });
  const grid = [0, 50, 100]
    .map((v) => {
      const y = padT + innerH - (v / 100) * innerH;
      return `<line class="trend-grid" x1="${padL}" y1="${y.toFixed(1)}" x2="${w - padR}" y2="${y.toFixed(1)}"/><text class="trend-axis-label" x="${padL - 6}" y="${(y + 3).toFixed(1)}" text-anchor="end">${v}</text>`;
    })
    .join('');
  const line = coords.map((c) => `${c.x.toFixed(1)},${c.y.toFixed(1)}`).join(' ');
  const area =
    coords.length > 1
      ? `${padL},${padT + innerH} ${line} ${coords[coords.length - 1].x.toFixed(1)},${padT + innerH}`
      : '';
  const dots = coords
    .map(
      (c) =>
        `<circle class="trend-dot" cx="${c.x.toFixed(1)}" cy="${c.y.toFixed(1)}" r="4"><title>${esc(c.title)}：${c.score} 分</title></circle><text class="trend-val" x="${c.x.toFixed(1)}" y="${(c.y - 8).toFixed(1)}" text-anchor="middle">${c.score}</text><text class="trend-date" x="${c.x.toFixed(1)}" y="${h - 6}" text-anchor="middle">${esc(shortDate(c.createdAt))}</text>`,
    )
    .join('');
  return `<svg class="trend-svg" viewBox="0 0 ${w} ${h}" role="img" aria-label="近期面试得分趋势图">${grid}${area ? `<polygon class="trend-area" points="${area}"/>` : ''}${coords.length > 1 ? `<polyline class="trend-line" points="${line}"/>` : ''}${dots}</svg>`;
}

let toastTimer;
export function toast(message, error = false) {
  const el = $('#toast');
  el.textContent = message;
  el.className = `toast visible${error ? ' error' : ''}`;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.classList.remove('visible'), 4500);
}
export async function api(path, { method = 'GET', body, retry = true } = {}) {
  const headers = {};
  if (method !== 'GET') {
    if (!state.csrf) {
      const res = await fetch('/api/auth/csrf', { credentials: 'same-origin' });
      if (!res.ok) throw new Error('无法获取安全令牌，请刷新页面');
      state.csrf = await res.json();
    }
    headers[state.csrf.headerName] = state.csrf.token;
  }
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  let res;
  try {
    res = await fetch(`/api${path}`, {
      method,
      headers,
      credentials: 'same-origin',
      body: body === undefined ? undefined : JSON.stringify(body),
      signal: AbortSignal.timeout(20000),
    });
  } catch (e) {
    throw new Error(
      e.name === 'TimeoutError' ? '请求超时，可重试当前操作' : '网络连接失败，请检查服务是否运行',
    );
  }
  if (res.status === 204) return null;
  const data = await res.json().catch(() => ({ message: '服务响应格式异常' }));
  if (!res.ok) {
    if (res.status === 403 && retry && method !== 'GET') {
      state.csrf = null;
      return api(path, { method, body, retry: false });
    }
    if (res.status === 401 && !path.startsWith('/auth/')) window.dispatchEvent(new Event('auth-expired'));
    const error = new Error(data.message || '请求失败');
    error.status = res.status;
    error.code = data.code;
    throw error;
  }
  return data;
}
export async function upload(path, formData) {
  if (!state.csrf) {
    const res = await fetch('/api/auth/csrf', { credentials: 'same-origin' });
    if (!res.ok) throw new Error('无法获取安全令牌，请刷新页面');
    state.csrf = await res.json();
  }
  const res = await fetch('/api' + path, {
    method: 'POST',
    headers: { [state.csrf.headerName]: state.csrf.token },
    credentials: 'same-origin',
    body: formData,
    signal: AbortSignal.timeout(30000),
  });
  const data = await res.json().catch(() => ({ message: '服务响应格式异常' }));
  if (!res.ok) {
    if (res.status === 403) {
      state.csrf = null;
      throw new Error(data.message || '安全令牌已失效，请重试');
    }
    if (res.status === 401) window.dispatchEvent(new Event('auth-expired'));
    throw new Error(data.message || '上传失败');
  }
  return data;
}
export async function confirmAction(title, message) {
  const dialog = $('#confirm-dialog');
  $('#confirm-title').textContent = title;
  $('#confirm-description').textContent = message;
  dialog.returnValue = '';
  dialog.showModal();
  return new Promise((resolve) =>
    dialog.addEventListener('close', () => resolve(dialog.returnValue === 'confirm'), { once: true }),
  );
}
export const draftKey = (id) => `ai-meeting:draft:${state.user.id}:${id}`;
export function readDraft(id) {
  try {
    return sessionStorage.getItem(draftKey(id)) || '';
  } catch {
    return '';
  }
}
export function saveDraft(id, value) {
  try {
    sessionStorage.setItem(draftKey(id), value);
  } catch {
    /* 草稿保存不可用时仍可提交 */
  }
}
export function clearDrafts() {
  try {
    Object.keys(sessionStorage)
      .filter((k) => k.startsWith('ai-meeting:'))
      .forEach((k) => sessionStorage.removeItem(k));
  } catch {
    /* 隐私模式 */
  }
}
