# PostgreSQL 验收与性能基线

本次使用 Windows、Java 21.0.8 和本地 PostgreSQL 16.16。数据库与应用均绑定本机地址，使用独立测试数据库。PostgreSQL 通过 Zonky 打包的 Windows 二进制运行。应用采用演示评分模式，使用 4 个任务线程和最多 10 条 JDBC 连接。

## 2026-12-16 验收结果

PostgreSQL 集成测试 22 项全部通过，常规测试 38 项全部通过，打包成功。Docker 引擎未运行，本次验收使用 Windows 上直接运行的 PostgreSQL。

同一个压测脚本在 SSE 修复前完成了 45/85 场面试，遇到 18 次 HTTP 429 和 22 次 HTTP 409。会话终止后，旧 SSE 连接仍可能占用每用户三个连接名额。新会话创建成功后如果连接被拒绝，压测客户端无法继续作答，遗留的活跃会话又会耗尽会话名额。修复后，服务端在回放完完成或取消事件后主动结束连接，浏览器也关闭对应的 EventSource。1 秒与 250 毫秒配置各完成 85/85 场面试和 850/850 次历史查询，错误均为 0。

| 12 并发指标 | 任务轮询 1 秒 | 任务轮询 250 毫秒 |
| --- | ---: | ---: |
| 创建接口 P95 | 37.96 ms | 35.86 ms |
| 作答接口 P95 | 26.64 ms | 25.90 ms |
| 普通作答到首个 SSE 进度 P95 | 3,083.46 ms | 807.87 ms |
| 普通作答到下一题可答 P95 | 3,085.16 ms | 809.80 ms |
| 末题提交到报告完成 P95 | 6,154.67 ms | 1,631.27 ms |
| 历史查询 P95 | 11.18 ms | 10.98 ms |
| 面试吞吐量 | 0.79 场/秒 | 3.01 场/秒 |

两次对照使用修复后的同一构建、同一台机器和分别初始化的空库。缩短轮询间隔降低了任务等待，也会增加空闲时的轮询频率。项目保留 1 秒默认值，复测时可用 `APP_JOB_POLL_MS=250` 启用实测配置。历史只含本轮形成的会话，每个账号最多十余场。真实模型耗时、大规模历史和长时间运行仍待单独测试。[各档原始指标](postgres-perf-results.json)

## 数据库验收

用例复用常规平台集成测试，在真实 PostgreSQL 上检查 Flyway V1 至 V5、创建和作答的并发幂等、最后一次额度竞争、用户隔离、报告与历史列表、租约超时恢复、追问失败重试，以及终态 SSE 重放。另将含同一用户两条旧面试的 V4 schema 升级到 V5，确认旧会话与分数保留。

为测试准备一个独立的 PostgreSQL 测试库，使用有权创建 schema 的账号，然后在仓库根目录运行。

```powershell
$env:PG_IT_URL = 'jdbc:postgresql://127.0.0.1:5432/ai_meeting_it'
$env:PG_IT_USER = 'ai_meeting_test'
mvn -B -ntp '-Dtest=PostgresPlatformIT' '-Dpostgres.it=true' test
```

如需密码，通过环境变量 `PG_IT_PASSWORD` 提供。每次运行生成新的 `it_<uuid>` schema，V4 升级用例另建 `it_<uuid>_legacy`。测试数据留在这些 schema 中供复核。常规 `mvn verify` 使用 H2。

## HTTP 与 SSE 压测

以一个专用的空 PostgreSQL 库运行已打包的应用。使用项目的数据库环境变量指向该库，并设置：

```powershell
$env:AI_MODE = 'demo'
$env:APP_DAILY_QUOTA = '100'
$env:APP_JOB_POLL_MS = '1000'
java -jar target/ai-meeting-0.1.0.jar --server.address=127.0.0.1 --server.port=18081
```

在另一个终端启动 Python 3 压测脚本。每次比较使用同样的硬件、并发数、数据量和独立空库。

```powershell
python scripts/perf-baseline.py --url http://127.0.0.1:18081 --output target/postgres-perf.json
```

脚本注册测试账号并预热一场面试。每档并发为 1、4、12 个客户端，每个客户端执行 5 场三题面试，然后执行 50 次已完成面试的历史查询。记录各操作 P50、P95、最大值、成功数和错误数。会话阶段按整场面试计算吞吐量，历史阶段按 HTTP 请求计算吞吐量。

从提交请求开始到收到首个 SSE 进度事件的时间包含 HTTP、任务排队和事件传输。该指标用于观察排队对用户等待的影响。末题到完成事件的时间包含评分和报告两个任务。
