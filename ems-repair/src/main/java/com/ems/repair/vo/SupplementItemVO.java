package com.ems.repair.vo;

import java.time.LocalDateTime;

/** 补充报修项（M3 补充报修流程接入后填充，结构对齐接口文档 §6.1）。 */
public record SupplementItemVO(
        Long id,
        String supplementNo,
        String applicantName,
        String supplementDesc,
        String status,
        boolean isProxy,
        String approvedByName,
        LocalDateTime createdAt) {
}
