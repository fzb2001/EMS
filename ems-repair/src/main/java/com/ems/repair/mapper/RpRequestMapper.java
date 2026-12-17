package com.ems.repair.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ems.repair.entity.RpRequest;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface RpRequestMapper extends BaseMapper<RpRequest> {

    @Select("SELECT MAX(request_no) FROM rp_request WHERE request_no LIKE #{pattern}")
    String selectMaxNoByPattern(@Param("pattern") String pattern);
}
