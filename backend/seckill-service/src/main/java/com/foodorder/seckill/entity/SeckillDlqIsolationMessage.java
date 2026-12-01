package com.foodorder.seckill.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@TableName("seckill_dlq_isolation_message")
@Getter
@Setter
public class SeckillDlqIsolationMessage {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String brokerMessageId;
    private String originMessageId;
    private String originTopic;
    private String seckillNo;
    private Long activityId;
    private String brokerName;
    private Integer queueId;
    private Long queueOffset;
    private Integer reconsumeTimes;
    private byte[] payload;
    private String status;
    private String replayBatchId;
    private Long replayOperatorId;
    private String replayReason;
    private String replayError;
    private LocalDateTime storeTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
