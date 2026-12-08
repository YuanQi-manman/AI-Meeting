import {
  state,
  $,
  esc,
  icon,
  api,
  tags,
  tagLabel,
  date,
  difficulty,
  statusHtml,
  heading,
  footer,
  busy,
  terminal,
  readDraft,
} from './api.js';
export function renderInterview(d) {
  const current = d.questions.find((q) => q.id === d.currentQuestionId),
    completed = d.questions.filter((q) => q.kind === 'MAIN' && q.evaluation).length,
    answered = d.questions.filter((q) => q.evaluation);
  let main;
  if (d.status === 'ACTIVE' && current) {
    main = `<section class="panel"><div class="question-topline"><div>${tags([current.tag])}<span class="tag">${difficulty[current.difficulty]}</span>${current.kind === 'FOLLOW_UP' ? '<span class="tag">回答追问</span>' : ''}</div><span class="question-label">第 ${current.mainNumber} 组 / ${d.questionCount} 组</span></div><h2 class="question-text">${esc(current.text)}</h2>${current.kind === 'FOLLOW_UP' ? '<div class="notice info">这道追问来自上一段回答的待补充要点，请给出具体解释和例子。</div>' : ''}<form id="answer-form" data-question-id="${current.id}"><div class="answer-area"><label for="answer" class="form-label">你的回答</label><textarea id="answer" name="answer" required maxlength="8000" placeholder="试着按照“核心原理 → 使用场景 → 项目例子 → 适用边界”展开。暂时不清楚的地方，也可以如实说明。">${esc(readDraft(current.id))}</textarea><div class="answer-toolbar"><span id="draft-status">草稿保存在当前标签页，退出时清除</span><span><span id="answer-count">${readDraft(current.id).length}</span> / 8000</span></div></div><div id="answer-error" class="inline-error" role="alert"></div><div class="answer-actions">${answered.length ? '<button class="button secondary" type="button" data-action="finish">提前结束并生成报告</button>' : ''}<button class="button" type="submit">提交回答 ${icon('arrow')}</button></div></form></section>`;
  } else if (busy(d.status)) {
    main = `<section class="panel processing"><div class="loader"></div><h2>${d.status === 'PREPARING' ? '正在准备你的面试问题' : d.status === 'EVALUATING' ? '正在认真读你的回答' : '正在整理本次面试的复盘'}</h2><p id="live-progress">${d.status === 'PREPARING' ? '结合技能与题库，准备有评分依据的问题。' : d.status === 'EVALUATING' ? '对照评分要点，核验引用，并判断是否需要追问。' : '汇总分数、回答证据和下一步学习建议。'}</p><div class="stream-preview" id="stream-preview" aria-live="polite"></div><p class="disclaimer">可以离开本页，后台会继续处理，稍后从面试记录进入即可。</p></section>`;
  } else if (d.status.includes('FAILED')) {
    main = `<section class="panel"><h2 class="section-title">这一步没有完成，已保存当前进度</h2><div class="notice error">${esc(d.error)}</div><div class="row-actions">${d.canRetry ? '<button class="button" data-action="retry">重试当前步骤</button>' : '<span class="field-note">已达到处理次数上限，可取消后重新开始。</span>'}<a class="button secondary" href="#/history">返回记录</a></div></section>`;
  } else {
    main = `<section class="panel empty">${icon('file')}<strong>这场面试已${d.status === 'COMPLETED' ? '完成' : '取消'}</strong>已提交的回答保留在下方。<br><a class="button small" href="#/${d.status === 'COMPLETED' ? 'report/' + d.id : 'new'}">${d.status === 'COMPLETED' ? '查看反馈报告' : '开始新面试'} ${icon('arrow')}</a></section>`;
  }
  const past = d.questions
    .filter((q) => q.answer)
    .map(
      (q) =>
        `<details class="panel"><summary class="section-title">第 ${q.mainNumber} 组${q.kind === 'FOLLOW_UP' ? ' · 追问' : ''} · ${q.evaluation ? q.evaluation.score + ' 分' : '已提交'}</summary><p class="field-note">${esc(q.text)}</p><div class="past-answer">${esc(q.answer)}</div></details>`,
    )
    .join('');
  $('#page-content').innerHTML =
    heading(
      'ONE QUESTION. ONE STEP FORWARD.',
      esc(d.title),
      d.projectName ? '本场围绕项目「' + esc(d.projectName) + '」提问；请用文件中的实际实现回答。' : '专注于当前这一个问题，给出你真实的理解。',
      `<div class="live-state"><span class="pulse ${busy(d.status) ? 'busy' : ''}"></span><span id="live-connection">实时进度同步中</span></div>`,
    ) +
    `<div class="workspace"><aside class="session-side"><section class="panel"><div class="section-heading"><h2 class="section-title">本次面试</h2>${statusHtml(d.status)}</div><p class="field-note">${completed} / ${d.questionCount} 道主问题已评分</p><progress class="session-progress" value="${completed}" max="${d.questionCount}" aria-label="主问题完成进度"></progress><ol class="question-nav">${d.questions.map((q) => `<li class="${q.id === d.currentQuestionId ? 'active' : q.evaluation ? 'done' : ''}"><span class="q-dot">${q.evaluation ? '✓' : q.kind === 'FOLLOW_UP' ? '+' : q.mainNumber}</span><div><div class="q-nav-title">${esc(tagLabel(q.tag))}${q.kind === 'FOLLOW_UP' ? ' · 追问' : ''}</div><div class="q-nav-subtitle">${q.evaluation ? '已完成' : q.answer ? '评估中' : q.id === d.currentQuestionId ? '当前问题' : '待作答'}</div></div></li>`).join('')}</ol><div class="tip">${d.aiMode === 'demo' ? '规则演示模式，仅用于体验流程。' : '真实 AI 模式，请勿输入敏感信息。'}<br>本场的评分模式已经固定。</div>${!terminal(d.status) ? '<button class="button ghost small mt-20" data-action="cancel">取消本次面试</button>' : ''}</section></aside><div class="session-main">${main}${past}</div></div>` +
    footer();
}
export async function reportPage(id, version) {
  const r = await api(`/interviews/${encodeURIComponent(id)}/report`);
  if (version !== state.version) return;
  state.report = r;
  const circle = 2 * Math.PI * 58;
  $('#page-content').innerHTML =
    heading(
      'GROWTH BEGINS WITH A GOOD REVIEW',
      '看清这一次，走好下一步。',
      `${esc(r.title)} · ${date(r.generatedAt)} · ${r.questions.length} 次已评分回答`,
      '<div class="report-actions"><button class="button secondary small" data-action="export-md">' +
        icon('download') +
        '导出 Markdown</button><button class="button secondary small" data-action="export-json">JSON</button></div>',
    ) +
    `<div class="notice ${r.source === 'demo' ? '' : 'info'}">${r.source === 'demo' ? '规则演示报告：只按关键词覆盖评分，不能判断否定、逻辑正确性和理解深度，请勿用于招聘或能力判断。' : 'AI 反馈供学习参考。程序核验了引文来自你的回答，仍请检查模型是否正确理解原文及评分要点。'}</div><section class="report-hero"><div class="score-ring"><svg viewBox="0 0 140 140" aria-hidden="true"><circle cx="70" cy="70" r="58" fill="none" stroke="#dce6cc" stroke-width="7"/><circle cx="70" cy="70" r="58" fill="none" stroke="#668c48" stroke-width="7" stroke-linecap="round" stroke-dasharray="${(circle * r.overallScore) / 100} ${circle}"/></svg><div class="score-number">${r.overallScore}<small>${r.source === 'demo' ? '规则演示得分 / 100' : '本次练习得分 / 100'}</small></div></div><div><div class="eyebrow">YOUR INTERVIEW REVIEW</div><h2>${r.source === 'demo' ? '先看证据，再理解分数。' : '带着具体反馈，继续向前。'}</h2><p>${esc(r.summary)}</p></div></section><div class="report-grid"><section class="panel"><h2 class="section-title">技能维度</h2>${r.dimensions.map((d) => `<div class="dimension"><div class="dimension-label"><span>${esc(tagLabel(d.tag))} · ${d.questionCount} 组主问题</span><strong>${d.score} / 100</strong></div><progress value="${d.score}" max="100" aria-label="${esc(tagLabel(d.tag))}得分 ${d.score}"></progress></div>`).join('')}<div class="tip">${esc(r.scoringRule)}</div></section><section class="panel"><h2 class="section-title">值得保留</h2><ul class="feedback-list">${r.strengths.map((s) => `<li>${esc(s)}</li>`).join('')}</ul><h2 class="section-title">下一次，可以更好</h2><ul class="feedback-list no-margin">${r.improvements.map((s) => `<li>${esc(s)}</li>`).join('')}</ul></section></div><section class="panel"><div class="section-heading"><div><h2 class="section-title">把反馈，变成可以执行的下一步</h2><p>从一个小行动开始，逐个补齐薄弱点。</p></div>${icon('target')}</div><div class="study-list">${r.studyPlan.map((t, i) => `<div class="study-item"><h3>${String(i + 1).padStart(2, '0')} · ${esc(t.topic)}<span class="tag">${{ HIGH: '优先练习', MEDIUM: '逐步掌握', LOW: '拓展了解' }[t.priority] || '学习任务'}</span></h3><p>${esc(t.action)}</p></div>`).join('')}</div></section><div class="section-heading mt-20"><div><h2 class="section-title">回到具体的回答<span class="count-badge">${r.questions.length}</span></h2><p>核对每一项分数，以及支撑它的原文。</p></div></div>${r.questions
      .map(
        (q, i) =>
          `<article class="report-question"><div class="section-heading"><div>${tags([q.tag])}<span class="tag">第 ${q.mainNumber} 组${q.kind === 'FOLLOW_UP' ? ' · 追问' : ''}</span></div><strong class="score-small">${q.evaluation.score}<span class="field-note"> / 100</span></strong></div><h3>${esc(q.text)}</h3><div class="answer-quote">${esc(q.answer)}</div><p class="field-note">${esc(q.evaluation.summary)}</p><details ${i === 0 ? 'open' : ''}><summary>核对评分要点与原文引用</summary>${q.rubric
            .map((rule) => {
              const c = q.evaluation.criteria.find((c) => c.rubricId === rule.id);
              return `<section class="criterion"><div class="criterion-title"><span>${esc(rule.point)}</span><span>${c?.score ?? 0} / ${rule.weight}</span></div><p>${esc(c?.comment || '未覆盖此要点')}</p>${c?.evidence ? `<blockquote>${esc(c.evidence)}</blockquote>` : '<p>本项没有可引用的正向得分依据。</p>'}</section>`;
            })
            .join(
              '',
            )}</details>${q.evaluation.warnings.map((w) => `<p class="disclaimer">${esc(w)}</p>`).join('')}</article>`,
      )
      .join(
        '',
      )}<div class="answer-actions"><a class="button secondary" href="#/history">回看所有记录</a><a class="button" href="#/new">带着收获，再练一次 ${icon('arrow')}</a></div>` +
    footer();
}
export function exportReport(format) {
  const r = state.report;
  if (!r) return;
  const nl = String.fromCharCode(10);
  const md = [
    `# ${r.title}`,
    '',
    `模式：${r.source === 'demo' ? '规则演示（不代表真实能力）' : '真实 AI，需复核'} | 分数：${r.overallScore}/100`,
    '',
    r.summary,
    '',
    '## 计分口径',
    r.scoringRule,
    '',
    '## 学习计划',
    ...r.studyPlan.flatMap((t) => [`### ${t.topic}`, t.action, '']),
    '## 逐题回答与证据',
    ...r.questions.flatMap((q) => [
      `### 第 ${q.mainNumber} 组${q.kind === 'FOLLOW_UP' ? '追问' : ''} · ${q.evaluation.score}/100`,
      q.text,
      '',
      '**用户回答**',
      ...q.answer.split(nl).map((line) => '> ' + line),
      '',
      ...q.rubric.flatMap((rule) => {
        const c = q.evaluation.criteria.find((c) => c.rubricId === rule.id);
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
  const content = format === 'json' ? JSON.stringify(r, null, 2) : md;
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
