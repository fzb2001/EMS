-- =====================================================================
-- EMS M1 本地演示数据（M4 会由动态种子数据初始化器替代/扩展）
-- 账号密码统一 123456（BCrypt，已验证 matches("123456") = true）
-- 位置表显式 ID 与 sys_department 对齐：产线 parent_id = 车间位置 ID = sys_department.id
-- =====================================================================
SET NAMES utf8mb4;

-- 1) 车间/部门（维修班组 id=3 与前端演示账号配置一致）
INSERT INTO sys_department (id, name, code, sort_order, status) VALUES
(1, '一车间', 'WS01', 1, 1),
(2, '二车间', 'WS02', 2, 1),
(3, '维修班组', 'REPAIR', 3, 1);

-- 2) 7 个演示账号
INSERT INTO sys_user (id, username, password_hash, real_name, phone, role, dept_id, is_supervisor, status) VALUES
(1, 'admin',  '$2a$10$9TtHGBqa1Ugcqq6n3J5P..m9FHV4tZtRyYNx4Jkl/vnqfrl.6D5..', '系统管理员', '13800000001', 'ADMIN', NULL, 0, 1),
(2, 'equip',  '$2a$10$9TtHGBqa1Ugcqq6n3J5P..m9FHV4tZtRyYNx4Jkl/vnqfrl.6D5..', '王管理',     '13800000002', 'EQUIP_MANAGER', NULL, 0, 1),
(3, 'tech01', '$2a$10$9TtHGBqa1Ugcqq6n3J5P..m9FHV4tZtRyYNx4Jkl/vnqfrl.6D5..', '李维修',     '13800000003', 'TECHNICIAN', 3, 0, 1),
(4, 'tech02', '$2a$10$9TtHGBqa1Ugcqq6n3J5P..m9FHV4tZtRyYNx4Jkl/vnqfrl.6D5..', '王技术',     '13800000004', 'TECHNICIAN', 3, 0, 1),
(5, 'op01',   '$2a$10$9TtHGBqa1Ugcqq6n3J5P..m9FHV4tZtRyYNx4Jkl/vnqfrl.6D5..', '张生产',     '13800000005', 'OPERATOR', 1, 0, 1),
(6, 'sup01',  '$2a$10$9TtHGBqa1Ugcqq6n3J5P..m9FHV4tZtRyYNx4Jkl/vnqfrl.6D5..', '赵主管',     '13800000006', 'OPERATOR', 1, 1, 1),
(7, 'op02',   '$2a$10$9TtHGBqa1Ugcqq6n3J5P..m9FHV4tZtRyYNx4Jkl/vnqfrl.6D5..', '李二车间',   '13800000007', 'OPERATOR', 2, 0, 1);

-- 3) 业务字典示例（可配置项，状态机枚举由 Java enum 下发，不入库）
INSERT INTO sys_dict_item (type_code, type_name, item_code, item_label, sort_order, status, remark) VALUES
('FAULT_TYPE', '故障类型', 'MECH',  '机械故障', 1, 1, '轴承、齿轮、传动等'),
('FAULT_TYPE', '故障类型', 'ELEC',  '电气故障', 2, 1, '线路、接触器、传感器等'),
('FAULT_TYPE', '故障类型', 'POWER', '电源故障', 3, 1, '供电、开关电源等'),
('FAULT_TYPE', '故障类型', 'HYD',   '液压故障', 4, 1, '油路、油缸、液压泵等'),
('PART_UNIT',  '备件单位', 'PCS',   '个', 1, 1, NULL),
('PART_UNIT',  '备件单位', 'SET',   '套', 2, 1, NULL),
('PART_UNIT',  '备件单位', 'M',     '米', 3, 1, NULL),
('PART_UNIT',  '备件单位', 'KG',    '千克', 4, 1, NULL);

-- 4) 三级位置：厂区(10) → 车间(1,2 与 sys_department 对齐) → 产线(11,12,13)
INSERT INTO eq_location (id, parent_id, level, name, code, sort_order) VALUES
(10, 0,  1, '一号厂区', 'PLANT01', 1),
(1,  10, 2, '一车间',   'LOC_WS01', 1),
(2,  10, 2, '二车间',   'LOC_WS02', 2),
(11, 1,  3, '精密加工线', 'LINE_A1', 1),
(12, 1,  3, '冲压线',     'LINE_A2', 2),
(13, 2,  3, '装配线',     'LINE_B1', 1);

-- 5) 设备分类（code 2~8 位大写字母数字，同时用于设备编号）
INSERT INTO eq_category (id, parent_id, name, code, sort_order) VALUES
(1, 0, '数控机床', 'CNC', 1),
(2, 0, '冲压设备', 'CY',  2),
(3, 0, '焊接设备', 'HJ',  3),
(4, 0, '通用设备', 'TY',  4);

