package com.ems.file;

import com.ems.common.enums.Role;
import com.ems.support.IntegrationTestSupport;
import com.ems.system.entity.SysUser;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 文件上传接口集成测试（T28 H5 报修照片上传前置）。
 */
class FileUploadIntegrationTest extends IntegrationTestSupport {

    @Value("${ems.upload-dir}")
    private String uploadDir;

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    void uploadPng_returnsUrlAndPersistsFile() throws Exception {
        SysUser op = insertUser(unique("op"), "123456", Role.OPERATOR, 1L, false, 1);
        byte[] content = new byte[]{(byte) 0x89, 'P', 'N', 'G', 1, 2, 3, 4};
        MockMultipartFile file = new MockMultipartFile("file", "现场照片.png", "image/png", content);
        MvcResult result = mockMvc.perform(multipart("/api/files/upload").file(file)
                        .header("Authorization", bearer(op)))
                .andExpect(status().isOk()).andReturn();
        JsonNode data = body(result).get("data");
        String url = data.get("url").asText();
        assertThat(url).matches("^/uploads/\\d{6}/[0-9a-f\\-]+\\.png$");
        assertThat(data.get("name").asText()).isEqualTo("现场照片.png");

        String relative = url.substring("/uploads/".length());
        Path stored = Paths.get(uploadDir).resolve(relative);
        assertThat(Files.exists(stored)).isTrue();
        assertThat(Files.readAllBytes(stored)).isEqualTo(content);
        Files.deleteIfExists(stored);
    }

    @Test
    void uploadJpg_succeeds_andRejectsInvalidTypeOversizeAndEmpty() throws Exception {
        SysUser op = insertUser(unique("op"), "123456", Role.OPERATOR, 1L, false, 1);

        MockMultipartFile jpg = new MockMultipartFile("file", "photo.JPG", "image/jpeg", new byte[]{1, 2, 3});
        MvcResult jpgResult = mockMvc.perform(multipart("/api/files/upload").file(jpg)
                        .header("Authorization", bearer(op)))
                .andExpect(status().isOk()).andReturn();
        String jpgUrl = body(jpgResult).get("data").get("url").asText();
        assertThat(jpgUrl).endsWith(".jpg");
        Files.deleteIfExists(Paths.get(uploadDir).resolve(jpgUrl.substring("/uploads/".length())));

        MockMultipartFile gif = new MockMultipartFile("file", "anim.gif", "image/gif", new byte[]{1, 2, 3});
        MvcResult gifResult = mockMvc.perform(multipart("/api/files/upload").file(gif)
                        .header("Authorization", bearer(op)))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(body(gifResult).get("message").asText()).contains("JPG/PNG");

        MockMultipartFile empty = new MockMultipartFile("file", "empty.png", "image/png", new byte[0]);
        mockMvc.perform(multipart("/api/files/upload").file(empty).header("Authorization", bearer(op)))
                .andExpect(status().isBadRequest());

        byte[] big = new byte[5 * 1024 * 1024 + 1];
        MockMultipartFile oversize = new MockMultipartFile("file", "big.png", "image/png", big);
        MvcResult oversizeResult = mockMvc.perform(multipart("/api/files/upload").file(oversize)
                        .header("Authorization", bearer(op)))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(body(oversizeResult).get("message").asText()).contains("5MB");

        // 未登录 401
        mockMvc.perform(multipart("/api/files/upload").file(jpg)).andExpect(status().isUnauthorized());
        mockMvc.perform(multipart("/api/files/upload").header("Authorization", bearer(op)))
                .andExpect(status().isBadRequest());
    }
}
