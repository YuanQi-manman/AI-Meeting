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
  statusHtml,
  heading,
  footer,
  busy,
  terminal,
  readDraft,
  radarChartSvg,
} from './api.js';

export const ANSWER_TEMPLATES = {
  principle: '【核心原理】\n\n【适用场景】\n\n【项目实践/例子】\n\n【边界条件与取舍】\n',
  troubleshoot: '【现象与影响】\n\n【排查步骤与工具】\n\n【根因分析】\n\n【修复方案与长效预防】\n',
  compare: '【核心差异对比】\n\n【各自优势与代价】\n\n【业务选型建议】\n',
};

function formatElapsed(ms) {
  const sec = Math.max(0, Math.floor(ms / 1000));
  const m = String(Math.floor(sec / 60)).padStart(2, '0');
  const s = String(sec % 60).padStart(2, '0');
  return `${m}:${s}`;
}

export function renderInterview(d) {
  const current = d.questions.find((q) => q.id === d.currentQuestionId),
    completed = d.questions.filter((q) => q.kind === 'MAIN' && q.evaluation).length,
    answered = d.questions.filter((q) => q.evaluation);
  if (current && state.timerQuestionId !== current.id) {
    state.timerQuestionId = current.id;
    state.timerStartedAt = Date.now();
  }
  let main;
  if (d.status === 'ACTIVE' && current) {
    const draft = readDraft(current.id);
    main = `<section class="panel">
      <div class="question-topline">
        <div class="topline-tags">
          ${tags([current.tag])}
          ${diffTag(current.difficulty)}
          ${current.kind === 'FOLLOW_UP' ? '<span class="tag followup-tag">针对追问</span>' : ''}
          ${current.sourcePath ? `<span class="tag source-tag">${icon('code')} ${esc(current.sourcePath)}</span>` : ''}
        </div>
        <div class="topline-meta">
          <span class="timer-pill" title="本题已用思考作答时间">${icon('clock')} <span id="question-timer">${formatElapsed(Date.now() - state.timerStartedAt)}</span></span>
          <span class="question-label">第 ${current.mainNumber} 组 / ${d.questionCount} 组</span>
        </div>
      </div>
      <h2 class="question-text">${esc(current.text)}</h2>
      ${current.kind === 'FOLLOW_UP' ? '<div class="notice info">这道追问来自上一题回答中的待补充要点，请重点说明实现细节、边界或具体案例。</div>' : ''}
      <form id="answer-form" data-question-id="${current.id}">
        <div class="answer-area">
          <div class="answer-head-row">
            <label for="answer" class="form-label no-margin">你的回答</label>
            <div class="template-chips" aria-label="快捷回答框架">
              <span class="field-note no-margin">结构模板：</span>
              <button type="button" class="chip-btn" data-action="insert-template" data-template="principle">原理-场景-边界</button>
              <button type="button" class="chip-btn" data-action="insert-template" data-template="troubleshoot">排障四步法</button>
              <button type="button" class="chip-btn" data-action="insert-template" data-template="compare">对比选型</button>
            </div>
          </div>
          <textarea id="answer" name="answer" required maxlength="8000" placeholder="试着按照“核心原理 → 使用场景 → 项目例子 → 适用边界”展开。暂时不清楚的地方，也可以如实说明。">${esc(draft)}</textarea>
          <div class="answer-toolbar">
            <span id="draft-status">草稿自动保存在当前标签页 · 快捷键 Ctrl+Enter 提交</span>
            <span><span id="answer-count">${draft.length}</span> / 8000</span>
          </div>
        </div>
        <div id="answer-error" class="inline-error" role="alert"></div>
        <div class="answer-actions">
          ${answered.length ? '<button class="button secondary" type="button" data-action="finish">提前结束并生成报告</button>' : ''}
          <button class="button" type="submit">提交回答 ${icon('arrow')}</button>
        </div>
      </form>
    </section>`;
  } else if (busy(d.status)) {
    const step = d.status === 'PREPARING' ? 1 : d.status === 'EVALUATING' ? 2 : 3;
    main = `<section class="panel processing">
      <div class="loader"></div>
      <h2>${d.status === 'PREPARING' ? '正在准备你的面试问题' : d.status === 'EVALUATING' ? '正在认真阅读并核验你的回答' : '正在整理本次面试的复盘报告'}</h2>
      <p id="live-progress">${d.status === 'PREPARING' ? '结合技能标签、简历与项目文件准备有评分依据的问题。' : d.status === 'EVALUATING' ? '对照评分要点逐项核验原文引用，并判断是否需要追问。' : '汇总各维度得分、原文证据与下一步可执行学习计划。'}</p>
      <div class="stage-steps" aria-hidden="true">
        <span class="${step >= 1 ? 'active' : ''}">1. 检索上下文</span>
        <span class="${step >= 2 ? 'active' : ''}">2. 评分与证据校验</span>
        <span class="${step >= 3 ? 'active' : ''}">3. 生成结构化复盘</span>
      </div>
      <div class="stream-preview" id="stream-preview" aria-live="polite"></div>
      <p class="disclaimer">可以随时离开本页，后端异步任务队列会持续推进，稍后从面试记录进入即可。</p>
    </section>`;
  } else if (d.status.includes('FAILED')) {
    main = `<section class="panel"><h2 class="section-title">这一步没有完成，已安全保存当前进度</h2><div class="notice error">${esc(d.error)}</div><div class="row-actions">${d.canRetry ? '<button class="button" data-action="retry">重试当前步骤</button>' : '<span class="field-note">已达到处理次数上限，可取消后重新开始。</span>'}<a class="button secondary" href="#/history">返回记录</a></div></section>`;
  } else {
    main = `<section class="panel empty">${icon('file')}<strong>这场面试已${d.status === 'COMPLETED' ? '完成' : '取消'}</strong>已提交的回答保留在下方。<br><a class="button small" href="#/${d.status === 'COMPLETED' ? 'report/' + d.id : 'new'}">${d.status === 'COMPLETED' ? '查看反馈报告' : '开始新面试'} ${icon('arrow')}</a></section>`;
  }
  const past = d.questions
    .filter((q) => q.answer)
    .map(
      (q) =>
        `<details class="panel past-card">
          <summary class="section-title">
            <span>第 ${q.mainNumber} 组${q.kind === 'FOLLOW_UP' ? ' · 追问' : ''} · ${esc(tagLabel(q.tag))}</span>
            ${q.evaluation ? `<span class="score-pill tier-${scoreTier(q.evaluation.score)}">${q.evaluation.score} 分</span>` : '<span class="status-pill pending">已提交</span>'}
          </summary>
          ${q.sourcePath ? `<div class="mt-10"><span class="tag source-tag">${icon('code')} ${esc(q.sourcePath)}</span></div>` : ''}
          <p class="field-note">${esc(q.text)}</p>
          <div class="past-answer">${esc(q.answer)}</div>
          ${
            q.evaluation
              ? `<div class="past-eval"><p class="past-eval-summary">${esc(q.evaluation.summary)}</p><div class="past-eval-chips">${q.rubric
                  .map((r) => {
                    const c = q.evaluation.criteria.find((x) => x.rubricId === r.id);
                    const sc = c?.score ?? 0;
                    const cls = sc >= r.weight ? 'full' : sc > 0 ? 'partial' : 'miss';
                    return `<span class="eval-chip ${cls}">${esc(r.point)} · ${sc}/${r.weight}</span>`;
                  })
                  .join('')}</div></div>`
              : ''
          }
        </details>`,
    )
    .join('');
  $('#page-content').innerHTML =
    heading(
      'ONE QUESTION. ONE STEP FORWARD.',
      esc(d.title),
      d.projectName
        ? `本场围绕项目「${esc(d.projectName)}」提问；请结合真实文件与实现取舍作答。`
        : '专注于当前这一个问题，给出你真实、有条理的理解。',
      `<div class="live-state"><span class="pulse ${busy(d.status) ? 'busy' : ''}"></span><span id="live-connection">实时进度同步中</span></div>`,
    ) +
    `<div class="workspace">
      <aside class="session-side">
        <section class="panel">
          <div class="section-heading"><h2 class="section-title">本次面试</h2>${statusHtml(d.status)}</div>
          <p class="field-note">${completed} / ${d.questionCount} 道主问题已评分</p>
          <progress class="session-progress" value="${completed}" max="${d.questionCount}" aria-label="主问题完成进度"></progress>
          <ol class="question-nav">${d.questions
            .map(
              (q) =>
                `<li class="${q.id === d.currentQuestionId ? 'active' : q.evaluation ? 'done' : ''}"><span class="q-dot">${q.evaluation ? '✓' : q.kind === 'FOLLOW_UP' ? '+' : q.mainNumber}</span><div><div class="q-nav-title">${esc(tagLabel(q.tag))}${q.kind === 'FOLLOW_UP' ? ' · 追问' : ''}</div><div class="q-nav-subtitle">${q.evaluation ? `已评分 · ${q.evaluation.score} 分` : q.answer ? '评估中' : q.id === d.currentQuestionId ? '当前问题' : '待作答'}</div></div></li>`,
            )
            .join('')}</ol>
          <div class="tip">${d.aiMode === 'demo' ? '规则演示模式，仅用于体验流程。' : '真实 AI 模式，请勿输入敏感信息。'}${d.projectName ? `<br>关联项目：${esc(d.projectName)}` : ''}<br>本场评分口径已固定。</div>
          ${!terminal(d.status) ? '<button class="button ghost small mt-20 danger-text" data-action="cancel">取消本次面试</button>' : ''}
        </section>
      </aside>
      <div class="session-main">${main}${past}</div>
    </div>` +
    footer();
}

