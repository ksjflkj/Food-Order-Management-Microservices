package com.foodorder.order.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.order.dto.CartAddDTO;
import com.foodorder.order.dto.CartUpdateDTO;
import com.foodorder.order.service.CartService;
import com.foodorder.order.vo.CartVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

import java.util.List;

@RestController
@RequestMapping("/api/cart")
public class CartController {
    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @PostMapping("/add")
    public Result<String> add(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @Valid @RequestBody CartAddDTO dto
    ) {
        cartService.addToCart(requireUserId(userId), dto);
        return Result.successMessage("加入购物车成功");
    }

    @GetMapping("/list")
    public Result<List<CartVO>> list(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId
    ) {
        return Result.success(cartService.listCart(requireUserId(userId)));
    }

    @PostMapping("/update")
    public Result<String> update(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @Valid @RequestBody CartUpdateDTO dto
    ) {
        cartService.updateCartQuantity(requireUserId(userId), dto);
        return Result.successMessage("更新数量成功");
    }

    @DeleteMapping("/{id}")
    public Result<String> delete(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id
    ) {
        cartService.deleteCartItem(requireUserId(userId), id);
        return Result.successMessage("删除成功");
    }

    @DeleteMapping("/clear")
    public Result<String> clear(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId
    ) {
        cartService.clearCart(requireUserId(userId));
        return Result.successMessage("清空购物车成功");
    }

}
