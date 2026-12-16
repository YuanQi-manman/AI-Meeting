import {
  state,
  $,
  esc,
  api,
  toast,
  loading,
  busy,
  confirmAction,
  draftKey,
  saveDraft,
  clearDrafts,
  upload,
  initTheme,
  toggleTheme,
  cycleMastery,
  tags,
  diffTag,
} from './api.js';
import {
  PRESETS,
  renderAuth,
  shell,
  homePage,
  newPage,
  bankPage,
  historyPage,
  projectsPage,
} from './views.js';
import {
  ANSWER_TEMPLATES,
  renderInterview,
  reportPage,
  exportReport,
  buildReportMarkdown,
} from './interview-view.js';

initTheme();

function stopLive() {
  state.stream?.close();
  state.stream = null;
  clearInterval(state.poller);
  state.poller = null;
  clearInterval(state.timerInterval);
  state.timerInterval = null;
}

function startTimer() {
  clearInterval(state.timerInterval);
  state.timerInterval = setInterval(() => {
    const el = $('#question-timer');
    if (!el || !state.timerStartedAt) return;
    const sec = Math.max(0, Math.floor((Date.now() - state.timerStartedAt) / 1000));
    el.textContent = `${String(Math.floor(sec / 60)).padStart(2, '0')}:${String(sec % 60).padStart(2, '0')}`;
  }, 1000);
}

async function loadInterview(id, force = false) {
  const version = state.version,
    d = await api(`/interviews/${encodeURIComponent(id)}`);
  if (version !== state.version || !location.hash.startsWith('#/interview/')) return;
  state.detail = d;
  if (d.status === 'COMPLETED') {
    location.hash = `#/report/${id}`;
    return d;
  }
  const signature = `${d.id}:${d.status}:${d.updatedAt}:${d.currentQuestionId}`;
  if (force || signature !== state.signature) {
    state.signature = signature;
    state.streamJob = null;
    renderInterview(d);
    if (d.status === 'ACTIVE' && d.currentQuestionId) startTimer();
  }
  return d;
}

async function interviewPage(id, version) {
  const d = await loadInterview(id, true);
  if (
    !d ||
    version !== state.version ||
    !location.hash.startsWith(`#/interview/${id}`) ||
    !state.user ||
    ['COMPLETED', 'CANCELLED'].includes(d.status)
  )
    return;
  const source = new EventSource(
    `/api/interviews/${encodeURIComponent(id)}/events?after=${d.lastEventId || 0}`,
  );
  state.stream = source;
  const connected = (text) => {
    const el = $('#live-connection');
    if (el) el.textContent = text;
  };
  source.addEventListener('connected', () => {
    connected('实时同步已连接');
    loadInterview(id).catch(() => {});
  });
  source.addEventListener('state', (event) => {
    const { status } = JSON.parse(event.data);
    if (status === 'COMPLETED' || status === 'CANCELLED') source.close();
    loadInterview(id).catch((e) => toast(e.message, true));
  });
  source.addEventListener('progress', (event) => {
    const data = JSON.parse(event.data),
      el = $('#live-progress');
    if (el) el.textContent = data.message;
    if (state.streamJob !== data.jobId) {
      state.streamJob = data.jobId;
      const preview = $('#stream-preview');
      if (preview) preview.textContent = '';
    }
  });
  source.addEventListener('token', (event) => {
    const data = JSON.parse(event.data),
      el = $('#stream-preview');
    if (el) {
      if (state.streamJob !== data.jobId) {
        el.textContent = '';
        state.streamJob = data.jobId;
      }
      el.textContent += data.text;
    }
  });
  source.onerror = () => connected('连接重试中 · 定时同步继续');
  state.poller = setInterval(() => {
    loadInterview(id).catch(() => connected('网络暂时不可用，正在重试'));
  }, 5000);
}

