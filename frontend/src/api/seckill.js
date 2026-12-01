import request from './request'

export const getVisibleSeckillActivities = params => request({
  url: '/api/seckill/activities',
  method: 'get',
  params
})

export const startSeckill = (activityId, data) => request({
  url: `/api/seckill/${activityId}`,
  method: 'post',
  data
})

export const getSeckillResult = seckillNo => request({
  url: `/api/seckill/result/${seckillNo}`,
  method: 'get'
})

export const getMerchantSeckillActivities = params => request({
  url: '/api/seckill/merchant/activities',
  method: 'get',
  params
})

export const getMerchantSeckillDetail = id => request({
  url: `/api/seckill/merchant/activities/${id}`,
  method: 'get'
})

export const createMerchantSeckill = data => request({
  url: '/api/seckill/merchant/activities',
  method: 'post',
  data
})

export const updateMerchantSeckill = (id, data) => request({
  url: `/api/seckill/merchant/activities/${id}`,
  method: 'put',
  data
})

export const submitMerchantSeckill = (id, version) => request({
  url: `/api/seckill/merchant/activities/${id}/submit`,
  method: 'post',
  data: { version }
})

export const withdrawMerchantSeckill = (id, version) => request({
  url: `/api/seckill/merchant/activities/${id}/withdraw`,
  method: 'post',
  data: { version }
})

export const cancelMerchantSeckill = (id, version) => request({
  url: `/api/seckill/merchant/activities/${id}/cancel`,
  method: 'post',
  data: { version }
})

export const getAdminSeckillActivities = params => request({
  url: '/api/seckill/admin/activities',
  method: 'get',
  params
})

export const getAdminSeckillDetail = id => request({
  url: `/api/seckill/admin/activities/${id}`,
  method: 'get'
})

export const approveSeckill = (id, data) => request({
  url: `/api/seckill/admin/activities/${id}/approve`,
  method: 'post',
  data
})

export const rejectSeckill = (id, data) => request({
  url: `/api/seckill/admin/activities/${id}/reject`,
  method: 'post',
  data
})

export const terminateSeckill = (id, data) => request({
  url: `/api/seckill/admin/activities/${id}/terminate`,
  method: 'post',
  data
})
