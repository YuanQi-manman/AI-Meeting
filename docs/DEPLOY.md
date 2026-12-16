# 生产部署手册

把 AI Meeting 部署到一台 Linux 服务器，对外提供 HTTPS 访问。默认拓扑：

```
浏览器 ──HTTPS──> Caddy (80/443) ──HTTP──> app:8080 ──> db:5432 (PostgreSQL 16)
```

`app` 与 `db` 都不发布端口，只有 Caddy 能被公网访问。证书由 Caddy 自动申请和续期。

> 本套编排已在本地用 Docker 实测通过：镜像构建、PostgreSQL 16 上的 Flyway V1–V5 建表、
> 容器健康检查，以及「注册 → 创建面试 → 作答 → 评分 → 生成报告」完整链路。
> 未在本地验证的是真实域名下的证书签发，以及 Caddy 对 SSE 的转发行为——这两项需在服务器上确认。

## 1. 前置条件

**服务器**

| 项 | 最低 | 建议 |
| --- | --- | --- |
| 配置 | 1 核 2 GB | 2 核 4 GB |
| 磁盘 | 15 GB | 20 GB 以上 |
| 系统 | Ubuntu 22.04 / Debian 12 等主流发行版 | 同左 |

首次在服务器上构建镜像需要下载 Maven 依赖，约多耗 1 GB 临时磁盘；SSE 常驻连接和 PostgreSQL 也需要余量。

**网络**

- 域名 A 记录已指向服务器公网 IP，且**已生效**（`dig +short 你的域名` 能返回该 IP）
- 云厂商安全组放行 **22 / 80 / 443**（443 需同时放行 TCP 和 UDP，后者供 HTTP/3）
- **不要**放行 8080 和 5432

域名解析未生效前不要启动 Caddy，否则 Let's Encrypt 验证会失败并进入退避重试。

**本地**

- 仓库已在 GitHub 上（`git clone` 即可），无需上传文件

## 2. 安装 Docker

以 Ubuntu 为例（官方脚本，其它发行版见 Docker 文档）：

```bash
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker "$USER"
newgrp docker          # 或重新登录使组生效
docker compose version # 需 v2.20 以上
```

`docker info` 能正常输出即安装成功。

## 3. 获取代码与配置

```bash
sudo mkdir -p /opt/ai-meeting && sudo chown "$USER" /opt/ai-meeting
git clone -b codex/ai-meeting-optimization https://github.com/YuanQi-manman/AI-Meeting.git /opt/ai-meeting
cd /opt/ai-meeting/deploy

cp env.example .env
openssl rand -base64 24                 # 生成数据库口令
nano .env                               # 填 DOMAIN 与 DB_PASSWORD
chmod 600 .env
chmod +x deploy.sh
```

`.env` 已列入 `.gitignore`，不会被提交。必须修改的只有两项：

```ini
DOMAIN=interview.你的域名.com
DB_PASSWORD=上一步生成的口令
```

### 国内服务器：镜像拉取

`docker.io` 在本机与多数国内机房都不可直连，表现为 `docker compose build` 卡在
`failed to resolve source metadata for docker.io/library/...` 或长时间无响应。
先确认一下：

```bash
curl -m 8 -sI https://registry-1.docker.io/v2/ | head -1    # 无输出或超时 = 不通
```

不通时在 `.env` 里打开镜像代理开关，两个基础镜像都属官方 `library/` 命名空间：

```ini
REGISTRY_PREFIX=docker.m.daocloud.io/library/
```

可选的代理前缀：`docker.m.daocloud.io/library/`、`docker.1ms.run/library/`、
`dockerproxy.net/library/`（可用性随政策变化，失效就换一个）。留空表示直连官方源。

另一种做法是给 Docker 守护进程配置全局镜像加速（`/etc/docker/daemon.json` 的
`registry-mirrors`，改完 `systemctl restart docker`），这样对拖取任何镜像都生效，
但需要改服务器全局配置；本项目的 `REGISTRY_PREFIX` 只影响这一套编排，更可控。

务必让 `REGISTRY_PREFIX` 与实际是否可直连一致：留空又连不上，会在构建阶段直接失败。

## 4. 启动

```bash
./deploy.sh up
```

脚本会：构建镜像（**首次约 12 分钟**，绝大部分时间在下载 Maven 依赖；之后重建只需十几秒）→ 启动数据库与应用 → 等待健康检查 → 打印状态。健康检查轮询 `GET /api/health`，首次启动含 Flyway 建表，通常 40–90 秒。

首次构建慢是因为 `deploy/Dockerfile.prod` 用 `dependency:go-offline` 单独缓存依赖层。这一层让后续 `./deploy.sh update` 不必重新下载依赖，请保留。

成功后在浏览器打开 `https://你的域名`，注册一个账号走完「创建面试 → 作答 → 报告」即视为部署完成。首次证书签发通常需要 10–30 秒。

## 5. 日常运维

```bash
./deploy.sh status          # 容器与健康状态
./deploy.sh logs            # 跟踪应用日志
./deploy.sh backup          # 导出数据库到 backups/*.sql.gz
./deploy.sh update          # git pull 后重建应用容器（数据库不动）
./deploy.sh restore backups/xxx.sql.gz
./deploy.sh down            # 停止容器，保留数据卷
```

