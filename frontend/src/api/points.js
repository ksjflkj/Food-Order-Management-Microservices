import request from './request'

export function getPointAccount() {
  return request({
    url: '/api/points/account',
    method: 'get'
  })
}

export function getPointRecords(params) {
  return request({
    url: '/api/points/records',
    method: 'get',
    params
  })
}

export function signIn() {
  return request({
    url: '/api/points/sign-in',
    method: 'post'
  })
}

export function getSignInStatus() {
  return request({
    url: '/api/points/sign-in/status',
    method: 'get'
  })
}

export function getExchangeItems(params) {
  return request({
    url: '/api/points/exchange/items',
    method: 'get',
    params
  })
}

export function exchangePointItem(id, data) {
  return request({
    url: `/api/points/exchange/${id}`,
    method: 'post',
    data
  })
}

export function getExchangeOrders(params) {
  return request({
    url: '/api/points/exchange/orders',
    method: 'get',
    params
  })
}
