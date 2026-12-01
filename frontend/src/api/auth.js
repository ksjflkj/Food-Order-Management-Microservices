import request from './request'

export function ping() {
  return request({
    url: '/api/auth/ping',
    method: 'get',
    skipAuth: true
  })
}

/**
 * 获取游客 Token（无需登录，有效期 2 小时）
 */
export function getGuestToken() {
  return request({
    url: '/api/auth/guest',
    method: 'post',
    skipAuth: true
  })
}

/**
 * 注册时发送手机验证码（无需登录）
 */
export function sendRegisterCode(phone) {
  return request({
    url: '/api/auth/send-code',
    method: 'post',
    data: { phone },
    skipAuth: true
  })
}

export function register(data) {
  return request({
    url: '/api/auth/register',
    method: 'post',
    data,
    skipAuth: true
  })
}

export function login(data) {
  return request({
    url: '/api/auth/login',
    method: 'post',
    data,
    skipAuth: true
  })
}

/**
 * 获取登录图形验证码（无需登录）
 */
export function getImageCaptcha() {
  return request({
    url: '/api/auth/captcha/image',
    method: 'post',
    skipAuth: true
  })
}

/**
 * 找回密码：向已注册手机号发送验证码
 */
export function sendResetCode(phone) {
  return request({
    url: '/api/auth/reset-send-code',
    method: 'post',
    data: { phone },
    skipAuth: true
  })
}

/**
 * 找回密码：通过手机验证码设置新密码
 */
export function resetPassword(data) {
  return request({
    url: '/api/auth/reset-password',
    method: 'post',
    data,
    skipAuth: true
  })
}

/**
 * 刷新 Access Token（依赖 HttpOnly refresh cookie）
 */
export function refreshSession() {
  return request({
    url: '/api/auth/refresh',
    method: 'post',
    skipAuth: true
  })
}

/**
 * 单设备退出登录
 */
export function logout() {
  return request({
    url: '/api/auth/logout',
    method: 'post'
  })
}

/**
 * 全部设备退出登录
 */
export function logoutAll() {
  return request({
    url: '/api/auth/logout-all',
    method: 'post'
  })
}

/**
 * 获取当前用户的活动会话列表
 */
export function getSessions() {
  return request({
    url: '/api/auth/sessions',
    method: 'get'
  })
}

/**
 * 吊销指定会话设备
 */
export function revokeSession(sessionId) {
  return request({
    url: `/api/auth/sessions/${sessionId}`,
    method: 'delete'
  })
}

/**
 * 吊销除当前会话外的其他所有设备
 */
export function revokeAllSessions() {
  return request({
    url: '/api/auth/sessions/all',
    method: 'delete'
  })
}

/**
 * 获取登录审计历史
 */
export function getLoginHistory(params) {
  return request({
    url: '/api/auth/login-history',
    method: 'get',
    params
  })
}
