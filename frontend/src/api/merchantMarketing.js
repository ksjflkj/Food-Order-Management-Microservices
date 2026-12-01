import request from "./request";

// 商家优惠券接口
export function getMerchantCouponList(params) {
    return request({
        url: "/api/merchant/coupon/page",
        method: "get",
        params
    });
}

export function createMerchantCoupon(data) {
    return request({
        url: "/api/merchant/coupon",
        method: "post",
        data,
    });
}

export function updateMerchantCoupon(id, data) {
    return request({
        url: `/api/merchant/coupon/${id}`,
        method: "put",
        data,
    });
}

export function deleteMerchantCoupon(id) {
    return request({
        url: `/api/merchant/coupon/${id}`,
        method: "delete",
    });
}

// 商家满减活动接口
export function getMerchantActivityList(params) {
    return request({
        url: "/api/merchant/activity/page",
        method: "get",
        params
    });
}

export function createMerchantActivity(data) {
    return request({
        url: "/api/merchant/activity",
        method: "post",
        data,
    });
}

export function updateMerchantActivity(id, data) {
    return request({
        url: `/api/merchant/activity/${id}`,
        method: "put",
        data,
    });
}

export function deleteMerchantActivity(id) {
    return request({
        url: `/api/merchant/activity/${id}`,
        method: "delete",
    });
}

export function getMerchantPromotionSummaries(merchantIds) {
    return request({
        url: "/api/marketing/merchant/summary",
        method: "get",
        params: { merchantIds: merchantIds.join(",") },
    });
}
