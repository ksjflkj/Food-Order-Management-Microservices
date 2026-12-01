package com.foodorder.review.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.foodorder.review.dto.AdminReviewQueryDTO;
import com.foodorder.review.dto.MerchantReviewIssue;
import com.foodorder.review.dto.ReviewSaveDTO;
import com.foodorder.review.dto.UserReviewQueryDTO;
import com.foodorder.review.vo.MerchantReviewInsightsVO;
import com.foodorder.review.vo.MerchantReviewReplyDraftContextVO;
import com.foodorder.review.vo.ReviewVO;

import java.util.List;

public interface ReviewService {
    void saveReview(Long userId, ReviewSaveDTO dto);

    IPage<ReviewVO> pageMyReviews(Long userId, UserReviewQueryDTO dto);

    List<ReviewVO> listMerchantReviews(Long merchantId);

    List<ReviewVO> listAssistantMerchantReviews(Long merchantId, Integer limit);

    MerchantReviewInsightsVO getAssistantMerchantInsights(Long actorId, Long merchantId, Integer days,
                                                           MerchantReviewIssue issue, Integer limit);

    MerchantReviewReplyDraftContextVO getAssistantReplyDraftContext(Long actorId, Long merchantId, Long reviewId);

    void merchantReply(Long merchantUserId, Long reviewId, String reply);

    void userFollowUp(Long userId, Long reviewId, String content);

    void blockReview(Long reviewId, Integer status);

    IPage<ReviewVO> pageAdminReviews(AdminReviewQueryDTO dto);
}
