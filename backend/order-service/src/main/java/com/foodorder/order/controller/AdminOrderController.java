package com.foodorder.order.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.order.dto.AdminOrderQueryDTO;
import com.foodorder.order.dto.ArbitrationDTO;
import com.foodorder.order.service.OrderService;
import com.foodorder.order.vo.AdminOrderDetailVO;
import com.foodorder.order.vo.AdminOrderVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
@RequestMapping("/api/admin/order")
public class AdminOrderController {
    private final OrderService orderService;

    public AdminOrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping("/page")
    public Result<Page<AdminOrderVO>> page(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            AdminOrderQueryDTO dto
    ) {
        requireAdmin(userId, role);
        return Result.success(orderService.pageAdminOrders(dto));
    }

    @GetMapping("/{id}")
    public Result<AdminOrderDetailVO> detail(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id
    ) {
        requireAdmin(userId, role);
        return Result.success(orderService.getAdminOrderDetail(id));
    }

    @PostMapping("/{id}/arbitration")
    public Result<String> arbitration(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id,
            @Valid @RequestBody(required = false) ArbitrationDTO dto
    ) {
        requireAdmin(userId, role);
        if (dto == null) {
            throw new BusinessException("仲裁参数不能为空");
        }
        orderService.resolveArbitration(id, dto.isApprove(), dto.getNote());
        String message = dto.isApprove() ? "已支持用户退款，款项将原路退回" : "已驳回退款申诉，订单纠纷终结";
        return Result.successMessage(message);
    }
}
