package com.ems.equipment;

import com.ems.common.enums.Priority;
import com.ems.common.enums.Role;
import com.ems.common.enums.WorkOrderStatus;
import com.ems.equipment.spi.EquipmentActiveOrderProvider.ActiveOrderInfo;
import com.ems.support.IntegrationTestSupport;
import com.ems.support.StubActiveOrderProvider;
import com.ems.system.entity.SysUser;
import com.fasterxml.jackson.databind.JsonNode;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T15 设备台账（编码/二维码/CRUD/数据范围）+ T17 扫码接口。
 */
@Import(EquipmentApiIntegrationTest.TestConfig.class)
class EquipmentApiIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private StubActiveOrderProvider activeOrderProvider;

    private long plant;
    private long wsA;
    private long wsB;
    private long lineA1;
    private long lineB1;
    private long categoryCnc;
    private long categoryHj;
    private SysUser equip;
    private SysUser admin;
    private SysUser opA;
    private SysUser opB;
    private SysUser tech;

    @BeforeEach
    void setUp() {
        activeOrderProvider.activeOrders.clear();
        plant = insertLocationRow(0, 1, "一号厂区", unique("PLANT"));
        wsA = insertLocationRow(plant, 2, "一车间", unique("WS"));
        wsB = insertLocationRow(plant, 2, "二车间", unique("WS"));
        lineA1 = insertLocationRow(wsA, 3, "加工线A", unique("LINE"));
        lineB1 = insertLocationRow(wsB, 3, "装配线B", unique("LINE"));
        insertDeptWithId(wsA, "一车间", unique("D"));
        insertDeptWithId(wsB, "二车间", unique("D"));
        categoryCnc = insertCategoryRow("数控机床", "CNC");
        categoryHj = insertCategoryRow("焊接设备", "HJ");

        equip = insertUser("equip", "123456", Role.EQUIP_MANAGER, null, false, 1);
        admin = insertUser("admin", "123456", Role.ADMIN, null, false, 1);
        opA = insertUser("opA", "123456", Role.OPERATOR, wsA, false, 1);
        opB = insertUser("opB", "123456", Role.OPERATOR, wsB, false, 1);
        tech = insertUser("tech01", "123456", Role.TECHNICIAN, wsA, false, 1);
    }

    private JsonNode createEquipment(SysUser user, String name, long categoryId, long locationId) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("categoryId", categoryId);
        body.put("locationId", locationId);
        body.put("model", "M-100");
        body.put("manufacturer", "测试制造商");
        body.put("purchaseDate", "2023-06-01");
        body.put("remark", "测试备注");
        MvcResult result = mockMvc.perform(post("/api/equipments").header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON).content(json(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("data");
    }

    @Test
    void createEquipment_generatesUniqueCodeByCategory_andPersistsQrCode() throws Exception {
        JsonNode first = createEquipment(equip, "CNC 加工中心 1", categoryCnc, lineA1);
        JsonNode second = createEquipment(equip, "CNC 加工中心 2", categoryCnc, lineA1);
        JsonNode third = createEquipment(equip, "焊机", categoryHj, lineB1);

        // 编号按分类码独立递增（清空同前缀的最大值规则；测试库隔离下从 0001 开始）
        String code1 = first.get("code").asText();
        String code2 = second.get("code").asText();
        assertThat(code1).matches("EQ-CNC-\\d{4}");
        assertThat(code2).matches("EQ-CNC-\\d{4}").isNotEqualTo(code1);
        assertThat(Integer.parseInt(code2.substring(7))).isEqualTo(Integer.parseInt(code1.substring(7)) + 1);
        assertThat(third.get("code").asText()).matches("EQ-HJ-\\d{4}");

        assertThat(first.get("status").asText()).isEqualTo("RUNNING");
        assertThat(first.get("statusLabel").asText()).isEqualTo("运行中");
        assertThat(first.get("deptId").asLong()).isEqualTo(wsA);
        assertThat(first.get("deptName").asText()).isEqualTo("一车间");
        assertThat(first.get("categoryName").asText()).isEqualTo("数控机床");
        assertThat(first.get("locationPath").asText()).isEqualTo("一号厂区 / 一车间 / 加工线A");
        assertThat(first.get("qrCodeUrl").asText()).isEqualTo("/uploads/qr/" + code1 + ".png");
        assertThat(new File("target/test-uploads/qr/" + code1 + ".png")).exists();
    }

    @Test
    void createEquipment_validatesCategoryLocationLevelAndPermission() throws Exception {
        mockMvc.perform(post("/api/equipments").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "二车间位置设备", "categoryId", categoryCnc, "locationId", wsB))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("设备只能挂在产线（三级位置）下"));

        mockMvc.perform(post("/api/equipments").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "无分类", "categoryId", 999999, "locationId", lineA1))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("设备分类不存在"));

        mockMvc.perform(post("/api/equipments").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "无位置", "categoryId", categoryCnc, "locationId", 999999))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("位置不存在"));

        mockMvc.perform(post("/api/equipments").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("categoryId", categoryCnc, "locationId", lineA1))))
                .andExpect(status().isBadRequest());

        // ADMIN 在统一校验层拥有全部业务权限，可新增设备
        mockMvc.perform(post("/api/equipments").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "管理员新增", "categoryId", categoryCnc, "locationId", lineA1))))
                .andExpect(status().isOk());
    }

    @Test
    void listAndDetail_enforceDeptDataScope_forOperator_andAllowReadOnlyForTechnician() throws Exception {
        JsonNode eqA = createEquipment(equip, "一车间 CNC", categoryCnc, lineA1);
        JsonNode eqB = createEquipment(equip, "二车间 CNC", categoryCnc, lineB1);
        long idA = eqA.get("id").asLong();
        long idB = eqB.get("id").asLong();

        mockMvc.perform(get("/api/equipments")).andExpect(status().isUnauthorized());

        // opA 只能看到一车间设备（即使显式传 deptId=二车间 也不泄露）
        mockMvc.perform(get("/api/equipments").header("Authorization", bearer(opA))
                        .param("deptId", String.valueOf(wsB)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].id").value(idA))
                .andExpect(jsonPath("$.data.list[0].locationPath").value("一号厂区 / 一车间 / 加工线A"));

        mockMvc.perform(get("/api/equipments/" + idB).header("Authorization", bearer(opA)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(get("/api/equipments/" + idA).header("Authorization", bearer(opA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value(eqA.get("code").asText()));

        // 管理端/设备管理员/技术员可看全厂设备（技术员只读）
        mockMvc.perform(get("/api/equipments").header("Authorization", bearer(equip)))
                .andExpect(jsonPath("$.data.total").value(2));
        mockMvc.perform(get("/api/equipments/" + idB).header("Authorization", bearer(tech)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("二车间 CNC"));

        // 筛选：关键词 / 分类 / 状态
        mockMvc.perform(get("/api/equipments").header("Authorization", bearer(equip))
                        .param("keyword", "一车间").param("categoryId", String.valueOf(categoryCnc))
                        .param("status", "RUNNING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].id").value(idA));

        // 筛选：按厂区节点应包含其下所有产线设备
        mockMvc.perform(get("/api/equipments").header("Authorization", bearer(equip))
                        .param("locationId", String.valueOf(plant)))
                .andExpect(jsonPath("$.data.total").value(2));
    }

    @Test
    void updateEquipment_changesFieldsAndDerivesDeptFromNewLocation() throws Exception {
        JsonNode eqA = createEquipment(equip, "可移动设备", categoryCnc, lineA1);
        long id = eqA.get("id").asLong();

        Map<String, Object> update = new HashMap<>();
        update.put("name", "改名后设备");
        update.put("categoryId", categoryHj);
        update.put("locationId", lineB1);
        update.put("model", "M-200");
        update.put("manufacturer", "新制造商");
        update.put("purchaseDate", "2024-01-15");
        update.put("remark", "已调到二车间");
        mockMvc.perform(put("/api/equipments/" + id).header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(update)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("改名后设备"))
                .andExpect(jsonPath("$.data.categoryId").value(categoryHj))
                .andExpect(jsonPath("$.data.categoryName").value("焊接设备"))
                .andExpect(jsonPath("$.data.locationId").value(lineB1))
                .andExpect(jsonPath("$.data.deptId").value(wsB))
                .andExpect(jsonPath("$.data.deptName").value("二车间"))
                .andExpect(jsonPath("$.data.locationPath").value("一号厂区 / 二车间 / 装配线B"))
                .andExpect(jsonPath("$.data.status").value("RUNNING"))
                .andExpect(jsonPath("$.data.model").value("M-200"));

        // 修改位置为二级节点被拒
        Map<String, Object> bad = new HashMap<>(update);
        bad.put("locationId", wsA);
        mockMvc.perform(put("/api/equipments/" + id).header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(bad)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("设备只能挂在产线（三级位置）下"));

        mockMvc.perform(put("/api/equipments/" + id).header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content(json(update)))
                .andExpect(status().isOk());
    }

    @Test
    void deleteEquipment_softDeletes_andIsBlockedByActiveOrder() throws Exception {
        JsonNode eqA = createEquipment(equip, "待删除设备", categoryCnc, lineA1);
        long id = eqA.get("id").asLong();

        activeOrderProvider.activeOrders.put(id, new ActiveOrderInfo(102L, "GD-20261216-0007",
                WorkOrderStatus.IN_PROGRESS, Priority.NORMAL, "张生产", "主轴异响",
                LocalDateTime.of(2026, 12, 16, 9, 12), "李维修"));
        mockMvc.perform(delete("/api/equipments/" + id).header("Authorization", bearer(equip)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("该设备有未关闭工单 GD-20261216-0007，请先关闭或取消工单"));

        activeOrderProvider.activeOrders.clear();
        mockMvc.perform(delete("/api/equipments/" + id).header("Authorization", bearer(equip)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/equipments/" + id).header("Authorization", bearer(equip)))
                .andExpect(status().isNotFound());
        Integer deleted = jdbcTemplate.queryForObject("SELECT deleted FROM eq_equipment WHERE id=?", Integer.class, id);
        assertThat(deleted).isEqualTo(1);

        // 已删除设备扫码返回 404
        mockMvc.perform(get("/api/equipments/scan").header("Authorization", bearer(equip))
                        .param("code", eqA.get("code").asText()))
                .andExpect(status().isNotFound());
    }

    @Test
    void qrcodeEndpoint_returnsPngEncodingH5RepairUrl() throws Exception {
        JsonNode eqA = createEquipment(equip, "二维码设备", categoryCnc, lineA1);
        long id = eqA.get("id").asLong();
        String code = eqA.get("code").asText();

        MvcResult result = mockMvc.perform(get("/api/equipments/" + id + "/qrcode").header("Authorization", bearer(opA)))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(result.getResponse().getContentType()).startsWith("image/png");
        byte[] png = result.getResponse().getContentAsByteArray();
        assertThat(png.length).isGreaterThan(100);

        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        String decoded = new MultiFormatReader()
                .decode(new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(image))))
                .getText();
        assertThat(decoded).isEqualTo("http://test.local/h5/repair?code=" + code);
    }

    @Test
    void scanAndQrcode_enforceDeptDataScope_forCrossDeptProductionUsers() throws Exception {
        JsonNode eqA = createEquipment(equip, "一车间扫码设备", categoryCnc, lineA1);
        JsonNode eqB = createEquipment(equip, "二车间扫码设备", categoryCnc, lineB1);
        long idA = eqA.get("id").asLong();
        long idB = eqB.get("id").asLong();
        String codeA = eqA.get("code").asText();
        String codeB = eqB.get("code").asText();
        SysUser supA = insertUser("supA", "123456", Role.PRODUCTION_SUPERVISOR, wsA, false, 1);

        // 二车间设备存在活动工单：跨车间操作员扫码/取二维码均应 403，且不泄露活动工单信息
        activeOrderProvider.activeOrders.put(idB, new ActiveOrderInfo(201L, "GD-20261218-0001",
                WorkOrderStatus.IN_PROGRESS, Priority.URGENT, "李二车间", "二车间设备故障",
                LocalDateTime.of(2026, 12, 18, 9, 0), "李维修"));

        // 一车间操作员：本车间设备可扫码/取二维码，二车间设备 403
        mockMvc.perform(get("/api/equipments/scan").header("Authorization", bearer(opA)).param("code", codeA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.equipment.id").value(idA));
        mockMvc.perform(get("/api/equipments/scan").header("Authorization", bearer(opA)).param("code", codeB))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message").value("无权访问其他车间的设备"))
                .andExpect(jsonPath("$.data").doesNotExist());
        mockMvc.perform(get("/api/equipments/" + idA + "/qrcode").header("Authorization", bearer(opA)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/equipments/" + idB + "/qrcode").header("Authorization", bearer(opA)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("无权访问其他车间的设备"));

        // 一车间生产主管同样受车间范围限制
        mockMvc.perform(get("/api/equipments/scan").header("Authorization", bearer(supA)).param("code", codeA))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/equipments/scan").header("Authorization", bearer(supA)).param("code", codeB))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/equipments/" + idB + "/qrcode").header("Authorization", bearer(supA)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/equipments/" + idA + "/qrcode").header("Authorization", bearer(supA)))
                .andExpect(status().isOk());

        // 二车间操作员扫一车间设备同样 403
        mockMvc.perform(get("/api/equipments/scan").header("Authorization", bearer(opB)).param("code", codeA))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/equipments/" + idA + "/qrcode").header("Authorization", bearer(opB)))
                .andExpect(status().isForbidden());

        // 设备管理员/系统管理员/维修人员不受车间范围限制
        for (SysUser user : new SysUser[]{equip, admin, tech}) {
            mockMvc.perform(get("/api/equipments/scan").header("Authorization", bearer(user)).param("code", codeB))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.equipment.id").value(idB))
                    .andExpect(jsonPath("$.data.activeOrder.orderNo").value("GD-20261218-0001"));
            mockMvc.perform(get("/api/equipments/" + idB + "/qrcode").header("Authorization", bearer(user)))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void scan_returnsEquipmentSummary_andActiveOrderWhenOccupied() throws Exception {
        JsonNode eqA = createEquipment(equip, "扫码设备", categoryCnc, lineA1);
        long id = eqA.get("id").asLong();
        String code = eqA.get("code").asText();

        mockMvc.perform(get("/api/equipments/scan").header("Authorization", bearer(opA)).param("code", code))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.equipment.id").value(id))
                .andExpect(jsonPath("$.data.equipment.code").value(code))
                .andExpect(jsonPath("$.data.equipment.name").value("扫码设备"))
                .andExpect(jsonPath("$.data.equipment.categoryName").value("数控机床"))
                .andExpect(jsonPath("$.data.equipment.locationPath").value("一号厂区 / 一车间 / 加工线A"))
                .andExpect(jsonPath("$.data.equipment.deptId").value(wsA))
                .andExpect(jsonPath("$.data.equipment.status").value("RUNNING"))
                .andExpect(jsonPath("$.data.activeOrder").doesNotExist());

        activeOrderProvider.activeOrders.put(id, new ActiveOrderInfo(102L, "GD-20261216-0007",
                WorkOrderStatus.IN_PROGRESS, Priority.NORMAL, "张生产", "主轴异响",
                LocalDateTime.of(2026, 12, 16, 9, 12), "李维修"));
        mockMvc.perform(get("/api/equipments/scan").header("Authorization", bearer(opA)).param("code", code))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activeOrder.id").value(102))
                .andExpect(jsonPath("$.data.activeOrder.orderNo").value("GD-20261216-0007"))
                .andExpect(jsonPath("$.data.activeOrder.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.data.activeOrder.statusLabel").value("维修中"))
                .andExpect(jsonPath("$.data.activeOrder.priority").value("NORMAL"))
                .andExpect(jsonPath("$.data.activeOrder.reporterName").value("张生产"))
                .andExpect(jsonPath("$.data.activeOrder.faultDesc").value("主轴异响"))
                .andExpect(jsonPath("$.data.activeOrder.createdAt").value("2026-12-16 09:12:00"))
                .andExpect(jsonPath("$.data.activeOrder.assigneeName").value("李维修"));

        mockMvc.perform(get("/api/equipments/scan").header("Authorization", bearer(opA)).param("code", "EQ-NONE-9999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("设备不存在"));
        mockMvc.perform(get("/api/equipments/scan").param("code", code))
                .andExpect(status().isUnauthorized());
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
