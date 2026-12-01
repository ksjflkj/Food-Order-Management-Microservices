package com.foodorder.merchant.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.merchant.dto.MerchantChatCreateDTO;
import com.foodorder.merchant.dto.MerchantChatReadDTO;
import com.foodorder.merchant.dto.MerchantChatSendDTO;
import com.foodorder.merchant.service.impl.MerchantChatService;
import com.foodorder.merchant.vo.MerchantChatConversationVO;
import com.foodorder.merchant.vo.MerchantChatMessageVO;
import com.foodorder.merchant.vo.MerchantContactVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
@RequestMapping("/api/merchant-chat")
public class MerchantChatController {
    private final MerchantChatService chats;

    public MerchantChatController(MerchantChatService chats) {
        this.chats = chats;
    }

    @GetMapping("/merchants/{id}/contact")
    public Result<MerchantContactVO> contact(
            @PathVariable long id,
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor) {
        requireUserId(actor);
        return Result.success(chats.publicContact(id));
    }

    @PostMapping("/conversations")
    public Result<MerchantChatConversationVO> create(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @Valid @RequestBody MerchantChatCreateDTO input) {
        return Result.success(chats.create(requireUserId(actor), role, input));
    }

    @GetMapping("/conversations")
    public Result<List<MerchantChatConversationVO>> list(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @RequestParam(defaultValue = "USER") String scope,
            @RequestParam(required = false) Long beforeId,
            @RequestParam(required = false) Long merchantId,
            @RequestParam(defaultValue = "false") boolean unreadOnly) {
        return Result.success(
                chats.list(requireUserId(actor), role, scope, beforeId, merchantId, unreadOnly));
    }

    @GetMapping("/conversations/{id}")
    public Result<MerchantChatConversationVO> conversation(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @RequestParam(defaultValue = "USER") String scope,
            @PathVariable long id) {
        return Result.success(chats.conversation(requireUserId(actor), role, scope, id));
    }

    @GetMapping("/conversations/{id}/messages")
    public Result<List<MerchantChatMessageVO>> messages(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @RequestParam(defaultValue = "USER") String scope,
            @PathVariable long id,
            @RequestParam(required = false) Long after,
            @RequestParam(required = false) Long before,
            @RequestParam(required = false) Long size) {
        return Result.success(
                chats.messages(requireUserId(actor), role, scope, id, after, before, size));
    }

    @PostMapping("/conversations/{id}/messages")
    public Result<MerchantChatMessageVO> send(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @RequestParam(defaultValue = "USER") String scope,
            @PathVariable long id,
            @Valid @RequestBody MerchantChatSendDTO input) {
        return Result.success(chats.send(requireUserId(actor), role, scope, id, input));
    }

    @GetMapping("/conversations/{id}/messages/by-request/{requestNo}")
    public Result<MerchantChatMessageVO> result(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @RequestParam(defaultValue = "USER") String scope,
            @PathVariable long id,
            @PathVariable String requestNo) {
        return Result.success(chats.byRequest(requireUserId(actor), role, scope, id, requestNo));
    }

    @PostMapping("/conversations/{id}/read")
    public Result<String> read(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @RequestParam(defaultValue = "USER") String scope,
            @PathVariable long id,
            @Valid @RequestBody MerchantChatReadDTO input) {
        chats.read(requireUserId(actor), role, scope, id, input.seq());
        return Result.successMessage("已读进度已保存");
    }

    @GetMapping("/unread-count")
    public Result<Long> unread(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @RequestParam(defaultValue = "USER") String scope) {
        return Result.success(chats.unread(requireUserId(actor), role, scope));
    }
}
