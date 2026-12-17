package com.ems.stat.vo;

import java.util.List;

public record FaultReportVO(FaultSummaryVO summary, List<FaultRowVO> rows) {
}
