/* 第三方 SDK 仅在无同源权限的 iframe 内运行，不能接触主应用会话或表单。 */
(() => {
  'use strict'
  const form = document.getElementById('search')
  const keyword = document.getElementById('keyword')
  const button = document.getElementById('search-button')
  const results = document.getElementById('results')
  const status = document.getElementById('status')
  let initialized = false
  let session
  let readOnly = false
  let map
  let marker
  let search
  let geocoder
  let searchSequence = 0
  let pointSequence = 0
  let sdkTimer
  let searchTimer

  function send(type, extra = {}) {
    window.parent.postMessage({ type: `foodorder-map:${type}`, session, ...extra }, window.location.origin)
  }

  function point(value) {
    if (!value) return null
    const lng = typeof value.getLng === 'function' ? value.getLng() : value.lng
    const lat = typeof value.getLat === 'function' ? value.getLat() : value.lat
    if (typeof lng !== 'number' || typeof lat !== 'number'
      || !Number.isFinite(lng) || !Number.isFinite(lat) || Math.abs(lng) > 180 || Math.abs(lat) > 90) return null
    return { longitude: Number(lng.toFixed(6)), latitude: Number(lat.toFixed(6)), coordinateSystem: 'GCJ-02' }
  }

  function draw(location, center = false) {
    const position = [location.longitude, location.latitude]
    if (!marker) {
      // 默认标记资源可能按页面协议请求 HTTP；使用本地纯文本标记，避免被 HTTPS 资源策略拦截。
      const pin = document.createElement('span')
      pin.className = 'merchant-map-pin'
      pin.textContent = '店'
      pin.setAttribute('aria-label', '店铺位置')
      marker = new window.AMap.Marker({ position, draggable: !readOnly, content: pin, anchor: 'center' })
      map.add(marker)
      if (!readOnly) marker.on('dragend', event => select(event.lnglat))
    } else marker.setPosition(position)
    if (center) map.setZoomAndCenter(16, position)
  }

  function select(value, center = false) {
    if (readOnly) return
    const location = point(value)
    if (!location) return
    draw(location, center)
    send('selected', { location })
    const sequence = ++pointSequence
    status.textContent = '已选择位置，正在查询参考地址…'
    geocoder.getAddress([location.longitude, location.latitude], (state, result) => {
      if (sequence !== pointSequence) return
      status.textContent = state === 'complete' && result?.regeocode?.formattedAddress
        ? `参考地址：${String(result.regeocode.formattedAddress).slice(0, 300)}`
        : '已选择坐标；参考地址暂时不可用，请核对门牌号。'
    })
  }

  function initialize(data) {
    window._AMapSecurityConfig = { serviceHost: `${window.location.origin}/_AMapService` }
    const script = document.createElement('script')
    const failed = () => { clearTimeout(sdkTimer); send('error') }
    window.__foodorderMapReady = () => {
      clearTimeout(sdkTimer)
      try {
        const saved = data.location?.coordinateSystem === 'GCJ-02'
          ? point({ lng: data.location.longitude, lat: data.location.latitude }) : null
        // 全国视野只是空表单的初始视口，不放默认标记，更不能当成门店坐标保存。
        map = new window.AMap.Map('map', {
          viewMode: '2D', zoom: saved ? 16 : 4,
          center: saved ? [saved.longitude, saved.latitude] : [105, 35]
        })
        search = new window.AMap.PlaceSearch({ pageSize: 10, pageIndex: 1, extensions: 'base' })
        geocoder = new window.AMap.Geocoder({ extensions: 'base' })
        if (saved) draw(saved)
        if (!readOnly) map.on('click', event => select(event.lnglat))
        map.on('complete', () => {
          button.disabled = false
          status.textContent = readOnly ? '商家确认的门店位置' : '搜索地址并选择候选结果，或点击地图选点。'
          send('ready')
        })
      } catch { failed() }
    }
    script.onerror = failed
    script.src = `https://webapi.amap.com/maps?${new URLSearchParams({
      v: '2.0', key: data.key, plugin: 'AMap.PlaceSearch,AMap.Geocoder', callback: '__foodorderMapReady'
    })}`
    sdkTimer = setTimeout(failed, 15000)
    document.head.appendChild(script)
  }

  window.addEventListener('message', event => {
    // 主文档发给 opaque-origin frame 必须用 '*'，接收侧仍严格核对来源和父窗口。
    if (initialized || event.source !== window.parent || window.parent === window || event.origin !== window.location.origin) return
    const data = event.data
    if (data?.type !== 'foodorder-map:init' || !Number.isSafeInteger(data.session) || !/^[a-f\d]{32}$/i.test(data.key || '')) return
    initialized = true
    session = data.session
    readOnly = data.readOnly === true
    form.hidden = readOnly
    keyword.value = typeof data.address === 'string' ? data.address.slice(0, 255) : ''
    initialize(data)
  })

  function searchPlaces() {
    if (readOnly || !search || button.disabled) return
    const query = keyword.value.trim()
    if (!query) { status.textContent = '请输入城市、街道或店铺名称。'; return }
    const sequence = ++searchSequence
    results.replaceChildren()
    button.disabled = true
    status.textContent = '正在搜索…'
    clearTimeout(searchTimer)
    searchTimer = setTimeout(() => {
      searchSequence++
      button.disabled = false
      status.textContent = '搜索超时，请稍后重试；已选位置未改变。'
    }, 8000)
    search.search(query, (state, result) => {
      if (sequence !== searchSequence) return
      clearTimeout(searchTimer)
      button.disabled = false
      const pois = state === 'complete' && Array.isArray(result?.poiList?.pois) ? result.poiList.pois.slice(0, 10) : []
      status.textContent = pois.length ? '请选择候选地点，并在地图上核对。' : '未找到地点或服务暂不可用，请补充城市后重试，也可直接在地图上选点。'
      for (const poi of pois) {
        if (!point(poi.location)) continue
        const item = document.createElement('li')
        const choice = document.createElement('button')
        choice.type = 'button'
        // 地址由第三方返回，始终作为纯文本展示，不执行 POI 内容中的 HTML。
        choice.textContent = `${String(poi.name || '').slice(0, 100)} · ${String(poi.address || '').slice(0, 200)}`
        choice.addEventListener('click', () => { select(poi.location, true); results.replaceChildren() })
        item.appendChild(choice)
        results.appendChild(item)
      }
    })
  }
  // 沙箱不开放 allow-forms；搜索是只读脚本动作，不触发浏览器表单导航。
  button.addEventListener('click', searchPlaces)
  keyword.addEventListener('keydown', event => {
    if (event.key === 'Enter') { event.preventDefault(); searchPlaces() }
  })

  window.addEventListener('pagehide', () => {
    clearTimeout(sdkTimer)
    clearTimeout(searchTimer)
    searchSequence++
    pointSequence++
    map?.destroy()
  })
})()
