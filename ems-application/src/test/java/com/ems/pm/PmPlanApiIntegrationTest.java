package com.ems.pm;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ems.common.enums.Role;
import com.ems.pm.entity.PmGenerationLog;
import com.ems.pm.entity.PmPlan;
import com.ems.pm.mapper.PmGenerationLogMapper;
import com.ems.pm.mapper.PmPlanMapper;
import com.ems.repair.entity.RpWorkOrder;
import com.ems.repair.mapper.RpWorkOrderMapper;
import com.ems.system.entity.SysUser;
import com.ems.support.IntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T60 PM 计划管理接口集成测试：CRUD、改设备拒绝、改周期重算到期日、启停、软删除、
 * 设备停用自动挂起 / 恢复自动激活（6.12.4、6.12.5）。
 */
class PmPlanApiIntegrationTest extends IntegrationTestSupport {

    private SysUser admin;
    private SysUser equip;
    private SysUser tech;
    private SysUser operator;
    private long categoryId;
    private long locationId;
    private long deptId;
    private long equipmentId;

    @Autowired
    private PmPlanMapper pmPlanMapper;
    @Autowired
    private PmGenerationLogMapper pmGenerationLogMapper;
    @Autowired
    private RpWorkOrderMapper rpWorkOrderMapper;

    @BeforeEach
    void setUp() {
        String suffix = unique("PM");
        deptId = insertDept("PM 测试车间", "PMD" + suffix.substring(suffix.length() - 6)).getId();
        categoryId = insertCategoryRow("PM 分类" + suffix, "PMC" + suffix.substring(suffix.length() - 4).toUpperCase());
        locationId = insertLocationRow(0, 1, "PM 位置" + suffix, "PML" + suffix);
        equipmentId = insertEquipmentRow("EQ-PM-" + suffix, categoryId, locationId, deptId);

        admin = insertUser("pm_admin_" + suffix, "123456", Role.ADMIN, null, false, 1);
        equip = insertUser("pm_equip_" + suffix, "123456", Role.EQUIP_MANAGER, null, false, 1);
        tech = insertUser("pm_tech_" + suffix, "123456", Role.TECHNICIAN, deptId, false, 1);
        operator = insertUser("pm_op_" + suffix, "123456", Role.OPERATOR, deptId, false, 1);
    }

