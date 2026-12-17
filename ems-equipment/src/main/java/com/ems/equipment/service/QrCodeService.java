package com.ems.equipment.service;

import com.ems.common.web.BizException;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.EnumMap;
import java.util.Map;

/**
 * 设备二维码：内容为 H5 报修入口 URL（{h5-base-url}?code=设备编码），ZXing 生成 PNG。
 */
@Service
public class QrCodeService {

    private static final int SIZE = 320;

    private final Path uploadDir;
    private final String h5BaseUrl;

    public QrCodeService(@Value("${ems.upload-dir:./uploads}") String uploadDir,
                         @Value("${ems.h5-base-url:http://localhost:5173/h5/repair}") String h5BaseUrl) {
        this.uploadDir = Paths.get(uploadDir);
        this.h5BaseUrl = h5BaseUrl;
    }

    public String buildContent(String equipmentCode) {
        String separator = h5BaseUrl.contains("?") ? "&" : "?";
        return h5BaseUrl + separator + "code=" + URLEncoder.encode(equipmentCode, StandardCharsets.UTF_8);
    }

    public byte[] generatePng(String content) {
        try {
            Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            hints.put(EncodeHintType.MARGIN, 1);
            BitMatrix matrix = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, SIZE, SIZE, hints);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return out.toByteArray();
        } catch (WriterException | IOException ex) {
            throw new BizException(500, "二维码生成失败");
        }
    }

    /**
     * 生成并落盘到 {upload-dir}/qr/{code}.png，返回相对访问路径 /uploads/qr/{code}.png。
     */
    public String saveQrImage(String equipmentCode) {
        try {
            Path qrDir = uploadDir.resolve("qr");
            Files.createDirectories(qrDir);
            Path target = qrDir.resolve(equipmentCode + ".png");
            Files.write(target, generatePng(buildContent(equipmentCode)));
            return "/uploads/qr/" + equipmentCode + ".png";
        } catch (IOException ex) {
            throw new BizException(500, "二维码保存失败");
        }
    }
}
