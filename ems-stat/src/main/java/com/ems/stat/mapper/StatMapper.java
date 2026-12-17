package com.ems.stat.mapper;

import com.ems.stat.mapper.row.EquipmentScopeRow;
import com.ems.stat.mapper.row.FaultAggRow;
import com.ems.stat.mapper.row.PartConsumptionRow;
import com.ems.stat.mapper.row.TimelyRow;
import com.ems.stat.mapper.row.WorkloadRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 统计只读聚合 SQL（口径见《开发文档》6.15 与《04 核心业务模块设计》§11）。
 * 全部实时聚合，不做预聚合表与缓存。
 */
@Mapper
public interface StatMapper {

    /** 筛选范围内的设备（含分类/车间名称），用于设备维度明细与分类/车间维度聚合 */
    @Select("""
            <script>
            SELECT e.id AS equipmentId, e.code AS equipmentCode, e.name AS equipmentName,
                   e.dept_id AS deptId, d.name AS deptName, d.code AS deptCode,
                   e.category_id AS categoryId, c.name AS categoryName, c.code AS categoryCode
            FROM eq_equipment e
            LEFT JOIN sys_department d ON d.id = e.dept_id
            LEFT JOIN eq_category c ON c.id = e.category_id
            WHERE e.deleted = 0
            <if test="deptId != null"> AND e.dept_id = #{deptId}</if>
            <if test="categoryId != null"> AND e.category_id = #{categoryId}</if>
            ORDER BY e.id ASC
            </script>
            """)
    List<EquipmentScopeRow> selectEquipmentScope(@Param("deptId") Long deptId,
                                                 @Param("categoryId") Long categoryId);

    /** 故障类按设备聚合：仅已关闭故障工单且 closed_at 落在 [start, endExclusive) */
    @Select("""
            <script>
            SELECT w.equipment_id AS equipmentId,
                   COUNT(*) AS faultCount,
                   COALESCE(SUM(w.downtime_minutes), 0) AS downtimeMinutes,
                   COALESCE(SUM(TIMESTAMPDIFF(SECOND, w.accepted_at, w.completed_at)), 0) AS repairSeconds,
                   COALESCE(SUM(TIMESTAMPDIFF(SECOND, w.assigned_at, w.accepted_at)), 0) AS responseSeconds
            FROM rp_work_order w
            JOIN eq_equipment e ON e.id = w.equipment_id
            WHERE w.order_type = 'FAULT'
              AND w.status = 'CLOSED'
              AND w.closed_at &gt;= #{start}
              AND w.closed_at &lt; #{endExclusive}
            <if test="deptId != null"> AND w.dept_id = #{deptId}</if>
            <if test="categoryId != null"> AND e.category_id = #{categoryId}</if>
            GROUP BY w.equipment_id
            </script>
            """)
    List<FaultAggRow> selectFaultAgg(@Param("start") LocalDateTime start,
                                     @Param("endExclusive") LocalDateTime endExclusive,
                                     @Param("deptId") Long deptId,
                                     @Param("categoryId") Long categoryId);

    /** 人员工作量：接单/完成/关闭按各自时间落在统计期内计数，驳回次数 Σ reject_count，工时按 completed_at 落在期内 */
    @Select("""
            <script>
            SELECT w.assignee_id AS userId, u.real_name AS userName,
                   SUM(CASE WHEN w.assigned_at &gt;= #{start} AND w.assigned_at &lt; #{endExclusive}
                            THEN 1 ELSE 0 END) AS acceptedCount,
                   SUM(CASE WHEN w.completed_at &gt;= #{start} AND w.completed_at &lt; #{endExclusive}
                            THEN 1 ELSE 0 END) AS completedCount,
                   SUM(CASE WHEN w.closed_at &gt;= #{start} AND w.closed_at &lt; #{endExclusive}
                            THEN 1 ELSE 0 END) AS closedCount,
                   COALESCE(SUM(w.reject_count), 0) AS rejectCount,
                   COALESCE(SUM(CASE WHEN w.completed_at &gt;= #{start} AND w.completed_at &lt; #{endExclusive}
                                     THEN w.work_hours END), 0) AS workHours
            FROM rp_work_order w
            LEFT JOIN sys_user u ON u.id = w.assignee_id
            LEFT JOIN eq_equipment e ON e.id = w.equipment_id
            WHERE w.assignee_id IS NOT NULL
            <if test="deptId != null"> AND w.dept_id = #{deptId}</if>
            <if test="categoryId != null"> AND e.category_id = #{categoryId}</if>
            <if test="userId != null"> AND w.assignee_id = #{userId}</if>
            GROUP BY w.assignee_id, u.real_name
            ORDER BY w.assignee_id ASC
            </script>
            """)
    List<WorkloadRow> selectWorkload(@Param("start") LocalDateTime start,
                                     @Param("endExclusive") LocalDateTime endExclusive,
                                     @Param("deptId") Long deptId,
                                     @Param("categoryId") Long categoryId,
                                     @Param("userId") Long userId);

