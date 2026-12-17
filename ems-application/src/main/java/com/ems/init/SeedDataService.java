package com.ems.init;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * T56 种子数据初始化器（按执行当天动态生成，幂等）：
 * <ul>
 *   <li>7 个演示账号（密码统一 123456）、3 个部门、三级位置、4 个分类、12 台设备、8 种备件、业务字典；</li>
 *   <li>当天值班 tech01/tech02，不写当日派工游标；</li>
 *   <li>近 3 个月 36 张历史工单：覆盖 6 种状态（CLOSED 28 / CANCELLED 4 / PENDING / ASSIGNED / IN_PROGRESS / WAITING_CONFIRM 各 1）；</li>
 *   <li>活动工单同步生成设备锁，终态工单不占锁；设备状态与 I2' 一致（活动停机工单 → MAINTENANCE）；</li>
 *   <li>领用记录与库存流水一致（库存 = 入库 − 领用），系统管理员 / 设备管理员 / 技术员 / 操作员均已关联。</li>
 * </ul>
 * 幂等策略：基础主数据按唯一键 INSERT IGNORE；历史工单以 request_no 段位 9xxx 作为种子标识，
 * 已存在任意种子报修单时跳过历史生成；库存与流水只在首次生成历史时写入，并重算库存使其等于流水累计。
 */
@Service
public class SeedDataService {

