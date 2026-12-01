package com.foodorder.seckill.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("seckill_termination_intent")
public class SeckillTerminationIntent {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long activityId;
    private Integer requestVersion;
    private Long operatorId;
    private String reason;
    private String status;
    private String error;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    public Long getId(){return id;} public void setId(Long v){id=v;}
    public Long getActivityId(){return activityId;} public void setActivityId(Long v){activityId=v;}
    public Integer getRequestVersion(){return requestVersion;} public void setRequestVersion(Integer v){requestVersion=v;}
    public Long getOperatorId(){return operatorId;} public void setOperatorId(Long v){operatorId=v;}
    public String getReason(){return reason;} public void setReason(String v){reason=v;}
    public String getStatus(){return status;} public void setStatus(String v){status=v;}
    public String getError(){return error;} public void setError(String v){error=v;}
    public LocalDateTime getCreateTime(){return createTime;} public void setCreateTime(LocalDateTime v){createTime=v;}
    public LocalDateTime getUpdateTime(){return updateTime;} public void setUpdateTime(LocalDateTime v){updateTime=v;}
}