async function route() {
  if (!state.user) {
    renderAuth();
    return;
  }
  stopLive();
  const version = ++state.version;
  state.signature = '';
  const [path] = location.hash.slice(2).split('?'),
    [page, id] = (path || 'home').split('/');
  const title =
    {
      home: '练习概览',
      new: '开始面试',
      bank: '面试题库',
      history: '面试记录',
      projects: '我的项目',
      interview: '面试工作台',
      report: '面试报告',
    }[page] || '练习概览';
  shell(page === 'interview' || page === 'report' ? 'history' : page, title);
  $('#page-content').innerHTML = loading();
  try {
    if (page === 'new') await newPage(version);
    else if (page === 'bank') await bankPage(version);
    else if (page === 'history') await historyPage(version);
    else if (page === 'projects') await projectsPage(version);
    else if (page === 'interview' && id) await interviewPage(id, version);
    else if (page === 'report' && id) await reportPage(id, version);
    else await homePage(version);
    if (version === state.version) $('.page-title')?.focus({ preventScroll: true });
  } catch (error) {
    if (version !== state.version || !state.user) return;
    $('#page-content').innerHTML =
      `<div class="error-page"><h1>暂时没能载入内容</h1><p>${esc(error.message)}</p><button class="button" data-action="reload">重新加载</button> <a class="button secondary" href="#/home">回到概览</a></div>`;
  }
}

function updateResumeDetection(text) {
  const box = $('#resume-detected');
  if (!box || !state.meta?.tags) return;
  const lower = (text || '').toLowerCase();
  if (!lower.trim()) {
    box.innerHTML = '';
    return;
  }
  const matched = state.meta.tags.filter((t) =>
    (t.keywords || []).some((k) => lower.includes(k.toLowerCase())),
  );
  box.innerHTML = matched.length
    ? `<span class="field-note no-margin">已从简历识别方向：</span>${matched.map((t) => `<span class="tag detected-tag">${esc(t.label)}</span>`).join('')}`
    : '';
}

function openPracticeDialog(questionId) {
  const q = state.bankItems.find((item) => item.id === questionId);
  if (!q) return;
  const dialog = $('#practice-dialog');
  $('#practice-tags').innerHTML = tags([q.tag]) + diffTag(q.difficulty);
  $('#practice-title').textContent = q.title;
  $('#practice-text').textContent = q.text;
  $('#practice-notes').value = '';
  $('#practice-rubric-details').open = false;
  $('#practice-rubric-list').innerHTML = q.rubric
    .map(
      (r) =>
        `<li><div><strong>${esc(r.point)}</strong><div class="kw-list">${(r.keywords || []).map((k) => `<span class="kw">${esc(k)}</span>`).join('')}</div></div><span>${r.weight} 分</span></li>`,
    )
    .join('');
  $('#practice-start-link').href = `#/new?tag=${encodeURIComponent(q.tag)}`;
  dialog.showModal();
}

async function createInterview(body) {
  const key = `ai-meeting:create:${state.user.id}`;
  // 只缓存表单摘要和请求编号，避免在浏览器存储中保留简历原文。
  const bytes = new TextEncoder().encode(JSON.stringify(body));
  const digest = await crypto.subtle.digest('SHA-256', bytes);
  const fingerprint = Array.from(new Uint8Array(digest)).join('.');
  let pending = state.pendingCreation;
  try {
    pending = JSON.parse(sessionStorage.getItem(key)) ?? pending;
  } catch {
    // 存储不可用时仍可在当前页面重试。
  }
  if (pending?.key !== key || pending.fingerprint !== fingerprint) {
    pending = { key, fingerprint, requestId: crypto.randomUUID() };
  }
  state.pendingCreation = pending;
  try {
    sessionStorage.setItem(key, JSON.stringify(pending));
  } catch {
    // 已在内存保留请求编号。
  }
  const result = await api('/interviews', { method: 'POST', body: { ...body, requestId: pending.requestId } });
  if (!result?.id) throw new Error('未收到面试编号，请重试当前操作');
  state.pendingCreation = null;
  try {
    sessionStorage.removeItem(key);
  } catch {
    // 存储不可用。
  }
  return result;
}

