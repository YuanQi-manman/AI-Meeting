# HTTP API

基础路径：/api。同源浏览器使用 Session Cookie。除元信息、健康检查、CSRF、登录和注册外均需登录。POST 必须携带 CSRF 令牌。所有请求和响应使用 UTF-8 JSON，SSE 除外。

## 身份与安全

| 方法 | 路径           | 说明                                       |
| ---- | -------------- | ------------------------------------------ |
| GET  | /auth/csrf     | 获取 token 与 headerName，同时建立匿名会话 |
| POST | /auth/register | 注册并登录，成功返回用户                   |
| POST | /auth/login    | 登录并轮换 Session ID                      |
| GET  | /auth/me       | 当前用户 id、username、displayName         |
| POST | /auth/logout   | 退出并销毁会话，返回 204                   |

注册请求：

```json
{
  "username": "java_learner",
  "displayName": "练习同学",
  "password": "replace-with-a-strong-password"
}
```

用户名为 3–24 位字母、数字、下划线，统一存为小写；昵称 2–30 字；密码 8–64 字符，同时不超过 BCrypt 的 72 UTF-8 字节上限。登录不返回密码或哈希。

登录请求只需要 username、password。每个来源 IP 一分钟最多 30 次登录/注册请求，超出返回 429。

## 公共信息与题库

| 方法 | 路径       | 说明                                              |
| ---- | ---------- | ------------------------------------------------- |
| GET  | /health    | 健康检查，status=UP                               |
| GET  | /meta      | 名称、版本、模式、9 大技能标签、各方向题量统计、总题数、默认额度、时区 |
| GET  | /quota     | 当前用户今日额度 limit、used、remaining、resetsAt                      |
| GET  | /questions | 题库（内存缓存），支持 tag、difficulty、q（含要点与关键词）、page、size |

题库需登录。tag 为 `java / concurrency / jvm / spring / mysql / redis / mq / distributed / network`；difficulty 为 `JUNIOR / MID / SENIOR`。page 从 0 开始，size 为 1–50，默认 18。

```text
GET /api/questions?tag=mysql&difficulty=MID&q=索引&page=0&size=12
```

分页格式：

```json
{
  "items": [],
  "total": 0,
  "page": 0,
  "size": 12
}
```

题库每项包含 id、tag、difficulty、title、text、rubric。rubric 每项为 id、point、weight、keywords。

## 创建与查看面试

```text
POST /api/interviews
```

```json
{
  "requestId": "8d0f9d1f-50d8-448a-8ea8-eae0d3a401b1",
  "title": "Java 后端第一轮练习",
  "tags": ["java", "spring"],
  "difficulty": "MID",
  "questionCount": 3,
  "followUps": true,
  "resume": "用 Spring Boot 与 MySQL 开发过订单项目。",
  "consentToAi": false
}
```

返回 202、Location 头以及会话详情。题数为 3–8；title 可省略；resume 最多 12000 字符，tags（最多 9 项）与可识别的简历技能至少满足一项。真实模式必须 consentToAi=true。

首次创建时由客户端生成可选的 `requestId`（UUID）。同一用户用相同编号和参数重试会收到原会话的最新详情及相同的 Location，即使额度已用尽或原项目已删除，也不会重复扣额或创建任务。同一编号换参数返回 409。主动开始另一场面试时请生成新编号。兼容旧客户端，省略编号时每次请求独立创建。

```text
GET /api/interviews?page=0&size=20&status=COMPLETED&q=并发
GET /api/interviews/stats
GET /api/interviews/{id}
```

- `GET /api/interviews` 支持可选 `status`（`IN_PROGRESS` / `COMPLETED` / `CANCELLED` 等）与 `q`（标题模糊搜索），单条 SQL 聚合已答题数与得分。
- `GET /api/interviews/stats` 返回当前用户累计场次、已完成数、进行中数、近期均值、近期得分走势 `recentScores` 及各方向加权维度 `skillDimensions`。

列表返回分页摘要，详情包含：

- id、title、tags、difficulty、questionCount、followUps、aiMode；
- status、error、canRetry、createdAt、updatedAt；
- questions、currentQuestionId、lastEventId。

questions 中 MAIN 是主问题，FOLLOW_UP 是追问；mainNumber 表示所属主问题组；parentId 指向追问来源。未评分问题不返回 rubric 内容。

列表 size 范围 1–50。所有会话、报告和 SSE 接口都会核验所属用户；不存在或越权均返回 404。

## 回答当前题

```text
POST /api/interviews/{id}/answers
```

```json
{
  "questionId": "替换为当前题的 UUID",
  "answer": "这是对当前问题的回答，最多 8000 字符。",
  "requestId": "替换为本次提交生成的 UUID"
}
```

返回 202。只允许在 ACTIVE 状态回答 currentQuestionId。相同 requestId 与相同回答正文允许幂等重放；修改正文或提交其他题目会被拒绝。requestId 应在第一次点击提交时生成，在网络重试时复用。

