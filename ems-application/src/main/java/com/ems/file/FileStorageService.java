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
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 报修照片上传：单张 ≤5MB，仅真实 JPG/PNG（按文件魔数校验，不信任扩展名与客户端 Content-Type），
 * 落盘 ${ems.upload-dir}/{yyyyMM}/{uuid}.{ext}，返回 /uploads/... 相对地址。
 * 照片读取必须经 {@link #loadPhoto(String)} 由鉴权接口提供，不对外暴露静态目录。
 */
@Service
public class FileStorageService {

    private static final long MAX_SIZE = 5L * 1024 * 1024;
    private static final DateTimeFormatter MONTH_DIR = DateTimeFormatter.ofPattern("yyyyMM");
    private static final Map<String, String> EXT_CONTENT_TYPE = Map.of(
            "jpg", "image/jpeg",
            "png", "image/png");
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] JPEG_SIGNATURE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    /** 仅允许访问本服务生成的照片路径，杜绝路径穿越与任意文件读取 */
    private static final Pattern STORED_PHOTO_PATH = Pattern.compile("^\\d{6}/[0-9a-f]{32}\\.(jpg|png)$");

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
        if (!EXT_CONTENT_TYPE.containsKey(ext)) {
            throw BizException.badRequest("仅支持 JPG/PNG 格式图片");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException ex) {
            throw new BizException(500, "文件保存失败，请稍后重试");
        }
        // 以真实文件内容（魔数）判定格式，并要求与扩展名一致；客户端 Content-Type 不作为依据
        String detected = detectImageFormat(content);
        if (detected == null || !detected.equals(ext)) {
            throw BizException.badRequest("文件内容校验失败，仅支持真实的 JPG/PNG 格式图片");
        }
        String month = LocalDate.now().format(MONTH_DIR);
        String storedName = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        try {
            Path dir = uploadDir.resolve(month);
            Files.createDirectories(dir);
            Files.write(dir.resolve(storedName), content);
            return new FileUploadVO("/uploads/" + month + "/" + storedName, originalName);
        } catch (IOException ex) {
            throw new BizException(500, "文件保存失败，请稍后重试");
        }
    }

    /**
     * 读取已上传照片（仅允许 {yyyyMM}/{32位hex}.{jpg|png}），供鉴权接口流式返回。
     */
    public StoredPhoto loadPhoto(String path) {
        if (!StringUtils.hasText(path) || !STORED_PHOTO_PATH.matcher(path).matches()) {
            throw BizException.badRequest("非法的文件路径");
        }
        Path target = uploadDir.resolve(path).normalize();
        if (!target.startsWith(uploadDir) || !Files.isRegularFile(target)) {
            throw BizException.notFound("文件不存在");
        }
        String ext = extensionOf(path);
        String contentType = EXT_CONTENT_TYPE.getOrDefault(ext, "application/octet-stream");
        try {
            return new StoredPhoto(Files.readAllBytes(target), contentType);
        } catch (IOException ex) {
            throw new BizException(500, "文件读取失败，请稍后重试");
        }
    }

    private String detectImageFormat(byte[] content) {
        if (startsWith(content, PNG_SIGNATURE)) {
            return "png";
        }
        if (startsWith(content, JPEG_SIGNATURE)) {
            return "jpg";
        }
        return null;
    }

    private boolean startsWith(byte[] content, byte[] signature) {
        if (content == null || content.length < signature.length) {
            return false;
        }
        return Arrays.equals(content, 0, signature.length, signature, 0, signature.length);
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

    /** 已上传照片内容与响应类型 */
    public record StoredPhoto(byte[] content, String contentType) {
    }
}
