const TOKEN_KEY = 'token'
const APP_ROLES = ['GUEST', 'USER', 'MERCHANT', 'ADMIN']

export function setToken(token) {
  localStorage.setItem(TOKEN_KEY, token)
}

export function getToken() {
  return localStorage.getItem(TOKEN_KEY)
}

export function removeToken() {
  localStorage.removeItem(TOKEN_KEY)
}

export function parseTokenPayload(token = getToken()) {
  try {
    if (!token || !token.includes('.')) return null
    const base64 = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')
    const padded = base64.padEnd(Math.ceil(base64.length / 4) * 4, '=')
    return JSON.parse(atob(padded))
  } catch {
    return null
  }
}

export function getTokenRole(token = getToken()) {
  return parseTokenPayload(token)?.role || null
}

export function isTokenExpired(token = getToken()) {
  const payload = parseTokenPayload(token)
  if (!payload?.exp) return true
  return payload.exp * 1000 <= Date.now()
}

export function isValidAppToken(token = getToken()) {
  const role = getTokenRole(token)
  return APP_ROLES.includes(role) && !isTokenExpired(token)
}

export function hasRealAuthToken(token = getToken()) {
  const role = getTokenRole(token)
  return ['USER', 'MERCHANT', 'ADMIN'].includes(role) && !isTokenExpired(token)
}

export function getTokenSessionId(token = getToken()) {
  return parseTokenPayload(token)?.sid || null
}

export function getTokenExpiresAt(token = getToken()) {
  const payload = parseTokenPayload(token)
  return payload?.exp ? payload.exp * 1000 : null
}

export function isTokenExpiringSoon(token = getToken(), thresholdMs = 60000) {
  const expiresAt = getTokenExpiresAt(token)
  if (!expiresAt) return true
  return expiresAt - Date.now() <= thresholdMs
}