-- 6) 12 台设备（dept_id = 产线父级车间位置 ID：一车间=1，二车间=2）
INSERT INTO eq_equipment (code, name, category_id, location_id, dept_id, model, manufacturer, purchase_date, status, manual_maintenance, qr_code_url, remark) VALUES
('EQ-CNC-0001', 'CNC 加工中心 1',   1, 11, 1, 'VMC-850',   '海天精工',   '2021-03-15', 'RUNNING', 0, '/uploads/qr/EQ-CNC-0001.png', '主轴热变形需预热'),
('EQ-CNC-0002', 'CNC 加工中心 2',   1, 11, 1, 'VMC-1160',  '海天精工',   '2022-05-20', 'RUNNING', 0, '/uploads/qr/EQ-CNC-0002.png', NULL),
('EQ-CNC-0003', '数控车床 1',       1, 11, 1, 'CK6150',    '沈阳机床',   '2020-08-01', 'RUNNING', 0, '/uploads/qr/EQ-CNC-0003.png', NULL),
('EQ-CNC-0004', '数控车床 2',       1, 11, 1, 'CK6150',    '沈阳机床',   '2020-09-01', 'RUNNING', 0, '/uploads/qr/EQ-CNC-0004.png', NULL),
('EQ-CY-0001',  '400T 冲压机',      2, 12, 1, 'JH21-400',  '扬锻',       '2019-06-10', 'RUNNING', 0, '/uploads/qr/EQ-CY-0001.png', '重点设备'),
('EQ-CY-0002',  '250T 冲压机',      2, 12, 1, 'JH21-250',  '扬锻',       '2021-02-18', 'RUNNING', 0, '/uploads/qr/EQ-CY-0002.png', NULL),
('EQ-CY-0003',  '160T 冲压机',      2, 12, 1, 'JH21-160',  '扬锻',       '2022-11-03', 'RUNNING', 0, '/uploads/qr/EQ-CY-0003.png', NULL),
('EQ-HJ-0001',  '六轴焊接机器人',   3, 13, 2, 'ARC-Mate 120iD', '发那科', '2023-04-12', 'RUNNING', 0, '/uploads/qr/EQ-HJ-0001.png', NULL),
('EQ-HJ-0002',  '二保焊机 1',       3, 13, 2, 'NBC-350',   '上海通用',   '2021-07-07', 'RUNNING', 0, '/uploads/qr/EQ-HJ-0002.png', NULL),
('EQ-HJ-0003',  '二保焊机 2',       3, 13, 2, 'NBC-350',   '上海通用',   '2021-07-07', 'RUNNING', 0, '/uploads/qr/EQ-HJ-0003.png', NULL),
('EQ-TY-0001',  '空压机',           4, 13, 2, 'GA75',      '阿特拉斯',   '2018-01-20', 'STOPPED', 0, '/uploads/qr/EQ-TY-0001.png', '设备大修外送'),
('EQ-TY-0002',  '冷却塔',           4, 12, 1, 'LBC-100',   '良机',       '2019-09-09', 'RUNNING', 0, '/uploads/qr/EQ-TY-0002.png', NULL);

-- 7) 当天值班排班（按执行当天动态写入；演示账号 tech01=3、tech02=4，供自动派工演示）
--    不写入 sch_dispatch_cursor 当日记录，让当日首单自动创建游标行
INSERT IGNORE INTO sch_duty (duty_date, technician_id, remark, created_by, created_at) VALUES
(CURDATE(), 3, '演示值班', 2, NOW()),
(CURDATE(), 4, '演示值班', 2, NOW());

-- 8) 备件台账与初始入库流水（库存与流水 after_qty 一致）
INSERT INTO sp_part (id, part_no, name, spec, unit, price, stock_qty, safety_stock, deleted) VALUES
(1, 'PJ-0001', '主轴轴承',   'SKF-6205-2RS', '个', 380.00,  12, 4, 0),
(2, 'PJ-0002', '弹性联轴器', 'XL-45',        '套', 120.00,   6, 2, 0),
(3, 'PJ-0003', '密封圈',     'NBR-40x55x8',  '个', 20.00,   30, 10, 0),
(4, 'PJ-0004', '伺服驱动器', 'MR-J4-70A',    '台', 3200.00,  2, 2, 0),
(5, 'PJ-0005', '交流接触器', 'CJX2-2510',    '个', 65.00,    8, 5, 0);

INSERT INTO sp_stock_log (part_id, change_type, quantity, before_qty, after_qty, ref_id, operator_id, remark, created_at) VALUES
(1, 'IN', 12, 0, 12, NULL, 2, '初始库存', NOW()),
(2, 'IN', 6,  0, 6,  NULL, 2, '初始库存', NOW()),
(3, 'IN', 30, 0, 30, NULL, 2, '初始库存', NOW()),
(4, 'IN', 2,  0, 2,  NULL, 2, '初始库存', NOW()),
(5, 'IN', 8,  0, 8,  NULL, 2, '初始库存', NOW());
