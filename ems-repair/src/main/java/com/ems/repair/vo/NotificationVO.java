package com.ems.repair.vo;

import java.time.LocalDateTime;

/**
 * 站内通知列表项。
 */
public record NotificationVO(
        Long id,
        String msgType,
        String msgTypeLabel,
        String title,
        String content,
        String refType,
        Long refId,
        boolean isRead,
        LocalDateTime readAt,
        LocalDateTime createdAt) {
}
