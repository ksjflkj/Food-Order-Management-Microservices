package com.foodorder.marketing.config;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class PartialPointsCapabilities {
    private final boolean ready;

    public PartialPointsCapabilities(JdbcTemplate jdbc) {
        Integer count =
                jdbc.queryForObject(
                        """
                SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()
                AND table_name IN ('point_after_sale_account','point_order_reward_fact','point_after_sale_adjustment','point_debt_offset')
                """,
                        Integer.class);
        ready = count != null && count == 4;
        if (count != null && count != 0 && count != 4)
            throw new IllegalStateException("Partial refund points migration incomplete");
        // 可以先建暂存表再启用 V12；一旦逐售后积分已安装，所有写入实例必须具备暂存能力。
        if (ready
                && !Integer.valueOf(1)
                        .equals(
                                jdbc.queryForObject(
                                        """
                SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()
                AND table_name='point_credit_reserve'
                """,
                                        Integer.class)))
            throw new IllegalStateException(
                    "Partial refund points credit reserve migration incomplete");
    }

    public boolean ready() {
        return ready;
    }
}
