package com.ems.repair.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ems.repair.entity.RpSupplement;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface RpSupplementMapper extends BaseMapper<RpSupplement> {

    @Select("SELECT MAX(supplement_no) FROM rp_supplement WHERE supplement_no LIKE #{pattern}")
    String selectMaxNoByPattern(@Param("pattern") String pattern);

    /** T52 超时扫描候选：待同意、未发过代行通知，且提交已超过 4 小时或主报修人已停用 */
    @Select("SELECT s.* FROM rp_supplement s "
            + "JOIN rp_request r ON r.id = s.request_id "
            + "JOIN sys_user u ON u.id = r.reporter_id "
            + "WHERE s.status = 'PENDING_APPROVAL' "
            + "AND s.notified_proxy_at IS NULL "
            + "AND (s.created_at <= #{deadline} OR u.status = 0) "
            + "ORDER BY s.id ASC")
    List<RpSupplement> selectTimeoutCandidates(@Param("deadline") LocalDateTime deadline);
}
