/**
 * 针对高频调用且低频变动的接口（如分类字典、系统配置、地址列表等）的内存缓存包装工具
 */
export function withCache(fn, { ttl = 60000, keyGenerator } = {}) {
  const cache = new Map()

  const defaultKeyGen = (...args) => JSON.stringify(args)
  const getKey = keyGenerator || defaultKeyGen

  const cachedFn = async function (...args) {
    const key = getKey(...args)
    const now = Date.now()

    if (cache.has(key)) {
      const { data, expireAt } = cache.get(key)
      if (now < expireAt) {
        return data
      }
      cache.delete(key)
    }

    const result = await fn.apply(this, args)
    cache.set(key, {
      data: result,
      expireAt: now + ttl
    })
    return result
  }

  cachedFn.clear = (key) => {
    if (key !== undefined) {
      cache.delete(key)
    } else {
      cache.clear()
    }
  }

  return cachedFn
}
