# 架构与关键决策

## 请求链路

浏览器 → Spring Security → Controller → Service → JDBC → 数据库。模型调用由异步工作线程执行，不放进长数据库事务。浏览器通过 SSE 接收变化，同时每五秒读取会话作为补偿。

创建、提交回答与任务入库在同一个事务内，HTTP 返回 202。任务先持久化，再由 InterviewJobRunner 轮询领取；应用进程中断不会使任务凭空消失。

## 会话状态机

```mermaid
stateDiagram-v2
  [*] --> PREPARING: 创建并预占额度
  PREPARING --> ACTIVE: 题目准备完成
  PREPARING --> PREPARE_FAILED: 准备失败
  PREPARE_FAILED --> PREPARING: 重试
  ACTIVE --> EVALUATING: 提交当前题
  EVALUATING --> ACTIVE: 追问或下一题
  EVALUATING --> ANSWER_FAILED: 评分或追问失败
  ANSWER_FAILED --> EVALUATING: 重试已保存的回答
  EVALUATING --> REPORT_PENDING: 最后一题完成
  ACTIVE --> REPORT_PENDING: 至少已评分一题后提前结束
  REPORT_PENDING --> COMPLETED: 报告写入
  REPORT_PENDING --> REPORT_FAILED: 报告失败
  REPORT_FAILED --> REPORT_PENDING: 重试
  COMPLETED --> [*]
```

除 COMPLETED 外的会话可以取消，取消后状态为 CANCELLED，不再写入新的工作结果。CANCELLED 是终态，不生成报告。

## 表结构

| 表                 | 职责                                     |
| ------------------ | ---------------------------------------- |
| app_user           | 用户与密码哈希                           |
| daily_usage        | 用户每天创建次数，用户 + 日期联合主键    |
| question_bank      | 题干、技能、难度与评分要点               |
| interview_session  | 会话状态、配置、模式、当前任务和报告快照 |
| interview_question | 主问题与追问、回答、幂等键、评分快照     |
| interview_job      | 工作类型、状态、领取令牌、租约和次数     |
| interview_event    | 有编号的 SSE 事件及 JSON 数据            |

题目的 rubric 在创建面试时复制成快照。之后修改题库不会改变既有面试的评分依据。追问保存独立的薄弱要点快照。

## 并发与幂等

- 创建时锁 app_user 行，先按用户和创建请求编号查重，再检查配额与活跃会话数。新请求在同一事务内扣额度、建会话、复制题目、建准备任务。数据库对用户与创建编号设置联合唯一索引，服务端比较请求参数的 SHA-256 摘要，拒绝同一编号对应不同参数。
- 作答、结束、取消、重试和任务提交结果时锁 interview_session 行，串行推进同一会话。
- 每个回答带 requestId。同一题、同一 requestId、相同正文允许幂等重放；不同请求不能重复推进当前题。
- 工作线程使用条件 UPDATE 领取 PENDING 任务，生成 run_token 并设置四分钟租约。
- 完成写入前同时验证 current_job_id、RUNNING 状态与 run_token，旧工作线程不能覆盖新任务或取消结果。
- 需要追问的主问题先在上述校验保护下提交 evaluation_json，再在事务外生成追问。追问失败或任务中断后，下一次执行读取已有评分，只重做追问。生成的追问与会话状态一起提交。
- 租约到期后恢复 PENDING；每个任务最多三次实际领取。普通模型错误立即标记失败，用户明确重试以控制成本。
- 默认四个工作线程，以 Semaphore 限制领取数，不在内存中累积无界工作队列。

模型调用发生在事务外。即使超时、取消或崩溃，外部服务可能已经计费，系统只能保证本地状态不会重复推进，不能保证外部模型请求严格只发生一次。

## SSE 与性能优化

