package com.foodorder.file.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.file.service.impl.PrivateEvidenceStorageService;
import com.foodorder.file.vo.EvidenceFileVO;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/upload/evidence")
public class EvidenceController {
    private final PrivateEvidenceStorageService storage;
    public EvidenceController(PrivateEvidenceStorageService storage) { this.storage=storage; }
    @PostMapping
    public Result<EvidenceFileVO> upload(@RequestHeader(value=SecurityConstants.USER_ID_HEADER,required=false) Long userId,
            @RequestHeader(value=SecurityConstants.USER_ROLE_HEADER,required=false) String role,
            @RequestHeader("Idempotency-Key") String requestNo,@RequestParam("orderId") Long orderId,@RequestParam("file") MultipartFile file) {
        return Result.success(storage.upload(userId,role,orderId,requestNo,file));
    }
    @GetMapping("/{id}")
    public ResponseEntity<byte[]> read(@RequestHeader(value=SecurityConstants.USER_ID_HEADER,required=false) Long userId,
            @RequestHeader(value=SecurityConstants.USER_ROLE_HEADER,required=false) String role,@PathVariable Long id) {
        var file=storage.read(userId,role,id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.contentType())).cacheControl(CacheControl.noStore().cachePrivate())
                .header("X-Content-Type-Options","nosniff").header("Content-Security-Policy","default-src 'none'; sandbox")
                .header("Content-Disposition","inline; filename=\"evidence\"").body(file.bytes());
    }
    @DeleteMapping("/{id}")
    public Result<String> retire(@RequestHeader(value=SecurityConstants.USER_ID_HEADER,required=false) Long userId,
            @RequestHeader(value=SecurityConstants.USER_ROLE_HEADER,required=false) String role,@PathVariable Long id) {
        storage.retire(userId,role,id); return Result.successMessage("未提交凭证已删除");
    }
}
