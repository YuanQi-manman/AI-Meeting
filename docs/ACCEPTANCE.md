# 验收记录

验收日期：2026-11-27。环境：Windows、Java 21、Maven 3.9.9，浏览器自动化使用本机 Chrome。

## 验收结果

| 项目                         | 结果         | 证据                                                                     |
| ---------------------------- | ------------ | ------------------------------------------------------------------------ |
| Maven 编译、测试、打包       | 通过         | mvn -B -ntp verify；16 项测试，0 失败、0 错误                            |
| 评分引用校验                 | 通过         | EvaluationGuardTest：伪造引用、缺失依据、分数越界、未知/重复要点         |
| LangChain4j 真实适配器       | 模拟服务通过 | LangChainInterviewAiTest：Java 对象映射、SSE token、模型错误无静默回退   |
| 业务集成                     | 通过         | PlatformIntegrationTest：10 项测试，包含鉴权、CSRF、隔离、完整面试与报告 |
| 并发保护                     | 通过         | 最后一次额度只创建成功一场；同时提交只产生一个回答任务                   |
| 任务恢复与重试               | 通过         | 注入过期租约后恢复；失败达到三次上限；重试不重复扣额                     |
| 浏览器完整流程               | 通过         | 3 道主问题 + 3 道追问、6 个报告条目、学习任务、历史与重新登录            |
| 草稿与文本安全               | 通过         | 刷新恢复草稿；含 script 标签的回答按文本显示，没有执行脚本               |
| SSE 实际 HTTP 行为           | 通过         | 事件重放与 Last-Event-ID 过滤均通过浏览器 fetch 验证                     |
| 手机布局                     | 通过         | 390px 概览和创建页无整页水平溢出；表格独立横向滚动                       |
| 浏览器与 SSE 日志            | 通过         | 最终验收无意外浏览器错误；修复后的服务无此前断连错误日志                 |
| JavaScript / PowerShell 语法 | 通过         | node --check 与 PowerShell Parser                                        |
| Compose 配置                 | 通过         | docker compose config --quiet                                            |
| 真实付费模型                 | 尚未实测     | 未提供模型密钥；本机协议桩验证不代替真实服务和评分质量验收               |
| PostgreSQL / Docker 实际部署 | 尚未实测     | 本机 Docker 引擎未启动；当前完整运行验收使用 H2                          |

## 可重复执行

后端：mvn -B -ntp verify。

浏览器：应用启动后，按 README 安装可选 Playwright 依赖，再执行 node scripts/browser-smoke.mjs。每次会创建独立测试账号，不使用默认弱口令。

运行输出位于 target/，不纳入源码：

- final-verify.log：Maven 验收输出。
- e2e/result.json：浏览器验收结构化结果。
- e2e/01-auth.png 至 08-mobile-new.png：八张页面截图。
- e2e/report.json：演示面试导出的报告。

最终浏览器结果：

```json
{
  "result": "PASS",
  "submissions": 6,
  "reportQuestions": 6,
  "sseReplay": true,
  "mobileWidths": [390],
  "screenshots": 8,
  "browserErrors": []
}
```

## 使用时需要知道

- 默认演示模式不等于真实 AI 评分。规则评分和模型评分都应结合原回答人工复核。
- 服务重启后需要重新登录；用户、面试、回答、任务和报告保存在数据库中。
- Windows 运行中的 JAR 可能被锁定，重新打包前先停止旧实例。
- 公网、多实例和招聘决策不在本次验收范围内，见 README 中的边界说明。
