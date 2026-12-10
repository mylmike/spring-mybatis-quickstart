// 2026-12-01 表头风格工具：与「物料请购追踪」一致的 6 项能力（拖拽排序 / 点列头排序 / 列头过滤 /
// 冻结左或右 / 显示隐藏 / 拖拽列宽），所有设置按用户保存到 localStorage，下次打开自动恢复。
// 用法：useTableHeaderPrefs({ prefix, defaults, tableRef, numericKeys, dateKeys })
import { ref, reactive, computed, watch, shallowRef, nextTick, onBeforeUnmount } from 'vue'

const currentUser = () => {
  try {
    return localStorage.getItem('USER_NAME') ||
      JSON.parse(localStorage.getItem('deptInfo') || '{}').userName ||
      localStorage.getItem('userAccount') || 'default'
  } catch (e) { return 'default' }
}
const keyOf = (prefix, name) => `${prefix}_${name}_${currentUser()}`
const readJSON = (prefix, name) => {
  try {
    const raw = localStorage.getItem(keyOf(prefix, name))
    return raw ? JSON.parse(raw) : null
  } catch (e) { return null }
}
const writeJSON = (prefix, name, val) => {
  try { localStorage.setItem(keyOf(prefix, name), JSON.stringify(val)) } catch (e) { /* ignore */ }
}