    private static final Logger log = LoggerFactory.getLogger(SeedDataService.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");
    /** 演示账号统一密码 123456 的 BCrypt 哈希（已校验 matches("123456") = true） */
    private static final String DEMO_PASSWORD_HASH =
            "$2a$10$9TtHGBqa1Ugcqq6n3J5P..m9FHV4tZtRyYNx4Jkl/vnqfrl.6D5..";

    private static final long ADMIN_ID = 1L;
    private static final long EQUIP_ID = 2L;
    private static final long TECH01_ID = 3L;
    private static final long TECH02_ID = 4L;
    private static final long OP01_ID = 5L;
    private static final long SUP01_ID = 6L;
    private static final long OP02_ID = 7L;
    private static final long DEPT_A = 1L;
    private static final long DEPT_B = 2L;

    private static final String[] DEMO_USERNAMES = {"admin", "equip", "tech01", "tech02", "op01", "sup01", "op02"};
    private static final String[] SEED_EQUIPMENT_CODES = {
            "EQ-CNC-0001", "EQ-CNC-0002", "EQ-CNC-0003", "EQ-CNC-0004", "EQ-CY-0001", "EQ-CY-0002",
            "EQ-CY-0003", "EQ-HJ-0001", "EQ-HJ-0002", "EQ-HJ-0003", "EQ-TY-0001", "EQ-TY-0002"
    };

    private static final String[] FAULT_DESCS = {
            "主轴运转时有明显异响，伴随振动加大", "液压系统压力不足，动作缓慢", "伺服电机报警，无法回零",
            "接触器烧蚀，启动时打火", "气缸漏气，夹紧力不足", "冷却液泵不出水，温度偏高",
            "限位开关失灵，行程异常", "皮带打滑，转速不稳定", "变频器报过流故障",
            "导轨润滑不良，移动卡滞"
    };
    private static final String[] FAULT_CAUSES = {
            "主轴前轴承磨损导致异响", "液压泵密封老化内泄", "编码器线缆松动导致信号丢失",
            "接触器触头氧化烧蚀", "气缸密封圈老化漏气", "冷却泵叶轮堵塞",
            "限位开关触点损坏", "张紧轮松动导致皮带打滑", "负载波动引起过流保护",
            "润滑油路堵塞导致润滑不足"
    };
    private static final String[] REPAIR_ACTIONS = {
            "更换主轴前轴承并试运行", "更换液压泵密封件并补油", "重新固定编码器线缆并校准零点",
            "更换交流接触器", "更换气缸密封圈", "清理冷却泵叶轮并更换滤网",
            "更换限位开关", "调整张紧轮并更换皮带", "复位变频器并优化加减速参数",
            "疏通润滑油路并补充润滑脂"
    };

    private final JdbcTemplate jdbcTemplate;

    public SeedDataService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public SeedSummary init() {
        LocalDate today = LocalDate.now();
        seedBaseData();
        boolean historyGenerated = seedHistoryIfAbsent(today);
        seedTodayDuty(today);
        normalizeEquipmentStatus();
        jdbcTemplate.update("DELETE FROM sch_dispatch_cursor WHERE duty_date = ?", today);
        SeedSummary summary = buildSummary(historyGenerated);
        log.info("种子数据初始化：{}", summary);
        return summary;
    }

    // ------------------------------------------------------------------ 基础数据

    private void seedBaseData() {
        jdbcTemplate.update("INSERT IGNORE INTO sys_department (id, name, code, sort_order, status) VALUES "
                + "(1, '一车间', 'WS01', 1, 1), (2, '二车间', 'WS02', 2, 1), (3, '维修班组', 'REPAIR', 3, 1)");

        jdbcTemplate.update("INSERT IGNORE INTO sys_user (id, username, password_hash, real_name, phone, role, "
                + "dept_id, is_supervisor, status) VALUES "
                + "(1, 'admin', ?, '系统管理员', '13800000001', 'ADMIN', NULL, 0, 1), "
                + "(2, 'equip', ?, '王管理', '13800000002', 'EQUIP_MANAGER', NULL, 0, 1), "
                + "(3, 'tech01', ?, '李维修', '13800000003', 'TECHNICIAN', 3, 0, 1), "
                + "(4, 'tech02', ?, '王技术', '13800000004', 'TECHNICIAN', 3, 0, 1), "
                + "(5, 'op01', ?, '张生产', '13800000005', 'OPERATOR', 1, 0, 1), "
                + "(6, 'sup01', ?, '赵主管', '13800000006', 'OPERATOR', 1, 1, 1), "
                + "(7, 'op02', ?, '李二车间', '13800000007', 'OPERATOR', 2, 0, 1)",
                DEMO_PASSWORD_HASH, DEMO_PASSWORD_HASH, DEMO_PASSWORD_HASH, DEMO_PASSWORD_HASH,
                DEMO_PASSWORD_HASH, DEMO_PASSWORD_HASH, DEMO_PASSWORD_HASH);

        jdbcTemplate.update("INSERT IGNORE INTO sys_dict_item (type_code, type_name, item_code, item_label, "
                + "sort_order, status, remark) VALUES "
                + "('FAULT_TYPE', '故障类型', 'MECH', '机械故障', 1, 1, '轴承、齿轮、传动等'), "
                + "('FAULT_TYPE', '故障类型', 'ELEC', '电气故障', 2, 1, '线路、接触器、传感器等'), "
                + "('FAULT_TYPE', '故障类型', 'POWER', '电源故障', 3, 1, '供电、开关电源等'), "
                + "('FAULT_TYPE', '故障类型', 'HYD', '液压故障', 4, 1, '油路、油缸、液压泵等'), "
                + "('PART_UNIT', '备件单位', 'PCS', '个', 1, 1, NULL), "
                + "('PART_UNIT', '备件单位', 'SET', '套', 2, 1, NULL), "
                + "('PART_UNIT', '备件单位', 'M', '米', 3, 1, NULL), "
                + "('PART_UNIT', '备件单位', 'KG', '千克', 4, 1, NULL)");

        // 三级位置：厂区(10) → 车间(1、2 与 sys_department 对齐) → 产线(11、12、13)
        jdbcTemplate.update("INSERT IGNORE INTO eq_location (id, parent_id, level, name, code, sort_order) VALUES "
                + "(10, 0, 1, '一号厂区', 'PLANT01', 1), "
                + "(1, 10, 2, '一车间', 'LOC_WS01', 1), "
                + "(2, 10, 2, '二车间', 'LOC_WS02', 2), "
                + "(11, 1, 3, '精密加工线', 'LINE_A1', 1), "
                + "(12, 1, 3, '冲压线', 'LINE_A2', 2), "
                + "(13, 2, 3, '装配线', 'LINE_B1', 1)");

        jdbcTemplate.update("INSERT IGNORE INTO eq_category (id, parent_id, name, code, sort_order) VALUES "
                + "(1, 0, '数控机床', 'CNC', 1), (2, 0, '冲压设备', 'CY', 2), "
                + "(3, 0, '焊接设备', 'HJ', 3), (4, 0, '通用设备', 'TY', 4)");

        // 12 台设备（dept_id = 产线父级车间 ID：一车间=1，二车间=2）
        Object[][] equipments = {
                {1, "EQ-CNC-0001", "CNC 加工中心 1", 1, 11, 1, "VMC-850", "海天精工", "2021-03-15", "RUNNING", "主轴热变形需预热"},
                {2, "EQ-CNC-0002", "CNC 加工中心 2", 1, 11, 1, "VMC-1160", "海天精工", "2022-05-20", "RUNNING", null},
                {3, "EQ-CNC-0003", "数控车床 1", 1, 11, 1, "CK6150", "沈阳机床", "2020-08-01", "RUNNING", null},
                {4, "EQ-CNC-0004", "数控车床 2", 1, 11, 1, "CK6150", "沈阳机床", "2020-09-01", "RUNNING", null},
                {5, "EQ-CY-0001", "400T 冲压机", 2, 12, 1, "JH21-400", "扬锻", "2019-06-10", "RUNNING", "重点设备"},
                {6, "EQ-CY-0002", "250T 冲压机", 2, 12, 1, "JH21-250", "扬锻", "2021-02-18", "RUNNING", null},
                {7, "EQ-CY-0003", "160T 冲压机", 2, 12, 1, "JH21-160", "扬锻", "2022-11-03", "RUNNING", null},
                {8, "EQ-HJ-0001", "六轴焊接机器人", 3, 13, 2, "ARC-Mate 120iD", "发那科", "2023-04-12", "RUNNING", null},
                {9, "EQ-HJ-0002", "二保焊机 1", 3, 13, 2, "NBC-350", "上海通用", "2021-07-07", "RUNNING", null},
                {10, "EQ-HJ-0003", "二保焊机 2", 3, 13, 2, "NBC-350", "上海通用", "2021-07-07", "RUNNING", null},
                {11, "EQ-TY-0001", "空压机", 4, 13, 2, "GA75", "阿特拉斯", "2018-01-20", "STOPPED", "设备大修外送"},
                {12, "EQ-TY-0002", "冷却塔", 4, 12, 1, "LBC-100", "良机", "2019-09-09", "RUNNING", null}
        };
        for (Object[] e : equipments) {
            jdbcTemplate.update("INSERT IGNORE INTO eq_equipment (id, code, name, category_id, location_id, dept_id, "
                            + "model, manufacturer, purchase_date, status, manual_maintenance, qr_code_url, remark) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?)",
                    e[0], e[1], e[2], e[3], e[4], e[5], e[6], e[7], LocalDate.parse((String) e[8]), e[9],
                    "/uploads/qr/" + e[1] + ".png", e[10]);
        }

        // 8 种备件：初始入库总量 INIT 见 PartSeed，库存会在首次历史生成时按「入库 − 领用」重算
        for (PartSeed part : PARTS) {
            jdbcTemplate.update("INSERT IGNORE INTO sp_part (id, part_no, name, spec, unit, price, stock_qty, "
                            + "safety_stock, deleted) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0)",
                    part.id, part.partNo, part.name, part.spec, part.unit, part.price, part.initQty,
                    part.safetyStock);
        }
    }

    // ------------------------------------------------------------------ 当天排班

    private void seedTodayDuty(LocalDate today) {
        jdbcTemplate.update("INSERT IGNORE INTO sch_duty (duty_date, technician_id, remark, created_by, created_at) "
                + "VALUES (?, ?, '演示值班', ?, NOW()), (?, ?, '演示值班', ?, NOW())",
                today, TECH01_ID, EQUIP_ID, today, TECH02_ID, EQUIP_ID);
    }

    /** 按 I2' 归一化设备状态：存在活动停机工单 → MAINTENANCE，否则非停用/报废设备 → RUNNING */
    private void normalizeEquipmentStatus() {
        jdbcTemplate.update("UPDATE eq_equipment e SET e.status = 'MAINTENANCE', e.manual_maintenance = 0 "
                + "WHERE e.deleted = 0 AND e.status NOT IN ('STOPPED', 'SCRAPPED') "
                + "AND EXISTS (SELECT 1 FROM rp_work_order w JOIN rp_request r ON r.id = w.request_id "
                + "WHERE w.equipment_id = e.id "
                + "AND w.status IN ('PENDING', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_CONFIRM') "
                + "AND r.is_downtime = 1)");
        jdbcTemplate.update("UPDATE eq_equipment e SET e.status = 'RUNNING', e.manual_maintenance = 0 "
                + "WHERE e.deleted = 0 AND e.status NOT IN ('STOPPED', 'SCRAPPED') "
                + "AND NOT EXISTS (SELECT 1 FROM rp_work_order w JOIN rp_request r ON r.id = w.request_id "
                + "WHERE w.equipment_id = e.id "
                + "AND w.status IN ('PENDING', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_CONFIRM') "
                + "AND r.is_downtime = 1)");
    }

    // ------------------------------------------------------------------ 历史工单

    private boolean seedHistoryIfAbsent(LocalDate today) {
        Integer existing = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM rp_request WHERE request_no LIKE 'BX-________-9%'", Integer.class);
        if (existing != null && existing > 0) {
            return false;
        }
        Map<Long, List<UsagePlan>> usagesByPart = new HashMap<>();
        List<ClosedSpec> closedSpecs = new ArrayList<>();
        int closedSeq = 0;

        // 28 张已关闭故障工单：近 88 天 ~ 4 天前，按时间顺序合理分布
        for (int i = 0; i < 28; i++) {
            int dayOffset = 88 - (i * 84 / 27);
            LocalDate day = today.minusDays(dayOffset);
            long equipmentId = (i * 5 + 1) % 12 + 1; // 1..12
            if (equipmentId == 11) {
                equipmentId = 12; // 跳过停用设备 EQ-TY-0001
            }
            long deptId = equipmentId >= 8 && equipmentId <= 11 ? DEPT_B : DEPT_A;
            long reporterId = deptId == DEPT_A ? OP01_ID : OP02_ID;
            long assigneeId = i % 2 == 0 ? TECH01_ID : TECH02_ID;
            LocalDateTime assignedAt = day.atTime(8 + (i % 4), (i * 7) % 60);
            LocalDateTime createdAt = assignedAt.minusMinutes(15 + i % 20);
            int responseMin = 10 + (i * 7) % 35;
            int repairMin = 45 + (i * 37) % 136;
            int confirmMin = 15 + (i * 11) % 40;
            LocalDateTime acceptedAt = assignedAt.plusMinutes(responseMin);
            LocalDateTime completedAt = acceptedAt.plusMinutes(repairMin);
            LocalDateTime closedAt = completedAt.plusMinutes(confirmMin);
            boolean downtime = i % 3 != 0;
            String priority = i % 5 == 0 ? "URGENT" : (i % 4 == 0 ? "LOW" : "NORMAL");
            int rejectCount = i % 7 == 3 ? 1 : 0;
            int shortageFlag = i % 9 == 5 ? 1 : 0;
            BigDecimal workHours = BigDecimal.valueOf(repairMin)
                    .divide(BigDecimal.valueOf(60), 1, RoundingMode.HALF_UP);
            Integer downtimeMinutes = downtime
                    ? (int) Duration.between(createdAt, completedAt).toMinutes() : null;
            String faultDesc = FAULT_DESCS[i % FAULT_DESCS.length];
            String faultCause = FAULT_CAUSES[i % FAULT_CAUSES.length];
            String repairAction = REPAIR_ACTIONS[i % REPAIR_ACTIONS.length];

            long requestId = insertClosedRequest(today, closedSeq, equipmentId, deptId, reporterId, faultDesc,
                    priority, downtime, createdAt);
            long orderId = insertWorkOrder("GD-" + day.format(DAY) + "-9" + seq3(closedSeq), "FAULT", requestId,
                    equipmentId, deptId, assigneeId, "CLOSED", priority, assignedAt, acceptedAt, completedAt, closedAt,
                    faultCause, repairAction, workHours, downtime ? completedAt : null, downtimeMinutes, rejectCount,
                    rejectCount > 0 ? "现场未清理，要求重新试机" : null, null, shortageFlag, createdAt);

            long confirmBy = deptId == DEPT_A ? SUP01_ID : EQUIP_ID;
            insertLog(orderId, "CREATE", null, "PENDING", reporterId, "提交报修", createdAt);
            insertLog(orderId, "ASSIGN", "PENDING", "ASSIGNED", EQUIP_ID, "自动派工", assignedAt);
            insertLog(orderId, "ACCEPT", "ASSIGNED", "IN_PROGRESS", assigneeId, "接单", acceptedAt);
            insertLog(orderId, "COMPLETE", "IN_PROGRESS", "WAITING_CONFIRM", assigneeId, "报完成", completedAt);
            if (rejectCount > 0) {
                insertLog(orderId, "REJECT", "WAITING_CONFIRM", "IN_PROGRESS", confirmBy, "现场未清理，要求重新试机",
                        completedAt.plusMinutes(5));
            }
            insertLog(orderId, "CONFIRM", "WAITING_CONFIRM", "CLOSED", confirmBy, "确认关闭", closedAt);
            if (shortageFlag == 1) {
                insertLog(orderId, "SHORTAGE", "IN_PROGRESS", "IN_PROGRESS", assigneeId, "备件缺件待补",
                        acceptedAt.plusMinutes(10));
            }
            closedSpecs.add(new ClosedSpec(i, orderId, assigneeId, completedAt.plusMinutes(5)));
            closedSeq++;
        }

        // 4 张已取消工单：PENDING 撤销 2 张 + ASSIGNED 取消 2 张
        insertCancelledOrder(today, today.minusDays(20), "9201", 2, DEPT_A, OP01_ID, false, null, null, OP01_ID,
                "重复提交");
        insertCancelledOrder(today, today.minusDays(35), "9202", 5, DEPT_A, OP01_ID, true, TECH02_ID,
                today.minusDays(35).atTime(10, 0), EQUIP_ID, "计划调整，改由巡检处理");
        insertCancelledOrder(today, today.minusDays(50), "9203", 8, DEPT_B, OP02_ID, false, null, null, OP02_ID,
                "误报");
        insertCancelledOrder(today, today.minusDays(65), "9204", 12, DEPT_A, OP01_ID, true, TECH01_ID,
                today.minusDays(65).atTime(14, 0), EQUIP_ID, "重复报修");

        // 4 张活动工单（各占一台设备，状态覆盖 PENDING / ASSIGNED / IN_PROGRESS / WAITING_CONFIRM）
        insertPendingActive(today);
        insertAssignedActive(today);
        insertInProgressActive(today);
        insertWaitingConfirmActive(today);

        // 备件领用计划：挂在部分已关闭工单上（金额 = 数量 × 领用时单价）
        LocalDateTime now = LocalDateTime.now();
        for (ClosedSpec spec : closedSpecs) {
            int i = spec.index;
            if (i % 2 == 0) {
                addUsage(usagesByPart, 3, 2, spec, spec.completedAt.minusMinutes(10));
            }
            if (i % 3 == 0) {
                addUsage(usagesByPart, 1, 1, spec, spec.completedAt.minusMinutes(8));
            }
            if (i % 4 == 1) {
                addUsage(usagesByPart, 2, 1, spec, spec.completedAt.minusMinutes(6));
            }
            if (i % 10 == 0) {
                addUsage(usagesByPart, 4, 1, spec, spec.completedAt.minusMinutes(5));
            }
            if (i % 5 == 2) {
                addUsage(usagesByPart, 5, 1, spec, spec.completedAt.minusMinutes(4));
            }
            if (i % 6 == 4) {
                addUsage(usagesByPart, 6, 1, spec, spec.completedAt.minusMinutes(3));
            }
            if (i % 7 == 5) {
                addUsage(usagesByPart, 7, 1, spec, spec.completedAt.minusMinutes(2));
            }
            if (i % 8 == 6) {
                addUsage(usagesByPart, 8, 2, spec, spec.completedAt.minusMinutes(1));
            }
        }
        insertUsagesAndStock(today, usagesByPart, now);
        return true;
    }

    private void addUsage(Map<Long, List<UsagePlan>> usagesByPart, long partId, int quantity, ClosedSpec spec,
                          LocalDateTime usedAt) {
        usagesByPart.computeIfAbsent(partId, key -> new ArrayList<>())
                .add(new UsagePlan(partId, quantity, spec.orderId, spec.assigneeId, usedAt));
    }

    private long insertClosedRequest(LocalDate today, int seq, long equipmentId, long deptId, long reporterId,
                                     String faultDesc, String priority, boolean downtime, LocalDateTime createdAt) {
        String requestNo = "BX-" + createdAt.toLocalDate().format(DAY) + "-9" + seq3(seq);
        return insertAndReturnId("INSERT INTO rp_request (request_no, equipment_id, dept_id, reporter_id, "
                        + "fault_desc, priority, is_downtime, downtime_start, status, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'SUBMITTED', ?)",
                requestNo, equipmentId, deptId, reporterId, faultDesc, priority, downtime ? 1 : 0,
                downtime ? createdAt : null, createdAt);
    }

    private void insertCancelledOrder(LocalDate today, LocalDate day, String seq2, long equipmentId, long deptId,
                                      long reporterId, boolean wasAssigned, Long assigneeId, LocalDateTime assignedAt,
                                      long cancelBy, String reason) {
        LocalDateTime createdAt = day.atTime(9, 0);
        LocalDateTime cancelledAt = (assignedAt != null ? assignedAt : createdAt).plusMinutes(wasAssigned ? 60 : 25);
        long requestId = insertAndReturnId("INSERT INTO rp_request (request_no, equipment_id, dept_id, reporter_id, "
                        + "fault_desc, priority, is_downtime, status, cancel_reason, cancelled_at, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, 'NORMAL', 0, 'CANCELLED', ?, ?, ?)",
                "BX-" + day.format(DAY) + "-" + seq2, equipmentId, deptId, reporterId,
                FAULT_DESCS[(int) (equipmentId % FAULT_DESCS.length)], reason, cancelledAt, createdAt);
        long orderId = insertAndReturnId("INSERT INTO rp_work_order (order_no, order_type, request_id, equipment_id, "
                        + "dept_id, assignee_id, status, priority, assigned_at, cancelled_at, cancel_reason, "
                        + "version, created_at) VALUES (?, 'FAULT', ?, ?, ?, ?, 'CANCELLED', 'NORMAL', ?, ?, ?, 0, ?)",
                "GD-" + day.format(DAY) + "-" + seq2, requestId, equipmentId, deptId, assigneeId, assignedAt,
                cancelledAt, reason, createdAt);
        insertLog(orderId, "CREATE", null, "PENDING", reporterId, "提交报修", createdAt);
        if (wasAssigned) {
            insertLog(orderId, "ASSIGN", "PENDING", "ASSIGNED", EQUIP_ID, "自动派工", assignedAt);
            insertLog(orderId, "CANCEL", "ASSIGNED", "CANCELLED", cancelBy, reason, cancelledAt);
        } else {
            insertLog(orderId, "CANCEL", "PENDING", "CANCELLED", cancelBy, reason, cancelledAt);
        }
    }

    private void insertPendingActive(LocalDate today) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime createdAt = now.minusHours(2);
        long equipmentId = 10; // EQ-HJ-0003 二车间
        long requestId = insertAndReturnId("INSERT INTO rp_request (request_no, equipment_id, dept_id, reporter_id, "
                        + "fault_desc, priority, is_downtime, status, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, 'NORMAL', 0, 'SUBMITTED', ?)",
                "BX-" + today.format(DAY) + "-9101", equipmentId, DEPT_B, OP02_ID,
                "焊机送丝不稳定，待人工调度", createdAt);
        long orderId = insertAndReturnId("INSERT INTO rp_work_order (order_no, order_type, request_id, equipment_id, "
                        + "dept_id, assignee_id, status, priority, version, created_at) "
                        + "VALUES (?, 'FAULT', ?, ?, ?, NULL, 'PENDING', 'NORMAL', 0, ?)",
                "GD-" + today.format(DAY) + "-9101", requestId, equipmentId, DEPT_B, createdAt);
        insertLockRow(equipmentId, orderId, OP02_ID, createdAt);
        insertLog(orderId, "CREATE", null, "PENDING", OP02_ID, "提交报修（待人工调度演示）", createdAt);
    }

