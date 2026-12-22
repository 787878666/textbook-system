import { ref, reactive } from 'vue'
import request from '@/utils/request'
import './inventory.css'

export const money = n => '¥' + Number(n ?? 0).toFixed(2)
export const time = v => v ? String(v).replace('T', ' ').slice(0, 16) : '—'

// 切换查询时只接收最后一次结果，避免旧请求覆盖新筛选条件。
export function useInventoryList(url, initial, filteredStats = false) {
  const query = reactive({ ...initial, page: 1, size: 10 })
  const list = ref([])
  const total = ref(0)
  const stats = ref({})
  const loading = ref(false)
  let seq = 0

  async function load() {
    const current = ++seq
    loading.value = true
    const { page, size, ...filters } = query
    if (filters.keyword) filters.keyword = filters.keyword.trim()
    try {
      const [data, summary] = await Promise.all([
        request.get(url, { params: { ...filters, page, size } }),
        request.get(url + '/stats', { params: filteredStats ? filters : {} })
      ])
      if (current !== seq) return
      list.value = data.list
      total.value = data.total
      stats.value = summary
      if (!data.list.length && page > 1) search()
    } catch {
      if (current === seq) {
        list.value = []
        stats.value = {}
        total.value = 0
      }
    } finally {
      if (current === seq) loading.value = false
    }
  }
  function search() {
    query.page = 1
    return load()
  }
  function reset() {
    Object.assign(query, initial)
    return search()
  }
  return { query, list, total, stats, loading, load, search, reset }
}
