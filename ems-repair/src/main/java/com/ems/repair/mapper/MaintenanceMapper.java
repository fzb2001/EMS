package com.ems.repair.mapper;

import com.ems.repair.mapper.row.EquipmentStateRow;
import com.ems.repair.mapper.row.LockIssueRow;
import com.ems.repair.mapper.row.OrphanOrderRow;
import com.ems.repair.mapper.row.ShortageOrderRow;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

/**
 * M4 定时任务只读巡检 / 汇总 SQL（对应《02 数据库设计》§5 三条巡检 SQL 与 §10 缺件汇总）。
 */
@Mapper
public interface MaintenanceMapper {

    /** 巡检 ①：终态工单仍占锁 */
    @Select("""
            SELECT l.equipment_id AS equipmentId, l.work_order_id AS workOrderId
            FROM rp_equipment_lock l
            JOIN rp_work_order w ON w.id = l.work_order_id
            WHERE w.status IN ('CLOSED', 'CANCELLED')
            ORDER BY l.equipment_id ASC
            """)
    List<LockIssueRow> selectTerminalHeldLocks();

    /** 巡检 ②：活动工单无锁 */
    @Select("""
            SELECT w.id AS workOrderId, w.order_no AS orderNo, w.equipment_id AS equipmentId
            FROM rp_work_order w
            LEFT JOIN rp_equipment_lock l ON l.work_order_id = w.id
            WHERE w.status IN ('PENDING', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_CONFIRM')
              AND l.equipment_id IS NULL
            ORDER BY w.id ASC
            """)
    List<OrphanOrderRow> selectActiveOrdersWithoutLock();

    /** 巡检 ③：非停用/报废设备的状态与 I2'  EXPECTED 状态比对所需数据 */
    @Select("""
            SELECT e.id AS equipmentId, e.status AS status, e.manual_maintenance AS manualMaintenance,
                   EXISTS(SELECT 1 FROM rp_work_order w
                          JOIN rp_request r ON r.id = w.request_id
                          WHERE w.equipment_id = e.id
                            AND w.status IN ('PENDING', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_CONFIRM')
                            AND r.is_downtime = 1) AS hasActiveDowntime
            FROM eq_equipment e
            WHERE e.deleted = 0
              AND e.status NOT IN ('STOPPED', 'SCRAPPED')
            ORDER BY e.id ASC
            """)
    List<EquipmentStateRow> selectEquipmentStates();

    /** 设备是否存在活动停机工单（重算设备状态使用） */
    @Select("""
            SELECT EXISTS(SELECT 1 FROM rp_work_order w
                          JOIN rp_request r ON r.id = w.request_id
                          WHERE w.equipment_id = #{equipmentId}
                            AND w.status IN ('PENDING', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_CONFIRM')
                            AND r.is_downtime = 1)
            """)
    int existsActiveDowntime(@Param("equipmentId") Long equipmentId);

    /** 补锁：设备已存在锁（脏数据：同设备多个活动工单）时忽略，不中断巡检 */
    @Insert("INSERT IGNORE INTO rp_equipment_lock (equipment_id, work_order_id, locked_at, locked_by) "
            + "VALUES (#{equipmentId}, #{workOrderId}, NOW(), #{lockedBy})")
    int insertLockIgnore(@Param("equipmentId") Long equipmentId, @Param("workOrderId") Long workOrderId,
                         @Param("lockedBy") Long lockedBy);

    /** 缺件汇总：统计期内 action='SHORTAGE' 的工单（去重） */
    @Select("""
            SELECT w.id AS workOrderId, w.order_no AS orderNo, w.equipment_id AS equipmentId,
                   e.name AS equipmentName
            FROM rp_work_order_log l
            JOIN rp_work_order w ON w.id = l.work_order_id
            LEFT JOIN eq_equipment e ON e.id = w.equipment_id
            WHERE l.action = 'SHORTAGE'
              AND l.created_at >= #{start}
              AND l.created_at < #{endExclusive}
            GROUP BY w.id, w.order_no, w.equipment_id, e.name
            ORDER BY w.id ASC
            """)
    List<ShortageOrderRow> selectShortageOrders(@Param("start") LocalDateTime start,
                                                @Param("endExclusive") LocalDateTime endExclusive);
}