    private JsonNode data(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("data");
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private Map<String, Object> planBody(String name, Integer cycleDays, LocalDate nextDueDate, Long ownerId,
                                         Long eqId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("equipmentId", eqId);
        body.put("name", name);
        body.put("maintainItems", "更换润滑油、检查皮带张紧度、清理散热滤网");
        body.put("cycleDays", cycleDays);
        body.put("nextDueDate", nextDueDate.toString());
        if (ownerId != null) {
            body.put("ownerId", ownerId);
        }
        return body;
    }

    private long createPlan(String name, int cycleDays, LocalDate nextDueDate, Long ownerId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/pm/plans").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(planBody(name, cycleDays, nextDueDate, ownerId, equipmentId))))
                .andExpect(status().isOk())
                .andReturn();
        return data(result).get("id").asLong();
    }

    @Test
    void permission_onlyEquipManagerAndAdmin() throws Exception {
        mockMvc.perform(get("/api/pm/plans")).andExpect(status().isUnauthorized());
        Map<String, Object> body = planBody("无权限计划", 7, LocalDate.now(), null, equipmentId);
        mockMvc.perform(post("/api/pm/plans").header("Authorization", bearer(operator))
                        .contentType(MediaType.APPLICATION_JSON).content(json(body)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/pm/plans").header("Authorization", bearer(tech))
                        .contentType(MediaType.APPLICATION_JSON).content(json(body)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/pm/plans").header("Authorization", bearer(operator)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/pm/plans").header("Authorization", bearer(equip)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/pm/plans").header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
    }

    @Test
    void create_validatesFieldsAndPersistsPlan() throws Exception {
        LocalDate due = LocalDate.now().plusDays(2);
        // 名称必填 / 维护项目必填 / 周期范围 / 设备必填
        for (Map<String, Object> bad : new Map[]{
                planBody("", 7, due, null, equipmentId),
                planBody("名称", 0, due, null, equipmentId),
                planBody("名称", 3651, due, null, equipmentId),
                planBody("名称", 7, due, null, 99999999L),
                planBody("名称", 7, due, 99999999L, equipmentId)
        }) {
            mockMvc.perform(post("/api/pm/plans").header("Authorization", bearer(equip))
                            .contentType(MediaType.APPLICATION_JSON).content(json(bad)))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(post("/api/pm/plans").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        MvcResult created = mockMvc.perform(post("/api/pm/plans").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(planBody("数控机床周保养", 7, due, tech.getId(), equipmentId))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode plan = data(created);
        assertThat(plan.get("id").asLong()).isPositive();
        assertThat(plan.get("equipmentId").asLong()).isEqualTo(equipmentId);
        assertThat(plan.get("equipmentName").asText()).startsWith("设备-EQ-PM-");
        assertThat(plan.get("name").asText()).isEqualTo("数控机床周保养");
        assertThat(plan.get("cycleDays").asInt()).isEqualTo(7);
        assertThat(plan.get("nextDueDate").asText()).isEqualTo(due.toString());
        assertThat(plan.get("ownerId").asLong()).isEqualTo(tech.getId());
        assertThat(plan.get("ownerName").asText()).isEqualTo(tech.getRealName());
        assertThat(plan.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(plan.get("statusLabel").asText()).isEqualTo("启用");
        assertThat(plan.get("overdue").asBoolean()).isFalse();
        assertThat(plan.get("skipCount").asInt()).isZero();
        assertThat(plan.get("generatedCount").asInt()).isZero();
        assertThat(plan.get("closedCount").asInt()).isZero();

        JsonNode page = data(mockMvc.perform(get("/api/pm/plans").header("Authorization", bearer(equip))
                        .param("keyword", "数控机床周保养"))
                .andExpect(status().isOk()).andReturn());
        assertThat(page.get("total").asLong()).isEqualTo(1);
        assertThat(page.get("list").get(0).get("id").asLong()).isEqualTo(plan.get("id").asLong());
    }

    @Test
    void create_onStoppedEquipment_autoSuspended() throws Exception {
        jdbcTemplate.update("UPDATE eq_equipment SET status='STOPPED' WHERE id=?", equipmentId);
        MvcResult created = mockMvc.perform(post("/api/pm/plans").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(planBody("停用设备计划", 7, LocalDate.now(), null, equipmentId))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode plan = data(created);
        assertThat(plan.get("status").asText()).isEqualTo("SUSPENDED");
        assertThat(plan.get("statusLabel").asText()).isEqualTo("已挂起");
    }

    @Test
    void update_rejectsChangingEquipment_andRecalculatesNextDueWhenCycleChanges() throws Exception {
        LocalDate today = LocalDate.now();
        long planId = createPlan("周期重算计划", 7, today.plusDays(1), null);

        // 未生成过：改周期不改变 next_due_date
        MvcResult noHistory = mockMvc.perform(put("/api/pm/plans/" + planId).header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(planBody("周期重算计划-改", 10, today.plusDays(1), null, equipmentId))))
                .andExpect(status().isOk()).andReturn();
        assertThat(data(noHistory).get("nextDueDate").asText()).isEqualTo(today.plusDays(1).toString());
        assertThat(data(noHistory).get("cycleDays").asInt()).isEqualTo(10);

        // 生成过：last_generated_date + 新周期 重算（通过 MyBatis 更新，避免同一测试事务内一级缓存读到旧值）
        pmPlanMapper.update(null, new LambdaUpdateWrapper<PmPlan>()
                .eq(PmPlan::getId, planId)
                .set(PmPlan::getLastGeneratedDate, today.minusDays(3)));
        MvcResult recalculated = mockMvc.perform(put("/api/pm/plans/" + planId)
                        .header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(planBody("周期重算计划-再改", 14, today.plusDays(1), null, equipmentId))))
                .andExpect(status().isOk()).andReturn();
        assertThat(data(recalculated).get("nextDueDate").asText())
                .isEqualTo(today.minusDays(3).plusDays(14).toString());

        // 手动回调 next_due_date（6.12.6）
        MvcResult manualDate = mockMvc.perform(put("/api/pm/plans/" + planId).header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(planBody("周期重算计划-回调", 14, today.plusDays(20), null, equipmentId))))
                .andExpect(status().isOk()).andReturn();
        assertThat(data(manualDate).get("nextDueDate").asText()).isEqualTo(today.plusDays(20).toString());

        // 修改关联设备被拒绝
        long otherEquipment = insertEquipmentRow("EQ-PM-OTHER-" + unique("x"), categoryId, locationId, deptId);
        MvcResult rejected = mockMvc.perform(put("/api/pm/plans/" + planId).header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(planBody("换设备", 14, today.plusDays(20), null, otherEquipment))))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(body(rejected).get("message").asText())
                .isEqualTo("不允许修改关联设备，请停用原计划后新建计划");
    }

    @Test
    void statusChange_disableAndEnable_resetsSkipCount_andSoftDeleteHidesPlan() throws Exception {
        LocalDate due = LocalDate.now().plusDays(5);
        long planId = createPlan("启停计划", 7, due, null);
        pmPlanMapper.update(null, new LambdaUpdateWrapper<PmPlan>()
                .eq(PmPlan::getId, planId)
                .set(PmPlan::getSkipCount, 3));

        MvcResult disabled = mockMvc.perform(put("/api/pm/plans/" + planId + "/status")
                        .header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("status", "DISABLED"))))
                .andExpect(status().isOk()).andReturn();
        assertThat(data(disabled).get("status").asText()).isEqualTo("DISABLED");
        assertThat(data(disabled).get("statusLabel").asText()).isEqualTo("已停用");
        assertThat(data(disabled).get("skipCount").asInt()).isZero();

        // 手动设置 SUSPENDED 不允许（挂起仅由设备不可用自动触发）
        mockMvc.perform(put("/api/pm/plans/" + planId + "/status").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("status", "SUSPENDED"))))
                .andExpect(status().isBadRequest());

        MvcResult enabled = mockMvc.perform(put("/api/pm/plans/" + planId + "/status")
                        .header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("status", "ACTIVE"))))
                .andExpect(status().isOk()).andReturn();
        assertThat(data(enabled).get("status").asText()).isEqualTo("ACTIVE");

