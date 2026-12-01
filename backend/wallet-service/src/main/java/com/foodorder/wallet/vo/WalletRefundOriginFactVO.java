package com.foodorder.wallet.vo;

/** 钱包本地关联事实，区分同一订单的不同扣款尝试。 */
public record WalletRefundOriginFactVO(String refundRequestNo,String originalPayRequestNo,Long originalPayTransactionId) {}
