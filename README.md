# AI Meeting · Java AI 模拟面试平台

从技能标签或简历文本准备 Java 面试问题，逐题回答、针对回答追问，最后获得带原文证据的反馈报告。

这是一个适合学习 Java 后端与大模型集成的完整本地项目：默认不需要 API Key，也不需要单独安装数据库和前端工具链。

## 快速开始

需要 JDK 21、Maven 3.9+。在项目根目录执行：

```powershell
mvn spring-boot:run
```

浏览器打开 http://localhost:8080，创建自己的账号，即可开始练习。没有内置默认账户。

Windows 如需加载 .env 配置，使用：

```powershell
Copy-Item .env.example .env
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/start.ps1
```

脚本只读取环境变量，不执行 .env 内容。直接运行 Maven 时不会自动加载 .env，需要在终端设置环境变量。

打包运行：

```powershell
mvn -B -ntp verify
java -jar target/ai-meeting-0.1.0.jar
```

默认使用 H2 文件数据库，数据位于 data/，重启应用会保留用户、题目、回答和报告。测试使用独立的内存数据库。

## 已实现的功能

| 模块     | 内容                                                                                             |
| -------- | ------------------------------------------------------------------------------------------------ |
| 用户     | 注册、登录、退出，BCrypt 密码哈希，HttpOnly 会话 Cookie，CSRF 防护，CSP 安全头，IP 限流           |
| 题库     | **90 道精选题目**、**9 大技能方向**（含 MQ / 分布式 / 网络）、3 档难度、内存缓存检索、掌握标记与独立自测 |
| 项目面试 | ZIP 项目包拖拽导入（纯内存安全解析、密钥脱敏）、索引文件清单预览、会话级项目快照、源码路径关联提问 |
| 创建面试 | 快捷面试预设模板、9 大方向多选、简历实时技能识别、3–8 道主问题、可选追问                           |
| 面试会话 | 持久化状态机、按顺序回答、幂等提交、草稿自动保存、答题计时器、结构化回答骨架、提前结束与取消       |
| AI       | 演示 / 真实双模式，LangChain4j 结构化输出与流式追问，项目上下文智能预算裁剪                       |
| 评分     | 每题 100 分结构化要点、逐项得分、原文引用严格校验和复核提示                                       |
| 实时响应 | 事务提交后事件总线唤醒 SSE（零高频轮询）、心跳、事件持久化、断线重放、轮询补偿                     |
| 报告与统计 | 异步生成、首页得分趋势折线图与技能维度 SVG 雷达图、逐题证据、Markdown/JSON 导出、一键复制与打印/PDF |
| 配额与性能 | 每日配额与并发上限行锁保护、单 SQL 聚合消除历史 N+1、数据库复合索引、HTTP Gzip 压缩                |
| 可靠性   | 数据库持久化任务队列、任务租约、过期恢复、最多三次处理、失败可见                                   |
| 页面     | 精致中文界面、**深浅双主题切换**、桌面与手机自适应布局、零前端构建依赖同源部署                     |

题库覆盖 **Java 基础、并发编程、JVM、Spring、MySQL、Redis、消息队列、分布式与微服务、网络与 Netty** 共 9 大方向（每方向 10 题，共 90 题），每道题的评分权重严格合计 100。

## 两种运行模式

### 演示模式（默认）

AI_MODE=demo，不会向外部模型发送数据。题目取自题库，评分按句匹配要点关键词和部分同义表达，过滤纯术语列表和明显的评分指令，追问和总结使用规则模板。

**演示规则只能识别少量典型反向表述，无法可靠判断语义和理解深度。** 分数仅供体验流程。用 `mvn -B -ntp "-Dtest=ScoringBenchmarkTest" test` 在本地运行[评分评测](docs/SCORING.md)，无需模型密钥。

### 真实模型模式

支持提供 OpenAI 兼容 Chat Completions 接口、JSON 文本输出和 SSE 流式输出的模型服务。模型名称应以你实际服务方可用的名称为准。

```powershell
$env:AI_MODE = 'live'
$env:AI_BASE_URL = 'https://api.openai.com/v1'
$env:AI_MODEL = 'gpt-4.1-mini'
$env:AI_API_KEY = '替换成你自己的密钥'
mvn spring-boot:run
```

也可以在 .env 中填写这些变量，再运行 scripts/start.ps1。请勿提交 .env 或真实密钥。