export function useTableHeaderPrefs({ prefix, defaults, tableRef, numericKeys = [], dateKeys = [] }) {
  const cols = ref(defaults.map(c => ({ ...c, visible: c.visible !== false })))
  const numeric = new Set(numericKeys)
  const dates = new Set(dateKeys)
  const isNumCol = (c) => !!(c && (c.numeric || numeric.has(c.key) || c.align === 'right'))
  const isDateCol = (c) => !!(c && (c.date || dates.has(c.key)))

  // —— 顺序 ——
  const storedOrder = readJSON(prefix, 'order')
  if (Array.isArray(storedOrder) && storedOrder.length) {
    const map = new Map(cols.value.map(c => [c.key, c]))
    const ordered = storedOrder.map(k => map.get(k)).filter(Boolean)
    cols.value.forEach((c, idx) => {
      if (storedOrder.includes(c.key)) return
      // 新增列插到默认顺序中前一个已存在列之后，只迁移一次
      let at = ordered.length
      for (let i = idx - 1; i >= 0; i--) {
        const hit = ordered.findIndex(x => x.key === cols.value[i].key)
        if (hit >= 0) { at = hit + 1; break }
      }
      ordered.splice(at, 0, c)
    })
    cols.value = ordered
  }
  // —— 显隐 / 冻结 / 列宽 ——
  // 2026-12-04：新增列（不在已保存的列顺序里）强制可见一次，避免老用户的 localStorage 显隐配置把新列挡住；
  // 已有列的显隐/冻结/列宽仍完全按用户保存的配置恢复。
  const newColumnKeys = Array.isArray(storedOrder)
    ? new Set(cols.value.filter(c => !storedOrder.includes(c.key)).map(c => c.key))
    : new Set()
  const storedVis = readJSON(prefix, 'visible') || {}
  const storedFixed = readJSON(prefix, 'fixed') || {}
  const storedWidth = readJSON(prefix, 'width') || {}
  cols.value.forEach(c => {
    if (newColumnKeys.has(c.key)) c.visible = true
    else if (typeof storedVis[c.key] === 'boolean') c.visible = storedVis[c.key]
    if (storedFixed[c.key] === 'left' || storedFixed[c.key] === 'right') c.fixed = storedFixed[c.key]
    if (typeof storedWidth[c.key] === 'number' && storedWidth[c.key] >= 30) c.width = storedWidth[c.key]
  })
  const visibleCols = computed(() => cols.value.filter(c => c.visible !== false))

  const saveOrder = () => writeJSON(prefix, 'order', cols.value.map(c => c.key))
  const saveVisibility = () => {
    const obj = {}
    cols.value.forEach(c => { obj[c.key] = c.visible !== false })
    writeJSON(prefix, 'visible', obj)
  }
  const saveFixed = () => {
    const obj = {}
    cols.value.forEach(c => { if (c.fixed) obj[c.key] = c.fixed })
    writeJSON(prefix, 'fixed', obj)
  }
  const saveWidths = () => {
    const obj = {}
    cols.value.forEach(c => { if (typeof c.width === 'number') obj[c.key] = c.width })
    writeJSON(prefix, 'width', obj)
  }
  const applyVisible = (key, val) => {
    const c = cols.value.find(x => x.key === key)
    if (!c) return
    c.visible = !!val
    saveVisibility()
    nextTick(bindDrag)
  }
  const setAllVisible = (val) => {
    cols.value.forEach(c => { c.visible = !!val })
    saveVisibility()
    nextTick(bindDrag)
  }
  const setFixed = (key, side) => {
    const c = cols.value.find(x => x.key === key)
    if (!c) return
    c.fixed = side || undefined
    saveFixed()
    nextTick(bindDrag)
  }

  // —— 列头筛选：客户端匹配，多列 AND，输入防抖 200ms ——
  const filters = reactive({})
  cols.value.forEach(c => { filters[c.key] = { op: isNumCol(c) ? '=' : 'contains', val: '', vals: [], textMode: false } })
  const filterSnap = shallowRef({})
  let filterTimer = null
  const syncFilterSnap = () => {
    const snap = {}
    Object.keys(filters).forEach(k => { snap[k] = { op: filters[k].op, val: filters[k].val, vals: [...(filters[k].vals || [])], textMode: !!filters[k].textMode } })
    filterSnap.value = snap
  }
  const storedFilters = readJSON(prefix, 'filter')
  if (storedFilters && typeof storedFilters === 'object') {
    Object.keys(storedFilters).forEach(k => {
      if (filters[k]) filters[k] = {
        op: storedFilters[k].op || filters[k].op,
        // 2026-12-01 旧版「文本筛选」已被 Excel 式值勾选取代：升级时丢弃旧 val，
        // 否则 localStorage 里残留的隐形文本条件会把整表过滤空且新版界面看不到它
        val: storedFilters[k].textMode ? (storedFilters[k].val || '') : '', // 旧版文本筛选不恢复（隐形筛选坑），文本模式是新版显式输入才恢复
        vals: Array.isArray(storedFilters[k].vals) ? storedFilters[k].vals : [],
        textMode: !!storedFilters[k].textMode
      }
    })
  }
  syncFilterSnap()
  watch(filters, () => {
    if (filterTimer) clearTimeout(filterTimer)
    filterTimer = setTimeout(() => {
      syncFilterSnap()
      writeJSON(prefix, 'filter', filters)
    }, 200)
  }, { deep: true })
  const hasFilterVal = (f) => !!(f && (String(f.val ?? '').trim() !== '' || (f.vals || []).length > 0))
  const clearFilter = (key) => {
    if (filters[key]) {
      filters[key].val = ''
      filters[key].vals = []
      filters[key].textMode = false
      syncFilterSnap()
      writeJSON(prefix, 'filter', filters)
    }
  }
  const clearAllFilters = () => {
    Object.keys(filters).forEach(k => { filters[k].val = ''; filters[k].vals = []; filters[k].textMode = false })
    syncFilterSnap()
    writeJSON(prefix, 'filter', filters)
  }
  const filterCount = computed(() => cols.value.filter(c => hasFilterVal(filterSnap.value[c.key])).length)

  // —— 列头排序：无 → 升序 → 降序 → 无，状态持久化 ——
  const storedSort = readJSON(prefix, 'sort')
  const sortState = reactive({ prop: storedSort?.prop || '', order: storedSort?.order || '' })
  const toggleSort = (key) => {
    if (sortState.prop !== key) { sortState.prop = key; sortState.order = 'asc' }
    else if (sortState.order === 'asc') sortState.order = 'desc'
    else if (sortState.order === 'desc') { sortState.prop = ''; sortState.order = '' }
    else { sortState.prop = key; sortState.order = 'asc' }
    writeJSON(prefix, 'sort', { prop: sortState.prop, order: sortState.order })
  }
  const sortTitle = (key) => sortState.prop !== key ? '升序排序' : (sortState.order === 'asc' ? '切换为降序' : '取消排序')
  /** Excel 式下拉菜单里的显式排序（同时保留原点击循环的 toggleSort） */
  const setSort = (key, order) => {
    sortState.prop = key
    sortState.order = order || ''
    writeJSON(prefix, 'sort', { prop: sortState.prop, order: sortState.order })
  }
  // 记录最近一次源数据，供「值列表勾选」取该列去重值（与 Excel 自动筛选同口径）
  const lastSource = shallowRef([])
  const distinctValues = (key) => {
    const set = new Set()
    const col = cols.value.find(c => c.key === key)
    for (const r of lastSource.value || []) {
      const v = r?.[key]
      if (v == null || v === '') continue
      set.add(isDateCol(col) ? String(v).slice(0, 10) : String(v))
    }
    return [...set].sort((a, b) => a.localeCompare(b, 'zh', { numeric: true }))
  }
  const toggleValue = (key, value, checked) => {
    const f = filters[key]
    if (!f) return
    if (!Array.isArray(f.vals)) f.vals = []
    const i = f.vals.indexOf(value)
    if (checked && i < 0) f.vals.push(value)
    if (!checked && i >= 0) f.vals.splice(i, 1)
    f.val = '' // 值勾选与文本筛选互斥：勾选模式优先
    f.textMode = false
  }
  /** 2026-12-01 Excel 面板内「搜索值」框同时作为文本筛选：输入即过滤表格（包含匹配，数值列按字符串包含）；
   *  清空输入即取消该列文本筛选。值勾选仍可用，勾选时自动退出文本模式。 */
  const setSearchFilter = (key, text) => {
    const f = filters[key]
    if (!f) return
    f.val = String(text ?? '')
    f.vals = []
    f.textMode = !!f.val.trim()
  }
  const setAllValues = (key, values, checked) => {
    values.forEach(v => toggleValue(key, v, checked))
  }
  /** 对源数组（全量，非分页）应用列头筛选+排序，返回新数组，不改动原数组 */
  const applyTo = (source) => {
    lastSource.value = Array.isArray(source) ? source : []
    const snap = filterSnap.value
    const active = cols.value.filter(c => hasFilterVal(snap[c.key]))
    let rows = Array.isArray(source) ? source : []
    if (active.length) {
      rows = rows.filter(row => active.every(c => {
        const f = snap[c.key]
        // Excel 式值勾选优先：勾选了若干值 → 只保留这些值
        if ((f.vals || []).length) {
          const v = row[c.key]
          return (isNumCol(c) || isDateCol(c))
            ? f.vals.includes(String(v ?? '').slice(0, isDateCol(c) ? 10 : 100))
            : f.vals.includes(String(v ?? ''))
        }
        const val = String(f.val).trim()
        // 文本模式（Excel 面板搜索框输入）：所有列统一按字符串「包含」匹配，数值列也能输部分数字
        if (f.textMode) return String(row[c.key] ?? '').toLowerCase().includes(val.toLowerCase())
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
    }
    const { prop, order } = sortState
    if (!prop || !order) return rows
    const col = cols.value.find(c => c.key === prop)
    const num = isNumCol(col)
    const date = isDateCol(col)
    const dir = order === 'asc' ? 1 : -1
    return [...rows].sort((a, b) => {
      const va = a?.[prop], vb = b?.[prop]
      const ea = va == null || va === ''
      const eb = vb == null || vb === ''
      if (ea && eb) return 0
      if (ea) return 1
      if (eb) return -1
      if (num) {
        const na = Number(va), nb = Number(vb)
        if (Number.isNaN(na) || Number.isNaN(nb)) return String(va).localeCompare(String(vb), 'zh')
        return (na - nb) * dir
      }
      if (date) return String(va).slice(0, 10).localeCompare(String(vb).slice(0, 10)) * dir
      return String(va).localeCompare(String(vb), 'zh') * dir
    })
  }

  // —— 拖拽列头换序（模拟请购追踪：列中线判定前/后，蓝色指示条+跟随浮标）——
  let indicatorEl = null, ghostEl = null, hoverTh = null, dragCtx = null
  const clearIndicator = () => { if (indicatorEl) { indicatorEl.remove(); indicatorEl = null } }
  const ensureIndicator = () => {
    if (indicatorEl) return indicatorEl
    indicatorEl = document.createElement('div')
    Object.assign(indicatorEl.style, {
      position: 'fixed', width: '3px', marginLeft: '-1.5px', background: '#409eff',
      borderRadius: '2px', zIndex: '99999', pointerEvents: 'none', boxShadow: '0 0 4px rgba(64,158,255,.8)'
    })
    document.body.appendChild(indicatorEl)
    return indicatorEl
  }
  const ensureGhost = (label) => {
    if (!ghostEl) {
      ghostEl = document.createElement('div')
      Object.assign(ghostEl.style, {
        position: 'fixed', zIndex: '4000', padding: '4px 10px', background: '#ecf5ff',
        border: '1px solid #409eff', borderRadius: '4px', color: '#409eff', fontSize: '12px',
        lineHeight: '1.4', pointerEvents: 'none', boxShadow: '0 2px 8px rgba(64,158,255,.35)', whiteSpace: 'nowrap'
      })
      document.body.appendChild(ghostEl)
    }
    ghostEl.textContent = label
    return ghostEl
  }
  const setHover = (th) => {
    if (hoverTh === th) return
    if (hoverTh) hoverTh.style.backgroundColor = ''
    hoverTh = th || null
    if (hoverTh) hoverTh.style.backgroundColor = '#e6f2ff'
  }
  const onDocMove = (e) => {
    if (!dragCtx) return
    if (!dragCtx.started) {
      if (Math.abs(e.clientX - dragCtx.startX) < 4 && Math.abs(e.clientY - dragCtx.startY) < 4) return
      dragCtx.started = true
      dragCtx.th.style.opacity = '0.4'
      document.body.style.userSelect = 'none'
      document.body.style.cursor = 'move'
    }
    e.preventDefault()
    const label = (cols.value.find(c => c.key === dragCtx.key) || {}).label || ''
    const ghost = ensureGhost(label)
    ghost.style.left = (e.clientX + 12) + 'px'
    ghost.style.top = (e.clientY + 10) + 'px'
    const rects = Array.from(dragCtx.wrap.querySelectorAll('thead th'))
      .filter(th => th.dataset && th.dataset.colkey)
      .map(th => ({ th, key: th.dataset.colkey, rect: th.getBoundingClientRect() }))
    if (!rects.length) { clearIndicator(); setHover(null); return }
    const top = Math.min(...rects.map(r => r.rect.top))
    const bottom = Math.max(...rects.map(r => r.rect.bottom))
    if (e.clientY < top - 30 || e.clientY > bottom + 60) { clearIndicator(); setHover(null); return }
    let hit = rects.find(r => e.clientX >= r.rect.left && e.clientX <= r.rect.right)
    if (!hit) {
      const first = rects[0], last = rects[rects.length - 1]
      hit = e.clientX < first.rect.left ? first : (e.clientX > last.rect.right ? last : null)
    }
    if (!hit || hit.key === dragCtx.key) { clearIndicator(); setHover(null); return }
    setHover(hit.th)
    const before = e.clientX < (hit.rect.left + hit.rect.right) / 2
    const ind = ensureIndicator()
    ind.style.top = (hit.rect.top - 2) + 'px'
    ind.style.height = (hit.rect.height + 4) + 'px'
    ind.style.left = (before ? hit.rect.left : hit.rect.right) + 'px'
    dragCtx.drop = { tgt: hit.key, pos: before ? 'before' : 'after' }
  }
  const onDocUp = () => {
    if (!dragCtx) return
    const ctx = dragCtx
    dragCtx = null
    document.removeEventListener('mousemove', onDocMove)
    document.removeEventListener('mouseup', onDocUp)
    document.body.style.userSelect = ''
    document.body.style.cursor = ''
    if (ghostEl) { ghostEl.remove(); ghostEl = null }
    if (!ctx.started) return
    ctx.th.style.opacity = ''
    if (ctx.drop) {
      const arr = cols.value
      const si = arr.findIndex(c => c.key === ctx.key)
      if (si >= 0) {
        const [moved] = arr.splice(si, 1)
        let ti = arr.findIndex(c => c.key === ctx.drop.tgt)
        if (ti < 0) arr.push(moved)
        else arr.splice(ctx.drop.pos === 'after' ? ti + 1 : ti, 0, moved)
        saveOrder()
        nextTick(bindDrag)
      }
    }
    clearIndicator()
    setHover(null)
  }
  const bindDrag = () => {
    const el = tableRef.value && tableRef.value.$el
    if (!el) return
    Array.from(el.querySelectorAll('.el-table__header-wrapper')).forEach(wrap => {
      if (wrap.closest('.el-table__fixed, .el-table__fixed-right')) return
      Array.from(wrap.querySelectorAll('thead th')).forEach(th => {
        const labelEl = th.querySelector('.hdr-label-text')
        // 优先用 data-colkey（两张表都有「序号」列，按名称匹配会串列）
        const keyFromDom = labelEl?.dataset?.colkey
        const col = (keyFromDom && cols.value.find(c => c.key === keyFromDom))
          || visibleCols.value.find(c => c.label === (labelEl ? labelEl.textContent.trim() : ''))
        if (!col || col.type === 'selection' || col.fixed) { delete th.dataset.colkey; return }
        th.dataset.colkey = col.key
      })
      if (wrap.__hdrDragBound) return
      wrap.__hdrDragBound = true
      wrap.addEventListener('mousedown', (e) => {
        if (e.button !== 0) return
        const th = e.target.closest('th')
        if (!th || !th.dataset.colkey || e.target.closest('.hdr-auto, .hdr-filter, .hdr-sort')) return
        dragCtx = { key: th.dataset.colkey, th, wrap, startX: e.clientX, startY: e.clientY, started: false, drop: null }
        document.addEventListener('mousemove', onDocMove)
        document.addEventListener('mouseup', onDocUp)
      })
    })
  }

  // —— 右键列头菜单：显示/隐藏 + 冻结到左/右 + 恢复默认 ——
  const menu = reactive({ show: false, x: 0, y: 0 })
  const openMenu = (e) => {
    menu.x = e.clientX
    menu.y = e.clientY
    menu.show = true
  }
  const resetToDefault = () => {
    ;['order', 'visible', 'fixed', 'width', 'filter', 'sort'].forEach(n => {
      try { localStorage.removeItem(keyOf(prefix, n)) } catch (err) { /* ignore */ }
    })
    cols.value = defaults.map(c => ({ ...c, visible: c.visible !== false }))
    cols.value.forEach(c => { filters[c.key] = { op: isNumCol(c) ? '=' : 'contains', val: '' } })
    syncFilterSnap()
    sortState.prop = ''
    sortState.order = ''
    nextTick(bindDrag)
  }
  const onResize = (newWidth, oldWidth, column) => {
    const c = cols.value.find(x => x.key === column?.property)
    if (!c) return
    c.width = Math.round(newWidth)
    saveWidths()
  }
  onBeforeUnmount(() => {
    document.removeEventListener('mousemove', onDocMove)
    document.removeEventListener('mouseup', onDocUp)
    clearIndicator()
    if (ghostEl) { ghostEl.remove(); ghostEl = null }
  })
  return {
    cols, visibleCols, filters, sortState, menu, filterCount,
    isNumCol, isDateCol, hasFilterVal, clearFilter, clearAllFilters,
    toggleSort, setSort, sortTitle, distinctValues, toggleValue, setAllValues, setSearchFilter,
    applyTo, applyVisible, setAllVisible, setFixed,
    openMenu, resetToDefault, bindDrag, onResize
  }
}
