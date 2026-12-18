package com.ems.equipment;

import com.ems.common.enums.Role;
import com.ems.support.IntegrationTestSupport;
import com.ems.system.entity.SysUser;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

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
 * T14 位置树 / 设备分类 CRUD 与约束。
 */
class LocationCategoryApiIntegrationTest extends IntegrationTestSupport {

    private SysUser equip;
    private SysUser admin;
    private SysUser operator;

    @BeforeEach
    void setUp() {
        equip = insertUser("equip", "123456", Role.EQUIP_MANAGER, null, false, 1);
        admin = insertUser("admin", "123456", Role.ADMIN, null, false, 1);
        operator = insertUser("op01", "123456", Role.OPERATOR, 1L, false, 1);
    }

    private long createLocation(long parentId, String name, String code, int sortOrder) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/locations").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("parentId", parentId, "name", name, "code", code, "sortOrder", sortOrder))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("data").get("id").asLong();
    }

    private long createCategory(long parentId, String name, String code, int sortOrder) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/categories").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("parentId", parentId, "name", name, "code", code, "sortOrder", sortOrder))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("data").get("id").asLong();
    }

    @Test
    void locationTree_buildsThreeLevelHierarchy_sortedBySortOrder() throws Exception {
        long plantB = createLocation(0, "二号厂区", "PLANT_B_" + unique("x"), 2);
        long plantA = createLocation(0, "一号厂区", "PLANT_A_" + unique("x"), 1);
        long workshop = createLocation(plantA, "一车间", "WS_" + unique("x"), 1);
        long line = createLocation(workshop, "精密加工线", "LINE_" + unique("x"), 1);

        MvcResult result = mockMvc.perform(get("/api/locations/tree").header("Authorization", bearer(operator)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].name").value("一号厂区"))
                .andExpect(jsonPath("$.data[0].level").value(1))
                .andExpect(jsonPath("$.data[0].children[0].name").value("一车间"))
                .andExpect(jsonPath("$.data[0].children[0].level").value(2))
                .andExpect(jsonPath("$.data[0].children[0].children[0].name").value("精密加工线"))
                .andExpect(jsonPath("$.data[0].children[0].children[0].level").value(3))
                .andExpect(jsonPath("$.data[0].children[0].children[0].id").value(line))
                .andExpect(jsonPath("$.data[1].name").value("二号厂区"))
                .andReturn();
        assertThat(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).contains(String.valueOf(plantB));
    }

    @Test
    void createLocation_enforcesThreeLevels_parentExistenceAndUniqueCode() throws Exception {
        long plant = createLocation(0, "一号厂区", "P_" + unique("x"), 1);
        long workshop = createLocation(plant, "一车间", "W_" + unique("x"), 1);
        long line = createLocation(workshop, "产线1", "L_" + unique("x"), 1);

        mockMvc.perform(post("/api/locations").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("parentId", line, "name", "四级", "code", "L4_" + unique("x")))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("位置层级最多三级，不能继续新增下级"));

        mockMvc.perform(post("/api/locations").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("parentId", 999999, "name", "孤儿", "code", "ORPHAN_" + unique("x")))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("父级位置不存在"));

        long existing = insertLocationRow(0, 1, "老厂区", "OLD_" + unique("x"));
        String existingCode = jdbcTemplate.queryForObject("SELECT code FROM eq_location WHERE id=?", String.class, existing);
        mockMvc.perform(post("/api/locations").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("parentId", 0, "name", "重复编码", "code", existingCode))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("位置编码已存在"));

        mockMvc.perform(post("/api/locations").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("parentId", 0, "name", "", "code", ""))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateLocation_onlyChangesNameAndSortOrder() throws Exception {
        long root = createLocation(0, "旧厂区", "P_" + unique("x"), 1);

        mockMvc.perform(put("/api/locations/" + root).header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "新厂区", "sortOrder", 9))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("新厂区"))
                .andExpect(jsonPath("$.data.sortOrder").value(9))
                .andExpect(jsonPath("$.data.level").value(1));

        // ADMIN 拥有全部业务权限，可修改位置
        mockMvc.perform(put("/api/locations/" + root).header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "管理员更新", "sortOrder", 1))))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/locations/999999").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "不存在", "sortOrder", 1))))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteLocation_rejectedWhenHasChildrenOrEquipments() throws Exception {
        long plant = createLocation(0, "一号厂区", "P_" + unique("x"), 1);
        long workshop = createLocation(plant, "一车间", "W_" + unique("x"), 1);
        long line = createLocation(workshop, "产线", "L_" + unique("x"), 1);
        long categoryId = insertCategoryRow("数控机床", "CNC");
        insertEquipmentRow("EQ-T_" + unique("e"), categoryId, line, workshop);

        mockMvc.perform(delete("/api/locations/" + plant).header("Authorization", bearer(equip)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("存在下级位置，无法删除"));

        mockMvc.perform(delete("/api/locations/" + line).header("Authorization", bearer(equip)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("该位置下存在设备，无法删除"));

        long emptyLine = createLocation(workshop, "空产线", "L2_" + unique("x"), 2);
        mockMvc.perform(delete("/api/locations/" + emptyLine).header("Authorization", bearer(equip)))
                .andExpect(status().isOk());

        String tree = mockMvc.perform(get("/api/locations/tree").header("Authorization", bearer(equip)))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(tree).doesNotContain("空产线");
    }

    @Test
    void categoryCreate_validatesCodeFormatAndUniqueness() throws Exception {
        mockMvc.perform(post("/api/categories").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("name", "小写", "code", "cnc"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("分类编码需为 2~8 位大写字母或数字"));
        mockMvc.perform(post("/api/categories").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("name", "太短", "code", "C"))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/categories").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("name", "太长", "code", "ABCDEFGHI"))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/categories").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("name", "非法字符", "code", "A-1"))))
                .andExpect(status().isBadRequest());

        long id = createCategory(0, "数控机床", "CNC", 1);
        assertThat(id).isPositive();
        mockMvc.perform(post("/api/categories").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("name", "重复", "code", "CNC"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("分类编码已存在"));
    }

    @Test
    void categoryTree_validation_updateAndDeleteProtection() throws Exception {
        String rootCode = "C" + String.format("%02d", (int) (System.nanoTime() % 80 + 10));
        long root = createCategory(0, "加工设备", rootCode, 1);
        String childCode = "D" + String.format("%02d", (int) (System.nanoTime() / 7 % 80 + 10));
        long child = createCategory(root, "数控机床", childCode, 1);

        // 重复编码
        mockMvc.perform(post("/api/categories").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "重复编码", "code", rootCode))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("分类编码已存在"));

        // 父级不存在
        mockMvc.perform(post("/api/categories").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "孤儿", "code", "E" + String.format("%02d", 1), "parentId", 999999))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("父级分类不存在"));

        // 树形结构
        mockMvc.perform(get("/api/categories").header("Authorization", bearer(operator)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("加工设备"))
                .andExpect(jsonPath("$.data[0].children[0].name").value("数控机床"))
                .andExpect(jsonPath("$.data[0].children[0].id").value(child));

        // 修改：code 不可改
        mockMvc.perform(put("/api/categories/" + child).header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "改编码", "code", "Z99"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("分类编码不可修改"));

        mockMvc.perform(put("/api/categories/" + child).header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "数控加工中心", "code", childCode, "sortOrder", 3))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("数控加工中心"))
                .andExpect(jsonPath("$.data.code").value(childCode))
                .andExpect(jsonPath("$.data.sortOrder").value(3));

        // 父级不能为自身或自身的下级
        mockMvc.perform(put("/api/categories/" + root).header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "加工设备", "code", rootCode, "parentId", root))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("父级分类不能为自身"));
        mockMvc.perform(put("/api/categories/" + root).header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "加工设备", "code", rootCode, "parentId", child))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("父级分类不能为自身下级"));

        // 删除保护：有子分类
        mockMvc.perform(delete("/api/categories/" + root).header("Authorization", bearer(equip)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("存在下级分类，无法删除"));

        // 删除保护：有设备引用
        long line = insertLocationRow(0, 3, "产线", "L_" + unique("x"));
        insertEquipmentRow("EQ-C_" + unique("e"), child, line, 1L);
        mockMvc.perform(delete("/api/categories/" + child).header("Authorization", bearer(equip)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("该分类下存在设备，无法删除"));

        // ADMIN 拥有全部业务权限，可删除分类（此处因分类下有设备仍为 400）
        mockMvc.perform(delete("/api/categories/" + child).header("Authorization", bearer(admin)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("该分类下存在设备，无法删除"));
    }
}
