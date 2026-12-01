package com.foodorder.file.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.file.config.FileStorageProperties;
import com.foodorder.file.service.FileStorageService;
import com.foodorder.file.service.UploadQuotaLimiter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
public class LocalFileStorageService implements FileStorageService {
    private static final long MAX_IMAGE_SIZE = 5L * 1024 * 1024;
    private static final int MAGIC_HEADER_LENGTH = 12;
    private static final Set<String> ALLOWED_SUFFIXES = Set.of(".jpg", ".jpeg", ".png", ".gif", ".webp");

    private final FileStorageProperties properties;
    private final UploadQuotaLimiter uploadQuotaLimiter;

    public LocalFileStorageService(FileStorageProperties properties, UploadQuotaLimiter uploadQuotaLimiter) {
        this.properties = properties;
        this.uploadQuotaLimiter = uploadQuotaLimiter;
    }

    @Override
    public String uploadAvatar(Long userId, MultipartFile file) {
        return upload(userId, file, "avatars", "/static/avatars/");
    }

    @Override
    public String uploadImage(Long userId, MultipartFile file) {
        return upload(userId, file, "images", "/static/images/");
    }

    private String upload(Long userId, MultipartFile file, String subDir, String urlPrefix) {
        long fileSize = file == null ? 0L : file.getSize();
        uploadQuotaLimiter.reserve(userId, fileSize);
        boolean stored = false;
        try {
            ImageKind kind = validate(file);
            Path uploadDir = Paths.get(storageRoot(), subDir);
            Files.createDirectories(uploadDir);
            String fileName = UUID.randomUUID().toString().replace("-", "") + kind.extension();
            Path filePath = uploadDir.resolve(fileName);
            try (InputStream content = file.getInputStream()) {
                Files.copy(content, filePath, StandardCopyOption.REPLACE_EXISTING);
            }
            stored = true;
            return urlPrefix + fileName;
        } catch (IOException e) {
            // IOException 消息可能带出本地路径/磁盘状态（审查报告 L-5）：细节只进日志，客户端拿固定文案。
            log.error("文件写入磁盘失败: subDir={}, type={}", subDir, e.getClass().getSimpleName(), e);
            throw new BusinessException("文件上传失败，请稍后重试");
        } finally {
            if (!stored) {
                uploadQuotaLimiter.release(userId, fileSize);
            }
        }
    }

    /**
     * 校验文件并返回实际检测到的图片类型。
     *
     * <p>存储扩展名以 magic bytes 检测结果为准，而非原始文件名的扩展名：无扩展名文件此前默认
     * 追加 .jpg，内容却可能是 PNG——静态资源按扩展名回 Content-Type，叠加网关的 nosniff，
     * 内容与类型不符会导致图片无法渲染（审查报告 L-5 附注）。
     */
    private ImageKind validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("文件不能为空");
        }
        String contentType = file.getContentType();
        if (contentType == null || !contentType.startsWith("image/")) {
            throw new BusinessException("只能上传图片文件");
        }
        if (file.getSize() > MAX_IMAGE_SIZE) {
            throw new BusinessException("文件大小不能超过5MB");
        }
        String suffix = suffix(file.getOriginalFilename()).toLowerCase(Locale.ROOT);
        if (!ALLOWED_SUFFIXES.contains(suffix)) {
            throw new BusinessException("不支持的图片格式");
        }
        return detectImageKind(file);
    }

    private String storageRoot() {
        if (StringUtils.hasText(properties.getPath())) {
            return properties.getPath();
        }
        return Paths.get(System.getProperty("user.dir"), "uploads").toString();
    }

    private String suffix(String originalFilename) {
        if (StringUtils.hasText(originalFilename) && originalFilename.contains(".")) {
            return originalFilename.substring(originalFilename.lastIndexOf("."));
        }
        // 无扩展名：放行进入 magic bytes 检测，扩展名由内容决定（此前默认 .jpg 会与内容不符）。
        return ".jpg";
    }

    private ImageKind detectImageKind(MultipartFile file) {
        byte[] bytes;
        try (InputStream content = file.getInputStream()) {
            bytes = content.readNBytes(MAGIC_HEADER_LENGTH);
        } catch (IOException e) {
            log.error("读取上传文件内容失败: type={}", e.getClass().getSimpleName(), e);
            throw new BusinessException("文件上传失败，请稍后重试");
        }
        ImageKind kind = ImageKind.detect(bytes);
        if (kind == null) {
            throw new BusinessException("图片文件内容不合法");
        }
        return kind;
    }

    private enum ImageKind {
        PNG(".png"),
        JPEG(".jpg"),
        GIF(".gif"),
        WEBP(".webp");

        private final String extension;

        ImageKind(String extension) {
            this.extension = extension;
        }

        String extension() {
            return extension;
        }

        static ImageKind detect(byte[] bytes) {
            if (isPng(bytes)) return PNG;
            if (isJpeg(bytes)) return JPEG;
            if (isGif(bytes)) return GIF;
            if (isWebp(bytes)) return WEBP;
            return null;
        }

        private static boolean isPng(byte[] bytes) {
            return bytes.length >= 8
                    && (bytes[0] & 0xFF) == 0x89
                    && bytes[1] == 0x50
                    && bytes[2] == 0x4E
                    && bytes[3] == 0x47
                    && bytes[4] == 0x0D
                    && bytes[5] == 0x0A
                    && bytes[6] == 0x1A
                    && bytes[7] == 0x0A;
        }

        private static boolean isJpeg(byte[] bytes) {
            return bytes.length >= 3
                    && (bytes[0] & 0xFF) == 0xFF
                    && (bytes[1] & 0xFF) == 0xD8
                    && (bytes[2] & 0xFF) == 0xFF;
        }

        private static boolean isGif(byte[] bytes) {
            return bytes.length >= 6
                    && bytes[0] == 0x47
                    && bytes[1] == 0x49
                    && bytes[2] == 0x46
                    && bytes[3] == 0x38
                    && (bytes[4] == 0x37 || bytes[4] == 0x39)
                    && bytes[5] == 0x61;
        }

        private static boolean isWebp(byte[] bytes) {
            return bytes.length >= 12
                    && bytes[0] == 0x52
                    && bytes[1] == 0x49
                    && bytes[2] == 0x46
                    && bytes[3] == 0x46
                    && bytes[8] == 0x57
                    && bytes[9] == 0x45
                    && bytes[10] == 0x42
                    && bytes[11] == 0x50;
        }
    }
}