**不要**执行 `docker compose down -v`，`-v` 会删除数据库卷。

### 备份

```bash
./deploy.sh backup                                  # 手动
# 每天 3:20 自动备份，保留 14 天
( crontab -l 2>/dev/null; echo '20 3 * * * cd /opt/ai-meeting/deploy && ./deploy.sh backup >> backups/cron.log 2>&1' ) | crontab -
```

备份文件在 `deploy/backups/`，建议再同步到服务器之外。

### 回滚

应用回滚用镜像标签：

```bash
# 发布前先记住当前值
grep APP_VERSION .env
# 出问题时改回上一个标签后重建
sed -i 's/^APP_VERSION=.*/APP_VERSION=上一个标签/' .env
docker compose -f compose.prod.yml --env-file .env up -d --no-deps app
```

数据库迁移（Flyway V1–V5）只有前进方向，回滚应用**不会**回滚表结构；跨版本回滚前先备份。

## 6. 切换到真实模型

```bash
# 编辑 .env
AI_MODE=live
AI_API_KEY=你的密钥
AI_BASE_URL=https://api.openai.com/v1
AI_MODEL=gpt-4.1-mini
```

```bash
./deploy.sh up      # 或 compose up -d --no-deps app
```

注意事项：

- 会产生服务方费用。一次 3 题不追问的面试约 5 次模型调用。
- 用户的简历、回答和导入的项目源码会发送给模型服务方，请确认这符合你对使用者的说明。
- 已创建的面试**锁定创建时的模式**，切换后旧面试仍按 demo 处理，这是项目的刻意设计。
- 服务商只支持普通对话、不支持 JSON Schema 时，设 `AI_SCORING_SCHEMA=false`，服务端校验逻辑不变。

## 7. 排障

| 现象 | 排查 |
| --- | --- |
| 证书申请失败 | `docker compose logs caddy`；确认 DNS 已生效、80/443 放行、域名未被墙 |
| 502 Bad Gateway | `./deploy.sh status` 看 app 是否 healthy；`./deploy.sh logs` 看启动异常 |
| 应用 unhealthy | 多是数据库连不上：`docker compose logs db`，核对 `.env` 的 `DB_PASSWORD` 与卷内旧口令是否一致 |
| SSE 状态不刷新 | 确认 `Caddyfile` 里 `flush_interval -1` 未被改掉；用浏览器 Network 面板看 `/api/interviews/*/events` 是否持续收到事件 |
| 改了 DB_PASSWORD 后连不上 | PostgreSQL 只在**首次初始化**时读该口令；已有数据卷不会跟随 `.env` 变化，需进入容器 `ALTER USER` 或重建卷（会丢数据） |
| 登录被限流 | 每 IP 每分钟 30 次登录/注册。反向代理未传递 `X-Forwarded-For` 时所有访客会共用同一计数桶，检查 `SERVER_FORWARD_HEADERS_STRATEGY=framework` 是否被删掉 |
| 磁盘占用增长 | `docker system df`；旧镜像用 `docker image prune` 清理 |
| 构建卡在 `failed to resolve source metadata for docker.io/...` | Docker Hub 不可达。在 `.env` 里设 `REGISTRY_PREFIX=docker.m.daocloud.io/library/` 后重试 |
| `bad interpreter: /usr/bin/env bash^M` | `deploy.sh` 被转成了 CRLF。`sed -i 's/\r$//' deploy.sh` 或 `git config core.autocrlf input` 后重新检出 |

## 8. 安全说明与已知边界

部署完成不等于可以直接公开运营。按项目 README 的自我声明，以下限制**没有被本次部署解决**：

- 登录会话与 IP 限流存在**进程内存**，重启后需要重新登录；多实例部署时两者都失效
- 面试进度、任务、报告、简历在数据库中是**明文**，未加密
- 没有账号找回、邮箱验证、审计日志、集中式可观测性
- 缺 `HTTPS` 之外的纵深防御：无 WAF、无失败登录锁定（只有限流）
- SSE 每用户最多 3 条连接、全局 100 条，公开推广前应压测

本部署已经做到的：全站 HTTPS、数据库不对公网暴露、密钥不入库不入镜、容器以非 root 运行、日志轮转限制、优雅停机 30 秒（保证异步任务不被硬杀）。

面向公众运营前，建议至少补充：共享会话存储（Redis）、真实客户端 IP 的可信代理边界、数据库加密与定期恢复演练、账号找回流程，以及一次带真实模型的压测。

## 9. 架构备注

- **为什么信任 `X-Forwarded-For`**：`app` 端口不对外发布，只有同一 compose 网络内的 Caddy 能连入，因此伪造该头的请求无法直接到达应用。不信任它会导致登录限流退化为全站共享一个桶。
- **为什么 Caddy 不开 gzip**：应用自身已对 JSON/HTML/CSS/JS/SVG 启用 Gzip 并在配置中排除 `text/event-stream`；代理层再压一层会缓冲 SSE。
- **为什么生产构建跳过测试**：`deploy/Dockerfile.prod` 用 `-Dmaven.test.skip=true`，避免在服务器上跑完整测试套件。测试请在本地或 CI 用 `mvn -B -ntp verify` 执行。原 `Dockerfile` 未改动，仍然会跑 `mvn verify`。