LangChain4j 的 AI Services 负责三类 Java 对象映射：QuestionPlan、EvaluationDraft、ReportNarrative；TokenStream 负责追问流式输出。

- 创建时先从题库检索，再让模型联系简历改写题干，保留题号和评分目标。
- 评分与追问使用数据库中的题目、评分要点和当前回答作为明确上下文。
- 服务端检查结构、题号、分数区间和原文引用，不信任模型给出的总分。
- 模型错误会进入失败状态，允许重试；不会悄悄换成演示评分。
- 每场面试固定创建时的模式。既有真实面试需要在真实模式下继续处理，避免模式切换改变评价口径。

简历和回答属于不可信输入；系统提示明确要求模型忽略其中的指令。提示词不能彻底消除提示注入风险，因此程序还会执行输出与引文校验。

当前检索是**标签和关键词检索增强**，没有使用向量数据库或 LangChain4j 内置 RAG，也没有使用共享 ChatMemory。会话上下文保存在业务数据库中，以便隔离用户和恢复任务。

真实调用会产生服务方费用。一次 3 道题、不追问的完整面试通常有 1 次题目准备、3 次评分、1 次报告调用；追问额外增加流式生成与后续评分，重试也可能重复调用。

## 计分与引用的设计

每道题的 rubric 包含 id、point、weight、keywords。真实模型逐项返回档位、原句编号和评语。服务端按题目权重将完整、部分和未覆盖或错误换算为满分、半分向上取整和零分，按编号从当前回答取出完整原句。报告中的字段仍为 score、evidence、comment。

1. 真实模型须返回本题的全部要点。遗漏、重复编号或无效档位会让本次评分进入失败流程，用户可重试。只有通过结构校验的回答才计入分数。
2. 正向得分必须附 evidence，且必须是用户当前回答中逐字连续的原文。
3. 伪造、缺失、只有术语或截断紧邻否定词等未通过校验的引文会取消该项正向得分。分项被纠正时，原始总结与优缺点一并替换成复核提示，避免互相矛盾。
4. **引用存在只能证明来源，不能证明模型理解正确。** 页面保留原回答、要点和评语供人工核对。
5. 主问题有追问时，该组得分 = 主问题 × 70% + 追问 × 30%；再对已评分主问题组取平均。
6. 提前结束时，未作答题目不计入平均分，报告会明确计分口径。不同题量和方向的分数不宜直接比较。

每道主问题最多追问一次：需要开启追问、主问题低于 80 分且回答至少 20 字。追问只覆盖主问题的薄弱要点，权重重新归一到 100。已校验的主问题评分先写入数据库，追问失败后重试可直接复用该评分。

## 配置

| 环境变量           | 默认值                    | 含义                                      |
| ------------------ | ------------------------- | ----------------------------------------- |
| PORT               | 8080                      | HTTP 端口                                 |
| AI_MODE            | demo                      | demo / live                               |
| AI_BASE_URL        | https://api.openai.com/v1 | 兼容接口地址，包含 /v1 或服务方要求的前缀 |
| AI_MODEL           | gpt-4.1-mini              | 模型名称，仅在 live 下调用                |
| AI_API_KEY         | 空                        | 只在服务端使用，live 下必填               |
| AI_TIMEOUT_SECONDS | 60                        | 单次模型超时，真实模式允许 5–90 秒        |
| AI_SCORING_SCHEMA  | true                      | 评分请求发送本题的 JSON Schema。服务商仅支持普通对话时，可设为 false，仍执行同一套服务端校验 |
| APP_DAILY_QUOTA    | 5                         | 每个用户每天可创建面试数                  |
| APP_MAX_ACTIVE     | 3                         | 每个用户同时进行的会话上限                |
| APP_ZONE           | Asia/Shanghai             | 配额重置时区                              |
| APP_JOB_POLL_MS    | 1000                      | 数据库任务轮询间隔                        |
| DB_URL             | 本地 H2 文件              | JDBC 地址                                 |
| DB_USERNAME        | sa                        | 数据库账号                                |
| DB_PASSWORD        | 空                        | 数据库密码                                |
| COOKIE_SECURE      | false                     | HTTPS 部署时应设为 true                   |

配额按配置时区每日 00:00 重置。创建成功即计费，取消或失败不返还额度；重试现有任务不再次扣额。失败会话仍占进行中名额，可重试或取消释放名额。

