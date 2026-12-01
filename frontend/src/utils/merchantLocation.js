export function merchantLocation(value) {
  if (!value || value.coordinateSystem !== 'GCJ-02') return null
  const coordinate = (raw, limit) => {
    if (typeof raw !== 'number' && (typeof raw !== 'string' || !/^-?\d+(?:\.\d+)?$/.test(raw))) return null
    const number = Number(raw)
    return Number.isFinite(number) && Math.abs(number) <= limit ? Number(number.toFixed(6)) : null
  }
  const longitude = coordinate(value.longitude, 180)
  const latitude = coordinate(value.latitude, 90)
  if (longitude === null || latitude === null) return null
  return { longitude, latitude, coordinateSystem: 'GCJ-02' }
}

export function locationPayload(value) {
  const location = merchantLocation(value)
  return location ? { ...location, clearLocation: false }
    : { longitude: null, latitude: null, coordinateSystem: null, clearLocation: true }
}

export function amapNavigationUrl(value, name = '') {
  const location = merchantLocation(value)
  if (!location) return ''
  const url = new URL('https://uri.amap.com/navigation')
  url.search = new URLSearchParams({
    to: `${location.longitude},${location.latitude},${String(name).slice(0, 100)}`,
    mode: 'walk', coordinate: 'gaode', callnative: '1', src: 'FoodOrder'
  }).toString()
  return url.href
}
