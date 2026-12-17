package com.ems.common.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 统一响应体与全局异常处理的行为契约测试（HTTP 出口 seam）。
 */
class GlobalExceptionHandlerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private MockMvc mockMvc() {
        return MockMvcBuilders.standaloneSetup(new ProbeController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void successResponse_hasCodeZeroAndOkMessage() throws Exception {
        mockMvc().perform(get("/probe/ok"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.message").value("ok"))
                .andExpect(jsonPath("$.data.name").value("设备A"));
    }

    @Test
    void bizException_mapsToSameHttpStatusAndBodyCode() throws Exception {
        mockMvc().perform(get("/probe/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("设备不存在"));
    }

    @Test
    void bizExceptionCarriesConflictPayload_forEquipmentOccupied() throws Exception {
        mockMvc().perform(get("/probe/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("该设备已有报修在处理中，您可以提交补充报修"))
                .andExpect(jsonPath("$.data.conflictType").value("EQUIPMENT_OCCUPIED"))
                .andExpect(jsonPath("$.data.orderNo").value("GD-20261216-0007"));
    }

    @Test
    void validationFailure_returns400WithFirstFieldMessage() throws Exception {
        mockMvc().perform(post("/probe/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("名称不能为空"));
    }

    @Test
    void duplicateKey_mapsTo409Conflict() throws Exception {
        mockMvc().perform(get("/probe/duplicate"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));
    }

    @Test
    void unexpectedException_returns500WithoutLeakingInternalMessage() throws Exception {
        mockMvc().perform(get("/probe/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("服务异常，请稍后重试"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void pageResult_serializesContractFields() throws Exception {
        PageResult<String> page = PageResult.of(java.util.List.of("a", "b"), 12, 2, 10);
        String json = objectMapper.writeValueAsString(page);
        org.assertj.core.api.Assertions.assertThat(json)
                .contains("\"list\":[\"a\",\"b\"]")
                .contains("\"total\":12")
                .contains("\"pageNum\":2")
                .contains("\"pageSize\":10");
    }

    @RestController
    @Validated
    static class ProbeController {

        @GetMapping("/probe/ok")
        Result<Map<String, String>> ok() {
            return Result.success(Map.of("name", "设备A"));
        }

        @GetMapping("/probe/not-found")
        Result<Void> notFound() {
            throw BizException.notFound("设备不存在");
        }

        @GetMapping("/probe/conflict")
        Result<Void> conflict() {
            throw new BizException(409, "该设备已有报修在处理中，您可以提交补充报修",
                    Map.of("conflictType", "EQUIPMENT_OCCUPIED", "orderNo", "GD-20261216-0007"));
        }

        @PostMapping("/probe/validate")
        Result<Object> validate(@Valid @RequestBody ProbeBody body) {
            return Result.success(body);
        }

        @GetMapping("/probe/duplicate")
        Result<Void> duplicate() {
            throw new DuplicateKeyException("uk_equipment_code");
        }

        @GetMapping("/probe/boom")
        Result<Void> boom() {
            throw new RuntimeException("internal-secret-detail");
        }
    }

    record ProbeBody(@NotBlank(message = "名称不能为空") String name) {
    }
}
