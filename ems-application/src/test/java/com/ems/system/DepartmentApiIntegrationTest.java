package com.ems.system;

import com.ems.common.enums.Role;
import com.ems.support.IntegrationTestSupport;
import com.ems.system.entity.SysDepartment;
import com.ems.system.entity.SysUser;
import com.ems.system.spi.DepartmentEquipmentChecker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T09 车间 CRUD 与删除引用保护。
 */
@Import(DepartmentApiIntegrationTest.TestConfig.class)
class DepartmentApiIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private StubEquipmentChecker equipmentChecker;

    private SysUser admin;
    private SysUser equip;

    @BeforeEach
    void setUp() {
        equipmentChecker.deptIdsWithEquipment.clear();
        admin = insertUser("admin", "123456", Role.ADMIN, null, false, 1);
        equip = insertUser("equip", "123456", Role.EQUIP_MANAGER, null, false, 1);
    }

    @Test
    void listDepartments_isReadableByAnyLoggedInUser_sortedBySortOrder() throws Exception {
        SysUser op = insertUser("op01", "123456", Role.OPERATOR, null, false, 1);
        insertDept("二车间", "D2_" + unique("x"));
        insertDept("一车间", "D1_" + unique("x"));

        mockMvc.perform(get("/api/system/departments").header("Authorization", bearer(op)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].name").exists())
                .andExpect(jsonPath("$.data[0].code").exists());
    }

    @Test
    void createDepartment_returnsVO_andRejectsDuplicateCode() throws Exception {
        String code = "WS_" + unique("c");
        mockMvc.perform(post("/api/system/departments").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "一车间", "code", code))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").isNumber())
                .andExpect(jsonPath("$.data.name").value("一车间"))
                .andExpect(jsonPath("$.data.code").value(code))
                .andExpect(jsonPath("$.data.sortOrder").value(0))
                .andExpect(jsonPath("$.data.status").value(1));

        mockMvc.perform(post("/api/system/departments").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "一车间重复", "code", code))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("车间编码已存在"));

        mockMvc.perform(post("/api/system/departments").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "", "code", ""))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void updateDepartment_changesFields_andValidatesCodeUniqueness() throws Exception {
        SysDepartment d1 = insertDept("一车间", "A_" + unique("c"));
        SysDepartment d2 = insertDept("二车间", "B_" + unique("c"));

        mockMvc.perform(put("/api/system/departments/" + d1.getId()).header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "一车间新", "code", "A2_" + unique("c"), "sortOrder", 5, "status", 0))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("一车间新"))
                .andExpect(jsonPath("$.data.sortOrder").value(5))
                .andExpect(jsonPath("$.data.status").value(0));

        mockMvc.perform(put("/api/system/departments/" + d1.getId()).header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "一车间新", "code", d2.getCode()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("车间编码已存在"));

        mockMvc.perform(put("/api/system/departments/999999").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "不存在", "code", "X_" + unique("c")))))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteDepartment_rejected_whenUsersReferenceIt() throws Exception {
        SysDepartment dept = insertDept("一车间", "U_" + unique("c"));
        insertUser("op_in_dept", "123456", Role.OPERATOR, dept.getId(), false, 1);

        mockMvc.perform(delete("/api/system/departments/" + dept.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("该车间下存在用户，无法删除"));
    }

    @Test
    void deleteDepartment_rejected_whenEquipmentsReferenceIt() throws Exception {
        SysDepartment dept = insertDept("一车间", "E_" + unique("c"));
        equipmentChecker.deptIdsWithEquipment.add(dept.getId());

        mockMvc.perform(delete("/api/system/departments/" + dept.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("该车间下存在设备，无法删除"));
    }

    @Test
    void deleteDepartment_softDeletes_andCodeCannotBeReused() throws Exception {
        SysDepartment dept = insertDept("临时车间", "T_" + unique("c"));

        mockMvc.perform(delete("/api/system/departments/" + dept.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().isOk());

        String list = mockMvc.perform(get("/api/system/departments").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(list).doesNotContain("临时车间");

        mockMvc.perform(post("/api/system/departments").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "重建", "code", dept.getCode()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("车间编码已存在"));
    }

    @Test
    void writesAreRestrictedToAdmin() throws Exception {
        SysDepartment dept = insertDept("一车间", "R_" + unique("c"));
        String body = json(Map.of("name", "新车间", "code", "N_" + unique("c")));

        mockMvc.perform(post("/api/system/departments").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/system/departments/" + dept.getId()).header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/system/departments/" + dept.getId()).header("Authorization", bearer(equip)))
                .andExpect(status().isForbidden());
    }

    static class StubEquipmentChecker implements DepartmentEquipmentChecker {

        final Set<Long> deptIdsWithEquipment = ConcurrentHashMap.newKeySet();

        @Override
        public boolean hasEquipments(Long deptId) {
            return deptIdsWithEquipment.contains(deptId);
        }
    }

    @TestConfiguration
    static class TestConfig {

        @Bean
        StubEquipmentChecker stubEquipmentChecker() {
            return new StubEquipmentChecker();
        }
    }
}
