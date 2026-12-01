export function getDefaultRouteByRole(role, options = {}) {
  if (role === 'ADMIN') return '/admin/home'
  if (role === 'MERCHANT' || options.hasApprovedMerchant) return '/merchant/home'
  return '/app/home'
}

export function getSafeLoginRedirect(redirect, router) {
  // Router 已解码 query；不要再次解码。只允许单斜杠开头的站内路径，
  // 拒绝浏览器可能归一化为外部地址的反斜杠、空白和控制字符。
  if (typeof redirect !== 'string' || !/^\/(?!\/)/.test(redirect)
      || /[\\\u0000-\u0020\u007f]/.test(redirect)) return null

  try {
    const target = router.resolve(redirect)
    // 404 的兜底路由也会产生 matched 记录，必须单独排除。
    return target.matched.length > 0 && target.name !== 'not-found'
      ? target.fullPath
      : null
  } catch {
    return null
  }
}
