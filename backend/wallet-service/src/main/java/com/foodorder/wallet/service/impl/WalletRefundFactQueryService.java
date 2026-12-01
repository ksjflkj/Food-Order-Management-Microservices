package com.foodorder.wallet.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.wallet.config.WalletRefundOriginCapabilities;
import com.foodorder.wallet.vo.WalletRefundOriginFactVO;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class WalletRefundFactQueryService {
    private final JdbcTemplate jdbc;
    private final boolean ready;

    public WalletRefundFactQueryService(
            JdbcTemplate jdbc, WalletRefundOriginCapabilities capabilities) {
        this.jdbc = jdbc;
        ready = capabilities.ready();
    }

    public WalletRefundOriginFactVO origin(String requestNo) {
        if (!ready) throw new BusinessException(503, "原扣款关联迁移未安装");
        if (requestNo == null || !requestNo.matches("WALLET_REFUND_V2_[A-Za-z0-9_-]{1,64}"))
            throw new BusinessException(400, "退款请求标识无效");
        var rows =
                jdbc.query(
                        """
                SELECT t.request_no,o.original_pay_request_no,o.original_pay_transaction_id
                FROM wallet_transaction t JOIN wallet_refund_origin o ON o.refund_transaction_id=t.id
                JOIN wallet_transaction p ON p.id=o.original_pay_transaction_id AND p.request_no=o.original_pay_request_no AND p.type='PAY'
                WHERE t.request_no=? AND t.type='REFUND'
                """,
                        (row, index) ->
                                new WalletRefundOriginFactVO(
                                        row.getString(1), row.getString(2), row.getLong(3)),
                        requestNo);
        return rows.isEmpty() ? null : rows.getFirst();
    }
}
