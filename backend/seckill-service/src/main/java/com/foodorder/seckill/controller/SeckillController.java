package com.foodorder.seckill.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.seckill.dto.SeckillPurchaseDTO;
import com.foodorder.seckill.vo.SeckillActivityVO;
import com.foodorder.seckill.service.SeckillActivityService;
import com.foodorder.seckill.service.SeckillService;
import com.foodorder.seckill.vo.SeckillResultVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

import java.util.List;

/**
 * 秒杀用户端接口。抢购走 {@code /api/seckill/{activityId}}，前端凭返回的 seckillNo 轮询 {@code /result}。
 */
@RestController
@RequestMapping("/api/seckill")
public class SeckillController {
    private final SeckillService seckillService;
    private final SeckillActivityService activityService;

    public SeckillController(SeckillService seckillService, SeckillActivityService activityService) {
        this.seckillService = seckillService;
        this.activityService = activityService;
    }

    /** 发起秒杀（一人一单）。立即返回排队结果，落单由 MQ 异步完成。 */
    @PostMapping("/{activityId}")
    public Result<SeckillResultVO> seckill(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable("activityId") Long activityId,
            @Valid @RequestBody SeckillPurchaseDTO dto
    ) {
        return Result.success(seckillService.seckill(requireUserId(userId), activityId, dto));
    }

    /** 轮询秒杀结果。 */
    @GetMapping("/result/{seckillNo}")
    public Result<SeckillResultVO> result(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable("seckillNo") String seckillNo
    ) {
        return Result.success(seckillService.queryResult(requireUserId(userId), seckillNo));
    }

    /** 已预热且尚未结束的用户可见秒杀活动。 */
    @GetMapping("/activities")
    public Result<List<SeckillActivityVO>> activities(
            @RequestParam(value = "merchantName", required = false) String merchantName) {
        return Result.success(activityService.listUserVisible(merchantName));
    }

}