    private void insertAssignedActive(LocalDate today) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime assignedAt = now.minusHours(3);
        LocalDateTime createdAt = assignedAt.minusMinutes(10);
        long equipmentId = 6; // EQ-CY-0002 一车间
        long requestId = insertAndReturnId("INSERT INTO rp_request (request_no, equipment_id, dept_id, reporter_id, "
                        + "fault_desc, priority, is_downtime, status, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, 'URGENT', 0, 'SUBMITTED', ?)",
                "BX-" + today.format(DAY) + "-9102", equipmentId, DEPT_A, OP01_ID,
                "冲压机滑块下行偶发卡滞，紧急处理", createdAt);
        long orderId = insertAndReturnId("INSERT INTO rp_work_order (order_no, order_type, request_id, equipment_id, "
                        + "dept_id, assignee_id, status, priority, assigned_at, version, created_at) "
                        + "VALUES (?, 'FAULT', ?, ?, ?, ?, 'ASSIGNED', 'URGENT', ?, 0, ?)",
                "GD-" + today.format(DAY) + "-9102", requestId, equipmentId, DEPT_A, TECH01_ID, assignedAt,
                createdAt);
        insertLockRow(equipmentId, orderId, OP01_ID, createdAt);
        insertLog(orderId, "CREATE", null, "PENDING", OP01_ID, "提交报修", createdAt);
        insertLog(orderId, "ASSIGN", "PENDING", "ASSIGNED", EQUIP_ID, "自动派工", assignedAt);
    }

    private void insertInProgressActive(LocalDate today) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime createdAt = now.minusHours(4);
        LocalDateTime assignedAt = createdAt.plusMinutes(5);
        LocalDateTime acceptedAt = assignedAt.plusMinutes(10);
        long equipmentId = 7; // EQ-CY-0003 一车间
        long requestId = insertAndReturnId("INSERT INTO rp_request (request_no, equipment_id, dept_id, reporter_id, "
                        + "fault_desc, priority, is_downtime, downtime_start, status, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, 'NORMAL', 1, ?, 'SUBMITTED', ?)",
                "BX-" + today.format(DAY) + "-9103", equipmentId, DEPT_A, OP01_ID,
                "冲压机液压系统压力不足，设备已停机", createdAt, createdAt);
        long orderId = insertAndReturnId("INSERT INTO rp_work_order (order_no, order_type, request_id, equipment_id, "
                        + "dept_id, assignee_id, status, priority, assigned_at, accepted_at, version, created_at) "
                        + "VALUES (?, 'FAULT', ?, ?, ?, ?, 'IN_PROGRESS', 'NORMAL', ?, ?, 0, ?)",
                "GD-" + today.format(DAY) + "-9103", requestId, equipmentId, DEPT_A, TECH02_ID, assignedAt,
                acceptedAt, createdAt);
        insertLockRow(equipmentId, orderId, OP01_ID, createdAt);
        insertLog(orderId, "CREATE", null, "PENDING", OP01_ID, "提交报修", createdAt);
        insertLog(orderId, "ASSIGN", "PENDING", "ASSIGNED", EQUIP_ID, "自动派工", assignedAt);
        insertLog(orderId, "ACCEPT", "ASSIGNED", "IN_PROGRESS", TECH02_ID, "接单", acceptedAt);
    }

    private void insertWaitingConfirmActive(LocalDate today) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime createdAt = now.minusHours(6);
        LocalDateTime assignedAt = createdAt.plusMinutes(5);
        LocalDateTime acceptedAt = assignedAt.plusMinutes(10);
        LocalDateTime completedAt = now.minusMinutes(30);
        int downtimeMinutes = (int) Duration.between(createdAt, completedAt).toMinutes();
        long equipmentId = 9; // EQ-HJ-0002 二车间
        long requestId = insertAndReturnId("INSERT INTO rp_request (request_no, equipment_id, dept_id, reporter_id, "
                        + "fault_desc, priority, is_downtime, downtime_start, status, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, 'NORMAL', 1, ?, 'SUBMITTED', ?)",
                "BX-" + today.format(DAY) + "-9104", equipmentId, DEPT_B, OP02_ID,
                "二保焊机送丝电机异响，已停机待确认", createdAt, createdAt);
        long orderId = insertAndReturnId("INSERT INTO rp_work_order (order_no, order_type, request_id, equipment_id, "
                        + "dept_id, assignee_id, status, priority, assigned_at, accepted_at, completed_at, "
                        + "fault_cause, repair_action, work_hours, recovery_time, downtime_minutes, version, "
                        + "created_at) VALUES (?, 'FAULT', ?, ?, ?, ?, 'WAITING_CONFIRM', 'NORMAL', ?, ?, ?, ?, ?, ?, ?, ?, 0, ?)",
                "GD-" + today.format(DAY) + "-9104", requestId, equipmentId, DEPT_B, TECH01_ID, assignedAt,
                acceptedAt, completedAt, "送丝电机轴承磨损导致异响", "更换送丝电机轴承并试运行",
                new BigDecimal("1.5"), completedAt, downtimeMinutes, createdAt);
        insertLockRow(equipmentId, orderId, OP02_ID, createdAt);
        insertLog(orderId, "CREATE", null, "PENDING", OP02_ID, "提交报修", createdAt);
        insertLog(orderId, "ASSIGN", "PENDING", "ASSIGNED", EQUIP_ID, "自动派工", assignedAt);
        insertLog(orderId, "ACCEPT", "ASSIGNED", "IN_PROGRESS", TECH01_ID, "接单", acceptedAt);
        insertLog(orderId, "COMPLETE", "IN_PROGRESS", "WAITING_CONFIRM", TECH01_ID, "报完成", completedAt);
    }

    private void insertUsagesAndStock(LocalDate today, Map<Long, List<UsagePlan>> usagesByPart, LocalDateTime now) {
        LocalDateTime inboundAt = today.minusDays(95).atTime(8, 0);
        for (PartSeed part : PARTS) {
            List<UsagePlan> plans = usagesByPart.getOrDefault(part.id, List.of());
            int before = part.initQty;
            jdbcTemplate.update("INSERT INTO sp_stock_log (part_id, change_type, quantity, before_qty, after_qty, "
                            + "ref_id, operator_id, remark, created_at) VALUES (?, 'IN', ?, 0, ?, NULL, ?, "
                            + "'种子初始库存', ?)",
                    part.id, part.initQty, part.initQty, EQUIP_ID, inboundAt);
            plans.sort(Comparator.comparing(UsagePlan::usedAt));
            for (UsagePlan plan : plans) {
                BigDecimal amount = part.price.multiply(BigDecimal.valueOf(plan.quantity))
                        .setScale(2, RoundingMode.HALF_UP);
                jdbcTemplate.update("INSERT INTO sp_usage (work_order_id, part_id, quantity, unit_price, amount, "
                                + "used_by, used_at, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                        plan.workOrderId, plan.partId, plan.quantity, part.price, amount, plan.usedBy,
                        plan.usedAt, plan.usedAt);
                int after = before - plan.quantity;
                jdbcTemplate.update("INSERT INTO sp_stock_log (part_id, change_type, quantity, before_qty, after_qty, "
                                + "ref_id, operator_id, remark, created_at) VALUES (?, 'OUT', ?, ?, ?, ?, ?, "
                                + "'种子领用', ?)",
                        part.id, plan.quantity, before, after, plan.workOrderId, plan.usedBy, plan.usedAt);
                before = after;
            }
            jdbcTemplate.update("UPDATE sp_part SET stock_qty = ? WHERE id = ?", before, part.id);
        }
    }

    // ------------------------------------------------------------------ 公共 helper

    private long insertWorkOrder(String orderNo, String orderType, long requestId, long equipmentId, long deptId,
                                 Long assigneeId, String status, String priority, LocalDateTime assignedAt,
                                 LocalDateTime acceptedAt, LocalDateTime completedAt, LocalDateTime closedAt,
                                 String faultCause, String repairAction, BigDecimal workHours,
                                 LocalDateTime recoveryTime, Integer downtimeMinutes, int rejectCount,
                                 String rejectReason, String cancelReason, int shortageFlag,
                                 LocalDateTime createdAt) {
        return insertAndReturnId("INSERT INTO rp_work_order (order_no, order_type, request_id, equipment_id, dept_id, "
                        + "assignee_id, status, priority, assigned_at, accepted_at, completed_at, closed_at, "
                        + "fault_cause, repair_action, work_hours, recovery_time, downtime_minutes, reject_count, "
                        + "reject_reason, cancel_reason, shortage_flag, version, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?)",
                orderNo, orderType, requestId, equipmentId, deptId, assigneeId, status, priority, assignedAt,
                acceptedAt, completedAt, closedAt, faultCause, repairAction, workHours, recoveryTime,
                downtimeMinutes, rejectCount, rejectReason, cancelReason, shortageFlag, createdAt);
    }

    private void insertLockRow(long equipmentId, long workOrderId, long lockedBy, LocalDateTime lockedAt) {
        jdbcTemplate.update("INSERT INTO rp_equipment_lock (equipment_id, work_order_id, locked_at, locked_by) "
                + "VALUES (?, ?, ?, ?)", equipmentId, workOrderId, lockedAt, lockedBy);
    }

    private void insertLog(long workOrderId, String action, String fromStatus, String toStatus, long operatorId,
                           String remark, LocalDateTime createdAt) {
        jdbcTemplate.update("INSERT INTO rp_work_order_log (work_order_id, action, from_status, to_status, "
                        + "operator_id, remark, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                workOrderId, action, fromStatus, toStatus, operatorId, remark, createdAt);
    }

    private long insertAndReturnId(String sql, Object... args) {
        jdbcTemplate.update(sql, args);
        Long id = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return id == null ? 0L : id;
    }

    private String seq3(int seq) {
        return String.format("%03d", seq);
    }

    private SeedSummary buildSummary(boolean historyGenerated) {
        int users = count("SELECT COUNT(*) FROM sys_user WHERE username IN ('admin','equip','tech01','tech02','op01',"
                + "'sup01','op02')");
        int equipment = count("SELECT COUNT(*) FROM eq_equipment WHERE code IN ('EQ-CNC-0001','EQ-CNC-0002',"
                + "'EQ-CNC-0003','EQ-CNC-0004','EQ-CY-0001','EQ-CY-0002','EQ-CY-0003','EQ-HJ-0001','EQ-HJ-0002',"
                + "'EQ-HJ-0003','EQ-TY-0001','EQ-TY-0002')");
        int parts = count("SELECT COUNT(*) FROM sp_part WHERE part_no IN ('PJ-0001','PJ-0002','PJ-0003','PJ-0004',"
                + "'PJ-0005','PJ-0006','PJ-0007','PJ-0008')");
        int workOrders = count("SELECT COUNT(*) FROM rp_work_order w JOIN rp_request r ON r.id = w.request_id "
                + "WHERE r.request_no LIKE 'BX-________-9%'");
        int active = count("SELECT COUNT(*) FROM rp_work_order w JOIN rp_request r ON r.id = w.request_id "
                + "WHERE r.request_no LIKE 'BX-________-9%' "
                + "AND w.status IN ('PENDING','ASSIGNED','IN_PROGRESS','WAITING_CONFIRM')");
        int closed = count("SELECT COUNT(*) FROM rp_work_order w JOIN rp_request r ON r.id = w.request_id "
                + "WHERE r.request_no LIKE 'BX-________-9%' AND w.status = 'CLOSED'");
        int cancelled = count("SELECT COUNT(*) FROM rp_work_order w JOIN rp_request r ON r.id = w.request_id "
                + "WHERE r.request_no LIKE 'BX-________-9%' AND w.status = 'CANCELLED'");
        int locks = count("SELECT COUNT(*) FROM rp_equipment_lock l JOIN rp_work_order w ON w.id = l.work_order_id "
                + "JOIN rp_request r ON r.id = w.request_id WHERE r.request_no LIKE 'BX-________-9%'");
        Integer dutyToday = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sch_duty WHERE duty_date = ?",
                Integer.class, LocalDate.now());
        int usages = count("SELECT COUNT(*) FROM sp_usage u JOIN rp_work_order w ON w.id = u.work_order_id "
                + "JOIN rp_request r ON r.id = w.request_id WHERE r.request_no LIKE 'BX-________-9%'");
        return new SeedSummary(historyGenerated, users, equipment, parts, workOrders, active, closed, cancelled,
                locks, dutyToday == null ? 0 : dutyToday, usages);
    }

    private int count(String sql) {
        Integer value = jdbcTemplate.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }

    // ------------------------------------------------------------------ 种子计划常量与记录

    private static final PartSeed[] PARTS = {
            new PartSeed(1, "PJ-0001", "主轴轴承", "SKF-6205-2RS", "个", new BigDecimal("380.00"), 40, 4),
            new PartSeed(2, "PJ-0002", "弹性联轴器", "XL-45", "套", new BigDecimal("120.00"), 30, 2),
            new PartSeed(3, "PJ-0003", "密封圈", "NBR-40x55x8", "个", new BigDecimal("20.00"), 100, 10),
            new PartSeed(4, "PJ-0004", "伺服驱动器", "MR-J4-70A", "台", new BigDecimal("3200.00"), 8, 2),
            new PartSeed(5, "PJ-0005", "交流接触器", "CJX2-2510", "个", new BigDecimal("65.00"), 50, 5),
            new PartSeed(6, "PJ-0006", "变频器风扇", "FAN-24V", "个", new BigDecimal("45.00"), 60, 10),
            new PartSeed(7, "PJ-0007", "气缸密封套件", "SC-63-KIT", "套", new BigDecimal("95.00"), 25, 3),
            new PartSeed(8, "PJ-0008", "接近开关", "LJ12A3-4-Z/BX", "个", new BigDecimal("35.00"), 70, 10)
    };

    public record SeedSummary(boolean historyGenerated, int users, int equipment, int parts, int workOrders,
                              int activeOrders, int closedOrders, int cancelledOrders, int equipmentLocks,
                              int dutyToday, int usages) {
    }

    private record PartSeed(long id, String partNo, String name, String spec, String unit, BigDecimal price,
                            int initQty, int safetyStock) {
    }

    private record ClosedSpec(int index, long orderId, long assigneeId, LocalDateTime completedAt) {
    }

    private record UsagePlan(long partId, int quantity, long workOrderId, long usedBy, LocalDateTime usedAt) {
    }
}
