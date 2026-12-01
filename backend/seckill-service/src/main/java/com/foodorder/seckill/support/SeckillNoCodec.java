package com.foodorder.seckill.support;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.foodorder.common.exception.BusinessException;
import org.springframework.stereotype.Component;

@Component
public class SeckillNoCodec {
    public String generate(Long activityId) {
        if (activityId == null || activityId <= 0) {
            throw new BusinessException("活动不存在");
        }
        return "SK-" + activityId + "-" + IdWorker.getIdStr();
    }

    public Long parseActivityId(String seckillNo) {
        if (seckillNo == null) {
            throw new BusinessException("秒杀结果不存在");
        }
        String[] parts = seckillNo.split("-", 3);
        if (parts.length != 3 || !"SK".equals(parts[0]) || parts[2].isBlank()) {
            throw new BusinessException("秒杀结果不存在");
        }
        try {
            long activityId = Long.parseLong(parts[1]);
            if (activityId <= 0) {
                throw new NumberFormatException();
            }
            return activityId;
        } catch (NumberFormatException ex) {
            throw new BusinessException("秒杀结果不存在");
        }
    }
}
