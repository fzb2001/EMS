package com.ems.repair.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ems.repair.entity.RpWorkOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface RpWorkOrderMapper extends BaseMapper<RpWorkOrder> {

    @Select("SELECT MAX(order_no) FROM rp_work_order WHERE order_no LIKE #{pattern}")
    String selectMaxNoByPattern(@Param("pattern") String pattern);

    @Select("SELECT * FROM rp_work_order WHERE equipment_id = #{equipmentId} "
            + "AND status IN ('PENDING','ASSIGNED','IN_PROGRESS','WAITING_CONFIRM') ORDER BY id DESC LIMIT 1")
    RpWorkOrder selectActiveByEquipment(@Param("equipmentId") Long equipmentId);

    /**
     * 加锁当前读：并发报修冲突兜底路径下，普通快照读可能看不到刚提交的工单，用锁定读读取最新已提交行。
     */
    @Select("SELECT * FROM rp_work_order WHERE equipment_id = #{equipmentId} "
            + "AND status IN ('PENDING','ASSIGNED','IN_PROGRESS','WAITING_CONFIRM') ORDER BY id DESC LIMIT 1 FOR UPDATE")
    RpWorkOrder selectActiveByEquipmentLocking(@Param("equipmentId") Long equipmentId);

    /** 在手工单量（ASSIGNED + IN_PROGRESS），按技术员分组 */
    @Select("<script>"
            + "SELECT assignee_id, COUNT(*) AS cnt FROM rp_work_order "
            + "WHERE status IN ('ASSIGNED','IN_PROGRESS') AND assignee_id IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach> "
            + "GROUP BY assignee_id"
            + "</script>")
    List<Map<String, Object>> countInHandByAssignees(@Param("ids") List<Long> ids);

    /** 用户是否存在指派给本人或由本人报修的活动工单（用户删除保护 X） */
    @Select("SELECT COUNT(*) FROM rp_work_order w LEFT JOIN rp_request r ON r.id = w.request_id "
            + "WHERE w.status IN ('PENDING','ASSIGNED','IN_PROGRESS','WAITING_CONFIRM') "
            + "AND (w.assignee_id = #{userId} OR r.reporter_id = #{userId})")
    int countActiveByUser(@Param("userId") Long userId);

    /** PM 计划已关闭工单数（执行率分子） */
    @Select("SELECT COUNT(*) FROM rp_work_order WHERE pm_plan_id = #{planId} AND order_type = 'PM' "
            + "AND status = 'CLOSED'")
    int countClosedPmOrders(@Param("planId") Long planId);

    /** PM 计划是否存在未关闭的 PM 工单（6.12.2 上一期未完成，手动生成前置校验） */
    @Select("SELECT COUNT(*) FROM rp_work_order WHERE pm_plan_id = #{planId} AND order_type = 'PM' "
            + "AND status IN ('PENDING','ASSIGNED','IN_PROGRESS','WAITING_CONFIRM')")
    int countUnfinishedPmOrders(@Param("planId") Long planId);
}