    /** 备件消耗：按领用时间落在统计期内聚合，金额倒序 */
    @Select("""
            <script>
            SELECT u.part_id AS partId, p.part_no AS partNo, p.name AS partName, p.spec AS spec, p.unit AS unit,
                   SUM(u.quantity) AS quantity, SUM(u.amount) AS amount
            FROM sp_usage u
            JOIN sp_part p ON p.id = u.part_id
            LEFT JOIN rp_work_order w ON w.id = u.work_order_id
            LEFT JOIN eq_equipment e ON e.id = w.equipment_id
            WHERE u.used_at &gt;= #{start} AND u.used_at &lt; #{endExclusive}
            <if test="deptId != null"> AND w.dept_id = #{deptId}</if>
            <if test="categoryId != null"> AND e.category_id = #{categoryId}</if>
            GROUP BY u.part_id, p.part_no, p.name, p.spec, p.unit
            ORDER BY SUM(u.amount) DESC, u.part_id ASC
            </script>
            """)
    List<PartConsumptionRow> selectPartConsumption(@Param("start") LocalDateTime start,
                                                   @Param("endExclusive") LocalDateTime endExclusive,
                                                   @Param("deptId") Long deptId,
                                                   @Param("categoryId") Long categoryId);

    /** 缺件工单数：shortage_flag=1 且已关闭 */
    @Select("""
            <script>
            SELECT COUNT(*)
            FROM rp_work_order w
            LEFT JOIN eq_equipment e ON e.id = w.equipment_id
            WHERE w.shortage_flag = 1
              AND w.status = 'CLOSED'
              AND w.closed_at &gt;= #{start}
              AND w.closed_at &lt; #{endExclusive}
            <if test="deptId != null"> AND w.dept_id = #{deptId}</if>
            <if test="categoryId != null"> AND e.category_id = #{categoryId}</if>
            </script>
            """)
    int countShortageClosed(@Param("start") LocalDateTime start,
                            @Param("endExclusive") LocalDateTime endExclusive,
                            @Param("deptId") Long deptId,
                            @Param("categoryId") Long categoryId);

    /** 统计期内完成工单的工时合计（completed_at 落在期内） */
    @Select("""
            <script>
            SELECT COALESCE(SUM(w.work_hours), 0)
            FROM rp_work_order w
            LEFT JOIN eq_equipment e ON e.id = w.equipment_id
            WHERE w.completed_at &gt;= #{start}
              AND w.completed_at &lt; #{endExclusive}
              AND w.work_hours IS NOT NULL
            <if test="deptId != null"> AND w.dept_id = #{deptId}</if>
            <if test="categoryId != null"> AND e.category_id = #{categoryId}</if>
            </script>
            """)
    BigDecimal sumWorkHours(@Param("start") LocalDateTime start,
                            @Param("endExclusive") LocalDateTime endExclusive,
                            @Param("deptId") Long deptId,
                            @Param("categoryId") Long categoryId);

    /**
     * 工单及时率（《开发文档》6.5）：分母为统计期内已关闭紧急工单数，
     * 分子为其中 closed_at - assigned_at ≤ 2 小时 的工单数。
     */
    @Select("""
            <script>
            SELECT COUNT(*) AS urgentCount,
                   COALESCE(SUM(CASE WHEN w.closed_at &lt;= DATE_ADD(w.assigned_at, INTERVAL 2 HOUR)
                                     THEN 1 ELSE 0 END), 0) AS timelyCount
            FROM rp_work_order w
            LEFT JOIN eq_equipment e ON e.id = w.equipment_id
            WHERE w.status = 'CLOSED'
              AND w.priority = 'URGENT'
              AND w.order_type = 'FAULT'
              AND w.assigned_at IS NOT NULL
              AND w.closed_at &gt;= #{start}
              AND w.closed_at &lt; #{endExclusive}
            <if test="deptId != null"> AND w.dept_id = #{deptId}</if>
            <if test="categoryId != null"> AND e.category_id = #{categoryId}</if>
            </script>
            """)
    TimelyRow selectTimelyCounts(@Param("start") LocalDateTime start,
                                 @Param("endExclusive") LocalDateTime endExclusive,
                                 @Param("deptId") Long deptId,
                                 @Param("categoryId") Long categoryId);
}
