#!/usr/bin/env bash
# 写入 M1 本地演示数据（7 个演示账号 / 车间 / 位置 / 分类 / 12 台设备 / 字典示例）。
# 需先执行 scripts/init-db.sh 初始化表结构；本脚本会先清理同名演示表数据再写入。
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SEED_FILE="$SCRIPT_DIR/seed-dev.sql"

DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-3306}"
DB_USER="${DB_USER:-root}"
DB_PASSWORD="${DB_PASSWORD:-123456}"
DB_NAME="${DB_NAME:-ems}"

export MYSQL_PWD="$DB_PASSWORD"
MYSQL_ARGS=(-h "$DB_HOST" -P "$DB_PORT" -u "$DB_USER" --default-character-set=utf8mb4 "$DB_NAME")

echo "[INFO] 写入演示数据 $SEED_FILE 到 $DB_HOST:$DB_PORT/$DB_NAME ..."
mysql "${MYSQL_ARGS[@]}" < "$SEED_FILE"
echo "[OK] 演示数据写入完成（7 个账号密码统一 123456）"
