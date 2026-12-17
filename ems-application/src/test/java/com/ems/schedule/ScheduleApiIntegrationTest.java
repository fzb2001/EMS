package com.ems.schedule;

import com.ems.common.enums.Role;
import com.ems.support.IntegrationTestSupport;
import com.ems.system.entity.SysUser;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T21 值班排班接口集成测试（对应 AC-06 / AC-13）。
 */
class ScheduleApiIntegrationTest extends IntegrationTestSupport {

    private SysUser equip;
    private SysUser techA;
    private SysUser techB;
    private SysUser techDisabled;
    private SysUser operator;

    @BeforeEach
    void setUp() {
        equip = insertUser(unique("equip"), "123456", Role.EQUIP_MANAGER, null, false, 1);
        long deptId = 3L;
        techA = insertUser(unique("techA"), "123456", Role.TECHNICIAN, deptId, false, 1);
        techB = insertUser(unique("techB"), "123456", Role.TECHNICIAN, deptId, false, 1);
        techDisabled = insertUser(unique("techOff"), "123456", Role.TECHNICIAN, deptId, false, 0);
        operator = insertUser(unique("op"), "123456", Role.OPERATOR, 1L, false, 1);
    }

    private MvcResult postSchedule(SysUser user, LocalDate date, List<Long> ids, String remark,
                                   org.springframework.test.web.servlet.ResultMatcher expected) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("dutyDate", date.toString());
        body.put("technicianIds", ids);
        body.put("remark", remark);
        return mockMvc.perform(post("/api/schedules").header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON).content(json(body)))
                .andExpect(expected)
                .andReturn();
    }

    private JsonNode dataOf(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("data");
    }

    @Test
    void createBatch_andListRange_returnsTechnicianNamesSorted() throws Exception {
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        LocalDate dayAfter = LocalDate.now().plusDays(2);
        MvcResult created = postSchedule(equip, tomorrow, List.of(techB.getId(), techA.getId()), "白班",
                status().isOk());
        assertThat(dataOf(created).size()).isEqualTo(2);

        postSchedule(equip, dayAfter, List.of(techA.getId()), null, status().isOk());

        MvcResult list = mockMvc.perform(get("/api/schedules")
                        .param("startDate", tomorrow.toString())
                        .param("endDate", dayAfter.toString())
                        .header("Authorization", bearer(operator)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = dataOf(list);
        assertThat(data.size()).isEqualTo(3);
        // 按日期、技术员 ID 升序
        assertThat(data.get(0).get("dutyDate").asText()).isEqualTo(tomorrow.toString());
        assertThat(data.get(0).get("technicianId").asLong()).isEqualTo(techA.getId());
        assertThat(data.get(0).get("technicianName").asText()).isEqualTo(techA.getRealName());
        assertThat(data.get(0).get("remark").asText()).isEqualTo("白班");
        assertThat(data.get(1).get("technicianId").asLong()).isEqualTo(techB.getId());
        assertThat(data.get(2).get("dutyDate").asText()).isEqualTo(dayAfter.toString());
    }

    @Test
    void today_returnsOnlyTodayDuty() throws Exception {
        postSchedule(equip, LocalDate.now(), List.of(techA.getId()), null, status().isOk());
        postSchedule(equip, LocalDate.now().plusDays(1), List.of(techB.getId()), null, status().isOk());

        MvcResult today = mockMvc.perform(get("/api/schedules/today").header("Authorization", bearer(operator)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = dataOf(today);
        assertThat(data.size()).isEqualTo(1);
        assertThat(data.get(0).get("technicianId").asLong()).isEqualTo(techA.getId());
    }

    @Test
    void create_rejectsDuplicateSameDay_withDuplicateNames_andWholeBatchFails() throws Exception {
        LocalDate date = LocalDate.now().plusDays(1);
        postSchedule(equip, date, List.of(techA.getId()), null, status().isOk());

        postSchedule(equip, date, List.of(techA.getId(), techB.getId()), null,
                status().isBadRequest())
                .getResponse().getContentAsString(StandardCharsets.UTF_8);
        MvcResult duplicate = postSchedule(equip, date, List.of(techA.getId(), techB.getId()), null,
                status().isBadRequest());
        String message = objectMapper.readTree(duplicate.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("message").asText();
        assertThat(message).contains(techA.getRealName()).contains("已排班");
        // techB 未落库（整批失败）
        mockMvc.perform(get("/api/schedules").param("startDate", date.toString()).param("endDate", date.toString())
                        .header("Authorization", bearer(equip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));

        // 请求内重复同一技术员
        postSchedule(equip, LocalDate.now().plusDays(3), List.of(techB.getId(), techB.getId()), null,
                status().isBadRequest());
    }

    @Test
    void create_validatesTechnicianRoleStatusAndPastDate() throws Exception {
        LocalDate future = LocalDate.now().plusDays(1);
        MvcResult operatorTarget = postSchedule(equip, future, List.of(operator.getId()), null,
                status().isBadRequest());
        String operatorMsg = objectMapper.readTree(operatorTarget.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("message").asText();
        assertThat(operatorMsg).contains("维修技术员");

        postSchedule(equip, future, List.of(techDisabled.getId()), null, status().isBadRequest());
        postSchedule(equip, future, List.of(999999L), null, status().isBadRequest());
        postSchedule(equip, future, List.of(), null, status().isBadRequest());

        MvcResult past = postSchedule(equip, LocalDate.now().minusDays(1), List.of(techA.getId()), null,
                status().isBadRequest());
        assertThat(objectMapper.readTree(past.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("message").asText()).contains("过去日期");

        // 非设备管理员不可维护排班
        postSchedule(operator, future, List.of(techA.getId()), null, status().isForbidden());
    }

    @Test
    void delete_rejectsPastDate_andRequiresManagerRole() throws Exception {
        postSchedule(equip, LocalDate.now(), List.of(techA.getId()), null, status().isOk());
        MvcResult todayList = mockMvc.perform(get("/api/schedules/today").header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn();
        long id = dataOf(todayList).get(0).get("id").asLong();

        mockMvc.perform(delete("/api/schedules/" + id).header("Authorization", bearer(operator)))
                .andExpect(status().isForbidden());

        // 过去日期记录不可删除
        LocalDate yesterday = LocalDate.now().minusDays(1);
        jdbcTemplate.update("INSERT INTO sch_duty (duty_date, technician_id, remark, created_by, created_at) "
                + "VALUES (?, ?, '历史', ?, NOW())", yesterday, techA.getId(), equip.getId());
        Long pastId = jdbcTemplate.queryForObject(
                "SELECT id FROM sch_duty WHERE duty_date = ? AND technician_id = ?", Long.class, yesterday, techA.getId());
        MvcResult pastDelete = mockMvc.perform(delete("/api/schedules/" + pastId)
                        .header("Authorization", bearer(equip)))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(objectMapper.readTree(pastDelete.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("message").asText()).contains("过去日期");

        mockMvc.perform(delete("/api/schedules/" + id).header("Authorization", bearer(equip)))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/schedules/999999").header("Authorization", bearer(equip)))
                .andExpect(status().isNotFound());
    }

    @Test
    void copyWeek_copiesMissingDays_skipsExisting_andRejectsPastTargetWeek() throws Exception {
        LocalDate thisMonday = LocalDate.now().with(DayOfWeek.MONDAY);
        LocalDate nextMonday = thisMonday.plusWeeks(1);
        LocalDate prevMonday = thisMonday.minusWeeks(1);

        // 源周（上周）由历史数据构造：周一 techA、周二 techB
        jdbcTemplate.update("INSERT INTO sch_duty (duty_date, technician_id, remark, created_by, created_at) "
                + "VALUES (?, ?, '源周一', ?, NOW()), (?, ?, '源周二', ?, NOW())",
                prevMonday, techA.getId(), equip.getId(),
                prevMonday.plusDays(1), techB.getId(), equip.getId());

        // 目标周已存在周一 techA
        postSchedule(equip, nextMonday, List.of(techA.getId()), null, status().isOk());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("fromWeekStart", prevMonday.toString());
        body.put("toWeekStart", nextMonday.toString());
        MvcResult copied = mockMvc.perform(post("/api/schedules/copy").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(body)))
                .andExpect(status().isOk()).andReturn();
        JsonNode data = dataOf(copied);
        assertThat(data.get("inserted").asInt()).isEqualTo(1);
        assertThat(data.get("skipped").asInt()).isEqualTo(1);

        // 再复制一次全部跳过
        MvcResult again = mockMvc.perform(post("/api/schedules/copy").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(body)))
                .andExpect(status().isOk()).andReturn();
        assertThat(dataOf(again).get("inserted").asInt()).isZero();
        assertThat(dataOf(again).get("skipped").asInt()).isEqualTo(2);

        // 目标周校验
        mockMvc.perform(get("/api/schedules").param("startDate", nextMonday.toString())
                        .param("endDate", nextMonday.plusDays(6).toString())
                        .header("Authorization", bearer(equip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));

        // 复制到已过去的目标周被拒
        Map<String, Object> pastTarget = new LinkedHashMap<>();
        pastTarget.put("fromWeekStart", nextMonday.toString());
        pastTarget.put("toWeekStart", prevMonday.toString());
        mockMvc.perform(post("/api/schedules/copy").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(pastTarget)))
                .andExpect(status().isBadRequest());

        // 非周一起始日被拒
        Map<String, Object> notMonday = new LinkedHashMap<>();
        notMonday.put("fromWeekStart", prevMonday.plusDays(1).toString());
        notMonday.put("toWeekStart", nextMonday.toString());
        mockMvc.perform(post("/api/schedules/copy").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(notMonday)))
                .andExpect(status().isBadRequest());

        // 普通用户不可复制
        mockMvc.perform(post("/api/schedules/copy").header("Authorization", bearer(operator))
                        .contentType(MediaType.APPLICATION_JSON).content(json(body)))
                .andExpect(status().isForbidden());
    }
}
