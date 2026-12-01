package com.foodorder.review.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("review")
@Getter
@Setter
public class Review {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long orderId;
    private Long userId;
    private Long merchantId;
    private Integer rating;
    private String content;
    private String merchantReply;
    private LocalDateTime merchantReplyTime;
    private String followUpContent;
    private LocalDateTime followUpTime;
    private Integer status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
