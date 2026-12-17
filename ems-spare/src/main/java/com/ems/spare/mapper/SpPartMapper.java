package com.ems.spare.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ems.spare.entity.SpPart;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SpPartMapper extends BaseMapper<SpPart> {

    /** 取同前缀最大备件编号（含已逻辑删除行，与唯一索引 uk_part_no 一致）；pattern 形如 PJ-% */
    @Select("SELECT MAX(part_no) FROM sp_part WHERE part_no LIKE #{pattern}")
    String selectMaxPartNoByPattern(@Param("pattern") String pattern);

    /** 库存调整原子更新：结果不得为负；返回 0 表示备件不存在/已删除或调整后为负 */
    @Update("UPDATE sp_part SET stock_qty = stock_qty + #{delta} "
            + "WHERE id = #{id} AND deleted = 0 AND stock_qty + #{delta} >= 0")
    int adjustStock(@Param("id") Long id, @Param("delta") int delta);

    /** 领用原子扣减：库存不足时影响行数为 0，天然避免超卖 */
    @Update("UPDATE sp_part SET stock_qty = stock_qty - #{qty} "
            + "WHERE id = #{id} AND deleted = 0 AND stock_qty >= #{qty}")
    int deductStock(@Param("id") Long id, @Param("qty") int qty);

    @Select("SELECT stock_qty FROM sp_part WHERE id = #{id} AND deleted = 0")
    Integer selectStock(@Param("id") Long id);
}
