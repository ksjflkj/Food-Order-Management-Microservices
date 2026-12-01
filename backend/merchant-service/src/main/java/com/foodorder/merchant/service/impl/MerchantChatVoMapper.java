package com.foodorder.merchant.service.impl;

import com.foodorder.merchant.entity.MerchantChatConversation;
import com.foodorder.merchant.entity.MerchantChatMessage;
import com.foodorder.merchant.vo.MerchantChatConversationVO;
import com.foodorder.merchant.vo.MerchantChatMessageVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

@Mapper
public interface MerchantChatVoMapper {
    MerchantChatVoMapper INSTANCE = Mappers.getMapper(MerchantChatVoMapper.class);
    MerchantChatMessageVO message(MerchantChatMessage source);
    @Mapping(target = "shopName", ignore = true)
    @Mapping(target = "actorSide", ignore = true)
    @Mapping(target = "unreadCount", ignore = true)
    @Mapping(target = "sendAllowed", ignore = true)
    MerchantChatConversationVO conversation(MerchantChatConversation source);
}
