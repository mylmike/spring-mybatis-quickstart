import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'

/** 当前登录用户（与「物料请购追踪」列设置使用同一套标识） */
const currentUser = () => {
  try {
    return localStorage.getItem('USER_NAME') ||
      (JSON.parse(localStorage.getItem('DEPT_KEY') || '{}').userName) ||
      localStorage.getItem('USER_KEY') ||
      'default'
  } catch (e) { return 'default' }
}

/** 数字列：显式 numeric 标记，或右对齐列 */
export const isNumericCol = (col) => col.numeric === true || col.align === 'right'

/**
 * 表头列设置：拖动调整列顺序、列头排序、右键显隐/冻结、列宽调整，并按用户持久化。
 * 用法与「物料请购追踪」主表列头保持一致。
 *
 * @param {Object}   opts
 * @param {Object}   opts.tableRef    el-table 的 ref
 * @param {String}   opts.prefix      localStorage key 前缀（每个表格唯一）
 * @param {Function} opts.defaultCols 返回默认列定义数组的工厂函数
 * @param {Object}   opts.defaultSort 默认排序 { prop, order }
 */
export function useTableColumns({ tableRef, prefix, defaultCols, defaultSort = { prop: '', order: '' } }) {
  const cols = ref(defaultCols())
  const sortState = ref({ ...defaultSort })
  const menu = reactive({ show: false, x: 0, y: 0 })
  const colVisibility = reactive({})   // key -> 勾选态（仅菜单展示用）
  const colFixed = reactive({})        // key -> 'left' | 'right'

  const storage = {
    order: `${prefix}_col_order`,
    visible: `${prefix}_col_visible`,
    fixed: `${prefix}_col_fixed`,
    width: `${prefix}_col_width`
  }
  const read = (k) => {
    try { return JSON.parse(localStorage.getItem(`${k}_${currentUser()}`) || 'null') } catch (e) { return null }
  }
  const write = (k, v) => localStorage.setItem(`${k}_${currentUser()}`, JSON.stringify(v))

  const visibleCols = computed(() => cols.value.filter(c => c.visible !== false))

  // ===== 状态读取 =====
  function loadState() {
    const order = read(storage.order)
    if (Array.isArray(order) && order.length) {
      const map = new Map(cols.value.map(c => [c.key, c]))
      const ordered = order.map(k => map.get(k)).filter(Boolean)
      const rest = cols.value.filter(c => !order.includes(c.key))
      cols.value = [...ordered, ...rest]
    }
    const vis = read(storage.visible) || {}
    const fx = read(storage.fixed) || {}
    const widths = read(storage.width) || {}
    cols.value.forEach(c => {
      if (typeof vis[c.key] === 'boolean') c.visible = vis[c.key]
      if (fx[c.key] === 'left' || fx[c.key] === 'right') {
        colFixed[c.key] = fx[c.key]
        c.fixed = fx[c.key]
      }
      if (typeof widths[c.key] === 'number' && widths[c.key] >= 40) {
        c.width = widths[c.key]
        delete c.minWidth
      }
    })
  }

  function saveOrder() { write(storage.order, cols.value.map(c => c.key)) }
  function saveVisibility() {
    const obj = {}
    cols.value.forEach(c => { obj[c.key] = c.visible !== false })
    write(storage.visible, obj)
  }
  function saveFixed() {
    const obj = {}
    cols.value.forEach(c => { if (colFixed[c.key]) obj[c.key] = colFixed[c.key] })
    write(storage.fixed, obj)
  }
  function saveWidths() {
    const obj = {}
    cols.value.forEach(c => { if (typeof c.width === 'number') obj[c.key] = c.width })
    write(storage.width, obj)
  }

  // ===== 右键菜单（显隐 / 冻结）=====
  function openMenu(e) {
    if (e) { e.preventDefault(); e.stopPropagation() }
    cols.value.forEach(c => { colVisibility[c.key] = c.visible !== false })
    const w = 286, h = 440
    let x = e ? e.clientX : 0
    let y = e ? e.clientY : 0
    if (x + w > window.innerWidth) x = Math.max(8, window.innerWidth - w - 8)
    if (y + h > window.innerHeight) y = Math.max(8, window.innerHeight - h - 8)
    menu.x = x
    menu.y = y
    menu.show = true
  }
  const closeMenu = () => { menu.show = false }

  function applyVisible(key, val) {
    const col = cols.value.find(c => c.key === key)
    if (col) col.visible = val
    saveVisibility()
  }
  function setAllVisible(val) {
    cols.value.forEach(c => { colVisibility[c.key] = val; c.visible = val })
    saveVisibility()
  }
  const toggleFixed = (key, val) => {
    if (val) colFixed[key] = 'left'
    else delete colFixed[key]
    const col = cols.value.find(c => c.key === key)
    if (col) col.fixed = colFixed[key]
    saveFixed()
  }
  const setFixedSide = (key, side) => {
    colFixed[key] = side
    const col = cols.value.find(c => c.key === key)
    if (col) col.fixed = side
    saveFixed()
  }

  // ===== 列宽调整 =====
  const onHeaderResize = (newWidth, oldWidth, column) => {
    const key = column && column.property
    if (!key) return
    const col = cols.value.find(c => c.key === key)
    if (!col) return
    col.width = Math.round(newWidth)
    delete col.minWidth
    saveWidths()
  }

  // ===== 列头排序（点击循环：无 → 升序 → 降序 → 无）=====
  const onSortClick = (key) => {
    const s = sortState.value
    if (s.prop !== key) sortState.value = { prop: key, order: 'asc' }
    else if (s.order === 'asc') sortState.value = { prop: key, order: 'desc' }
    else if (s.order === 'desc') sortState.value = { prop: '', order: '' }
    else sortState.value = { prop: key, order: 'asc' }
  }
  const sortTitle = (key) => {
    if (sortState.value.prop !== key) return '升序排序'
    if (sortState.value.order === 'asc') return '切换为降序'
    if (sortState.value.order === 'desc') return '取消排序'
    return '升序排序'
  }
  /** 2026-12-01 Excel 式单三角菜单里的显式排序按钮：直接指定列与方向 */
  const setSort = (key, order) => { sortState.value = { prop: key, order: order || '' } }
  /** 按当前列头排序状态返回新数组（不修改入参） */
  function applySort(rows) {
    const { prop, order } = sortState.value
    if (!prop || !order || !Array.isArray(rows)) return rows
    const col = cols.value.find(c => c.key === prop)
    const numeric = col ? isNumericCol(col) : false
    const dir = order === 'asc' ? 1 : -1
    return [...rows].sort((a, b) => {
      const va = a ? a[prop] : null
      const vb = b ? b[prop] : null
      const ea = va == null || va === ''
      const eb = vb == null || vb === ''
      if (ea && eb) return 0
      if (ea) return 1   // 空值恒置末尾
      if (eb) return -1
      if (numeric) {
        const na = Number(va), nb = Number(vb)
        if (Number.isNaN(na) || Number.isNaN(nb)) return String(va).localeCompare(String(vb))
        return (na - nb) * dir
      }
      return String(va).localeCompare(String(vb), 'zh', { numeric: true }) * dir
    })
  }

  // ===== 拖动调整列顺序 =====
  function reorderCols(srcKey, tgtKey, pos) {
    const arr = cols.value
    const si = arr.findIndex(c => c.key === srcKey)
    if (si < 0) return
    const [moved] = arr.splice(si, 1)
    const ti = arr.findIndex(c => c.key === tgtKey)
    if (ti < 0) { arr.push(moved); return }
    arr.splice(pos === 'after' ? ti + 1 : ti, 0, moved)
  }

  function bindColumnDrag() {
    const el = tableRef.value && tableRef.value.$el
    if (!el) return
    const wrappers = Array.from(el.querySelectorAll('.el-table__header-wrapper'))
    wrappers.forEach(wrap => {
      const isFixed = wrap.closest('.el-table__fixed, .el-table__fixed-right')
      if (isFixed) {
        wrap.querySelectorAll('thead th').forEach(th => th.removeAttribute('draggable'))
        return
      }
      const ths = Array.from(wrap.querySelectorAll('thead th')).filter(th => !th.classList.contains('gutter'))
      // 按「列头文字」匹配列，避免因表头混入固定列/序号列导致下标错位
      const vis = visibleCols.value
      const used = new Set()
      ths.forEach(th => {
        const labelEl = th.querySelector('.col-th-label')
        const label = labelEl ? labelEl.textContent.trim() : ''
        const col = vis.find(c => c.label === label && !used.has(c.key))
        if (!col || col.fixed) { delete th.dataset.colkey; return }
        used.add(col.key)
        th.removeAttribute('draggable')
        th.dataset.colkey = col.key
      })
      if (wrap.__colDragBound) return
      wrap.__colDragBound = true
      let indicatorEl = null
      let ghostEl = null
      let pendingDrop = null
      // 放置位置指示条：挂在 body 上的 fixed 浮层，必定可见
      const ensureIndicator = () => {
        if (indicatorEl) return indicatorEl
        indicatorEl = document.createElement('div')
        const s = indicatorEl.style
        s.position = 'fixed'
        s.width = '3px'
        s.marginLeft = '-1.5px'
        s.background = '#409eff'
        s.borderRadius = '2px'
        s.zIndex = '99999'
        s.pointerEvents = 'none'
        s.boxShadow = '0 0 4px rgba(64, 158, 255, 0.8)'
        const arrow = document.createElement('div')
        const a = arrow.style
        a.position = 'absolute'
        a.top = '-9px'
        a.left = '-3.5px'
        a.width = '0'
        a.height = '0'
        a.borderLeft = '5px solid transparent'
        a.borderRight = '5px solid transparent'
        a.borderTop = '8px solid #409eff'
        indicatorEl.appendChild(arrow)
        document.body.appendChild(indicatorEl)
        return indicatorEl
      }
      const clearIndicator = () => {
        if (indicatorEl) { indicatorEl.remove(); indicatorEl = null }
        pendingDrop = null
      }
      const ensureGhost = (label) => {
        if (ghostEl) { ghostEl.textContent = label; return ghostEl }
        ghostEl = document.createElement('div')
        const s = ghostEl.style
        s.position = 'fixed'
        s.zIndex = '4000'
        s.padding = '4px 10px'
        s.background = '#ecf5ff'
        s.border = '1px solid #409eff'
        s.borderRadius = '4px'
        s.color = '#409eff'
        s.fontSize = '12px'
        s.lineHeight = '1.4'
        s.pointerEvents = 'none'
        s.boxShadow = '0 2px 8px rgba(64,158,255,0.35)'
        s.whiteSpace = 'nowrap'
        ghostEl.textContent = label
        document.body.appendChild(ghostEl)
        return ghostEl
      }
      const getThRects = () => Array.from(wrap.querySelectorAll('thead th'))
        .filter(th => th.dataset && th.dataset.colkey)
        .map(th => ({ th, key: th.dataset.colkey, rect: th.getBoundingClientRect() }))
      let hoverTh = null
      const setHover = (th) => {
        const t = th || null
        if (hoverTh === t) return
        if (hoverTh) hoverTh.style.backgroundColor = ''
        hoverTh = t
        if (hoverTh) hoverTh.style.backgroundColor = '#e6f2ff'
      }
      let dragCtx = null
      const onDocMouseMove = (e) => {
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
        const rects = getThRects()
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
        pendingDrop = { tgtKey: hit.key, pos: before ? 'before' : 'after' }
      }
      const onDocMouseUp = () => {
        if (!dragCtx) return
        const ctx = dragCtx
        dragCtx = null
        document.removeEventListener('mousemove', onDocMouseMove)
        document.removeEventListener('mouseup', onDocMouseUp)
        document.body.style.userSelect = ''
        document.body.style.cursor = ''
        if (ghostEl) { ghostEl.remove(); ghostEl = null }
        if (!ctx.started) return
        ctx.th.style.opacity = ''
        if (pendingDrop) {
          reorderCols(ctx.key, pendingDrop.tgtKey, pendingDrop.pos)
          saveOrder()
          rebindDrag()
        }
        clearIndicator()
        setHover(null)
      }
      wrap.addEventListener('mousedown', (e) => {
        if (e.button !== 0) return
        const th = e.target.closest('th')
        if (!th || !th.dataset.colkey) return
        // 2026-12-01 不干扰右下角三角的点击：点到三角时只弹出排序/筛选菜单，不启动列拖拽
        if (e.target.closest('.hdr-auto, .col-filter, .col-sort')) return
        dragCtx = { key: th.dataset.colkey, th, startX: e.clientX, startY: e.clientY, started: false }
        document.addEventListener('mousemove', onDocMouseMove)
        document.addEventListener('mouseup', onDocMouseUp)
      })
    })
  }

  function rebindDrag() {
    nextTick(() => bindColumnDrag())
  }

  // ===== 恢复默认 =====
  function resetColumns() {
    const user = currentUser()
    Object.values(storage).forEach(k => localStorage.removeItem(`${k}_${user}`))
    Object.keys(colFixed).forEach(k => { delete colFixed[k] })
    cols.value = defaultCols()
    sortState.value = { ...defaultSort }
    rebindDrag()
  }

  // 列顺序 / 显隐 / 冻结变化后重新绑定拖拽（表头会被重新渲染）
  watch(
    () => visibleCols.value.map(c => `${c.key}:${c.fixed || ''}`).join('|'),
    () => rebindDrag()
  )

  const onDocMouseDown = (e) => {
    if (menu.show && e.target && !e.target.closest('.tcm-menu')) menu.show = false
  }

  onMounted(() => {
    loadState()
    document.addEventListener('mousedown', onDocMouseDown)
    rebindDrag()
  })
  onBeforeUnmount(() => {
    document.removeEventListener('mousedown', onDocMouseDown)
  })

  return {
    cols,
    visibleCols,
    sortState,
    menu,
    colVisibility,
    colFixed,
    openMenu,
    closeMenu,
    applyVisible,
    setAllVisible,
    toggleFixed,
    setFixedSide,
    onHeaderResize,
    onSortClick,
    sortTitle,
    setSort,
    applySort,
    resetColumns,
    rebindDrag
  }
}
