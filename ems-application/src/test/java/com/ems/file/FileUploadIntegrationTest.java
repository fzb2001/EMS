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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 文件上传与照片鉴权访问集成测试（T28 H5 报修照片上传前置）。
 */
class FileUploadIntegrationTest extends IntegrationTestSupport {

    /** 真实 PNG 魔数 + 少量占位字节 */
    private static final byte[] PNG_BYTES = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D
    };
    /** 真实 JPEG 魔数 + 少量占位字节 */
    private static final byte[] JPG_BYTES = {
            (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10, 0x4A, 0x46
    };

    @Value("${ems.upload-dir}")
    private String uploadDir;

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    void uploadPng_returnsUrlAndPersistsFile() throws Exception {
        SysUser op = insertUser(unique("op"), "123456", Role.OPERATOR, 1L, false, 1);
        MockMultipartFile file = new MockMultipartFile("file", "现场照片.png", "image/png", PNG_BYTES);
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
        assertThat(Files.readAllBytes(stored)).isEqualTo(PNG_BYTES);
        Files.deleteIfExists(stored);
    }

    @Test
    void uploadJpg_succeeds_andRejectsInvalidTypeOversizeAndEmpty() throws Exception {
        SysUser op = insertUser(unique("op"), "123456", Role.OPERATOR, 1L, false, 1);

        MockMultipartFile jpg = new MockMultipartFile("file", "photo.JPG", "image/jpeg", JPG_BYTES);
        MvcResult jpgResult = mockMvc.perform(multipart("/api/files/upload").file(jpg)
                        .header("Authorization", bearer(op)))
                .andExpect(status().isOk()).andReturn();
        String jpgUrl = body(jpgResult).get("data").get("url").asText();
        assertThat(jpgUrl).endsWith(".jpg");
        Files.deleteIfExists(Paths.get(uploadDir).resolve(jpgUrl.substring("/uploads/".length())));

        // 客户端声明的 Content-Type 不参与判定：真实 PNG 内容即使以 octet-stream 上传也可通过
        MockMultipartFile octet = new MockMultipartFile("file", "real.png", "application/octet-stream", PNG_BYTES);
        MvcResult octetResult = mockMvc.perform(multipart("/api/files/upload").file(octet)
                        .header("Authorization", bearer(op)))
                .andExpect(status().isOk()).andReturn();
        String octetUrl = body(octetResult).get("data").get("url").asText();
        Files.deleteIfExists(Paths.get(uploadDir).resolve(octetUrl.substring("/uploads/".length())));

        MockMultipartFile gif = new MockMultipartFile("file", "anim.gif", "image/gif", new byte[]{1, 2, 3});
        MvcResult gifResult = mockMvc.perform(multipart("/api/files/upload").file(gif)
                        .header("Authorization", bearer(op)))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(body(gifResult).get("message").asText()).contains("JPG/PNG");

        MockMultipartFile empty = new MockMultipartFile("file", "empty.png", "image/png", new byte[0]);
        mockMvc.perform(multipart("/api/files/upload").file(empty).header("Authorization", bearer(op)))
                .andExpect(status().isBadRequest());

        byte[] big = new byte[5 * 1024 * 1024 + 1];
        System.arraycopy(PNG_BYTES, 0, big, 0, PNG_BYTES.length);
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

    @Test
    void upload_rejectsSpoofedContentThatFailsMagicBytesCheck() throws Exception {
        SysUser op = insertUser(unique("op"), "123456", Role.OPERATOR, 1L, false, 1);

        // 伪造扩展名与 Content-Type，但内容是文本
        MockMultipartFile textAsPng = new MockMultipartFile("file", "fake.png", "image/png",
                "not an image".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/files/upload").file(textAsPng).header("Authorization", bearer(op)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("文件内容校验失败，仅支持真实的 JPG/PNG 格式图片"));

        // 扩展名 .jpg 但真实内容是 PNG：格式不一致
        MockMultipartFile pngAsJpg = new MockMultipartFile("file", "fake.jpg", "image/jpeg", PNG_BYTES);
        mockMvc.perform(multipart("/api/files/upload").file(pngAsJpg).header("Authorization", bearer(op)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("文件内容校验失败，仅支持真实的 JPG/PNG 格式图片"));

        // 扩展名 .png 但真实内容是 JPEG：格式不一致
        MockMultipartFile jpgAsPng = new MockMultipartFile("file", "fake.png", "image/png", JPG_BYTES);
        mockMvc.perform(multipart("/api/files/upload").file(jpgAsPng).header("Authorization", bearer(op)))
                .andExpect(status().isBadRequest());

        // HTML/脚本内容伪装成图片
        MockMultipartFile htmlAsJpg = new MockMultipartFile("file", "x.jpg", "image/jpeg",
                "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/files/upload").file(htmlAsJpg).header("Authorization", bearer(op)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void photoAccess_requiresAuthentication_andBlocksDirectStaticAndTraversal() throws Exception {
        SysUser op = insertUser(unique("op"), "123456", Role.OPERATOR, 1L, false, 1);
        SysUser other = insertUser(unique("op"), "123456", Role.OPERATOR, 2L, false, 1);
        MockMultipartFile file = new MockMultipartFile("file", "现场照片.png", "image/png", PNG_BYTES);
        MvcResult uploadResult = mockMvc.perform(multipart("/api/files/upload").file(file)
                        .header("Authorization", bearer(op)))
                .andExpect(status().isOk()).andReturn();
        String url = body(uploadResult).get("data").get("url").asText();
        String path = url.substring("/uploads/".length());
        try {
            // 公开静态路径已移除：直接访问 /uploads/** 不可达
            mockMvc.perform(get(url)).andExpect(status().isNotFound());
            // 未登录访问照片接口 401
            mockMvc.perform(get("/api/files/photo").param("path", path))
                    .andExpect(status().isUnauthorized());
            // 已登录（任意已认证用户）可读取，响应带图片类型与 nosniff
            mockMvc.perform(get("/api/files/photo").param("path", path)
                            .header("Authorization", bearer(other)))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Type", "image/png"))
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                    .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("private")));
            // 路径穿越与非法路径被拒绝
            mockMvc.perform(get("/api/files/photo").param("path", "../pom.xml")
                            .header("Authorization", bearer(op)))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(get("/api/files/photo").param("path", "202612/../../pom.xml")
                            .header("Authorization", bearer(op)))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(get("/api/files/photo").param("path", "202612/a.jpg")
                            .header("Authorization", bearer(op)))
                    .andExpect(status().isBadRequest());
            // 合法格式但不存在 → 404
            mockMvc.perform(get("/api/files/photo")
                            .param("path", "202612/0123456789abcdef0123456789abcdef.png")
                            .header("Authorization", bearer(op)))
                    .andExpect(status().isNotFound());
        } finally {
            Files.deleteIfExists(Paths.get(uploadDir).resolve(path));
        }
    }
}
