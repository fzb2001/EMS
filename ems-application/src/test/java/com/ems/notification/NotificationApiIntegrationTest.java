package com.ems.notification;

import com.ems.common.enums.MessageType;
import com.ems.common.enums.Role;
import com.ems.support.IntegrationTestSupport;
import com.ems.system.entity.SysUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T42 通知查询接口：本人分页、未读数、标记已读、全部已读与归属校验。
 */
class NotificationApiIntegrationTest extends IntegrationTestSupport {

    private SysUser tech;
    private SysUser other;

    @BeforeEach
    void setUp() {
        tech = insertUser("tech_n", "123456", Role.TECHNICIAN, null, false, 1);
        other = insertUser("other_n", "123456", Role.TECHNICIAN, null, false, 1);
    }

    private long insertMessage(long receiverId, MessageType type, String title, String content,
                               String refType, Long refId, int isRead, String createdAt) {
        jdbcTemplate.update("INSERT INTO nt_message (receiver_id, msg_type, title, content, ref_type, ref_id, "
                        + "is_read, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                receiverId, type.name(), title, content, refType, refId, isRead, createdAt);
        Long id = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return id == null ? 0L : id;
    }

    @Test
    void list_returnsOnlyOwnMessages_newestFirst_withUnreadFilter() throws Exception {
        long first = insertMessage(tech.getId(), MessageType.ORDER_DISPATCHED, "新的派工单",
                "设备 CNC 故障报修已派给您（GD-1）", "WORK_ORDER", 101L, 0, "2026-12-17 09:00:00");
        long second = insertMessage(tech.getId(), MessageType.ORDER_CLOSED, "工单已关闭",
                "您报修的设备 CNC 已修复关闭", "WORK_ORDER", 102L, 1, "2026-12-17 10:00:00");
        insertMessage(other.getId(), MessageType.ORDER_DISPATCHED, "别人的通知", "不应出现", "WORK_ORDER", 103L, 0,
                "2026-12-17 11:00:00");

        String body = mockMvc.perform(get("/api/notifications").header("Authorization", bearer(tech))
                        .param("pageNum", "1").param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.list.length()").value(2))
                .andExpect(jsonPath("$.data.list[0].id").value(second))
                .andExpect(jsonPath("$.data.list[0].msgType").value("ORDER_CLOSED"))
                .andExpect(jsonPath("$.data.list[0].msgTypeLabel").value("工单已关闭"))
                .andExpect(jsonPath("$.data.list[0].refType").value("WORK_ORDER"))
                .andExpect(jsonPath("$.data.list[0].refId").value(102))
                .andExpect(jsonPath("$.data.list[0].isRead").value(true))
                .andExpect(jsonPath("$.data.list[0].createdAt").value("2026-12-17 10:00:00"))
                .andExpect(jsonPath("$.data.list[1].id").value(first))
                .andExpect(jsonPath("$.data.list[1].isRead").value(false))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).doesNotContain("别人的通知");

        mockMvc.perform(get("/api/notifications").header("Authorization", bearer(tech)).param("unreadOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].id").value(first));
    }

    @Test
    void unreadCount_readAndReadAll_updateOnlyCurrentUsersMessages() throws Exception {
        long m1 = insertMessage(tech.getId(), MessageType.ORDER_DISPATCHED, "派工1", "内容1", "WORK_ORDER", 1L, 0,
                "2026-12-17 09:00:00");
        long m2 = insertMessage(tech.getId(), MessageType.ORDER_DISPATCHED, "派工2", "内容2", "WORK_ORDER", 2L, 0,
                "2026-12-17 09:01:00");
        long otherMsg = insertMessage(other.getId(), MessageType.ORDER_DISPATCHED, "他人", "内容", "WORK_ORDER", 3L,
                0, "2026-12-17 09:02:00");

        mockMvc.perform(get("/api/notifications/unread-count").header("Authorization", bearer(tech)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count").value(2));

        // 不能标记他人通知为已读
        mockMvc.perform(post("/api/notifications/" + otherMsg + "/read").header("Authorization", bearer(tech)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/notifications/" + m1 + "/read").header("Authorization", bearer(tech)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/notifications/unread-count").header("Authorization", bearer(tech)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count").value(1));
        Integer read = jdbcTemplate.queryForObject("SELECT is_read FROM nt_message WHERE id = ?", Integer.class, m1);
        assertThat(read).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT read_at FROM nt_message WHERE id = ?", String.class, m1))
                .isNotNull();

        // 重复标记已读保持幂等
        mockMvc.perform(post("/api/notifications/" + m1 + "/read").header("Authorization", bearer(tech)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/notifications/read-all").header("Authorization", bearer(tech)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/notifications/unread-count").header("Authorization", bearer(tech)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count").value(0));
        assertThat(jdbcTemplate.queryForObject("SELECT is_read FROM nt_message WHERE id = ?", Integer.class, m2))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT is_read FROM nt_message WHERE id = ?", Integer.class,
                otherMsg)).isEqualTo(0);

        // 已读全部后列表 unreadOnly 为空
        mockMvc.perform(get("/api/notifications").header("Authorization", bearer(tech)).param("unreadOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
    }

    @Test
    void notificationEndpoints_requireLogin_andReadMissingMessageReturns404() throws Exception {
        mockMvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/notifications/unread-count")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/notifications/1/read")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/notifications/read-all")).andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/notifications/99999999/read").header("Authorization", bearer(tech)))
                .andExpect(status().isNotFound());
    }

    @Test
    void notificationsForSameUser_areIsolatedByRoleAndUserIdField() throws Exception {
        // 另一管理员只看到自己的（空）通知
        SysUser admin = insertUser("admin_n", "123456", Role.ADMIN, null, false, 1);
        insertMessage(tech.getId(), MessageType.SHORTAGE_MARKED, "缺件", "内容", "WORK_ORDER", 5L, 0,
                "2026-12-17 09:00:00");
        mockMvc.perform(get("/api/notifications").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
        mockMvc.perform(get("/api/notifications/unread-count").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count").value(0));
        Map<String, Object> unused = Map.of();
        assertThat(unused).isEmpty();
    }
}
