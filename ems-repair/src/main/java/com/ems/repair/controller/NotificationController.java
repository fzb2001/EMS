package com.ems.repair.controller;

import com.ems.common.security.UserContext;
import com.ems.common.web.PageResult;
import com.ems.common.web.Result;
import com.ems.repair.service.NotificationService;
import com.ems.repair.vo.NotificationVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public Result<PageResult<NotificationVO>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(defaultValue = "false") boolean unreadOnly) {
        return Result.success(notificationService.page(pageNum, pageSize, unreadOnly, UserContext.get()));
    }

    @GetMapping("/unread-count")
    public Result<Map<String, Long>> unreadCount() {
        return Result.success(Map.of("count", notificationService.unreadCount(UserContext.get())));
    }

    @PostMapping("/{id}/read")
    public Result<Void> markRead(@PathVariable Long id) {
        notificationService.markRead(id, UserContext.get());
        return Result.success();
    }

    @PostMapping("/read-all")
    public Result<Integer> readAll() {
        return Result.success(notificationService.readAll(UserContext.get()));
    }
}