        mockMvc.perform(delete("/api/pm/plans/" + planId).header("Authorization", bearer(equip)))
                .andExpect(status().isOk());
        JsonNode page = data(mockMvc.perform(get("/api/pm/plans").header("Authorization", bearer(equip))
                        .param("keyword", "启停计划"))
                .andExpect(status().isOk()).andReturn());
        assertThat(page.get("total").asLong()).isZero();
        // 已删除计划不可再编辑
        mockMvc.perform(put("/api/pm/plans/" + planId).header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(planBody("启停计划", 7, due, null, equipmentId))))
                .andExpect(status().isNotFound());
    }

    @Test
    void equipmentStop_suspendsPlan_andRecoverRestoresWithoutChangingDueDate() throws Exception {
        LocalDate due = LocalDate.now().plusDays(3);
        long planId = createPlan("设备联动计划", 7, due, null);

        // 设备停用 → 计划自动挂起
        mockMvc.perform(put("/api/equipments/" + equipmentId + "/status")
                        .header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("targetStatus", "STOPPED", "remark", "检修"))))
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM pm_plan WHERE id=?", String.class, planId))
                .isEqualTo("SUSPENDED");

        // 设备恢复运行 → 计划自动恢复，next_due_date 不变
        mockMvc.perform(put("/api/equipments/" + equipmentId + "/status")
                        .header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("targetStatus", "RUNNING"))))
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM pm_plan WHERE id=?", String.class, planId))
                .isEqualTo("ACTIVE");
        assertThat(jdbcTemplate.queryForObject("SELECT next_due_date FROM pm_plan WHERE id=?", LocalDate.class,
                planId)).isEqualTo(due);
    }

    @Test
    void executionCounts_reflectGeneratedAndClosedOrders() throws Exception {
        long planId = createPlan("执行率计划", 7, LocalDate.now(), null);
        // 落三条 PM 工单：1 关闭、1 已取消、1 进行中；生成记录两条 GENERATED 一条 SKIPPED_OCCUPIED
        insertPmOrderRow(planId, "CLOSED");
        insertPmOrderRow(planId, "CANCELLED");
        insertPmOrderRow(planId, "IN_PROGRESS");
        insertGenerationLog(planId, LocalDate.now().minusDays(14), "GENERATED");
        insertGenerationLog(planId, LocalDate.now().minusDays(7), "GENERATED");
        insertGenerationLog(planId, LocalDate.now(), "SKIPPED_OCCUPIED");

        JsonNode page = data(mockMvc.perform(get("/api/pm/plans").header("Authorization", bearer(equip))
                        .param("keyword", "执行率计划"))
                .andExpect(status().isOk()).andReturn());
        JsonNode plan = page.get("list").get(0);
        assertThat(plan.get("generatedCount").asInt()).isEqualTo(2);
        assertThat(plan.get("closedCount").asInt()).isEqualTo(1);

        // 生成记录接口
        JsonNode logs = data(mockMvc.perform(get("/api/pm/generation-logs").header("Authorization", bearer(equip))
                        .param("planId", String.valueOf(planId)))
                .andExpect(status().isOk()).andReturn());
        assertThat(logs.get("total").asLong()).isEqualTo(3);
        assertThat(logs.get("list").size()).isEqualTo(3);
        assertThat(logs.get("list").get(0).has("resultLabel")).isTrue();
    }

    private long insertPmOrderRow(long planId, String status) {
        RpWorkOrder order = new RpWorkOrder();
        order.setOrderNo(unique("PM-T"));
        order.setOrderType("PM");
        order.setPmPlanId(planId);
        order.setEquipmentId(equipmentId);
        order.setDeptId(deptId);
        order.setStatus(status);
        order.setPriority("NORMAL");
        order.setVersion(0);
        order.setCreatedAt(java.time.LocalDateTime.now());
        rpWorkOrderMapper.insert(order);
        return order.getId();
    }

    private void insertGenerationLog(long planId, LocalDate dueDate, String result) {
        PmGenerationLog log = new PmGenerationLog();
        log.setPlanId(planId);
        log.setDueDate(dueDate);
        log.setResult(result);
        log.setReason("test");
        log.setCreatedAt(java.time.LocalDateTime.now());
        pmGenerationLogMapper.insert(log);
    }
}