前端使用 crypto.randomUUID()，并在当前标签页保存待确认的提交。评分完成后可能产生追问、下一题，或进入报告生成状态。

## 面试控制与报告

| 方法 | 路径                    | 说明                                                 |
| ---- | ----------------------- | ---------------------------------------------------- |
| POST | /interviews/{id}/finish | ACTIVE 且至少已评分一题时提前结束，异步生成报告，202 |
| POST | /interviews/{id}/retry  | 重试失败的当前任务，最多三次处理，202                |
| POST | /interviews/{id}/cancel | 取消未完成会话，保留已提交回答，200                  |
| GET  | /interviews/{id}/report | 已完成报告；尚未就绪时 409                           |

这些 POST 不需要正文，但仍需 CSRF。完成所有题目后会自动创建报告任务，无需单独调用 finish。

需要追问时，服务端先保存通过校验的评分。若追问生成失败，会话进入 `ANSWER_FAILED`，本题仍有 `evaluation`。调用 `retry` 后会复用已有评分继续生成追问。任务领取次数上限为 3 次，包含首次。

报告包含 overallScore、summary、strengths、improvements、dimensions、studyPlan、questions、scoringRule、source、generatedAt。

逐题 evaluation 包含 score、summary、criteria、strengths、improvements、warnings、source。criteria 每项为 rubricId、score、evidence、comment。

## SSE 事件

```text
GET /api/interviews/{id}/events?after=0
Accept: text/event-stream
Last-Event-ID: 上次收到的事件编号（可选）
```

浏览器可以直接使用同源 EventSource，无需在 URL 传登录令牌：

```javascript
const events = new EventSource('/api/interviews/替换会话ID/events?after=0');
events.addEventListener('progress', (event) => console.log(JSON.parse(event.data).message));
events.addEventListener('token', (event) => console.log(JSON.parse(event.data).text));
events.addEventListener('state', () => {
  // 重新读取会话详情，以数据库为准。
});
// 离开页面时调用 events.close()。
```

| 事件      | 数据                 | 持久化 |
| --------- | -------------------- | ------ |
| connected | connected            | 否     |
| state     | status，可选 message | 是     |
| progress  | message，可选 jobId  | 是     |
| token     | text、jobId          | 是     |

持久化事件带 id；服务端只发送大于 after 与 Last-Event-ID 中较大值的事件。连接会定期续建，客户端应使用标准重连并保留事件编号。浏览器异常关闭的连接可能直到下一次心跳写入才被回收，短时间反复刷新触发 429 时，页面仍会使用轮询同步。

## 错误

```json
{
  "code": "STATE_CONFLICT",
  "message": "请按顺序回答当前问题"
}
```

| HTTP | 常见原因                                       |
| ---- | ---------------------------------------------- |
| 400  | 校验失败、格式错误、未知标签                   |
| 401  | 未登录或账号密码错误                           |
| 403  | CSRF 校验失败                                  |
| 404  | 记录不存在或不属于当前用户                     |
| 409  | 状态冲突、重复用户名、报告未就绪、活跃会话过多 |
| 429  | 日配额、登录限流、SSE 连接上限                 |
| 500  | 未预期错误，详情仅在服务端安全日志中定位       |

模型任务失败通过会话 status/error 字段体现，不会因为异步执行直接修改已经返回的 HTTP 响应。

## PowerShell 调用示例

```powershell
$base = 'http://localhost:8080/api'
$session = New-Object Microsoft.PowerShell.Commands.WebRequestSession
$csrf = Invoke-RestMethod "$base/auth/csrf" -WebSession $session
$headers = @{}
$headers[$csrf.headerName] = $csrf.token
$body = @{ username = 'java_learner'; displayName = '练习同学'; password = 'Replace-Me-123!' } | ConvertTo-Json
Invoke-RestMethod "$base/auth/register" -Method Post -WebSession $session -Headers $headers -ContentType 'application/json' -Body ([Text.Encoding]::UTF8.GetBytes($body))
Invoke-RestMethod "$base/quota" -WebSession $session
```

## 项目导入 API

- `GET /api/projects`：列出当前用户导入的项目。
- `GET /api/projects/{id}`：获取单个项目详情与已索引文本文件清单（含各文件字符数），校验归属权限。
- `POST /api/projects`：使用 `multipart/form-data` 上传 ZIP，字段为 `name`（可选）和 `file`。
- `DELETE /api/projects/{id}`：删除项目；已创建面试保留项目快照。

ZIP 限制：压缩包最大 5 MB、最多 1000 个条目、最多 200 个文本文件、展开内容最大 12 MB、单文件最多 1 MB/24000 字符、总文本最多 100000 字符。拒绝绝对路径和路径穿越，跳过依赖/构建/隐藏目录与二进制，并对常见密钥赋值脱敏。创建绑定项目的真实 AI 面试仍须 `consentToAi=true`。
