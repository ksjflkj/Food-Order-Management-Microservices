import { onMounted, reactive, ref } from 'vue'
import { normalizePageData } from '@/utils/microserviceAdapter'

/**
 * 分页列表的查询状态样板。
 *
 * 项目里有 14 个视图重复着同一套结构：
 *   query = reactive({ current: 1, size: 10, ...filters })
 *   records / total / loading / loadError
 *   handleSearch  -> current 归 1 再查
 *   handleSizeChange / handlePageChange
 * 这里把它收敛成一处，行为保持与原有实现一致：
 *   - 后端统一返回 { code, message, data }，code !== 200 视为业务失败
 *   - data 走 normalizePageData 兼容微服务的分页字段差异
 *   - 筛选条件变化时一律回到第一页（避免停在越界页码上拿到空列表）
 *
 * @param {(params: object) => Promise<any>} fetcher 接收 query 快照的请求函数
 * @param {object}   [options]
 * @param {object}   [options.filters]   额外的筛选字段初值（与分页字段合并进 query）
 * @param {number}   [options.size]      每页条数，默认 10
 * @param {boolean}  [options.immediate] 是否在 onMounted 时自动加载，默认 true
 * @param {string}   [options.errorMessage] 失败时的兜底文案
 * @param {(rows: any[]) => any[] | Promise<any[]>} [options.transform] 对 records 的后处理，
 *   可以返回 Promise（需要并发补充关联数据时），loading 会等它结束
 * @param {(message: string, error: Error, ctx: {silent: boolean, usedErrorPanel: boolean}) => void} [options.onError]
 *   失败回调，给用 ElMessage.error 提示而非渲染 loadError 的视图用。
 *   ctx.usedErrorPanel 为 false 说明这次失败没有写 loadError（静默刷新且列表非空），
 *   需要弹提示才不会无声失败。
 * @param {(query: object) => object} [options.params] 把 query 映射成请求参数。
 *   有些接口不接受空字符串筛选值（会当成"筛选出空值"而不是"不筛选"），
 *   这些视图原本就手写了剔除逻辑，迁移时用这个钩子把它带过来。
 * @param {(query: object) => boolean} [options.canLoad] 返回 false 时跳过请求并清空列表。
 *   用于有前置依赖的页面（如菜品管理必须先选中店铺）。
 */
export function useTableQuery(fetcher, options = {}) {
  const {
    filters = {},
    size = 10,
    immediate = true,
    errorMessage = '数据加载失败，请稍后重试',
    transform,
    onError,
    params,
    canLoad
  } = options

  // 记录筛选初值，reset() 时据此还原
  const initialFilters = { ...filters }

  const query = reactive({ current: 1, size, ...filters })
  const records = ref([])
  const total = ref(0)
  const loading = ref(immediate)
  const loadError = ref('')
  let latestRequestId = 0

  /**
   * @param {boolean} [showLoading] 传 false 则静默刷新：不主动开启 loading，
   *   失败也不覆盖已渲染的列表；若接管尚未完成的前台查询，由最新请求结束 loading。
   *   SSE 推送触发的后台刷新走这条路，避免每来一条推送都闪一下骨架屏。
   *   注意这里用 `=== false` 判断而不是默认参数，因为 loadData 会被
   *   直接绑到模板上（@retry="loadData"）和 onMounted，实参可能是事件对象。
   */
  const loadData = async (showLoading) => {
    const requestId = ++latestRequestId
    // 前置条件不满足时也让旧请求失效，防止迟到响应重新填入已清空的列表。
    // 例：商家菜品页要先选中店铺，没有 merchantId 的请求后端会直接拒绝。
    if (canLoad && !canLoad(query)) {
      records.value = []
      total.value = 0
      loadError.value = ''
      loading.value = false
      return
    }

    const silent = showLoading === false
    if (!silent) loading.value = true
    loadError.value = ''
    try {
      const snapshot = { ...query }
      const res = await fetcher(params ? params(snapshot) : snapshot)
      if (requestId !== latestRequestId) return
      if (res?.code !== undefined && res.code !== 200) {
        throw new Error(res.message || errorMessage)
      }
      const page = normalizePageData(res.data, snapshot)
      const rows = page.records || []
      // transform 允许返回 Promise：有些列表拿到主数据后还要并发补充关联信息
      // （商家列表要再查每家的可用券），await 一下能让骨架屏留到补全之后再撤，
      // 否则卡片会先渲染出来再"跳"出优惠标签。
      const nextRecords = transform ? await transform(rows) : rows
      if (requestId !== latestRequestId) return
      records.value = nextRecords
      total.value = page.total || 0
      return res
    } catch (error) {
      if (requestId !== latestRequestId) return
      // 保留上一次的 records：失败时列表由 loadError 分支接管展示，
      // 静默刷新失败则不该把用户正在看的表格清空。
      const message = error.message || errorMessage
      // 后台静默刷新失败时，若列表已有内容就不要竖起整块错误面板把它顶掉，
      // 这时交给 onError 弹个提示即可（订单列表原本就是这么分流的）。
      const usedErrorPanel = !silent || records.value.length === 0
      if (usedErrorPanel) loadError.value = message
      // 项目里两种失败呈现方式并存：6 个视图用 AsyncState 渲染 loadError，
      // 其余用 ElMessage.error 弹提示。后者迁移时传 onError 保持原样，
      // 否则失败会变成静默的（模板里没有 loadError 分支）。
      if (onError) onError(message, error, { silent, usedErrorPanel })
    } finally {
      if (requestId === latestRequestId) loading.value = false
    }
  }

  /** 筛选条件变化：回到第一页重新查询 */
  const handleSearch = () => {
    query.current = 1
    return loadData()
  }

  /** el-pagination 的 size-change：页长变了页码同样要归 1 */
  const handleSizeChange = (val) => {
    if (typeof val === 'number') query.size = val
    query.current = 1
    return loadData()
  }

  /** el-pagination 的 current-change。v-model 已写入 query.current，参数仅作兜底 */
  const handlePageChange = (val) => {
    if (typeof val === 'number') query.current = val
    return loadData()
  }

  /** 清空筛选回到初始状态 */
  const reset = () => {
    Object.assign(query, initialFilters, { current: 1, size })
    return loadData()
  }

  if (immediate) {
    onMounted(loadData)
  }

  return {
    query,
    records,
    total,
    loading,
    loadError,
    loadData,
    handleSearch,
    handleSizeChange,
    handlePageChange,
    reset
  }
}