SseEmitter 返回 text/event-stream，支持 connected、state、progress、token 四类事件。后面三类事件先写入数据库，`InterviewEventBus` 在事务提交后唤醒本实例等待事件的虚拟线程。服务端保留 5 秒兜底扫描与 15 秒心跳。端到端推送延迟需要通过压测确认。

连接时从 after 和 Last-Event-ID 中取较大值，仅发送之后的事件。完成或取消后，服务端回放剩余事件并关闭连接，浏览器收到终态后关闭 EventSource。进行中的会话每条连接约 110 秒后由 EventSource 重连。每个用户最多三条连接、全局最多 100 条。

性能优化要点：
- **题库内存缓存**：`CatalogService` 启动批量导入后缓存只读不可变快照，题库搜索、统计与检索均在内存中完成。
- **消除历史查询 N+1 与大字段读取**：`V4__performance_indexes.sql` 新增复合索引和 `interview_session.overall_score` 列，列表查询通过单条 SQL 子查询聚合已答题数，避免加载和反序列化 `resume_text` / `project_context_json` / `report_json`。
- **HTTP 响应压缩**：对 JSON、HTML、CSS、JS、SVG 启用 Gzip 压缩（排除 `text/event-stream` 以免缓冲流式事件）。
- **项目上下文预算裁剪**：`LangChainInterviewAi` 按文件优先级（README → 构建配置 → 源码 → 配置）将传入模型的项目上下文控制在安全字符预算内。

浏览器另有五秒轮询，SSE 中断不会丢失面试进度。页面只在状态或当前题发生变化时重建，避免轮询覆盖正在输入的回答。

Nginx 代理该接口时应关闭 proxy_buffering，延长 proxy_read_timeout，并传递 Cookie 与 Last-Event-ID。

## AI 与证据

InterviewAi 定义 prepare、evaluate、followUp、summarize。DemoInterviewAi 是清楚标注的规则实现；LangChainInterviewAi 使用真实 HTTP 模型。业务状态机不依赖具体模型 SDK。

`DemoScoring` 用句内线索给出演示分数。真实模型逐项返回 FULL、PARTIAL 或 NONE，正分项同时返回原句编号。`RubricAssessment` 将档位换算成题目权重对应的分数，并取出本回答中的整句。`EvaluationGuard` 校验 rubricId、拒绝未知和重复项、限制分数，并通过 `AnswerEvidence` 核对原文、纯术语列表、部分评分指令和被截断的否定词。发生校正时会给出复核提示并丢弃可能矛盾的原始总评。ReportService 自行聚合分数，只让模型生成文字总结和学习计划。详见[评分评测](SCORING.md)。

此设计没有声称程序能够理解引用语义：引用可能真实存在，但模型仍可能错误解读，因此报告必须保留用户回答与评分要点供复核。

## 安全与数据

密码使用 BCrypt，登录后轮换 Session ID；Cookie 为 HttpOnly、SameSite=Lax。写接口启用 CSRF，所有面试、事件和报告均检查所属用户，越权统一返回 404。

客户端输出统一转义为文本；CSP 禁止内联脚本与外部脚本。服务端不记录简历、回答、模型请求正文或 API Key，异常只记录类别与项目代码位置。

登录注册采用进程内 IP 限流，不信任请求自行传入的转发 IP；多实例或反向代理公网运营需要明确代理信任边界，并迁移到共享限流与共享会话。

## 为什么先不引入更多组件

种子题库共 90 道题，覆盖 9 个方向。创建时按技能标签轮流取题，每个标签内依次按难度差升序、简历关键词命中数降序和题目 ID 排序。JDBC 直接表达行锁与事务边界，持久化任务表支持故障恢复。

## 项目上下文

新增 `imported_project` 与 `imported_project_file` 保存用户导入项目；创建面试时将项目名称、说明和文件内容复制到会话快照，删除项目不会破坏历史面试。项目上下文显式传入 AI 调用，不共享跨用户记忆。模型可引用真实相对文件路径组织问题，但评分正向证据仍必须来自用户回答原文。
