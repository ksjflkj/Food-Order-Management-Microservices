package com.foodorder.merchant.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.merchant.entity.MerchantNotificationOutbox;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface MerchantNotificationOutboxMapper extends BaseMapper<MerchantNotificationOutbox> {
    int DISPATCH_SCAN_QUERY_TIMEOUT_SECONDS = 2;

    @Select("SELECT * FROM merchant_notification_outbox "
            + "WHERE ((status IN ('PENDING', 'FAILED') AND next_retry_time <= #{claimTime}) "
            + "OR (status = 'PROCESSING' AND update_time < #{staleBefore})) "
            + "ORDER BY create_time ASC LIMIT #{limit}")
    @Options(timeout = DISPATCH_SCAN_QUERY_TIMEOUT_SECONDS)
    List<MerchantNotificationOutbox> selectDueForDispatch(
            @Param("claimTime") LocalDateTime claimTime,
            @Param("staleBefore") LocalDateTime staleBefore,
            @Param("limit") int limit
    );
}
