# EMS 设备维修管理系统

面向制造企业的设备维修全流程管理系统（V1.0 + V1.1）：**设备台账 → 扫码报修 → 自动派工 → 维修执行与备件 → 主管确认 → 补充报修 → 统计报表**，并支持 **预防性维护（PM）计划与到期自动生成工单、工单及时率与 Excel 导出、设备维修历史时间线**，提供 PC 管理后台与 H5 扫码报修入口。

## 技术栈

| 层 | 技术 |
|---|---|
| 后端 | Java 17、Spring Boot 3.3.5、MyBatis-Plus 3.5.9、MySQL 8、JJWT、ZXing、SpringDoc OpenAPI |
| 前端 | Vue 3 + TypeScript + Vite 6 + Element Plus + Pinia + Vue Router + Axios（PC 后台 + H5 独立入口） |
| 测试 | JUnit 5 + MockMvc 集成测试、Vitest 单元测试、Chrome 无头端到端验证 |
| 部署 | Linux 单机：Nginx + systemd + MySQL 8（见 [部署文档](docs/部署文档.md)） |

## 后端模块

```
ems
├── ems-common        统一响应/异常/分页、枚举、JWT、@RequireRole、数据范围、编号生成
├── ems-system        用户、车间、字典、登录鉴权
├── ems-equipment     位置树、分类、设备台账、二维码、设备状态重算
├── ems-schedule      值班排班、派工轮询游标
├── ems-spare         备件台账、库存流水、领用
├── ems-repair        报修单、工单状态机、自动派工、补充报修、通知、定时任务业务实现
├── ems-pm            预防性维护（PM 计划、到期扫描、逾期汇总）
├── ems-stat          统计报表（故障/人员工作量/备件消耗/概览）
└── ems-application   启动类、配置、定时任务调度（job）、文件上传、种子数据初始化器（init）
```

前端工程位于 `ems-web/`。

## 功能范围（V1.0）

| 里程碑 | 内容 | 状态 |
|---|---|---|
| M0 | 多模块骨架、统一响应/异常/JWT/权限拦截、登录与主布局 | ✅ |
| M1 | 真实登录与账号停用拦截、用户/车间/字典管理、位置分类、设备台账与二维码、数据权限 | ✅ |
| M2 | 值班排班、扫码报修、自动派工（负载优先 + 并列轮询）、工单状态机、补充报修前置、H5 报修、PC 工单/报修单页 | ✅ |
| M3 | 备件台账/领用/流水、报完成/确认/驳回、取消联动、缺件标记、补充报修与代行、通知中心、工作台待办 | ✅ |
| M4 | 统计报表（4 接口 + 前端三页签）、定时任务（超时扫描/锁巡检/缺件汇总）、幂等种子数据初始化器、部署配置与文档、OpenAPI、验收报告 | ✅ |
| M5（V1.1） | 预防性维护（PM 计划 CRUD/启停/改设备拒绝、到期扫描与手动生成、幂等与四类跳过、顺延与逾期通知、PM 工单派工与设备管理员确认）、工单及时率、Excel 导出、设备维修历史时间线（AC-20 ~ AC-22） | ✅ |

## 快速开始（本地开发）

### 1. 环境要求

- JDK 17（`JAVA_HOME` 指向 JDK 17）
- MySQL 8（默认 `127.0.0.1:3306`，`root/123456`，可用环境变量覆盖）
- Redis 6+（登录会话存储，默认 `127.0.0.1:6379`，可用 `EMS_REDIS_*` 覆盖；**不可用时鉴权失败关闭**）
- Node.js 18+、Maven 3.8+

### 2. 初始化数据库与演示数据

```bash
# 建库 + 19 张表（默认库名 ems，可用 DB_NAME / DB_PASSWORD 覆盖）
bash scripts/init-db.sh

# 构建后端（先打包，种子初始化器以 init profile 运行）
mvn -q package

# 写入演示数据（按当天动态生成，可重跑幂等）
bash scripts/seed-dev.sh
```

种子数据包含：7 个演示账号（密码统一 `123456`）、3 个部门、6 个位置、4 个设备分类、12 台设备、8 种备件、业务字典、当天值班（tech01/tech02）、近 3 个月 36 张历史工单（覆盖 6 种状态，活动工单带设备锁）。

### 3. 启动

```bash
# 后端（8080）
java -jar ems-application/target/ems-application-1.0.0-SNAPSHOT.jar

# 前端（5173，/api 代理到 8080）
cd ems-web
npm install
npm run dev
```

- 登录页：http://localhost:5173/login
- 后端 API：http://localhost:8080
- OpenAPI / Swagger UI（非 prod 环境开放）：http://localhost:8080/swagger-ui.html 、http://localhost:8080/v3/api-docs

### 4. 演示账号（密码统一 `123456`）

