package com.foodorder.review.vo;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ReviewVO {
    private Long id;
    private Long orderId;
    private Long merchantId;
    private String shopName;
    private String nickname;
    private String avatar;
    private Integer rating;
    private String content;
    private String merchantReply;
    private LocalDateTime merchantReplyTime;
    private String followUpContent;
    private LocalDateTime followUpTime;
    private Integer status;
    private LocalDateTime createTime;

}