网页会为创建请求分配独立的 `requestId`。响应丢失后，使用相同参数重试可找回原会话，只扣一次额度。接口调用方可参考 [创建与查看面试](docs/API.md#创建与查看面试)。

## PostgreSQL 与 Docker

可通过 DB_URL、DB_USERNAME、DB_PASSWORD 切换 PostgreSQL；Flyway 会自动建表。数据库结构不需要人工执行 SQL。

已提供 Dockerfile 和 compose.yml，组合启动应用与 PostgreSQL：

```powershell
docker compose up --build -d
docker compose logs -f app
```

默认只绑定本机 127.0.0.1:8080。Compose 的数据库默认口令只供本地开发，请在 .env 中设置自己的 DB_PASSWORD。已有 PostgreSQL 卷的口令不会因修改环境变量而自动变化。

停止并保留数据：docker compose down。请勿随意添加 -v，该选项会删除数据库卷。

PostgreSQL 16 已通过独立实例验收。[数据库验收与压测](docs/POSTGRES.md)包含测试命令、压测配置和实测数据。

## 测试与验收

```powershell
mvn -B -ntp verify
```

覆盖账号/CSRF、用户隔离、题库、配额、并发扣额、并发提交、完整面试、追问上限、提前结束、引用校验、任务恢复、失败重试，以及真实 LangChain4j 适配器的结构化输出和 token 流。

适配器测试使用本机 HTTP 模型桩，**不等于真实付费模型服务已经验证**。真实服务的鉴权、限额、模型兼容性和评估质量需要使用自己的配置实测。

可选浏览器验收需要 Node.js 与 Chrome/Edge，应用先在 8080 运行：

```powershell
npm.cmd install --prefix target/browser-tools --no-audit --no-fund playwright@1.57.0
node scripts/browser-smoke.mjs
```

Linux 如未安装浏览器，先通过 Playwright 安装 Chromium，或使用 BROWSER_PATH 指定可执行文件。BASE_URL 可指定其他测试服务地址。脚本会创建独立测试账户，完成注册、题库筛选、草稿刷新、6 次回答、SSE 重放、报告导出、手机布局和重新登录。截图及验收结果写入 target/e2e/。

## 代码与学习入口

```text
src/main/java/cn/aimeeting/
  auth/          账号、密码、安全与会话
  catalog/       题库、标签识别、检索与分页
  interview/     会话状态、提交、任务、SSE、报告
  ai/            AI 接口、演示实现、LangChain4j、评分校验
  common/        JSON、统一错误与运行时配置
src/main/resources/
  db/migration/  Flyway 数据库版本
  question-bank.json
  static/        无构建依赖的前端
src/test/        单元、集成及模型协议测试
docs/            架构、API、学习路线和实施记录
scripts/         Windows 启动与浏览器验收
```

- 实施进度：docs/PLAN.md
- 架构和状态流转：docs/ARCHITECTURE.md
- 接口与请求示例：docs/API.md
- 从入门到能讲项目：docs/LEARNING.md
- 实际验收结果：docs/ACCEPTANCE.md
- 生产部署（HTTPS / PostgreSQL / 备份回滚）：docs/DEPLOY.md

## 当前边界

本版本以单节点学习和本地演示为目标。登录会话与鉴权限流存放内存，重启后需要重新登录；面试进度、任务和报告持久化。任务租约为四分钟，异常退出后最长等待租约到期才恢复。

取消会话会阻止后续结果写入，但不能撤回已经发往模型服务的请求。报告和简历是数据库中的明文业务数据；如需公网运营，应补充 HTTPS、数据加密与清理、账号恢复、共享会话、集中限流、审计与可观测性。

当前不包含语音、视频、PDF/Word 简历解析、后台题库编辑和向量检索。无需先加入这些组件，也能学习并演示主要后端业务。

参考官方文档：

- https://docs.langchain4j.dev/tutorials/ai-services/
- https://docs.langchain4j.dev/tutorials/response-streaming/
- https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html
- https://docs.spring.io/spring-framework/reference/web/webmvc/mvc-ann-async.html

## 项目面试

“我的项目”支持导入 ZIP 项目包、删除项目并在新建面试时选择项目。系统只将受限的文本源码和说明文件纳入上下文，跳过依赖、构建产物、隐藏目录和二进制，并对常见密钥赋值脱敏。项目删除后，已创建面试仍可使用保存的项目快照。