export async function reportPage(id, version) {
  const r = await api(`/interviews/${encodeURIComponent(id)}/report`);
  if (version !== state.version) return;
  state.report = r;
  const circle = 2 * Math.PI * 58;
  const radar = radarChartSvg(r.dimensions);
  $('#page-content').innerHTML =
    heading(
      'GROWTH BEGINS WITH A GOOD REVIEW',
      '看清这一次，走好下一步。',
      `${esc(r.title)} · ${date(r.generatedAt)} · ${r.questions.length} 次已评分回答${r.projectName ? ` · 项目「${esc(r.projectName)}」` : ''}`,
      `<div class="report-actions">
        <button class="button secondary small" data-action="copy-md">${icon('copy')} 复制复盘</button>
        <button class="button secondary small" data-action="export-md">${icon('download')} Markdown</button>
        <button class="button secondary small" data-action="export-json">JSON</button>
        <button class="button secondary small" data-action="print-report">${icon('printer')} 打印 / PDF</button>
      </div>`,
    ) +
    `<div class="notice ${r.source === 'demo' ? '' : 'info'}">${r.source === 'demo' ? '规则演示报告：只按关键词覆盖评分，不能判断否定、逻辑正确性和理解深度，请勿用于招聘或能力判断。' : 'AI 反馈供学习参考。程序已严格核验每项引文逐字来自你的回答，仍请结合原回答人工复核。'}</div>
    <section class="report-hero">
      <div class="score-ring">
        <svg viewBox="0 0 140 140" aria-hidden="true">
          <circle class="ring-bg" cx="70" cy="70" r="58" fill="none" stroke-width="7"/>
          <circle class="ring-fg" cx="70" cy="70" r="58" fill="none" stroke-width="7" stroke-linecap="round" stroke-dasharray="${(circle * r.overallScore) / 100} ${circle}"/>
        </svg>
        <div class="score-number">${r.overallScore}<small>${r.source === 'demo' ? '规则演示得分 / 100' : '综合练习得分 / 100'}</small></div>
      </div>
      <div>
        <div class="eyebrow">YOUR INTERVIEW REVIEW</div>
        <h2>${r.source === 'demo' ? '先看证据，再理解分数。' : '带着具体反馈，继续向前。'}</h2>
        <p>${esc(r.summary)}</p>
      </div>
    </section>
    <div class="report-grid">
      <section class="panel">
        <h2 class="section-title">技能维度表现</h2>
        ${radar ? `<div class="radar-wrap">${radar}</div>` : ''}
        ${r.dimensions
          .map(
            (d) =>
              `<div class="dimension"><div class="dimension-label"><span>${esc(tagLabel(d.tag))} · ${d.questionCount} 组主问题</span><strong>${d.score} / 100</strong></div><progress value="${d.score}" max="100" aria-label="${esc(tagLabel(d.tag))}得分 ${d.score}"></progress></div>`,
          )
          .join('')}
        <div class="tip">${esc(r.scoringRule)}</div>
      </section>
      <section class="panel">
        <h2 class="section-title">值得保留的亮点</h2>
        <ul class="feedback-list">${r.strengths.map((s) => `<li>${esc(s)}</li>`).join('')}</ul>
        <h2 class="section-title">下一次，可以更好</h2>
        <ul class="feedback-list no-margin">${r.improvements.map((s) => `<li>${esc(s)}</li>`).join('')}</ul>
      </section>
    </div>
    <section class="panel">
      <div class="section-heading"><div><h2 class="section-title">把反馈，变成可以执行的下一步</h2><p>从一个小行动开始，逐个补齐薄弱点。</p></div>${icon('target')}</div>
      <div class="study-list">${r.studyPlan
        .map(
          (t, i) =>
            `<div class="study-item priority-${esc(t.priority)}"><h3><span>${String(i + 1).padStart(2, '0')} · ${esc(t.topic)}</span><span class="tag priority-tag-${esc(t.priority)}">${{ HIGH: '优先练习', MEDIUM: '逐步掌握', LOW: '拓展了解' }[t.priority] || '学习任务'}</span></h3><p>${esc(t.action)}</p></div>`,
        )
        .join('')}</div>
    </section>
    <div class="section-heading mt-20">
      <div><h2 class="section-title">回到具体的回答<span class="count-badge">${r.questions.length}</span></h2><p>逐项核对评分要点，以及支撑得分的原文证据。</p></div>
      <button type="button" class="button ghost small" data-action="toggle-all-criteria">全部展开 / 收起</button>
    </div>
    ${r.questions
      .map(
        (q, i) =>
          `<article class="report-question">
            <div class="section-heading">
              <div class="topline-tags">
                ${tags([q.tag])}
                <span class="tag">第 ${q.mainNumber} 组${q.kind === 'FOLLOW_UP' ? ' · 追问' : ''}</span>
                ${q.sourcePath ? `<span class="tag source-tag">${icon('code')} ${esc(q.sourcePath)}</span>` : ''}
              </div>
              <strong class="score-small tier-${scoreTier(q.evaluation.score)}">${q.evaluation.score}<span class="field-note"> / 100</span></strong>
            </div>
            <h3>${esc(q.text)}</h3>
            <div class="answer-quote">${esc(q.answer)}</div>
            <p class="field-note">${esc(q.evaluation.summary)}</p>
            <details class="criteria-details" ${i === 0 ? 'open' : ''}>
              <summary>核对评分要点与原文引用</summary>
              ${q.rubric
                .map((rule) => {
                  const c = q.evaluation.criteria.find((x) => x.rubricId === rule.id);
                  const sc = c?.score ?? 0;
                  const stateCls = sc >= rule.weight ? 'full' : sc > 0 ? 'partial' : 'miss';
                  return `<section class="criterion criterion-${stateCls}">
                    <div class="criterion-title"><span>${esc(rule.point)}</span><span class="criterion-score">${sc} / ${rule.weight}</span></div>
                    <p>${esc(c?.comment || '未覆盖此要点')}</p>
                    ${c?.evidence ? `<blockquote>${esc(c.evidence)}</blockquote>` : '<p class="muted-small">本项没有可引用的正向得分依据。</p>'}
                  </section>`;
                })
                .join('')}
            </details>
            ${q.evaluation.warnings.map((w) => `<p class="disclaimer">${esc(w)}</p>`).join('')}
          </article>`,
      )
      .join('')}
    <div class="answer-actions print-hide"><a class="button secondary" href="#/history">回看所有记录</a><a class="button" href="#/new">带着收获，再练一次 ${icon('arrow')}</a></div>` +
    footer();
}

