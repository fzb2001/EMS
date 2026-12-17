package com.ems.spare.dto;

public record PartQuery(int pageNum, int pageSize, String keyword, Boolean lowStock) {
}
