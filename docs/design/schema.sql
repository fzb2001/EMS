-- =====================================================================
-- EMS 设备维修管理系统 · 数据库结构（MySQL 8 / InnoDB / utf8mb4）
-- 对应文档：docs/design/02-数据库设计.md
-- 版本：V1.0（含 V1.1 的 PM 表，V1.0 不启用）
-- =====================================================================

CREATE DATABASE IF NOT EXISTS ems DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE ems;

SET FOREIGN_KEY_CHECKS = 0;

-- ---------------------------------------------------------------------
-- 1. 组织与用户
-- ---------------------------------------------------------------------

DROP TABLE IF EXISTS sys_department;
CREATE TABLE sys_department (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  name        VARCHAR(64)  NOT NULL COMMENT '车间名称',
  code        VARCHAR(32)  NOT NULL COMMENT '车间编码',
  sort_order  INT          NOT NULL DEFAULT 0 COMMENT '排序',
  status      TINYINT      NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
  deleted     TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_dept_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='车间/部门';

DROP TABLE IF EXISTS sys_user;
CREATE TABLE sys_user (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  username      VARCHAR(32)  NOT NULL COMMENT '登录名',
  password_hash VARCHAR(100) NOT NULL COMMENT 'BCrypt 密码',
  real_name     VARCHAR(32)  NOT NULL COMMENT '姓名',
  phone         VARCHAR(20)  NULL COMMENT '手机号',
  role          VARCHAR(20)  NOT NULL COMMENT 'ADMIN/EQUIP_MANAGER/TECHNICIAN/OPERATOR',
  dept_id       BIGINT UNSIGNED NULL COMMENT '所属车间；管理员/设备管理员可为空',
  is_supervisor TINYINT      NOT NULL DEFAULT 0 COMMENT '1=生产主管（仅 OPERATOR 有效）',
  status        TINYINT      NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
  deleted       TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_username (username),
  KEY idx_role_dept (role, dept_id),
  KEY idx_dept (dept_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户';

DROP TABLE IF EXISTS sys_dict_item;
CREATE TABLE sys_dict_item (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  type_code   VARCHAR(32) NOT NULL COMMENT '字典类型编码',
  type_name   VARCHAR(64) NOT NULL COMMENT '字典类型名称',
  item_code   VARCHAR(32) NOT NULL COMMENT '字典项编码',
  item_label  VARCHAR(64) NOT NULL COMMENT '字典项名称',
  sort_order  INT         NOT NULL DEFAULT 0,
  status      TINYINT     NOT NULL DEFAULT 1,
  remark      VARCHAR(255) NULL,
  created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_dict_type_item (type_code, item_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='业务字典（可配置项，状态机枚举不入库）';

-- ---------------------------------------------------------------------
-- 2. 设备
-- ---------------------------------------------------------------------

DROP TABLE IF EXISTS eq_location;
CREATE TABLE eq_location (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  parent_id   BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '父级 ID，顶级为 0',
  level       TINYINT     NOT NULL COMMENT '1厂区 2车间 3产线',
  name        VARCHAR(64) NOT NULL,
  code        VARCHAR(32) NOT NULL,
  sort_order  INT         NOT NULL DEFAULT 0,
  created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_location_code (code),
  KEY idx_parent (parent_id, sort_order)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='位置（三级自引用）';

DROP TABLE IF EXISTS eq_category;
CREATE TABLE eq_category (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  parent_id   BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '父级分类，顶级为 0',
  name        VARCHAR(64) NOT NULL,
  code        VARCHAR(32) NOT NULL COMMENT '同时用作设备编号分类码',
  sort_order  INT         NOT NULL DEFAULT 0,
  created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_category_code (code),
  KEY idx_parent (parent_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='设备分类';

DROP TABLE IF EXISTS eq_equipment;
CREATE TABLE eq_equipment (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  code          VARCHAR(32)  NOT NULL COMMENT '设备编号 EQ-{分类码}-{4位}',
  name          VARCHAR(64)  NOT NULL COMMENT '设备名称',
  category_id   BIGINT UNSIGNED NOT NULL,
  location_id   BIGINT UNSIGNED NOT NULL COMMENT '产线级位置 ID',
  dept_id       BIGINT UNSIGNED NOT NULL COMMENT '冗余车间 ID，用于数据权限过滤',
  model         VARCHAR(64)  NULL COMMENT '型号',
  manufacturer  VARCHAR(64)  NULL COMMENT '制造商',
  purchase_date DATE         NULL COMMENT '购置日期',
  status        VARCHAR(16)  NOT NULL DEFAULT 'RUNNING' COMMENT 'RUNNING/MAINTENANCE/STOPPED/SCRAPPED',
  manual_maintenance TINYINT NOT NULL DEFAULT 0 COMMENT '1=人工保持维修中（无活动工单但设备未恢复）',
  qr_code_url   VARCHAR(255) NULL COMMENT '二维码图片地址',
  remark        VARCHAR(255) NULL,
  deleted       TINYINT      NOT NULL DEFAULT 0,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_equipment_code (code),
  KEY idx_equipment_dept (dept_id, status),
  KEY idx_equipment_category (category_id),
  KEY idx_equipment_location (location_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='设备台账';

-- ---------------------------------------------------------------------
-- 3. 报修、补充报修、工单
-- ---------------------------------------------------------------------

DROP TABLE IF EXISTS rp_request;
CREATE TABLE rp_request (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  request_no   VARCHAR(32)  NOT NULL COMMENT 'BX-yyyyMMdd-xxxx',
  equipment_id BIGINT UNSIGNED NOT NULL,
  dept_id      BIGINT UNSIGNED NOT NULL COMMENT '冗余车间，用于数据权限过滤',
  reporter_id  BIGINT UNSIGNED NOT NULL COMMENT '主报修人',
  fault_desc   VARCHAR(1000) NOT NULL COMMENT '故障描述',
  priority     VARCHAR(16)  NOT NULL DEFAULT 'NORMAL' COMMENT 'URGENT/NORMAL/LOW',
  is_downtime  TINYINT      NOT NULL DEFAULT 0 COMMENT '是否勾选设备已停机',
  downtime_start DATETIME   NULL COMMENT '停机开始时间（=报修提交时间）',
  photos       JSON         NULL COMMENT '照片 URL 数组，最多 3 张',
  status       VARCHAR(16)  NOT NULL DEFAULT 'SUBMITTED' COMMENT 'SUBMITTED/CANCELLED',
  cancel_reason VARCHAR(255) NULL,
  cancelled_at DATETIME     NULL,
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_request_no (request_no),
  KEY idx_request_equipment (equipment_id, status),
  KEY idx_request_dept (dept_id, created_at),
  KEY idx_request_reporter (reporter_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='报修单（主报修）';

DROP TABLE IF EXISTS rp_supplement;
CREATE TABLE rp_supplement (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  supplement_no VARCHAR(32) NOT NULL COMMENT 'BC-yyyyMMdd-xxxx',
  request_id   BIGINT UNSIGNED NOT NULL COMMENT '主报修单 ID',
  work_order_id BIGINT UNSIGNED NOT NULL COMMENT '目标工单 ID',
  equipment_id BIGINT UNSIGNED NOT NULL,
  dept_id      BIGINT UNSIGNED NOT NULL,
  applicant_id BIGINT UNSIGNED NOT NULL COMMENT '申请人',
  supplement_desc VARCHAR(1000) NOT NULL COMMENT '补充说明',
  photos       JSON NULL,
  status       VARCHAR(20) NOT NULL DEFAULT 'PENDING_APPROVAL'
               COMMENT 'PENDING_APPROVAL/MERGED/REJECTED/WITHDRAWN/INVALID',
  approved_by  BIGINT UNSIGNED NULL COMMENT '同意人（可能为代行人）',
  approved_at  DATETIME NULL,
  is_proxy     TINYINT NOT NULL DEFAULT 0 COMMENT '1=代行同意',
  reject_reason VARCHAR(255) NULL,
  notified_proxy_at DATETIME NULL COMMENT '超时 4h 代行通知发出时间',
  created_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_supplement_no (supplement_no),
  KEY idx_supplement_work_order (work_order_id, status),
  KEY idx_supplement_request (request_id),
  KEY idx_supplement_applicant (applicant_id, created_at),
  KEY idx_supplement_status_time (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='补充报修单';

DROP TABLE IF EXISTS rp_work_order;
CREATE TABLE rp_work_order (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  order_no      VARCHAR(32)  NOT NULL COMMENT 'GD-yyyyMMdd-xxxx / PM-yyyyMMdd-xxxx',
  order_type    VARCHAR(8)   NOT NULL DEFAULT 'FAULT' COMMENT 'FAULT/PM',
  request_id    BIGINT UNSIGNED NULL COMMENT '来源报修单；PM 工单为空',
  pm_plan_id    BIGINT UNSIGNED NULL COMMENT '来源 PM 计划（V1.1）',
  equipment_id  BIGINT UNSIGNED NOT NULL,
  dept_id       BIGINT UNSIGNED NOT NULL COMMENT '冗余车间，用于数据权限过滤',
  assignee_id   BIGINT UNSIGNED NULL COMMENT '技术员；未派工为空',
  status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING'
                COMMENT 'PENDING/ASSIGNED/IN_PROGRESS/WAITING_CONFIRM/CLOSED/CANCELLED',
  priority      VARCHAR(16)  NOT NULL DEFAULT 'NORMAL' COMMENT 'URGENT/NORMAL/LOW',
  assigned_at   DATETIME NULL COMMENT '最近一次派工时间；超时计算基准',
  accepted_at   DATETIME NULL COMMENT '接单时间',
  completed_at  DATETIME NULL COMMENT '报完成时间',
  confirmed_at  DATETIME NULL COMMENT '确认时间',
  closed_at     DATETIME NULL COMMENT '关闭时间',
  cancelled_at  DATETIME NULL COMMENT '取消时间',
  fault_cause   VARCHAR(500) NULL COMMENT '故障原因（报完成必填）',
  repair_action VARCHAR(1000) NULL COMMENT '处理措施（报完成必填）',
  work_hours    DECIMAL(6,1) NULL COMMENT '实际工时（小时）',
  recovery_time DATETIME NULL COMMENT '设备恢复时间（勾选停机必填）',
  downtime_minutes INT NULL COMMENT '停机分钟数 = recovery_time - downtime_start',
  reject_count  INT NOT NULL DEFAULT 0 COMMENT '驳回次数',
  reject_reason VARCHAR(255) NULL COMMENT '最近一次驳回原因',
  cancel_reason VARCHAR(255) NULL,
  equipment_restored TINYINT NULL COMMENT '取消时设备是否已恢复：1是 0否',
  shortage_flag TINYINT NOT NULL DEFAULT 0 COMMENT '缺件待补标记',
  version       INT NOT NULL DEFAULT 0 COMMENT '乐观锁',
  created_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_order_no (order_no),
  KEY idx_order_status (status, created_at),
  KEY idx_order_assignee (assignee_id, status),
  KEY idx_order_equipment (equipment_id, status),
  KEY idx_order_dept (dept_id, created_at),
  KEY idx_order_assigned (status, assigned_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='维修工单';

DROP TABLE IF EXISTS rp_work_order_log;
CREATE TABLE rp_work_order_log (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  work_order_id BIGINT UNSIGNED NOT NULL,
  action        VARCHAR(24) NOT NULL COMMENT 'CREATE/ASSIGN/REASSIGN/ACCEPT/COMPLETE/CONFIRM/REJECT/CANCEL/SHORTAGE/PRIORITY_CHANGE/SUPPLEMENT_MERGE',
  from_status   VARCHAR(20) NULL,
  to_status     VARCHAR(20) NULL,
  operator_id   BIGINT UNSIGNED NOT NULL,
  remark        VARCHAR(500) NULL,
  created_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_log_order (work_order_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工单流转日志';

DROP TABLE IF EXISTS rp_equipment_lock;
CREATE TABLE rp_equipment_lock (
  equipment_id  BIGINT UNSIGNED NOT NULL COMMENT '设备 ID（主键即唯一约束）',
  work_order_id BIGINT UNSIGNED NOT NULL COMMENT '占用该设备的工单',
  locked_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  locked_by     BIGINT UNSIGNED NOT NULL COMMENT '触发加锁的用户',
  PRIMARY KEY (equipment_id),
  UNIQUE KEY uk_lock_work_order (work_order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='设备锁：保证一设备一活动工单';

-- ---------------------------------------------------------------------
-- 4. 值班排班
-- ---------------------------------------------------------------------

DROP TABLE IF EXISTS sch_duty;
CREATE TABLE sch_duty (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  duty_date     DATE         NOT NULL COMMENT '值班日期',
  technician_id BIGINT UNSIGNED NOT NULL,
  remark        VARCHAR(255) NULL,
  created_by    BIGINT UNSIGNED NOT NULL,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_duty_date_tech (duty_date, technician_id),
  KEY idx_duty_date (duty_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='值班表';

DROP TABLE IF EXISTS sch_dispatch_cursor;
CREATE TABLE sch_dispatch_cursor (
  duty_date          DATE NOT NULL COMMENT '日期（自然日重置）',
  last_technician_id BIGINT UNSIGNED NOT NULL COMMENT '当日上一次自动派工选中的技术员',
  updated_at         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (duty_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='轮询派工游标';

-- ---------------------------------------------------------------------
-- 5. 备件
-- ---------------------------------------------------------------------

DROP TABLE IF EXISTS sp_part;
CREATE TABLE sp_part (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  part_no      VARCHAR(32)  NOT NULL COMMENT 'PJ-xxxx',
  name         VARCHAR(64)  NOT NULL,
  spec         VARCHAR(128) NULL COMMENT '规格型号',
  unit         VARCHAR(16)  NOT NULL DEFAULT '个' COMMENT '单位',
  price        DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '单价',
  stock_qty    INT NOT NULL DEFAULT 0 COMMENT '当前库存',
  safety_stock INT NOT NULL DEFAULT 0 COMMENT '安全库存（V1.0 仅展示，V1.2 预警）',
  deleted      TINYINT NOT NULL DEFAULT 0,
  created_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_part_no (part_no),
  KEY idx_part_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='备件台账';

DROP TABLE IF EXISTS sp_usage;
CREATE TABLE sp_usage (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  work_order_id BIGINT UNSIGNED NOT NULL,
  part_id       BIGINT UNSIGNED NOT NULL,
  quantity      INT NOT NULL COMMENT '领用数量',
  unit_price    DECIMAL(12,2) NOT NULL COMMENT '领用时单价',
  amount        DECIMAL(12,2) NOT NULL COMMENT 'amount = quantity * unit_price',
  used_by       BIGINT UNSIGNED NOT NULL,
  used_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  created_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_usage_order (work_order_id),
  KEY idx_usage_part (part_id, used_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='备件领用记录';

DROP TABLE IF EXISTS sp_stock_log;
CREATE TABLE sp_stock_log (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  part_id     BIGINT UNSIGNED NOT NULL,
  change_type VARCHAR(8) NOT NULL COMMENT 'IN入库/OUT领用/ADJUST调整',
  quantity    INT NOT NULL COMMENT '本次变动数量（正数）',
  before_qty  INT NOT NULL,
  after_qty   INT NOT NULL,
  ref_id      BIGINT UNSIGNED NULL COMMENT '关联单据 ID（领用记录 ID 等）',
  operator_id BIGINT UNSIGNED NOT NULL,
  remark      VARCHAR(255) NULL,
  created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_stocklog_part (part_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='库存流水';

-- ---------------------------------------------------------------------
-- 6. 通知
-- ---------------------------------------------------------------------

DROP TABLE IF EXISTS nt_message;
CREATE TABLE nt_message (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  receiver_id BIGINT UNSIGNED NOT NULL,
  msg_type    VARCHAR(32)  NOT NULL COMMENT '见开发文档 6.10 通知规则',
  title       VARCHAR(64)  NOT NULL,
  content     VARCHAR(500) NOT NULL,
  ref_type    VARCHAR(16)  NULL COMMENT 'WORK_ORDER/SUPPLEMENT/PM_PLAN',
  ref_id      BIGINT UNSIGNED NULL,
  is_read     TINYINT NOT NULL DEFAULT 0,
  read_at     DATETIME NULL,
  created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_msg_receiver (receiver_id, is_read, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='站内信';

-- ---------------------------------------------------------------------
-- 7. 预防性维护（V1.1，V1.0 不启用）
-- ---------------------------------------------------------------------

DROP TABLE IF EXISTS pm_plan;
CREATE TABLE pm_plan (
  id                 BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  equipment_id       BIGINT UNSIGNED NOT NULL,
  name               VARCHAR(64) NOT NULL,
  maintain_items     VARCHAR(1000) NOT NULL COMMENT '维护项目',
  cycle_days         INT NOT NULL COMMENT '周期（天）',
  next_due_date      DATE NOT NULL,
  owner_id           BIGINT UNSIGNED NULL COMMENT '负责人',
  status             VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/SUSPENDED/DISABLED',
  overdue            TINYINT NOT NULL DEFAULT 0,
  overdue_since      DATE NULL,
  skip_count         INT NOT NULL DEFAULT 0 COMMENT '连续顺延次数',
  last_generated_date DATE NULL,
  deleted            TINYINT NOT NULL DEFAULT 0,
  created_at         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_pm_due (status, next_due_date),
  KEY idx_pm_equipment (equipment_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='PM 维护计划（V1.1）';

DROP TABLE IF EXISTS pm_generation_log;
CREATE TABLE pm_generation_log (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  plan_id       BIGINT UNSIGNED NOT NULL,
  due_date      DATE NOT NULL,
  work_order_id BIGINT UNSIGNED NULL,
  result        VARCHAR(32) NOT NULL COMMENT 'GENERATED/SKIPPED_UNFINISHED/SKIPPED_OCCUPIED/SKIPPED_DEVICE_UNAVAILABLE',
  reason        VARCHAR(255) NULL,
  created_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_pm_gen (plan_id, due_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='PM 生成幂等记录（V1.1）';

SET FOREIGN_KEY_CHECKS = 1;

-- =====================================================================
-- 说明
-- 1) 不使用外键约束，由应用层保证引用完整性（便于演示数据导入与软删除）。
-- 2) 金额统一 DECIMAL(12,2)，禁止 FLOAT/DOUBLE。
-- 3) 所有时间由服务端生成。
-- 4) 状态机枚举使用可读字符串，便于报表 SQL 直接聚合。
-- =====================================================================