document.addEventListener('submit', async (event) => {
  const form = event.target;
  if (!['auth-form', 'new-form', 'answer-form', 'bank-filter', 'history-filter', 'project-form'].includes(form.id))
    return;
  event.preventDefault();
  if (form.dataset.submitting) return;
  form.dataset.submitting = 'true';
  const button = $('button[type=submit]', form),
    original = button.innerHTML;
  button.disabled = true;
  button.textContent = '正在处理…';
  try {
    const fields = new FormData(form);
    if (form.id === 'auth-form') {
      $('#auth-error').textContent = '';
      state.user = await api(`/auth/${state.authTab}`, { method: 'POST', body: Object.fromEntries(fields) });
      state.csrf = null;
      await route();
    } else if (form.id === 'new-form') {
      $('#new-error').textContent = '';
      const body = {
        title: fields.get('title'),
        tags: fields.getAll('tags'),
        difficulty: fields.get('difficulty'),
        questionCount: Number(fields.get('questionCount')),
        followUps: fields.has('followUps'),
        resume: fields.get('resume'),
        consentToAi: fields.has('consentToAi'),
        projectId: fields.get('projectId') || $('#project-id')?.value || null,
      };
      const d = await createInterview(body);
      location.hash = `#/interview/${d.id}`;
    } else if (form.id === 'project-form') {
      $('#project-error').textContent = '';
      const file = fields.get('file');
      if (!file || !file.size) throw new Error('请选择 ZIP 项目文件');
      await upload('/projects', fields);
      toast('项目已导入，可在开始面试时绑定使用');
      await projectsPage(state.version);
    } else if (form.id === 'answer-form') {
      $('#answer-error').textContent = '';
      const answer = fields.get('answer').trim();
      if (!answer) throw new Error('请先写下你的回答');
      const questionId = form.dataset.questionId,
        key = `ai-meeting:pending:${state.user.id}:${questionId}`;
      let pending = state.pendingAnswer;
      if (!pending)
        try {
          pending = JSON.parse(sessionStorage.getItem(key));
        } catch {
          /* 创建新提交 */
        }
      if (!pending || pending.questionId !== questionId || pending.answer !== answer)
        pending = { questionId, answer, requestId: crypto.randomUUID() };
      state.pendingAnswer = pending;
      try {
        sessionStorage.setItem(key, JSON.stringify(pending));
      } catch {
        /* 仍可在当前页面重试 */
      }
      const id = state.detail.id;
      await api(`/interviews/${id}/answers`, { method: 'POST', body: pending });
      state.pendingAnswer = null;
      try {
        sessionStorage.removeItem(draftKey(questionId));
        sessionStorage.removeItem(key);
      } catch {
        /* 隐私模式 */
      }
      await loadInterview(id, true);
    } else if (form.id === 'history-filter') {
      state.historyFilter = Object.fromEntries(fields);
      await historyPage(state.version, 0);
    } else {
      state.bankFilter = Object.fromEntries(fields);
      await bankPage(state.version, 0);
    }
  } catch (error) {
    const selector = {
        'auth-form': '#auth-error',
        'new-form': '#new-error',
        'answer-form': '#answer-error',
        'project-form': '#project-error',
      }[form.id],
      el = selector ? $(selector) : null;
    if (el) el.textContent = error.message;
    else toast(error.message, true);
  } finally {
    delete form.dataset.submitting;
    if (button.isConnected) {
      button.disabled = false;
      button.innerHTML = original;
    }
  }
});

let bankSearchTimer;
document.addEventListener('input', (event) => {
  if (event.target.id === 'answer') {
    saveDraft(event.target.closest('form').dataset.questionId, event.target.value);
    $('#answer-count').textContent = event.target.value.length;
    $('#draft-status').textContent = '草稿已自动保存在当前标签页 · Ctrl+Enter 提交';
  } else if (event.target.id === 'resume') {
    updateResumeDetection(event.target.value);
  } else if (event.target.closest('#bank-filter') && event.target.name === 'q') {
    clearTimeout(bankSearchTimer);
    bankSearchTimer = setTimeout(() => {
      const form = $('#bank-filter');
      if (!form) return;
      state.bankFilter = Object.fromEntries(new FormData(form));
      bankPage(state.version, 0).catch(() => {});
    }, 320);
  }
});

document.addEventListener('change', (event) => {
  if (event.target.id === 'project-file') {
    const file = event.target.files?.[0];
    const label = $('#project-file-label');
    if (label) {
      label.textContent = file
        ? `已选择：${file.name} (${(file.size / 1024).toFixed(1)} KB)`
        : '点击选择或拖拽 ZIP 文件到此处';
    }
  }
});