| 账号 | 角色 | 车间/说明 | 登录后主要菜单 |
|---|---|---|---|
| `admin` | 系统管理员 `ADMIN` | — | 全部业务权限 + 系统管理（统一校验层放行，不受车间数据范围限制） |
| `equip` | 设备主管 `EQUIP_MANAGER` | 王管理 | 设备台账、工单管理、排班、预防性维护、备件、统计报表 |
| `tech01` / `tech02` | 维修人员 `TECHNICIAN` | 维修班组 | 工作台、设备台账（设备管理）、我的工单、备件、领用记录 |
| `op01` | 生产操作员 `OPERATOR` | 一车间 | 工作台、设备台账（设备管理）、工单管理（工单查询/报修单/补充报修） |
| `sup01` | 生产主管 `PRODUCTION_SUPERVISOR` | 一车间 | 同 op01，另可验收/驳回本车间工单、补充报修代行审批（独立角色） |
| `op02` | 生产操作员 `OPERATOR` | 二车间 | 同 op01（用于验证跨车间隔离） |

## 测试与验证

```bash
# 后端全量测试（210 个用例：common 32 + stat 7 + application 171）
mvn -q test

# 前端单元测试（42 个用例）与生产构建
cd ems-web
npx vitest run
npm run build
```

- 集成测试使用独立测试库 `ems_test`（`bash scripts/init-test-db.sh` 初始化）；
- 完整验收证据见 [验收报告](docs/验收报告.md)。

## 定时任务与手动触发

| 任务 | 默认 Cron | 说明 |
|---|---|---|
| 补充报修超时扫描 | 每 30 分钟 | 超过 4 小时未处理或主报修人停用 → 通知主管与设备管理员代行（`notified_proxy_at` 幂等） |
| 设备锁一致性巡检 | 每日 00:10 | 终态占锁删锁、活动无锁补锁、设备状态按 I2' 重算；**不修改工单状态**，异常写 WARN 日志 |
| 缺件汇总 | 每日 09:00 | 昨日缺件标记工单去重，向全体设备管理员发一条汇总 |
| PM 到期扫描（V1.1） | 每日 00:05 | 扫描到期 PM 计划：生成 PM 工单并复用自动派工；上一期未完成/设备被占用顺延并通知；设备不可用自动挂起 |
| PM 逾期汇总（V1.1） | 每日 09:00 | 汇总逾期且启用的 PM 计划，向全体设备管理员发一条汇总通知 |

> **单实例约束**：`@Scheduled` 无分布式锁，多实例部署时只允许一个实例开启 `EMS_JOBS_ENABLED=true`。

ADMIN 可手动触发（用于验收与排查）：

```bash
POST /api/admin/jobs/supplement-timeout/run
POST /api/admin/jobs/lock-consistency/run
POST /api/admin/jobs/shortage-summary/run
POST /api/admin/jobs/pm-due-scan/run
POST /api/admin/jobs/pm-overdue-summary/run
```

## 目录结构

```
docs/
├── 设备维修管理系统-开发文档.md   # 需求与口径（含 6.12 PM 规则、6.15 统计口径、9.2 AC-01~AC-19、9.3 AC-20~AC-22）
├── design/                        # 架构、数据库、接口、核心模块、页面、任务拆分、schema.sql
├── 部署文档.md                    # Linux 部署（T57 / AC-19）
├── 演示脚本.md                    # 5 分钟演示路径与账号
└── 验收报告.md                    # V1.0 验收结果（T58）与 V1.1 M5 验收结果（AC-20 ~ AC-22）
deploy/                            # ems.service、nginx-ems.conf、ems.env.example
scripts/                           # init-db.sh / init-test-db.sh / seed-dev.sh / deploy-init.sh
ems-*/                             # 后端 Maven 多模块
ems-web/                           # Vue 3 前端（PC + H5）
```

## 关键约定

- 统一响应 `{ code, message, data }`；错误码 0/400/401/403/404/409/500；
- **鉴权（V1.2）**：JWT 仅含 `sub`/`sid`/`exp`，权限取自 Redis 会话（`ems:session:{sid}`）；会话失效/撤销返回 401，Redis 不可用失败关闭；管理员改用户角色/部门/状态后事务提交即撤销该用户全部会话；
- **角色**：`ADMIN`（全部业务权限、不受车间限制）、`EQUIP_MANAGER`、`TECHNICIAN`、`OPERATOR`、`PRODUCTION_SUPERVISOR`（生产主管独立角色，工单验收/驳回）；ADMIN 在 `@RequireRole` 切面统一放行；
- 所有时间字段服务端生成（恢复时间除外并校验合理性），前端回传时间统一 `yyyy-MM-dd HH:mm:ss`；
- 状态/优先级等枚举由 `/api/meta/enums` 下发，前端不硬编码中文；
- 通知统一在主事务 `afterCommit` 后以新事务写入，避免回滚产生幽灵通知；
- 统计口径按《开发文档》6.15：仅已关闭**故障**工单计入故障类指标，除数为 0 返回 `null`（前端显示「—」），统计实时聚合不做预聚合与缓存；
- 设备锁：`rp_equipment_lock` 以 `equipment_id` 为主键保证一设备一活动工单。
