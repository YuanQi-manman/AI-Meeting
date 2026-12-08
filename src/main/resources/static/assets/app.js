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
} from './api.js';
import { renderAuth, shell, homePage, newPage, bankPage, historyPage, projectsPage } from './views.js';
import { renderInterview, reportPage, exportReport } from './interview-view.js';
function stopLive() {
  state.stream?.close();
  state.stream = null;
  clearInterval(state.poller);
  state.poller = null;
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
    d.status === 'COMPLETED'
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
  source.addEventListener('state', () => {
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
document.addEventListener('submit', async (event) => {
  const form = event.target;
  if (!['auth-form', 'new-form', 'answer-form', 'bank-filter', 'project-form'].includes(form.id)) return;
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
        projectId: $('#project-id')?.value || null,
      };
      const d = await api('/interviews', { method: 'POST', body });
      location.hash = `#/interview/${d.id}`;
    } else if (form.id === 'project-form') {
      $('#project-error').textContent = '';
      const file = fields.get('file');
      if (!file || !file.size) throw new Error('请选择 ZIP 项目文件');
      await upload('/projects', fields);
      toast('项目已导入');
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
    } else {
      state.bankFilter = Object.fromEntries(fields);
      await bankPage(state.version, 0);
    }
  } catch (error) {
    const selector = { 'auth-form': '#auth-error', 'new-form': '#new-error', 'answer-form': '#answer-error' }[
        form.id
      ],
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
document.addEventListener('input', (event) => {
  if (event.target.id === 'answer') {
    saveDraft(event.target.closest('form').dataset.questionId, event.target.value);
    $('#answer-count').textContent = event.target.value.length;
    $('#draft-status').textContent = '草稿已保存在当前标签页';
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
  if (action === 'auth-tab') {
    state.authTab = button.dataset.tab;
    renderAuth();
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
      state.pendingAnswer = null;
      state.version++;
      stopLive();
      location.hash = '#/home';
      renderAuth();
    } else if (action === 'reload') await route();
    else if (action === 'delete-project') {
      if (!(await confirmAction('删除这个项目？', '已创建的面试会保留项目快照，删除后不能再用此项目创建新的面试。'))) return;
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
