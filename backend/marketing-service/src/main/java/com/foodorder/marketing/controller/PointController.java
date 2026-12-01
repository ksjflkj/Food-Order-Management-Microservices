package com.foodorder.marketing.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.marketing.dto.PointExchangeItemQueryDTO;
import com.foodorder.marketing.dto.PointExchangeRequestDTO;
import com.foodorder.marketing.dto.PointRecordQueryDTO;
import com.foodorder.marketing.entity.PointRecord;
import com.foodorder.marketing.service.PointService;
import com.foodorder.marketing.vo.PointAccountVO;
import com.foodorder.marketing.vo.PointExchangeItemVO;
import com.foodorder.marketing.vo.PointExchangeOrderVO;
import com.foodorder.marketing.vo.PointSignInVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
@RequestMapping("/api/points")
public class PointController {
    private final PointService pointService;

    public PointController(PointService pointService) {
        this.pointService = pointService;
    }

    @GetMapping("/account")
    public Result<PointAccountVO> account(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId
    ) {
        return Result.success(pointService.getAccount(requireUserId(userId)));
    }

    @GetMapping("/records")
    public Result<Page<PointRecord>> records(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            PointRecordQueryDTO dto
    ) {
        return Result.success(pointService.pageRecords(requireUserId(userId), dto));
    }

    @PostMapping("/sign-in")
    public Result<PointSignInVO> signIn(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId
    ) {
        return Result.success(pointService.signIn(requireUserId(userId)));
    }

    @GetMapping("/sign-in/status")
    public Result<PointSignInVO> signInStatus(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId
    ) {
        return Result.success(pointService.getTodaySignInStatus(requireUserId(userId)));
    }

    @GetMapping("/exchange/items")
    public Result<Page<PointExchangeItemVO>> exchangeItems(PointExchangeItemQueryDTO dto) {
        return Result.success(pointService.pageAvailableExchangeItems(dto));
    }

    @PostMapping("/exchange/{itemId}")
    public Result<PointExchangeOrderVO> exchange(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long itemId,
            @Valid @RequestBody(required = false) PointExchangeRequestDTO dto
    ) {
        return Result.success(pointService.exchange(requireUserId(userId), itemId, dto));
    }

    @GetMapping("/exchange/orders")
    public Result<Page<PointExchangeOrderVO>> exchangeOrders(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            PointRecordQueryDTO dto
    ) {
        return Result.success(pointService.pageMyExchangeOrders(requireUserId(userId), dto));
    }

}
