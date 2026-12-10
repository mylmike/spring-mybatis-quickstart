import { computed, reactive, ref, watch, onUnmounted } from 'vue'

/**
 * 列头筛选（客户端，多列叠加为 AND）
 * - 2026-12-01 新增 Excel 式值勾选：vals 有值时按精确值匹配（列内 OR），兼容旧 val 文本/数值条件
 * - 文本列：包含匹配（不区分大小写）
 * - 数字列（numeric === true 或 align === 'right'）：支持 = > < >= <= !=
 *
 * @param {import('vue').Ref<Array>} rows 原始行数组（必须是全量，不是筛选后的数组，保证候选值稳定）
 * @param {import('vue').Ref<Array> | Function} cols 列定义（含 key / numeric / align）
 */
export function useColumnFilters(rows, cols) {
  const filters = reactive({})
  // 防抖后的筛选快照：停止输入 200ms 才重算，避免每敲一个字就整表重渲染
  const snap = ref({})
  let timer = null

  const colList = () => (typeof cols === 'function' ? cols() : cols?.value || [])
  const isNumCol = (col) => col?.numeric === true || col?.align === 'right'
  // 勾选了任意值即视为筛选生效；否则回退到旧的字符串/数值条件
  const hasFilterVal = (f) => {
    if (!f) return false
    if ((f.vals || []).length > 0) return true
    return f.val != null && String(f.val).trim() !== ''
  }

  const syncSnap = () => {
    const s = {}
    Object.keys(filters).forEach(k => {
      // vals 必须复制：快照与 filters 共用数组会导致清除筛选时被就地改掉
      s[k] = { op: filters[k].op, val: filters[k].val, vals: [...(filters[k].vals || [])] }
    })
    snap.value = s
  }

  // 列定义变化时补齐筛选对象，模板里可直接 v-model="filters[col.key].val"
  watch(
    () => colList().map(c => c.key).join('|'),
    () => {
      colList().forEach(c => {
        if (!filters[c.key]) filters[c.key] = { op: '=', val: '', vals: [] }
      })
    },
    { immediate: true }
  )

  watch(filters, () => {
    if (timer) clearTimeout(timer)
    timer = setTimeout(syncSnap, 200)
  }, { deep: true })

  onUnmounted(() => {
    if (timer) clearTimeout(timer)
  })

  const filterCount = computed(() => colList().filter(c => hasFilterVal(filters[c.key])).length)
  const hasActiveFilter = computed(() => filterCount.value > 0)

  const filteredRows = computed(() => {
    const s = snap.value
    const active = colList().filter(c => hasFilterVal(s[c.key]))
    const list = rows.value || []
    if (!active.length) return list
    return list.filter(row => active.every(c => {
      const f = s[c.key]
      // Excel 式值勾选优先：勾选了若干值 → 只保留这些值；列内 OR、跨列 AND
      if ((f.vals || []).length) {
        const v = row[c.key]
        return f.vals.includes(String(v ?? ''))
      }
      const val = String(f.val).trim()
      if (isNumCol(c)) {
        const num = Number(row[c.key])
        const target = Number(val)
        if (Number.isNaN(target) || Number.isNaN(num)) return false
        switch (f.op) {
          case '>': return num > target
          case '<': return num < target
          case '>=': return num >= target
          case '<=': return num <= target
          case '!=': return num !== target
          default: return num === target
        }
      }
      const v = row[c.key]
      if (v == null) return false
      return String(v).toLowerCase().includes(val.toLowerCase())
    }))
  })

  // 候选值从全量 rows 一次性建缓存：避免每个复选框渲染都重复扫描千行数据；
  // 不用 filteredRows 作源，否则勾选一个值后其余候选会消失。
  const distinctValueMap = computed(() => {
    const map = {}
    const list = rows.value || []
    colList().forEach(c => {
      const set = new Set()
      list.forEach(row => {
        const v = row?.[c.key]
        if (v == null || v === '') return
        set.add(String(v))
      })
      map[c.key] = [...set].sort((a, b) => a.localeCompare(b, 'zh', { numeric: true }))
    })
    return map
  })
  const distinctValues = (key) => distinctValueMap.value[key] || []
  const toggleValue = (key, value, checked) => {
    const f = filters[key]
    if (!f) return
    if (!Array.isArray(f.vals)) f.vals = []
    const i = f.vals.indexOf(value)
    if (checked && i < 0) f.vals.push(value)
    if (!checked && i >= 0) f.vals.splice(i, 1)
    f.val = '' // 值勾选与旧文本筛选互斥，避免两种条件叠加把数据全滤掉
  }
  const setAllValues = (key, values, checked) => { values.forEach(v => toggleValue(key, v, checked)) }

  const clearFilter = (key) => {
    if (filters[key]) { filters[key].val = ''; filters[key].vals = [] }
    syncSnap()
  }
  const clearAllFilters = () => {
    Object.keys(filters).forEach(k => {
      if (filters[k]) { filters[k].val = ''; filters[k].vals = [] }
    })
    syncSnap()
  }

  return {
    filters,
    isNumCol,
    hasFilterVal,
    filteredRows,
    filterCount,
    hasActiveFilter,
    distinctValues,
    toggleValue,
    setAllValues,
    clearFilter,
    clearAllFilters
  }
}
