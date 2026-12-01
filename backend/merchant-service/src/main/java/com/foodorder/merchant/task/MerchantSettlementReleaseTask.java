package com.foodorder.merchant.task;

import com.foodorder.merchant.service.impl.MerchantSettlementV2FundsService;
import com.foodorder.merchant.service.impl.MerchantStatementService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class MerchantSettlementReleaseTask {
    private final MerchantSettlementV2FundsService funds;
    private final MerchantStatementService statements;
    private final com.foodorder.merchant.config.MerchantSettlementProperties properties;

    public MerchantSettlementReleaseTask(
            MerchantSettlementV2FundsService funds,
            MerchantStatementService statements,
            com.foodorder.merchant.config.MerchantSettlementProperties properties) {
        this.funds = funds;
        this.statements = statements;
        this.properties = properties;
    }

    @Scheduled(fixedDelay = 10000)
    public void releaseDue() {
        funds.releaseDue(100);
        funds.releaseReservedCredits(100);
    }

    @Scheduled(fixedDelay = 10000)
    public void resumeStatements() {
        statements.recover(20);
        if (properties.statementsEnabled()) statements.generateClosedPeriods(100);
    }
}
