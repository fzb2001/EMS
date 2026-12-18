package com.ems.equipment;

import com.ems.common.enums.Priority;
import com.ems.common.enums.Role;
import com.ems.common.enums.WorkOrderStatus;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.mapper.EqEquipmentMapper;
import com.ems.equipment.service.EquipmentStatusService;
import com.ems.equipment.spi.EquipmentActiveOrderProvider.ActiveOrderInfo;
import com.ems.support.IntegrationTestSupport;
import com.ems.support.StubActiveOrderProvider;
import com.ems.system.entity.SysUser;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T16 设备状态操作与 EquipmentStatusService.recalc 不变量 I2' 测试。
 */
@Import(EquipmentStatusIntegrationTest.TestConfig.class)
class EquipmentStatusIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private StubActiveOrderProvider activeOrderProvider;

    @Autowired
    private EquipmentStatusService equipmentStatusService;

    @Autowired
    private EqEquipmentMapper equipmentMapper;

    private long wsA;
    private long lineA1;
    private long categoryCnc;
    private SysUser equip;
    private SysUser admin;

    @BeforeEach
    void setUp() {
        activeOrderProvider.activeOrders.clear();
        long plant = insertLocationRow(0, 1, "一号厂区", unique("PLANT"));
        wsA = insertLocationRow(plant, 2, "一车间", unique("WS"));
        lineA1 = insertLocationRow(wsA, 3, "加工线A", unique("LINE"));
        insertDeptWithId(wsA, "一车间", unique("D"));
        categoryCnc = insertCategoryRow("数控机床", "CNC");
        equip = insertUser("equip", "123456", Role.EQUIP_MANAGER, null, false, 1);
        admin = insertUser("admin", "123456", Role.ADMIN, null, false, 1);
    }

    private long createEquipment() throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("name", "状态测试设备");
        body.put("categoryId", categoryCnc);
        body.put("locationId", lineA1);
        MvcResult created = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/equipments").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(body)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = objectMapper.readTree(created.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("data");
        return data.get("id").asLong();
    }

    private String statusOf(long id) {
        return jdbcTemplate.queryForObject("SELECT status FROM eq_equipment WHERE id=?", String.class, id);
    }

    /** 通过 MyBatis 更新设备状态/人工标记（避免绕过 MyBatis 一级缓存导致同事务内读到旧值） */
    private void setState(long id, String status, int manualMaintenance) {
        equipmentMapper.update(null, new LambdaUpdateWrapper<EqEquipment>()
                .eq(EqEquipment::getId, id)
                .set(EqEquipment::getStatus, status)
                .set(EqEquipment::getManualMaintenance, manualMaintenance));
    }

    private int manualFlag(long id) {
        Integer v = jdbcTemplate.queryForObject("SELECT manual_maintenance FROM eq_equipment WHERE id=?", Integer.class, id);
        return v == null ? 0 : v;
    }

    private ActiveOrderInfo activeOrder(long id) {
        return new ActiveOrderInfo(102L, "GD-20261216-0007", WorkOrderStatus.ASSIGNED, Priority.URGENT,
                "张生产", "异响", LocalDateTime.of(2026, 12, 16, 9, 12), "李维修");
    }

    @Test
    void recalc_followsInvariantI2Prime() throws Exception {
        long id = createEquipment();

        // RUNNING + 活动停机工单 -> MAINTENANCE
        equipmentStatusService.recalc(id, true);
        assertThat(statusOf(id)).isEqualTo("MAINTENANCE");

        // 无活动停机工单且 manual=0 -> RUNNING
        equipmentStatusService.recalc(id, false);
        assertThat(statusOf(id)).isEqualTo("RUNNING");

        // manual_maintenance=1 时即使无活动工单也保持 MAINTENANCE
        setState(id, "MAINTENANCE", 1);
        equipmentStatusService.recalc(id, false);
        assertThat(statusOf(id)).isEqualTo("MAINTENANCE");

        // STOPPED / SCRAPPED 为人工状态，recalc 不覆盖
        setState(id, "STOPPED", 0);
        equipmentStatusService.recalc(id, true);
        assertThat(statusOf(id)).isEqualTo("STOPPED");

        setState(id, "SCRAPPED", 0);
        equipmentStatusService.recalc(id, false);
        assertThat(statusOf(id)).isEqualTo("SCRAPPED");
    }

    @Test
    void manualStatus_stopAndRecover_andScrapIrreversible() throws Exception {
        long id = createEquipment();

        mockMvc.perform(put("/api/equipments/" + id + "/status").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("targetStatus", "STOPPED", "remark", "设备大修外送"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("STOPPED"))
                .andExpect(jsonPath("$.data.statusLabel").value("停用"));

        // 重复停用被拒
        mockMvc.perform(put("/api/equipments/" + id + "/status").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"targetStatus\":\"STOPPED\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/equipments/" + id + "/status").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"targetStatus\":\"RUNNING\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RUNNING"))
                .andExpect(jsonPath("$.data.manualMaintenance").value(false));

        // 停用 -> 报废允许；报废后不可恢复、不可再停用
        mockMvc.perform(put("/api/equipments/" + id + "/status").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"targetStatus\":\"STOPPED\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/equipments/" + id + "/status").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"targetStatus\":\"SCRAPPED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SCRAPPED"));
        mockMvc.perform(put("/api/equipments/" + id + "/status").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"targetStatus\":\"RUNNING\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void stopAndScrap_rejected_whenEquipmentHasActiveOrder() throws Exception {
        long id = createEquipment();
        activeOrderProvider.activeOrders.put(id, activeOrder(id));

        mockMvc.perform(put("/api/equipments/" + id + "/status").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"targetStatus\":\"STOPPED\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("该设备有未关闭工单 GD-20261216-0007，请先关闭或取消工单"));
        mockMvc.perform(put("/api/equipments/" + id + "/status").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"targetStatus\":\"SCRAPPED\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("该设备有未关闭工单 GD-20261216-0007，请先关闭或取消工单"));
        assertThat(statusOf(id)).isEqualTo("RUNNING");
    }

    @Test
    void recoverRunning_onlyAllowedFromStoppedOrManualMaintenance_clearsManualFlag() throws Exception {
        long id = createEquipment();

        mockMvc.perform(put("/api/equipments/" + id + "/status").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"targetStatus\":\"RUNNING\"}"))
                .andExpect(status().isBadRequest());

        // 普通维修中（manual=0）不可直接恢复运行
        setState(id, "MAINTENANCE", 0);
        mockMvc.perform(put("/api/equipments/" + id + "/status").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"targetStatus\":\"RUNNING\"}"))
                .andExpect(status().isBadRequest());
        assertThat(statusOf(id)).isEqualTo("MAINTENANCE");

        // 待恢复确认（manual=1）可恢复，且清除 manual_maintenance
        setState(id, "MAINTENANCE", 1);
        mockMvc.perform(put("/api/equipments/" + id + "/status").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"targetStatus\":\"RUNNING\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RUNNING"))
                .andExpect(jsonPath("$.data.manualMaintenance").value(false));
        assertThat(manualFlag(id)).isZero();

        // ADMIN 在统一校验层拥有全部业务权限，可操作设备状态
        mockMvc.perform(put("/api/equipments/" + id + "/status").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"targetStatus\":\"STOPPED\"}"))
                .andExpect(status().isOk());
    }

    @TestConfiguration
    static class TestConfig {

        @Bean
        @org.springframework.context.annotation.Primary
        StubActiveOrderProvider stubActiveOrderProvider() {
            return new StubActiveOrderProvider();
        }
    }
}
