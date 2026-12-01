package com.foodorder.file.service;

import org.springframework.web.multipart.MultipartFile;

public interface FileStorageService {
    String uploadAvatar(Long userId, MultipartFile file);

    String uploadImage(Long userId, MultipartFile file);
}