export function buildReportMarkdown(r) {
  const nl = String.fromCharCode(10);
  return [
    `# ${r.title}`,
    '',
    `模式：${r.source === 'demo' ? '规则演示（不代表真实能力）' : '真实 AI，需复核'} | 得分：${r.overallScore}/100${r.projectName ? ` | 项目：${r.projectName}` : ''}`,
    '',
    r.summary,
    '',
    '## 计分口径',
    r.scoringRule,
    '',
    '## 学习计划',
    ...r.studyPlan.flatMap((t) => [`### [${t.priority}] ${t.topic}`, t.action, '']),
    '## 逐题回答与证据',
    ...r.questions.flatMap((q) => [
      `### 第 ${q.mainNumber} 组${q.kind === 'FOLLOW_UP' ? '追问' : ''} · ${q.evaluation.score}/100${q.sourcePath ? ` · \`${q.sourcePath}\`` : ''}`,
      q.text,
      '',
      '**用户回答**',
      ...q.answer.split(nl).map((line) => '> ' + line),
      '',
      ...q.rubric.flatMap((rule) => {
        const c = q.evaluation.criteria.find((x) => x.rubricId === rule.id);
        return [
          `- ${rule.point}：${c?.score ?? 0}/${rule.weight}；${c?.comment || ''}`,
          `  原文依据：${c?.evidence || '无'}`,
        ];
      }),
      '',
      ...q.evaluation.warnings,
      '',
    ]),
  ].join(nl);
}

export function exportReport(format) {
  const r = state.report;
  if (!r) return;
  const content = format === 'json' ? JSON.stringify(r, null, 2) : buildReportMarkdown(r);
  const url = URL.createObjectURL(
    new Blob([String.fromCharCode(65279), content], {
      type: format === 'json' ? 'application/json;charset=utf-8' : 'text/markdown;charset=utf-8',
    }),
  );
  const link = document.createElement('a');
  link.href = url;
  link.download = `AI-Meeting-${r.interviewId}.${format}`;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
