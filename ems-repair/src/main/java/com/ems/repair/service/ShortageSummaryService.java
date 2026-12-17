package com.ems.repair.service;

import com.ems.common.enums.MessageType;
import com.ems.common.enums.Role;
import com.ems.repair.mapper.MaintenanceMapper;
import com.ems.repair.mapper.NtMessageMapper;
import com.ems.repair.mapper.row.ShortageOrderRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * T54 缺件汇总（每日 09:00）：统计昨日 action='SHORTAGE' 的工单（按工单去重），
 * 向全体设备管理员发送一条 SHORTAGE_MARKED 汇总站内信；无缺件记录时不发送。
 */
@Service
public class ShortageSummaryService {

    private static final Logger log = LoggerFactory.getLogger(ShortageSummaryService.class);
    private static final int CONTENT_MAX_LENGTH = 500;

    private final MaintenanceMapper maintenanceMapper;
    private final NtMessageMapper messageMapper;
    private final NotifyService notifyService;

    public ShortageSummaryService(MaintenanceMapper maintenanceMapper, NtMessageMapper messageMapper,
                                  NotifyService notifyService) {
        this.maintenanceMapper = maintenanceMapper;
        this.messageMapper = messageMapper;
        this.notifyService = notifyService;
    }

    public ShortageSummaryResult summarizeYesterday() {
        LocalDate yesterday = LocalDate.now().minusDays(1);
        LocalDateTime start = yesterday.atStartOfDay();
        LocalDateTime endExclusive = LocalDate.now().atStartOfDay();
        List<ShortageOrderRow> orders = maintenanceMapper.selectShortageOrders(start, endExclusive);
        if (orders.isEmpty()) {
            log.info("缺件汇总：昨日（{}）无缺件标记工单", yesterday);
            return new ShortageSummaryResult(0, 0);
        }
        List<Long> receivers = messageMapper.selectEnabledUserIdsByRole(Role.EQUIP_MANAGER.name());
        if (receivers.isEmpty()) {
            log.warn("缺件汇总：昨日缺件工单 {} 张，但无启用的设备管理员可通知", orders.size());
            return new ShortageSummaryResult(orders.size(), 0);
        }
        String detail = orders.stream()
                .map(order -> order.getOrderNo() + "（"
                        + (order.getEquipmentName() == null ? "设备" : order.getEquipmentName()) + "）")
                .collect(Collectors.joining("、"));
        String content = "昨日共 " + orders.size() + " 张工单标记缺件待补：" + detail;
        if (content.length() > CONTENT_MAX_LENGTH) {
            content = content.substring(0, CONTENT_MAX_LENGTH - 1) + "…";
        }
        notifyService.sendAfterCommit(receivers, MessageType.SHORTAGE_MARKED, "昨日缺件工单汇总", content,
                null, null);
        log.info("缺件汇总：昨日缺件工单 {} 张，已通知 {} 名设备管理员", orders.size(), receivers.size());
        return new ShortageSummaryResult(orders.size(), receivers.size());
    }

    public record ShortageSummaryResult(int orderCount, int notifiedReceivers) {
    }
}
