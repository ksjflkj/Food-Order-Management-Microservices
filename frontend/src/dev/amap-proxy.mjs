import https from 'node:https'

const paths = new Set(['/v3/place/text', '/v3/geocode/regeo', '/v3/log/init'])
const credential = /^[a-f\d]{32}$/i
const callback = /^[A-Za-z_$][\w$]*(?:\.[A-Za-z_$][\w$]*)*$/

export function amapUpstreamUrl(rawUrl, key, securityCode) {
  if (!credential.test(key || '') || !credential.test(securityCode || '')) return { status: 503 }
  if (rawUrl.length > 4096) return { status: 414 }
  let url
  try { url = new URL(rawUrl, 'https://restapi.amap.com') } catch { return { status: 400 } }
  if (url.origin !== 'https://restapi.amap.com' || !paths.has(url.pathname)) return { status: 404 }
  if (url.searchParams.getAll('key').length !== 1 || url.searchParams.get('key') !== key) return { status: 403 }
  if (url.searchParams.has('jscode')) return { status: 400 }
  if (url.searchParams.has('callback') && (!callback.test(url.searchParams.get('callback')) || url.searchParams.get('callback').length > 128)) return { status: 400 }
  url.searchParams.set('jscode', securityCode)
  return { url }
}

// 仅用于本机 Vite。生产同一路径由 Nginx 限流代理；安全密钥永不经过 VITE_* 或浏览器。
export function amapDevProxy(env) {
  return {
    name: 'foodorder-amap-proxy',
    configureServer(server) {
      server.middlewares.use('/_AMapService', (req, res) => {
        res.setHeader('Access-Control-Allow-Origin', 'null')
        res.setHeader('Cache-Control', 'no-store')
        const fail = (status = 502) => {
          if (res.writableEnded) return
          res.writeHead(status, { 'Content-Type': 'application/json' })
          res.end('{"message":"地图服务暂不可用"}')
        }
        if (req.method !== 'GET') return fail(405)
        const result = amapUpstreamUrl(req.url, env.VITE_AMAP_KEY, env.AMAP_SECURITY_JSCODE)
        if (!result.url) return fail(result.status)
        // 不转发 Cookie、Authorization 或网关身份，只允许两条查询和 SDK 初始化端点。
        const upstream = https.get(result.url, { headers: { Referer: `http://${req.headers.host}/` } }, response => {
          if (response.statusCode !== 200) { response.resume(); fail(); return }
          let size = 0
          const chunks = []
          response.on('data', chunk => {
            size += chunk.length
            if (size > 1024 * 1024) { upstream.destroy(); fail(); return }
            chunks.push(chunk)
          })
          response.on('end', () => {
            if (res.writableEnded) return
            res.writeHead(200, { 'Content-Type': response.headers['content-type'] || 'application/json' })
            res.end(Buffer.concat(chunks))
          })
          response.on('error', () => fail())
        })
        const deadline = setTimeout(() => { upstream.destroy(); fail(504) }, 8000)
        upstream.on('error', () => fail())
        res.on('close', () => { clearTimeout(deadline); upstream.destroy() })
      })
    }
  }
}
