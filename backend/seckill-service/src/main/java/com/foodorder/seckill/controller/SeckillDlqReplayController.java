package com.foodorder.seckill.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.seckill.dto.SeckillDlqReplayRequest;
import com.foodorder.seckill.service.SeckillDlqReplayService;
import com.foodorder.seckill.vo.SeckillDlqReplayResultVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
@RequestMapping("/api/seckill/admin/dlq")
public class SeckillDlqReplayController {
    private final SeckillDlqReplayService service;

    public SeckillDlqReplayController(SeckillDlqReplayService service) {
        this.service = service;
    }

    @PostMapping("/replay")
    public Result<SeckillDlqReplayResultVO> replay(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @Valid @RequestBody SeckillDlqReplayRequest request) {
        requireAdmin(userId, role);
        return Result.success(service.replay(request, userId));
    }
}
