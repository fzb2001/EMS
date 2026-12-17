#!/usr/bin/env bash
# EMS 一键初始化脚本（Linux 部署 / 全新环境）：
#   1) 创建数据库并导入 docs/design/schema.sql（19 张表）
#   2) 创建上传目录与日志目录
#   3) 以 prod,init profile 运行种子数据初始化器（按当天动态生成 7 账号/12 设备/8 备件/36 张历史工单，可重跑幂等）
#   4) 校验表数量与种子数据
# 用法示例：
#   export EMS_DB_PASSWORD='你的密码'
#   bash scripts/deploy-init.sh
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
EMS_HOME="${EMS_HOME:-$(cd "$SCRIPT_DIR/.." && pwd)}"
SCHEMA_FILE="${EMS_SCHEMA_FILE:-$EMS_HOME/docs/design/schema.sql}"
JAR_FILE="${EMS_JAR:-$EMS_HOME/ems-application/target/ems-application-1.0.0-SNAPSHOT.jar}"
if [ ! -f "$JAR_FILE" ] && [ -f "$EMS_HOME/ems-application.jar" ]; then
  JAR_FILE="$EMS_HOME/ems-application.jar"
fi

EMS_DB_HOST="${EMS_DB_HOST:-127.0.0.1}"
EMS_DB_PORT="${EMS_DB_PORT:-3306}"
EMS_DB_NAME="${EMS_DB_NAME:-ems}"
EMS_DB_USER="${EMS_DB_USER:-ems}"
EMS_DB_PASSWORD="${EMS_DB_PASSWORD:-}"
EMS_UPLOAD_DIR="${EMS_UPLOAD_DIR:-/data/ems/uploads}"
EMS_LOG_DIR="${EMS_LOG_DIR:-/opt/ems/logs}"
EMS_SEED="${EMS_SEED:-true}"

fail() { echo "[ERROR] $*" >&2; exit 1; }
command -v mysql >/dev/null 2>&1 || fail "未找到 mysql 客户端命令"
[ -f "$SCHEMA_FILE" ] || fail "未找到 schema 文件: $SCHEMA_FILE"

export MYSQL_PWD="$EMS_DB_PASSWORD"
MYSQL_ARGS=(-h "$EMS_DB_HOST" -P "$EMS_DB_PORT" -u "$EMS_DB_USER" --default-character-set=utf8mb4)

echo "[1/4] 创建数据库 $EMS_DB_NAME 并导入表结构 ..."
mysql "${MYSQL_ARGS[@]}" -e "CREATE DATABASE IF NOT EXISTS \`${EMS_DB_NAME}\` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
sed -e "s/CREATE DATABASE IF NOT EXISTS ems DEFAULT/CREATE DATABASE IF NOT EXISTS ${EMS_DB_NAME} DEFAULT/" \
    -e "s/^USE ems;/USE ${EMS_DB_NAME};/" "$SCHEMA_FILE" | mysql "${MYSQL_ARGS[@]}"

TABLE_COUNT="$(mysql "${MYSQL_ARGS[@]}" -N -B -e \
  "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = '${EMS_DB_NAME}';")"
[ "$TABLE_COUNT" -eq 19 ] || fail "期望 19 张表，实际 ${TABLE_COUNT} 张"
echo "      表结构 OK（${TABLE_COUNT} 张表）"

echo "[2/4] 准备上传目录与日志目录 ..."
mkdir -p "$EMS_UPLOAD_DIR" "$EMS_LOG_DIR"

echo "[3/4] 写入种子数据（init profile） ..."
if [ "$EMS_SEED" = "true" ]; then
  [ -f "$JAR_FILE" ] || fail "未找到后端 JAR: $JAR_FILE（请先 mvn -q package 或拷贝 ems-application.jar）"
  JAVA_BIN="${JAVA_BIN:-java}"
  command -v "$JAVA_BIN" >/dev/null 2>&1 || fail "未找到 java 命令（需要 JDK 17）"
  EMS_DB_HOST="$EMS_DB_HOST" EMS_DB_PORT="$EMS_DB_PORT" EMS_DB_NAME="$EMS_DB_NAME" \
  EMS_DB_USER="$EMS_DB_USER" EMS_DB_PASSWORD="$EMS_DB_PASSWORD" \
  EMS_UPLOAD_DIR="$EMS_UPLOAD_DIR" \
  "$JAVA_BIN" -jar "$JAR_FILE" --spring.profiles.active=prod,init --server.port=0 --ems.jobs.enabled=false --ems.init.exit=true
else
  echo "      EMS_SEED=false，跳过种子数据"
fi

echo "[4/4] 校验初始化结果 ..."
if [ "$EMS_SEED" = "true" ]; then
  SEED_RESULT="$(mysql "${MYSQL_ARGS[@]}" -N -B "$EMS_DB_NAME" -e \
    "SELECT CONCAT('users=', (SELECT COUNT(*) FROM sys_user), ' equipment=', (SELECT COUNT(*) FROM eq_equipment), ' parts=', (SELECT COUNT(*) FROM sp_part), ' orders=', (SELECT COUNT(*) FROM rp_work_order), ' duty_today=', (SELECT COUNT(*) FROM sch_duty WHERE duty_date=CURDATE()));")"
  echo "      $SEED_RESULT"
  echo "      演示账号：admin / equip / tech01 / tech02 / op01 / sup01 / op02，密码统一 123456"
else
  echo "      已跳过种子数据校验"
fi

echo "[OK] 初始化完成。下一步：启动后端 systemd 服务（deploy/ems.service）并配置 Nginx（deploy/nginx-ems.conf）。"
