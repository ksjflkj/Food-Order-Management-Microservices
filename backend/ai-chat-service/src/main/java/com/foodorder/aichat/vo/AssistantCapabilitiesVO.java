package com.foodorder.aichat.vo;

/** 只描述当前可信账号可用的入口，不允许客户端指定引擎或权限。 */
public record AssistantCapabilitiesVO(boolean pythonSyncAvailable, String pythonProposalStage, boolean pythonStreamAvailable) {
    public AssistantCapabilitiesVO(boolean pythonSyncAvailable, String stage) { this(pythonSyncAvailable,stage,false); }
    public AssistantCapabilitiesVO(boolean pythonSyncAvailable) { this(pythonSyncAvailable,"NONE"); }
}
