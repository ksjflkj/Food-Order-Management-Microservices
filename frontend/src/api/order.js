import request from './request'

export function createOrderQuote(data) {
    return request({ url: '/api/order/quote', method: 'post', data })
}

export function createOrder(data, requestKey) {
    return request({
        url: '/api/order/create',
        method: 'post',
        data,
        headers: {
            'Idempotency-Key': requestKey
        }
    })
}

export function getOrderCreateResult(requestKey) {
    return request({
        url: '/api/order/request-result',
        method: 'get',
        headers: {
            'Idempotency-Key': requestKey
        }
    })
}

export function getOrderList(params) {
    return request({
        url: '/api/order/my',
        method: 'get',
        params
    })
}

export function getOrderDetail(id) {
    return request({
        url: `/api/order/${id}`,
        method: 'get'
    })
}

export function cancelOrder(id) {
    return request({
        url: `/api/order/${id}/cancel`,
        method: 'post'
    })
}

export function payOrder(id, channel = 'BALANCE') {
    return request({
        url: `/api/order/${id}/pay`,
        method: 'post'
    })
}

export function confirmReceived(id) {
    return request({
        url: `/api/order/${id}/confirm`,
        method: 'post'
    })
}

export function applyRefund(id, data) {
    return request({
        url: `/api/order/${id}/refund`,
        method: 'post',
        data
    })
}

export function escalateToArbitration(id) {
    return request({
        url: `/api/order/${id}/escalate`,
        method: 'post'
    })
}

