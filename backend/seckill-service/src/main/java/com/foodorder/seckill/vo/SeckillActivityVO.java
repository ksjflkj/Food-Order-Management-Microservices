package com.foodorder.seckill.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class SeckillActivityVO {
    private Long id; private Long merchantId; private String merchantName;
    private Long dishId; private String dishName; private String dishImage;
    private BigDecimal originalPrice; private BigDecimal seckillPrice; private BigDecimal discountRate;
    private String title; private Integer totalStock; private Integer availableStock; private Integer perUserLimit;
    private LocalDateTime startTime; private LocalDateTime endTime; private String status;
    private LocalDateTime submitTime; private Long reviewerId; private LocalDateTime reviewTime;
    private Integer warmedUp; private LocalDateTime createTime; private LocalDateTime updateTime;
    private String warmupStatus; private Integer warmupRetryCount; private String warmupError; private String reviewReason;
    private String stockReservationStatus; private Integer stockReservationRetryCount; private String stockReservationError;
    private Long pendingMaterializationCount = 0L; private Long failedMaterializationCount = 0L;
    private String latestMaterializationError;
    private Integer version; private List<String> riskWarnings = new ArrayList<>();
    private List<SeckillActivityAuditVO> audits = new ArrayList<>();
    private Long successCount = 0L; private Long failedCount = 0L;

    public Long getId(){return id;} public void setId(Long v){id=v;}
    public Long getMerchantId(){return merchantId;} public void setMerchantId(Long v){merchantId=v;}
    public String getMerchantName(){return merchantName;} public void setMerchantName(String v){merchantName=v;}
    public Long getDishId(){return dishId;} public void setDishId(Long v){dishId=v;}
    public String getDishName(){return dishName;} public void setDishName(String v){dishName=v;}
    public String getDishImage(){return dishImage;} public void setDishImage(String v){dishImage=v;}
    public BigDecimal getOriginalPrice(){return originalPrice;} public void setOriginalPrice(BigDecimal v){originalPrice=v;}
    public BigDecimal getSeckillPrice(){return seckillPrice;} public void setSeckillPrice(BigDecimal v){seckillPrice=v;}
    public BigDecimal getDiscountRate(){return discountRate;} public void setDiscountRate(BigDecimal v){discountRate=v;}
    public String getTitle(){return title;} public void setTitle(String v){title=v;}
    public Integer getTotalStock(){return totalStock;} public void setTotalStock(Integer v){totalStock=v;}
    public Integer getAvailableStock(){return availableStock;} public void setAvailableStock(Integer v){availableStock=v;}
    public Integer getPerUserLimit(){return perUserLimit;} public void setPerUserLimit(Integer v){perUserLimit=v;}
    public LocalDateTime getStartTime(){return startTime;} public void setStartTime(LocalDateTime v){startTime=v;}
    public LocalDateTime getEndTime(){return endTime;} public void setEndTime(LocalDateTime v){endTime=v;}
    public String getStatus(){return status;} public void setStatus(String v){status=v;}
    public LocalDateTime getSubmitTime(){return submitTime;} public void setSubmitTime(LocalDateTime v){submitTime=v;}
    public Long getReviewerId(){return reviewerId;} public void setReviewerId(Long v){reviewerId=v;}
    public LocalDateTime getReviewTime(){return reviewTime;} public void setReviewTime(LocalDateTime v){reviewTime=v;}
    public Integer getWarmedUp(){return warmedUp;} public void setWarmedUp(Integer v){warmedUp=v;}
    public LocalDateTime getCreateTime(){return createTime;} public void setCreateTime(LocalDateTime v){createTime=v;}
    public LocalDateTime getUpdateTime(){return updateTime;} public void setUpdateTime(LocalDateTime v){updateTime=v;}
    public String getWarmupStatus(){return warmupStatus;} public void setWarmupStatus(String v){warmupStatus=v;}
    public Integer getWarmupRetryCount(){return warmupRetryCount;} public void setWarmupRetryCount(Integer v){warmupRetryCount=v;}
    public String getWarmupError(){return warmupError;} public void setWarmupError(String v){warmupError=v;}
    public String getReviewReason(){return reviewReason;} public void setReviewReason(String v){reviewReason=v;}
    public String getStockReservationStatus(){return stockReservationStatus;} public void setStockReservationStatus(String v){stockReservationStatus=v;}
    public Integer getStockReservationRetryCount(){return stockReservationRetryCount;} public void setStockReservationRetryCount(Integer v){stockReservationRetryCount=v;}
    public String getStockReservationError(){return stockReservationError;} public void setStockReservationError(String v){stockReservationError=v;}
    public Long getPendingMaterializationCount(){return pendingMaterializationCount;} public void setPendingMaterializationCount(Long v){pendingMaterializationCount=v;}
    public Long getFailedMaterializationCount(){return failedMaterializationCount;} public void setFailedMaterializationCount(Long v){failedMaterializationCount=v;}
    public String getLatestMaterializationError(){return latestMaterializationError;} public void setLatestMaterializationError(String v){latestMaterializationError=v;}
    public Integer getVersion(){return version;} public void setVersion(Integer v){version=v;}
    public List<String> getRiskWarnings(){return riskWarnings;} public void setRiskWarnings(List<String> v){riskWarnings=v;}
    public List<SeckillActivityAuditVO> getAudits(){return audits;} public void setAudits(List<SeckillActivityAuditVO> v){audits=v;}
    public Long getSuccessCount(){return successCount;} public void setSuccessCount(Long v){successCount=v;}
    public Long getFailedCount(){return failedCount;} public void setFailedCount(Long v){failedCount=v;}
}
