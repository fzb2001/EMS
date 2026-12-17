package com.ems.stat.vo;

import java.math.BigDecimal;
import java.util.List;

public record PartsReportVO(List<PartsRowVO> rows, Summary summary) {

    public record Summary(long totalQuantity, BigDecimal totalAmount, int shortageOrderCount) {
    }
}
