#!/usr/bin/env bash
# 本地开发/演示数据初始化：调用后端种子数据初始化器（init profile，按当天动态生成，重跑幂等）。
# 需先执行 scripts/init-db.sh 初始化表结构，并已 mvn -q package 构建后端 JAR。
# 用法：bash scripts/seed-dev.sh
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
JAR_FILE="${EMS_JAR:-$ROOT_DIR/ems-application/target/ems-application-1.0.0-SNAPSHOT.jar}"
if [ ! -f "$JAR_FILE" ]; then
  echo "[ERROR] 未找到后端 JAR: $JAR_FILE，请先执行 mvn -q package" >&2
  exit 1
fi

echo "[INFO] 运行种子数据初始化器（init profile）..."
"${JAVA_BIN:-java}" -jar "$JAR_FILE" --spring.profiles.active=init
echo "[OK] 演示数据初始化完成（7 个账号密码统一 123456，历史工单 36 张覆盖 6 态）"