document.addEventListener('dragover', (event) => {
  const dz = event.target.closest('#project-dropzone');
  if (!dz) return;
  event.preventDefault();
  dz.classList.add('dragover');
});
document.addEventListener('dragleave', (event) => {
  const dz = event.target.closest('#project-dropzone');
  if (!dz) return;
  dz.classList.remove('dragover');
});
document.addEventListener('drop', (event) => {
  const dz = event.target.closest('#project-dropzone');
  if (!dz) return;
  event.preventDefault();
  dz.classList.remove('dragover');
  const file = event.dataTransfer?.files?.[0];
  const input = $('#project-file');
  if (file && input) {
    const dt = new DataTransfer();
    dt.items.add(file);
    input.files = dt.files;
    input.dispatchEvent(new Event('change', { bubbles: true }));
  }
});

document.addEventListener('keydown', (event) => {
  if ((event.ctrlKey || event.metaKey) && event.key === 'Enter' && $('#answer-form')) {
    event.preventDefault();
    $('#answer-form').requestSubmit();
  }
});

document.addEventListener('click', async (event) => {
  const button = event.target.closest('[data-action]');
  if (!button || button.disabled) return;
  const action = button.dataset.action;
  if (action === 'toggle-theme') {
    toggleTheme();
    return;
  }
  if (action === 'auth-tab') {
    state.authTab = button.dataset.tab;
    renderAuth();
    return;
  }
  if (action === 'close-practice') {
    $('#practice-dialog')?.close();
    return;
  }
  if (action === 'practice-question') {
    openPracticeDialog(button.dataset.questionId);
    return;
  }
  if (action === 'apply-preset') {
    const preset = PRESETS.find((p) => p.id === button.dataset.preset);
    if (!preset) return;
    const titleEl = $('#interview-title');
    if (titleEl) titleEl.value = preset.title;
    document.querySelectorAll('#new-form input[name="tags"]').forEach((el) => {
      el.checked = preset.tags.includes(el.value);
    });
    document.querySelectorAll('#new-form input[name="difficulty"]').forEach((el) => {
      el.checked = el.value === preset.difficulty;
    });
    const countEl = $('#question-count');
    if (countEl) countEl.value = String(preset.questionCount);
    toast(`已套用「${preset.label}」模板`);
    return;
  }
  if (action === 'select-core-tags') {
    const core = new Set(['java', 'concurrency', 'spring', 'mysql']);
    document.querySelectorAll('#new-form input[name="tags"]').forEach((el) => {
      el.checked = core.has(el.value);
    });
    return;
  }
  if (action === 'clear-tags') {
    document.querySelectorAll('#new-form input[name="tags"]').forEach((el) => {
      el.checked = false;
    });
    return;
  }
  if (action === 'insert-template') {
    const tpl = ANSWER_TEMPLATES[button.dataset.template];
    const textarea = $('#answer');
    if (!tpl || !textarea) return;
    const prefix = textarea.value.trim() ? textarea.value + '\n\n' : '';
    textarea.value = prefix + tpl;
    textarea.focus();
    textarea.dispatchEvent(new Event('input', { bubbles: true }));
    return;
  }
  if (action === 'toggle-all-criteria') {
    const list = Array.from(document.querySelectorAll('.criteria-details'));
    const shouldOpen = list.some((d) => !d.open);
    list.forEach((d) => (d.open = shouldOpen));
    return;
  }
  if (action === 'print-report') {
    document.querySelectorAll('.criteria-details').forEach((d) => (d.open = true));
    window.print();
    return;
  }
  if (action === 'copy-md') {
    if (!state.report) return;
    try {
      await navigator.clipboard.writeText(buildReportMarkdown(state.report));
      toast('Markdown 复盘内容已复制到剪贴板');
    } catch {
      toast('复制失败，请使用导出 Markdown 按钮', true);
    }
    return;
  }
  try {
    if (action === 'logout') {
      await api('/auth/logout', { method: 'POST' });
      clearDrafts();
      state.user = null;
      state.csrf = null;
      state.detail = null;
      state.report = null;
      state.pendingCreation = null;
      state.pendingAnswer = null;
      state.version++;
      stopLive();
      location.hash = '#/home';
      renderAuth();
    } else if (action === 'reload') await route();
    else if (action === 'bank-tag-pill') {
      state.bankFilter = { ...state.bankFilter, tag: button.dataset.tag || '' };
      await bankPage(state.version, 0);
    } else if (action === 'toggle-mastery') {
      const next = cycleMastery(button.dataset.questionId);
      const label = next === 'mastered' ? '已掌握' : next === 'review' ? '待复习' : '已取消标记';
      toast(`题目状态：${label}`);
      const card = button.closest('.question-card');
      if (card) {
        card.className = `question-card mastery-${next || 'none'}`;
        button.className = `mastery-btn ${next}`;
        button.lastChild.textContent =
          ' ' + (next === 'mastered' ? '已掌握' : next === 'review' ? '待复习' : '标记状态');
      }
    } else if (action === 'view-project-files') {
      const pid = button.dataset.projectId;
      const box = $(`#project-files-${CSS.escape(pid)}`);
      if (!box) return;
      if (!box.hidden) {
        box.hidden = true;
        return;
      }
      box.hidden = false;
      box.innerHTML = '<p class="field-note">正在读取已索引文件清单…</p>';
      const detail = await api(`/projects/${encodeURIComponent(pid)}`);
      box.innerHTML = `<div class="file-list-head">已纳入 AI 上下文的文件（共 ${detail.files.length} 个）</div><ul class="file-tree">${detail.files
        .map(
          (f) =>
            `<li><code>${esc(f.path)}</code><span>${f.charCount.toLocaleString()} 字符</span></li>`,
        )
        .join('')}</ul>`;
    } else if (action === 'delete-project') {
      if (
        !(await confirmAction(
          '删除这个项目？',
          '已创建的面试会保留项目快照，删除后不能再用此项目创建新的面试。',
        ))
      )
        return;
      await api('/projects/' + encodeURIComponent(button.dataset.projectId), { method: 'DELETE' });
      toast('项目已删除');
      await projectsPage(state.version);
    } else if (action === 'reload-app') location.reload();
    else if (action === 'bank-page') await bankPage(state.version, Number(button.dataset.page));
    else if (action === 'history-page') await historyPage(state.version, Number(button.dataset.page));
    else if (['finish', 'cancel', 'retry'].includes(action)) {
      const id = state.detail.id;
      if (
        action === 'finish' &&
        !(await confirmAction(
          '结束并生成报告？',
          '只统计已完成评分的问题。尚未提交的草稿不会计入报告，结束后不能继续作答。',
        ))
      )
        return;
      if (
        action === 'cancel' &&
        !(await confirmAction(
          '取消本次面试？',
          '当前面试将停止推进，已提交的回答仍会保留。创建消耗的额度不会返还。',
        ))
      )
        return;
      button.disabled = true;
      await api(`/interviews/${id}/${action}`, { method: 'POST' });
      await loadInterview(id, true);
    } else if (action.startsWith('export-')) {
      exportReport(action === 'export-json' ? 'json' : 'md');
      toast('报告已导出');
    }
  } catch (error) {
    toast(error.message, true);
  } finally {
    if (button.isConnected) button.disabled = false;
  }
});

window.addEventListener('hashchange', route);
window.addEventListener('beforeunload', stopLive);
window.addEventListener('auth-expired', () => {
  state.user = null;
  state.csrf = null;
  state.pendingAnswer = null;
  state.pendingCreation = null;
  state.version++;
  clearDrafts();
  stopLive();
  renderAuth();
});

async function boot() {
  try {
    state.meta = await api('/meta');
    try {
      state.user = await api('/auth/me');
    } catch (error) {
      if (error.status !== 401) throw error;
    }
    await route();
  } catch (error) {
    $('#app').innerHTML =
      `<div class="error-page"><h1>暂时无法连接面试服务</h1><p>${esc(error.message)}</p><button class="button" data-action="reload-app">重新连接</button></div>`;
  }
}
boot();
