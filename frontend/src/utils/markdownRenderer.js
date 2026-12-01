import { ref } from 'vue'
import { normalizeAssistantMarkdown, sanitizeAssistantDisplayText } from '@/utils/chatMarkdown'

/**
 * marked + dompurify 合计约 68KB，但只有 AI 客服面板展开后才用得到。
 * 这里做成运行时按需加载：面板打开时才拉取 markdown-vendor chunk，
 * 未加载完成前用转义纯文本兜底，保证 v-html 始终安全。
 */

let renderer = null
let loadPromise = null

/** 渲染器就绪标志。必须是 ref —— 模板里的 renderMarkdown 依赖它来触发重渲染。 */
export const markdownReady = ref(false)

const HTML_ESCAPES = {
  '&': '&amp;',
  '<': '&lt;',
  '>': '&gt;',
  '"': '&quot;',
  "'": '&#39;'
}

const escapeHtml = text => String(text).replace(/[&<>"']/g, char => HTML_ESCAPES[char])

export function loadMarkdownRenderer() {
  if (renderer) return Promise.resolve(renderer)
  if (loadPromise) return loadPromise

  loadPromise = Promise.all([
    import('marked'),
    import('dompurify')
  ]).then(([{ marked }, dompurifyModule]) => {
    const DOMPurify = dompurifyModule.default ?? dompurifyModule

    // 不使用段落换行（更紧凑）
    marked.setOptions({
      breaks: true,   // 换行符转 <br>
      gfm: true       // 支持 GitHub 风格 Markdown
    })

    renderer = markdown => DOMPurify.sanitize(marked.parse(markdown), {
      FORBID_TAGS: ['form', 'iframe', 'style'],
      FORBID_ATTR: ['style']
    })
    markdownReady.value = true
    return renderer
  }).catch(error => {
    // 加载失败时保持纯文本兜底，允许下次重试
    loadPromise = null
    throw error
  })

  return loadPromise
}

/**
 * 同步渲染。渲染器尚未就绪时退化为转义后的纯文本，
 * 就绪后 markdownReady 翻转会让调用方（模板）自动重渲染为富文本。
 */
export function renderAssistantMarkdown(text) {
  if (!text) return ''
  const processed = normalizeAssistantMarkdown(sanitizeAssistantDisplayText(text))
  if (!markdownReady.value || !renderer) {
    return `<p>${escapeHtml(processed)}</p>`
  }
  return renderer(processed)
}
