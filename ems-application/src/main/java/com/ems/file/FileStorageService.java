package com.ems.file;

import com.ems.common.web.BizException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 报修照片上传：单张 ≤5MB，仅 JPG/PNG，落盘 ${ems.upload-dir}/{yyyyMM}/{uuid}.{ext}，返回 /uploads/... 相对地址。
 */
@Service
public class FileStorageService {

    private static final long MAX_SIZE = 5L * 1024 * 1024;
    private static final DateTimeFormatter MONTH_DIR = DateTimeFormatter.ofPattern("yyyyMM");
    private static final Map<String, String> EXT_CONTENT_TYPE = Map.of(
            "jpg", "image/jpeg",
            "png", "image/png");

    private final Path uploadDir;

    public FileStorageService(@Value("${ems.upload-dir:./uploads}") String uploadDir) {
        this.uploadDir = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    public FileUploadVO store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw BizException.badRequest("请选择要上传的文件");
        }
        if (file.getSize() > MAX_SIZE) {
            throw BizException.badRequest("单张图片不能超过 5MB");
        }
        String originalName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        String ext = extensionOf(originalName);
        String expectedType = EXT_CONTENT_TYPE.get(ext);
        String contentType = file.getContentType();
        if (expectedType == null || contentType == null || !expectedType.equalsIgnoreCase(contentType)) {
            throw BizException.badRequest("仅支持 JPG/PNG 格式图片");
        }
        String month = LocalDate.now().format(MONTH_DIR);
        String storedName = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        try {
            Path dir = uploadDir.resolve(month);
            Files.createDirectories(dir);
            Path target = dir.resolve(storedName);
            try (var in = file.getInputStream()) {
                Files.copy(in, target);
            }
            return new FileUploadVO("/uploads/" + month + "/" + storedName, originalName);
        } catch (IOException ex) {
            throw new BizException(500, "文件保存失败，请稍后重试");
        }
    }

    private String extensionOf(String filename) {
        if (!StringUtils.hasText(filename)) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        String ext = filename.substring(dot + 1).toLowerCase(Locale.ROOT);
        return "jpeg".equals(ext) ? "jpg" : ext;
    }
}
