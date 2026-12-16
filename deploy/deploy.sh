#!/usr/bin/env bash
# AI Meeting 生产部署脚本。在服务器上执行，所有子命令都可重复运行。
#
#   ./deploy.sh up        首次部署 / 应用配置变更后重建
#   ./deploy.sh update    拉取最新代码并滚动替换应用
#   ./deploy.sh status    查看容器与健康状态
#   ./deploy.sh logs      跟踪应用日志
#   ./deploy.sh backup    导出数据库到 backups/
#   ./deploy.sh restore <文件>  从备份恢复
#   ./deploy.sh down      停止全部容器（保留数据卷）
set -euo pipefail

cd "$(dirname "$0")"

compose() { docker compose -f compose.prod.yml --env-file .env "$@"; }

die() { printf '\033[31m%s\033[0m\n' "$*" >&2; exit 1; }
info() { printf '\033[36m==> %s\033[0m\n' "$*"; }

require_docker() {
  command -v docker >/dev/null 2>&1 || die "未安装 docker，请先按 docs/DEPLOY.md 安装"
  docker compose version >/dev/null 2>&1 || die "缺少 docker compose 插件"
  docker info >/dev/null 2>&1 || die "docker 守护进程未运行，或当前用户无权限（需加入 docker 组）"
}

require_env() {
  [[ -f .env ]] || die "缺少 deploy/.env，请执行：cp env.example .env 后填写 DOMAIN 与 DB_PASSWORD"
  # shellcheck disable=SC1091
  set -a; . ./.env; set +a
  [[ -n "${DOMAIN:-}" ]] || die ".env 里的 DOMAIN 为空"
  case "${DOMAIN}" in
    *example.com*) die ".env 里的 DOMAIN 仍是示例值，请改成你的真实域名" ;;
  esac
  [[ -n "${DB_PASSWORD:-}" ]] || die ".env 里的 DB_PASSWORD 为空，可用 openssl rand -base64 24 生成"
}

wait_healthy() {
  info "等待应用健康检查通过（首次启动含 Flyway 建表，最长约 3 分钟）"
  local id status i
  id="$(compose ps -q app)"
  for i in $(seq 1 90); do
    status="$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' "$id" 2>/dev/null || echo missing)"
    case "$status" in
      healthy) info "应用已就绪"; return 0 ;;
      unhealthy) compose logs --tail 80 app; die "应用健康检查失败，见上面的日志" ;;
    esac
    sleep 2
  done
  compose logs --tail 80 app
  die "等待健康检查超时"
}

cmd_up() {
  require_docker; require_env
  info "构建镜像（首次需下载依赖，通常 3–8 分钟）"
  compose build app
  info "启动服务"
  compose up -d
  wait_healthy
  info "完成：https://${DOMAIN}"
  cmd_status
}

cmd_update() {
  require_docker; require_env
  info "拉取最新代码"
  git pull --ff-only
  info "重建并替换应用容器"
  compose build app
  compose up -d --no-deps app
  wait_healthy
  info "完成：https://${DOMAIN}"
}

cmd_status() {
  require_docker
  compose ps
}

cmd_logs() {
  require_docker
  compose logs -f --tail 100 app
}

cmd_backup() {
  require_docker; require_env
  mkdir -p backups
  local out="backups/ai-meeting-$(date +%Y%m%d-%H%M%S).sql"
  info "导出数据库到 ${out}"
  compose exec -T db pg_dump -U "${DB_USERNAME:-ai_meeting}" -d "${DB_NAME:-ai_meeting}" > "$out"
  gzip -f "$out"
  info "完成：${out}.gz"
}

cmd_restore() {
  require_docker; require_env
  local file="${1:-}"
  [[ -n "$file" ]] || die "用法：./deploy.sh restore backups/xxx.sql.gz"
  [[ -f "$file" ]] || die "文件不存在：$file"
  info "恢复前先停应用，避免写入竞争"
  compose stop app
  case "$file" in
    *.gz) gunzip -c "$file" | compose exec -T db psql -U "${DB_USERNAME:-ai_meeting}" -d "${DB_NAME:-ai_meeting}" ;;
    *)    compose exec -T db psql -U "${DB_USERNAME:-ai_meeting}" -d "${DB_NAME:-ai_meeting}" < "$file" ;;
  esac
  compose start app
  wait_healthy
  info "恢复完成"
}

cmd_down() {
  require_docker
  info "停止容器（数据卷保留；不要加 -v，那会删除数据库）"
  compose down
}

case "${1:-}" in
  up)       cmd_up ;;
  update)   cmd_update ;;
  status)   cmd_status ;;
  logs)     cmd_logs ;;
  backup)   cmd_backup ;;
  restore)  shift; cmd_restore "$@" ;;
  down)     cmd_down ;;
  *)        sed -n '2,14p' "$0"; exit 1 ;;
esac
