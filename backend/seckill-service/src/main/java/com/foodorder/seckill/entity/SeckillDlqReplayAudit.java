package com.foodorder.seckill.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@TableName("seckill_dlq_replay_audit")
@Getter
@Setter
public class SeckillDlqReplayAudit {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String batchId;
    private String ticketNo;
    private Long operatorId;
    private String reason;
    private Integer requestedCount;
    private Integer replayedCount;
    private Integer failedCount;
    private String status;
    private String error;
    private LocalDateTime createTime;
    private LocalDateTime finishTime;
    private LocalDateTime updateTime;
}
