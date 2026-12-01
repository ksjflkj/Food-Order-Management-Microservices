import request from './request'

export function getWalletAccount() {
  return request({
    url: '/api/wallet/account',
    method: 'get'
  })
}

export function getWalletTransactions(params) {
  return request({
    url: '/api/wallet/transactions',
    method: 'get',
    params
  })
}

export function rechargeWallet(data) {
  return request({
    url: '/api/wallet/recharge',
    method: 'post',
    data
  })
}
