#!/usr/bin/env bash
# EMS 本地 MySQL 建库脚本：执行 docs/design/schema.sql 并校验 19 张表齐备。
# 用法：DB_PASSWORD=你的密码 bash scripts/init-db.sh
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
SCHEMA_FILE="$ROOT_DIR/docs/design/schema.sql"

DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-3306}"
DB_USER="${DB_USER:-root}"
DB_PASSWORD="${DB_PASSWORD:-123456}"
DB_NAME="${DB_NAME:-ems}"
EXPECTED_TABLES=19

if [ ! -f "$SCHEMA_FILE" ]; then
  echo "[ERROR] 未找到 schema 文件: $SCHEMA_FILE" >&2
  exit 1
fi

export MYSQL_PWD="$DB_PASSWORD"
MYSQL_ARGS=(-h "$DB_HOST" -P "$DB_PORT" -u "$DB_USER" --default-character-set=utf8mb4)

echo "[INFO] 正在导入 $SCHEMA_FILE 到 $DB_HOST:$DB_PORT ..."
mysql "${MYSQL_ARGS[@]}" < "$SCHEMA_FILE"

TABLE_COUNT="$(mysql "${MYSQL_ARGS[@]}" -N -B -e \
  "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = '$DB_NAME';")"

echo "[INFO] 数据库 $DB_NAME 当前表数量: $TABLE_COUNT"
if [ "$TABLE_COUNT" -ne "$EXPECTED_TABLES" ]; then
  echo "[ERROR] 期望 $EXPECTED_TABLES 张表，实际 $TABLE_COUNT 张" >&2
  exit 1
fi

mysql "${MYSQL_ARGS[@]}" -N -B -e \
  "SELECT table_name FROM information_schema.tables WHERE table_schema = '$DB_NAME' ORDER BY table_name;"

echo "[OK] $DB_NAME 初始化完成，共 $TABLE_COUNT 张表"
