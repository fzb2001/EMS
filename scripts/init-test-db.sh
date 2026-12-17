#!/usr/bin/env bash
# 初始化集成测试专用数据库 ems_test（结构与 docs/design/schema.sql 完全一致，隔离开发/演示数据）。
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
SCHEMA_FILE="$ROOT_DIR/docs/design/schema.sql"

DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-3306}"
DB_USER="${DB_USER:-root}"
DB_PASSWORD="${DB_PASSWORD:-123456}"
TEST_DB="${TEST_DB:-ems_test}"

export MYSQL_PWD="$DB_PASSWORD"
MYSQL_ARGS=(-h "$DB_HOST" -P "$DB_PORT" -u "$DB_USER" --default-character-set=utf8mb4)

sed -e "s/CREATE DATABASE IF NOT EXISTS ems DEFAULT/CREATE DATABASE IF NOT EXISTS ${TEST_DB} DEFAULT/" \
    -e "s/^USE ems;/USE ${TEST_DB};/" "$SCHEMA_FILE" | mysql "${MYSQL_ARGS[@]}"

COUNT="$(mysql "${MYSQL_ARGS[@]}" -N -B -e \
  "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = '${TEST_DB}';")"
if [ "$COUNT" -ne 19 ]; then
  echo "[ERROR] ${TEST_DB} 期望 19 张表，实际 ${COUNT} 张" >&2
  exit 1
fi
echo "[OK] ${TEST_DB} 初始化完成，共 ${COUNT} 张表"
