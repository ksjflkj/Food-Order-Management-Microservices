package com.foodorder.order.service;

import com.foodorder.order.dto.CartAddDTO;
import com.foodorder.order.dto.CartUpdateDTO;
import com.foodorder.order.dto.AssistantCartMutationRequest;
import com.foodorder.order.dto.AssistantCartPreviewRequest;
import com.foodorder.order.vo.AssistantCartMutationVO;
import com.foodorder.order.vo.AssistantCartPreviewVO;
import com.foodorder.order.vo.CartVO;

import java.util.List;

public interface CartService {
    void addToCart(Long userId, CartAddDTO dto);

    List<CartVO> listCart(Long userId);

    List<CartVO> listAssistantOrderCart(Long userId);

    void updateCartQuantity(Long userId, CartUpdateDTO dto);

    void deleteCartItem(Long userId, Long id);

    void clearCart(Long userId);

    AssistantCartPreviewVO previewAssistantMutation(Long userId, AssistantCartPreviewRequest request);

    AssistantCartMutationVO applyAssistantMutation(Long userId, AssistantCartMutationRequest request);
}
