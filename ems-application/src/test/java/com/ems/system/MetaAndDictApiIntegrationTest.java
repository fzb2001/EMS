package com.ems.system;

import com.ems.common.enums.Role;
import com.ems.support.IntegrationTestSupport;
import com.ems.system.entity.SysDepartment;
import com.ems.system.entity.SysUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T10 字典 CRUD 与元数据接口（/api/meta/enums、/dicts、/technicians、/supervisors）。
 */
class MetaAndDictApiIntegrationTest extends IntegrationTestSupport {

    private SysUser admin;
    private SysDepartment dept1;
    private SysDepartment dept2;

    @BeforeEach
    void setUp() {
        admin = insertUser("admin", "123456", Role.ADMIN, null, false, 1);
        dept1 = insertDept("一车间", unique("D1"));
        dept2 = insertDept("二车间", unique("D2"));
    }

    @Test
    void enums_returnsAllGroupsWithChineseLabels_forAnyLoggedInUser() throws Exception {
        SysUser op = insertUser("op01", "123456", Role.OPERATOR, dept1.getId(), false, 1);

        String body = mockMvc.perform(get("/api/meta/enums").header("Authorization", bearer(op)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.role.length()").value(5))
                .andExpect(jsonPath("$.data.equipmentStatus.length()").value(4))
                .andExpect(jsonPath("$.data.workOrderStatus.length()").value(6))
                .andExpect(jsonPath("$.data.priority.length()").value(3))
                .andExpect(jsonPath("$.data.supplementStatus.length()").value(5))
                .andExpect(jsonPath("$.data.orderType.length()").value(2))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(body)
                .contains("\"value\":\"ADMIN\",\"label\":\"系统管理员\"")
                .contains("\"value\":\"PENDING\",\"label\":\"待派工\"")
                .contains("\"value\":\"CLOSED\",\"label\":\"已关闭\"")
                .contains("\"value\":\"RUNNING\",\"label\":\"运行中\"")
                .contains("\"value\":\"URGENT\",\"label\":\"紧急\"")
                .contains("\"value\":\"PENDING_APPROVAL\",\"label\":\"待同意\"")
                .contains("\"value\":\"FAULT\",\"label\":\"故障工单\"")
                .contains("requestStatus")
                .contains("stockChangeType")
                .contains("workOrderAction")
                .contains("messageType");
    }

    @Test
    void metaEndpoints_requireLogin() throws Exception {
        mockMvc.perform(get("/api/meta/enums")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/meta/dicts")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/meta/technicians")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/meta/supervisors")).andExpect(status().isUnauthorized());
    }

    @Test
    void dictCrud_createConflictUpdateDelete() throws Exception {
        String type = "FAULT_TYPE_" + unique("t");
        mockMvc.perform(post("/api/system/dicts").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("typeCode", type, "typeName", "故障类型", "itemCode", "POWER",
                                "itemLabel", "电源故障", "sortOrder", 1, "remark", "常见故障"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").isNumber())
                .andExpect(jsonPath("$.data.typeCode").value(type))
                .andExpect(jsonPath("$.data.itemLabel").value("电源故障"))
                .andExpect(jsonPath("$.data.status").value(1));

        mockMvc.perform(post("/api/system/dicts").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("typeCode", type, "typeName", "故障类型", "itemCode", "POWER",
                                "itemLabel", "重复项"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("该字典类型下字典项编码已存在"));

        // 不同类型下允许相同 itemCode
        mockMvc.perform(post("/api/system/dicts").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("typeCode", "PART_UNIT_" + unique("t"), "typeName", "单位",
                                "itemCode", "POWER", "itemLabel", "个"))))
                .andExpect(status().isOk());

        String listBody = mockMvc.perform(get("/api/system/dicts").header("Authorization", bearer(admin))
                        .param("typeCode", type).param("pageNum", "1").param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].itemCode").value("POWER"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        long id = objectMapper.readTree(listBody).get("data").get("list").get(0).get("id").asLong();

        mockMvc.perform(put("/api/system/dicts/" + id).header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("typeCode", type, "typeName", "故障类型", "itemCode", "POWER",
                                "itemLabel", "电源模块故障", "sortOrder", 2, "status", 0))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.itemLabel").value("电源模块故障"))
                .andExpect(jsonPath("$.data.status").value(0));

        mockMvc.perform(delete("/api/system/dicts/" + id).header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/system/dicts").header("Authorization", bearer(admin)).param("typeCode", type))
                .andExpect(jsonPath("$.data.total").value(0));
    }

    @Test
    void dictWriteEndpoints_requireAdmin() throws Exception {
        SysUser equip = insertUser("equip", "123456", Role.EQUIP_MANAGER, null, false, 1);
        mockMvc.perform(get("/api/system/dicts").header("Authorization", bearer(equip)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/system/dicts").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("typeCode", "T", "typeName", "类型", "itemCode", "A", "itemLabel", "项"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void metaDicts_returnsOnlyEnabledItems_andSupportsTypeFilter() throws Exception {
        SysUser op = insertUser("op01", "123456", Role.OPERATOR, dept1.getId(), false, 1);
        String typeA = "TYPE_A_" + unique("t");
        String typeB = "TYPE_B_" + unique("t");
        mockMvc.perform(post("/api/system/dicts").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("typeCode", typeA, "typeName", "类型A", "itemCode", "ON", "itemLabel", "启用项"))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/system/dicts").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("typeCode", typeA, "typeName", "类型A", "itemCode", "OFF",
                                "itemLabel", "停用项", "status", 0))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/system/dicts").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("typeCode", typeB, "typeName", "类型B", "itemCode", "B1", "itemLabel", "B项"))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/meta/dicts").header("Authorization", bearer(op)).param("typeCode", typeA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].itemCode").value("ON"))
                .andExpect(jsonPath("$.data[0].itemLabel").value("启用项"))
                .andExpect(jsonPath("$.data[0].typeName").value("类型A"));

        String all = mockMvc.perform(get("/api/meta/dicts").header("Authorization", bearer(op)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(all).contains("B1").doesNotContain("停用项");
    }

    @Test
    void technicians_returnsOnlyEnabledTechnicians_withDeptName() throws Exception {
        SysUser op = insertUser("op01", "123456", Role.OPERATOR, dept1.getId(), false, 1);
        SysUser tech1 = insertUser("tech1", "123456", Role.TECHNICIAN, dept1.getId(), false, 1);
        insertUser("tech_off", "123456", Role.TECHNICIAN, dept1.getId(), false, 0);

        mockMvc.perform(get("/api/meta/technicians").header("Authorization", bearer(op)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(tech1.getId()))
                .andExpect(jsonPath("$.data[0].username").value("tech1"))
                .andExpect(jsonPath("$.data[0].realName").value("测试tech1"))
                .andExpect(jsonPath("$.data[0].deptId").value(dept1.getId()))
                .andExpect(jsonPath("$.data[0].deptName").exists());
    }

    @Test
    void supervisors_returnsEnabledOperatorSupervisors_filteredByDept() throws Exception {
        SysUser op = insertUser("op01", "123456", Role.OPERATOR, dept1.getId(), false, 1);
        SysUser sup1 = insertUser("sup1", "123456", Role.OPERATOR, dept1.getId(), true, 1);
        insertUser("sup2", "123456", Role.OPERATOR, dept2.getId(), true, 1);
        insertUser("sup_off", "123456", Role.OPERATOR, dept1.getId(), true, 0);
        insertUser("op_sup_fake", "123456", Role.TECHNICIAN, dept1.getId(), true, 1);

        mockMvc.perform(get("/api/meta/supervisors").header("Authorization", bearer(op)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));

        mockMvc.perform(get("/api/meta/supervisors").header("Authorization", bearer(op))
                        .param("deptId", String.valueOf(dept1.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(sup1.getId()))
                .andExpect(jsonPath("$.data[0].username").value("sup1"));
    }
}
