import { computed, reactive, ref, watch, onUnmounted } from 'vue'

/**
 * 列头筛选（客户端，多列叠加为 AND）
 * - 文本列：包含匹配（不区分大小写）
 * - 数字列（numeric === true 或 align === 'right'）：支持 = > < >= <= !=
 *
 * @param {import('vue').Ref<Array>} rows 原始行数组
 * @param {import('vue').Ref<Array> | Function} cols 列定义（含 key / numeric / align）
 */
export function useColumnFilters(rows, cols) {
  const filters = reactive({})
  // 防抖后的筛选快照：停止输入 200ms 才重算，避免每敲一个字就整表重渲染
  const snap = ref({})
  let timer = null

  const colList = () => (typeof cols === 'function' ? cols() : cols?.value || [])
  const isNumCol = (col) => col?.numeric === true || col?.align === 'right'
  const hasFilterVal = (f) => f && f.val != null && String(f.val).trim() !== ''

  const syncSnap = () => {
    const s = {}
    Object.keys(filters).forEach(k => {
      s[k] = { op: filters[k].op, val: filters[k].val }
    })
    snap.value = s
  }

  // 列定义变化时补齐筛选对象，模板里可直接 v-model="filters[col.key].val"
  watch(
    () => colList().map(c => c.key).join('|'),
    () => {
      colList().forEach(c => {
        if (!filters[c.key]) filters[c.key] = { op: '=', val: '' }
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

  const clearFilter = (key) => {
    if (filters[key]) filters[key].val = ''
    syncSnap()
  }
  const clearAllFilters = () => {
    Object.keys(filters).forEach(k => {
      if (filters[k]) filters[k].val = ''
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
    clearFilter,
    clearAllFilters
  }
}
