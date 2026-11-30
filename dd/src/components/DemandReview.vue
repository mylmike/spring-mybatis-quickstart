<template>
  <div class="schedule-page">
    <el-card class="basic-card" shadow="never">
      <el-form :model="form" label-width="auto" class="basic-form">
        <el-row :gutter="0" class="tight-row" style="justify-content: flex-start;">
          <el-col :span="3" style="display: none;">
            <el-form-item label="企业代码" required class="required-field">
              <el-input v-model="form.enterpriseCode" style="width: 50px;" />
            </el-form-item>
          </el-col>
          <el-col :span="3" style="display: none;">
            <el-form-item label="营运据点">
              <el-input v-model="form.site" clearable style="width: 70px;" />
            </el-form-item>
          </el-col>
          <el-col :span="4">
            <el-form-item label="订单号">
              <el-input v-model="form.customerOrderNo" clearable @keyup.enter="loadBomTree" style="width: 160px;" />
            </el-form-item>
          </el-col>
          <el-col :span="3">
            <el-form-item label="订单序号">
              <el-input v-model="form.orderSeq" clearable style="width: 50px;" />
            </el-form-item>
          </el-col>
          <el-col :span="4">
            <el-form-item label="品号">
              <el-input v-model="form.itemNo" clearable @keyup.enter="loadBomTree" style="width: 100px;" />
            </el-form-item>
          </el-col>
          <el-col :span="3">
            <el-form-item label="品名">
              <el-input v-model="form.productName" clearable style="width: 120px;" />
            </el-form-item>
          </el-col>
          <el-col :span="4">
            <el-form-item label="业务员">
              <el-input v-model="form.salesman" clearable style="width: 130px;" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="0" class="tight-row" style="margin-top: 5px;">
          <el-col :span="5">
            <el-form-item label="订单日期">
              <el-date-picker v-model="form.orderDateStart" type="date" placeholder="起" value-format="YYYY-MM-DD" style="width: 130px;" />
              <span class="range-sep">~</span>
              <el-date-picker v-model="form.orderDateEnd" type="date" placeholder="止" value-format="YYYY-MM-DD" style="width: 130px;" />
            </el-form-item>
          </el-col>
          <el-col :span="5">
            <el-form-item label="交货日期">
              <el-date-picker v-model="form.deliveryDateStart" type="date" placeholder="起" value-format="YYYY-MM-DD" style="width: 130px;" />
              <span class="range-sep">~</span>
              <el-date-picker v-model="form.deliveryDateEnd" type="date" placeholder="止" value-format="YYYY-MM-DD" style="width: 130px;" />
            </el-form-item>
          </el-col>
          <el-col :span="5">
            <el-form-item label="补货策略">
              <el-select v-model="form.replenishStrategy" multiple collapse-tags clearable placeholder="全部" style="width: 160px;">
                <el-option label="采购件" value="1" />
                <el-option label="自制件" value="2" />
                <el-option label="委外件" value="3" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="4">
            <el-form-item label="不展示虚拟件">
              <el-checkbox v-model="form.hidePhantom" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row>
          <el-col :span="24">
            <div class="form-btn-row">
              <span class="op-btns">
                <!-- 左表来源切换：订单(xmdd_t) / 备单(psab_t，未结案且有未交量) -->
                <el-radio-group v-model="orderSource" size="small" @change="loadBomTree">
                  <el-radio-button value="order">订单</el-radio-button>
                  <el-radio-button value="backup">备单</el-radio-button>
                </el-radio-group>
                <el-button type="primary" size="small" icon="Search" v-if="canFunc(MODULE.DEMAND_REVIEW, FUNC.QUERY)" @click="loadBomTree" style="height: 20px; padding: 0 14px; font-size: 13px;">查询</el-button>
                <el-button size="small" style="height: 20px; padding: 0 10px; font-size: 13px;" @click="toggleUnfinished">{{ unfinishedCollapsed ? '显示订单' : '隐藏订单' }}</el-button>
                <el-button size="small" style="height: 20px; padding: 0 10px; font-size: 13px;" @click="toggleMiddle">{{ middleCollapsed ? '显示BOM' : '隐藏BOM' }}</el-button>
                <el-button type="warning" size="small" style="height: 20px; padding: 0 10px; font-size: 13px;" :disabled="!currentOrder.orderNo || calculating || treeLoading" @click="onCalculate">{{ sfalucList.length ? '重新计算' : '计算' }}</el-button>
                <el-button size="small" style="height: 20px; padding: 0 10px; font-size: 13px;" title="恢复默认列顺序/显隐/冻结/列宽" @click="resetBomColumns">恢复默认列</el-button>
                <!-- 查询结果条数 -->
                <span v-if="unfinishedQueried" class="result-count">共 {{ unfinishedList.length }} 条</span>
              </span>
            </div>
          </el-col>
        </el-row>
      </el-form>
    </el-card>

    <el-card class="tree-card" shadow="never">
      <div class="tables-wrap" ref="tablesWrapRef">
        <!-- 折叠态：最左侧窄条，点击展开 -->
        <div v-if="unfinishedCollapsed" class="collapsed-strip" @click="toggleUnfinished" title="展开未交订单">
          <el-icon><ArrowRight /></el-icon>
          <span class="strip-text">未交订单</span>
        </div>
        <!-- 最左侧：未出货订单明细表（/queryUnfinishedOrders） -->
        <div v-show="!unfinishedCollapsed" class="unfinished-panel" :style="{ width: unfinishedWidth + 'px' }" @contextmenu="onTableContextMenu">
          <el-table
            ref="unfinishedTableRef"
            :data="unfinishedList"
            border
            :height="unfinishedTableHeight"
            highlight-current-row
            :row-class-name="unfinishedRowClassName"
            v-loading="unfinishedLoading"
            @row-contextmenu="onRowContextMenu"
            @row-click="onUnfinishedRowClick"
          >
            <el-table-column prop="xmdddocno" label="订单号" width="120" sortable show-overflow-tooltip />
            <el-table-column prop="xmddseq" label="订单序号" width="50" align="center" sortable />
            <el-table-column prop="xmdd001" label="品号" width="100" sortable show-overflow-tooltip />
            <el-table-column prop="gzcbl004" label="补货策略" width="40" align="center" sortable :formatter="formatMakeType" />
            <el-table-column prop="imaal003" label="品名" width="160" sortable show-overflow-tooltip />
            <el-table-column prop="xmdd006" label="订单量" width="70" align="right" sortable :formatter="formatQty" />
            <el-table-column prop="xmdd014" label="已出货量" width="70" align="right" sortable :formatter="formatQty" />
            <el-table-column prop="undqty" label="未交量" width="70" align="right" sortable :formatter="formatQty" />
            <el-table-column prop="xmdd011" label="订单交期" width="80" sortable :formatter="formatDate" />
            <el-table-column prop="customerName" label="客户" width="80" sortable show-overflow-tooltip />
            <el-table-column prop="ooag011" label="业务员" width="50" sortable show-overflow-tooltip />
          </el-table>
          <!-- 常驻横向滚动条：与表格内部滚动同步 -->
          <div class="dr-hscroll" ref="unfinishedHScrollRef">
            <div class="dr-hscroll-inner" :style="{ width: unfinishedHScrollWidth + 'px' }"></div>
          </div>
        </div>
        <div v-if="!unfinishedCollapsed && !middleCollapsed" class="splitter" @mousedown="startDragUnfinished"></div>
        <!-- 折叠态：中间 BOM 工单表窄条，点击展开 -->
        <div v-if="middleCollapsed" class="collapsed-strip" @click="toggleMiddle" title="展开BOM工单表">
          <el-icon><ArrowRight /></el-icon>
          <span class="strip-text">BOM工单</span>
        </div>
        <div v-show="!middleCollapsed" class="left-panel" @contextmenu="onTableContextMenu">
          <el-table
            ref="tableRef"
            :key="(expandAll ? 'expand' : 'collapse') + (treeMode ? '-tree' : '-flat')"
            :data="sortedBomData"
            row-key="id"
            border
            :height="tableHeight"
            :default-expand-all="expandAll"
            highlight-current-row
            :tree-props="treeMode ? { children: 'children' } : {}"
            :cell-class-name="leftCellClassName"
            v-loading="treeLoading"
            @header-dragend="onHeaderResize"
            @row-contextmenu="onRowContextMenu"
          >
            <!-- 动态列：可排序、拖拽、隐藏、冻结，样式按用户持久化（与物料计划排程一致） -->
            <el-table-column
              v-for="col in visibleCols"
              :key="col.key"
              :prop="col.key"
              :label="col.label"
              :width="col.key === 'bom' ? bomColWidth : col.width"
              :min-width="col.minWidth"
              :align="col.align || 'left'"
              :fixed="col.fixed"
              :formatter="col.formatter"
              :show-overflow-tooltip="col.overflow"
              :label-class-name="col.key === 'bom' ? 'bom-head-cell' : undefined"
            >
              <template #header>
                <span class="col-th" @contextmenu.prevent.stop="openColMenu($event)">
                  <span v-if="col.tpl !== 'check'" class="col-th-label">{{ col.label }}</span>
                  <template v-if="col.tpl === 'bom'">
                    <el-button size="small" title="展开/收起全部" @click.stop="toggleExpand">
                      <el-icon :size="14"><Expand v-if="!expandAll" /><Fold v-else /></el-icon>
                    </el-button>
                    <el-button size="small" title="树形/平铺切换" @click.stop="toggleTreeMode">
                      <el-icon :size="14"><List v-if="treeMode" /><Share v-else /></el-icon>
                    </el-button>
                  </template>
                  <el-checkbox
                    v-else-if="col.tpl === 'check'"
                    :model-value="allLeftChecked"
                    :indeterminate="someLeftChecked && !allLeftChecked"
                    @change="onToggleAllLeft"
                  />
                  <span
                    class="col-sort"
                    :class="{ 'is-active': sortState.prop === col.key, 'is-asc': sortState.prop === col.key && sortState.order === 'asc', 'is-desc': sortState.prop === col.key && sortState.order === 'desc' }"
                    :title="sortTitle(col.key)"
                    @click.stop="onSortClick(col.key)"
                  >{{ sortState.prop === col.key ? (sortState.order === 'asc' ? '▲' : '▼') : '↕' }}</span>
                </span>
              </template>
              <template v-if="col.tpl" #default="{ row }">
                <template v-if="col.tpl === 'bom'">
                  <span class="item-no">{{ (row.level === 1 ? row.bmba001 : row.bmba003) || '-' }}</span>
                  <span v-if="row.bmba009" class="item-sep">/</span>
                  <span v-if="row.bmba009" class="item-seq">{{ row.bmba009 }}</span>
                  <span v-if="row.bmba010" class="item-sep">/</span>
                  <span v-if="row.bmba010" class="item-unit">{{ row.bmba010 }}</span>
                </template>
                <el-checkbox
                  v-else-if="col.tpl === 'check'"
                  :model-value="leftCheckedIds.has(row.id)"
                  @change="(val) => onToggleLeftRow(row, val)"
                />
                <span v-else-if="col.tpl === 'rowNo'">{{ rowNoOf(row) }}</span>
              </template>
            </el-table-column>
        <!-- 动态日期列：每行根据自身预计开工~预计完工展开为多列，文本框可编辑（蓝色背景） -->
        <el-table-column
          v-for="date in bomDateColumns"
          :key="date"
          :label="formatDateColLabel(date)"
          min-width="78"
          align="center"
        >
          <template #header>
            <div class="date-col-header">
              <div class="date-col-date">{{ formatDateColLabel(date) }}</div>
              <div class="date-col-week">{{ weekdayOf(date) }}</div>
            </div>
          </template>
          <template #default="{ row }">
            <el-input
              v-if="isBomInDateRange(row, date)"
              :model-value="getBomDateValue(row, date)"
              size="small"
              class="daily-input center-input bom-date-cell"
              :disabled="isClosed(row)"
              @update:model-value="setBomDateValue(row, date, $event)"
            />
          </template>
        </el-table-column>
          </el-table>
          <!-- 常驻横向滚动条：与表格内部滚动同步 -->
          <div class="dr-hscroll" ref="bomHScrollRef">
            <div class="dr-hscroll-inner" :style="{ width: bomHScrollWidth + 'px' }"></div>
          </div>
        </div>
      </div>
    </el-card>

    <!-- 右键菜单 -->
    <div
      v-if="ctxMenu.visible"
      class="ctx-menu"
      :style="{ left: ctxMenu.x + 'px', top: ctxMenu.y + 'px' }"
      @contextmenu.prevent
    >
      <div class="ctx-menu-item" @click="onHideUnfinished">隐藏未出货订单</div>
      <div class="ctx-menu-item" @click="onShowUnfinished">显示未出货订单</div>
    </div>

    <!-- BOM 明细表列设置：显隐 / 冻结 / 恢复默认 -->
    <TableColumnMenu
      :show="colMenu.show"
      :x="colMenu.x"
      :y="colMenu.y"
      :cols="bomCols"
      :visibility="colVisibility"
      :fixed="colFixed"
      @visible="applyColVisible"
      @all="setAllColVisible"
      @freeze="toggleColFixed"
      @freeze-side="setColFixedSide"
      @reset="resetBomColumns"
      @close="closeColMenu"
    />

    <!-- 计算进度：后端是单次请求，无真实百分比，用不确定进度条提示进行中 -->
    <div v-if="calculating" class="calc-progress-mask">
      <div class="calc-progress-card">
        <div class="calc-progress-title">正在计算需求评审结果…</div>
        <el-progress :percentage="calcPercent" :stroke-width="12" :format="() => calcPercent + '%'" />
        <div class="calc-progress-tip">展开 BOM、倒推日期与净需求，请稍候</div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { reactive, ref, computed, onMounted, onBeforeUnmount, nextTick } from 'vue'
import { ElMessage } from 'element-plus'
import { Expand, Fold, ArrowRight, List, Share } from '@element-plus/icons-vue'
import { fetchBomTree, queryUnfinishedOrders, queryBackupOrders, queryItemBasicInfo, calculateSfaluc, querySfaluc, queryCalculatedOrders, WORK_ORDER_STATUS_MAP, TOKEN } from '../api/pendingOrders.js'
import { canFunc, MODULE, FUNC } from '../permission.js'
import TableColumnMenu from './TableColumnMenu.vue'
import { useTableColumns } from '../composables/useTableColumns.js'

const form = reactive({
  orderNo: '',
  costCenter: '',
  customerOrderNo: '',
  orderSeq: '',
  estimatedDate: '',
  site: 'NBYL',
  enterpriseCode: '60',
  itemNo: '',
  // 未出货订单明细查询条件（单头没有的，补充到单头，空值不传后端）
  deliveryDateStart: '',   // 交货日期下限 xmdd011_start
  deliveryDateEnd: '',     // 交货日期上限 xmdd011_end
  orderDateStart: '',      // 订单日期下限 xmdadocdt_start
  orderDateEnd: '',        // 订单日期上限 xmdadocdt_end
  productName: '',         // 品名 pmaal004
  salesman: '',            // 业务员 ooag11
  replenishStrategy: [], // 补货策略 imaf013（1采购件/2自制件/3委外件，多选 → 以逗号拼接，如 '1,2,3'；默认全部）
  hidePhantom: true         // 不展示虚拟件（true → x_flag='N'，虚拟件的下阶上移到父级）
})

/** BOM 结构树数据 */
const bomTree = ref([])
const treeLoading = ref(false)
const expandAll = ref(true)
const treeMode = ref(true)        // true=树形目录，false=平铺
const tableRef = ref(null)
const tableHeight = ref(300)
let treeSeq = 0   // 全局递增，不随加载复位：保证 row-key 跨刷新唯一，避免 el-table 复用旧 <tr> 导致 hover-row 灰底残留

/** sfaluc_t 计算结果（已合并到 BOM 明细表） */
const calculating = ref(false)
const calcPercent = ref(0)
let calcTimer = null
let calcStartAt = 0
const sfalucList = ref([])
/** 已计算过的订单键集合：订单号|序号，用于左表行标浅蓝底 */
const calculatedOrderKeys = ref(new Set())
/** 当前左侧选中的订单（计算入参） */
const currentOrder = reactive({ orderNo: '', orderSeq: '', itemNo: '', deliveryDate: '' })

/** 未出货订单明细表（最左侧 /queryUnfinishedOrders） */
const unfinishedList = ref([])
const unfinishedLoading = ref(false)
/** 是否已执行过查询（用于显示记录条数） */
const unfinishedQueried = ref(false)
/** 左表数据来源：order=订单(xmdd_t) / backup=备单(psab_t，未结案且有未交量) */
const orderSource = ref('order')
const unfinishedTableRef = ref(null)
const unfinishedTableHeight = ref(300)
/** 最左侧面板宽度像素值 */
const unfinishedWidth = ref(420)
const draggingUnfinished = ref(false)

/** 表格容器 ref */
const tablesWrapRef = ref(null)

/** 三表折叠：用 v-show 而非 v-if，表格实例始终挂载，保证选中态、高度测量不受影响 */
// 首次进入需求评审：显示左侧未交订单表，中间的 BOM 工单表默认收起
const unfinishedCollapsed = ref(false)
const middleCollapsed = ref(true)
const toggleUnfinished = () => { unfinishedCollapsed.value = !unfinishedCollapsed.value }
const toggleMiddle = () => { middleCollapsed.value = !middleCollapsed.value }

/** 组件卸载时清理拖拽监听，避免内存泄漏 */
onBeforeUnmount(() => {
  stopDragUnfinished()
})

/** 测量表格容器高度，绑定给 el-table 的 height，
 *  这样横向滚动条固定在可视区底部、竖向滚动时也能横向滚动 */
let ro = null
const measureTableHeight = () => {
  // 面板折叠(display:none)时容器 clientHeight 为 0，此时沿用上一次高度，
  // 避免展开瞬间表格塌陷（展开后 ResizeObserver 会再次触发并恢复正确高度）
  const apply = (targetRef, el) => {
    if (!el || !el.parentElement) return
    const parent = el.parentElement
    const bar = parent.querySelector(':scope > .dr-hscroll')
    const h = parent.clientHeight - (bar ? bar.offsetHeight : 0)
    if (h > 0) targetRef.value = h
  }
  apply(tableHeight, tableRef.value?.$el)
  apply(unfinishedTableHeight, unfinishedTableRef.value?.$el)
}

/** 左表与 BOM 表底部常驻横向滚动条，与 el-table 内部滚动双向同步 */
const unfinishedHScrollRef = ref(null)
const bomHScrollRef = ref(null)
const unfinishedHScrollWidth = ref(0)
const bomHScrollWidth = ref(0)
let hscrollRO = null
let hscrollMO = null
let hscrollTimer = 0
const hscrollCleanups = []
const setupHScroll = () => {
  const targets = []
  for (const cfg of [
    { bar: unfinishedHScrollRef.value, width: unfinishedHScrollWidth },
    { bar: bomHScrollRef.value, width: bomHScrollWidth }
  ]) {
    const bar = cfg.bar
    const panel = bar?.parentElement
    if (!bar || !panel) continue
    const getWrap = () => panel.querySelector('.el-table__body-wrapper .el-scrollbar__wrap')
      || panel.querySelector('.el-scrollbar__wrap')
      || panel.querySelector('.el-table__body-wrapper')
    let syncing = false
    const measure = () => {
      const wrap = getWrap()
      cfg.width.value = wrap
        ? Math.max(0, wrap.scrollWidth - wrap.clientWidth + bar.clientWidth)
        : bar.clientWidth
    }
    const onBarScroll = () => {
      if (syncing) return
      const wrap = getWrap()
      if (!wrap) return
      syncing = true
      wrap.scrollLeft = bar.scrollLeft
      requestAnimationFrame(() => { syncing = false })
    }
    const onTableScroll = (e) => {
      if (syncing) return
      const wrap = getWrap()
      if (!wrap || (e.target !== wrap && !wrap.contains(e.target))) return
      syncing = true
      bar.scrollLeft = wrap.scrollLeft
      requestAnimationFrame(() => { syncing = false })
    }
    bar.addEventListener('scroll', onBarScroll, { passive: true })
    panel.addEventListener('scroll', onTableScroll, true)
    measure()
    targets.push({ panel, measure })
    hscrollCleanups.push(() => {
      bar.removeEventListener('scroll', onBarScroll)
      panel.removeEventListener('scroll', onTableScroll, true)
    })
  }
  const scheduleMeasure = () => {
    if (hscrollTimer) return
    hscrollTimer = setTimeout(() => {
      hscrollTimer = 0
      for (const t of targets) t.measure()
    }, 100)
  }
  hscrollRO = new ResizeObserver(scheduleMeasure)
  for (const t of targets) hscrollRO.observe(t.panel)
  hscrollMO = new MutationObserver(scheduleMeasure)
  for (const t of targets) hscrollMO.observe(t.panel, { childList: true, subtree: true })
  hscrollCleanups.push(() => {
    hscrollRO?.disconnect()
    hscrollMO?.disconnect()
    if (hscrollTimer) clearTimeout(hscrollTimer)
    hscrollRO = hscrollMO = null
  })
}

/** 最左侧面板拖拽：调整其宽度（unfinishedWidth） */
const startDragUnfinished = (e) => {
  draggingUnfinished.value = true
  document.body.style.cursor = 'col-resize'
  document.body.style.userSelect = 'none'
  document.addEventListener('mousemove', onDragUnfinished)
  document.addEventListener('mouseup', stopDragUnfinished)
  e.preventDefault()
}
const onDragUnfinished = (e) => {
  if (!draggingUnfinished.value) return
  const wrap = tablesWrapRef.value
  if (!wrap) return
  const rect = wrap.getBoundingClientRect()
  // 下限 0：可一直拖到最左，不做任何宽度限制
  const w = Math.min(Math.max(e.clientX - rect.left, 0), maxUnfinishedWidth())
  unfinishedWidth.value = w
}
const stopDragUnfinished = () => {
  draggingUnfinished.value = false
  document.body.style.cursor = ''
  document.body.style.userSelect = ''
  document.removeEventListener('mousemove', onDragUnfinished)
  document.removeEventListener('mouseup', stopDragUnfinished)
}
/** 最左侧面板宽度允许的最大值：容器剩余空间 */
const maxUnfinishedWidth = () => {
  const wrap = tablesWrapRef.value
  if (!wrap) return unfinishedWidth.value
  return Math.max(0, wrap.clientWidth - 6)
}

/** 左表默认宽度：按所有列宽合计（含边框/纵向滚动条），保证不出现横向滚动 */
const calcUnfinishedFitWidth = () => {
  const root = unfinishedTableRef.value?.$el
  const cols = root?.querySelectorAll('.el-table__header colgroup col') || []
  let sum = 0
  cols.forEach(c => {
    const w = parseFloat(c.getAttribute('width') || c.style.width || '')
    if (!isNaN(w)) sum += w
  })
  return sum > 0 ? Math.ceil(sum) + 16 : 890
}

onMounted(async () => {
  await nextTick()
  measureTableHeight()
  // 首次进入时左表按列宽合计展开
  unfinishedWidth.value = calcUnfinishedFitWidth()
  ro = new ResizeObserver(() => measureTableHeight())
  const leftParent = tableRef.value?.$el?.parentElement
  const unfParent = unfinishedTableRef.value?.$el?.parentElement
  if (leftParent) ro.observe(leftParent)
  if (unfParent) ro.observe(unfParent)
  nextTick(setupHScroll)
  // 右键菜单：点击别处 / 滚动 / Esc 均关闭
  document.addEventListener('click', closeCtxMenu)
  window.addEventListener('scroll', closeCtxMenu, true)
  document.addEventListener('keydown', onEscClose)
  // 载入已计算订单，左表对应行显示浅蓝底
  loadCalculatedOrders()
})
onBeforeUnmount(() => {
  if (ro) ro.disconnect()
  for (const fn of hscrollCleanups) fn()
  hscrollCleanups.length = 0
  if (calcTimer) clearInterval(calcTimer)
  document.removeEventListener('click', closeCtxMenu)
  window.removeEventListener('scroll', closeCtxMenu, true)
  document.removeEventListener('keydown', onEscClose)
})

/** 品号 → UPPH 缓存，避免重复请求 */
const upphCache = {}
/** 按品号调 queryItemBasicInfo 取 UPPH */
const fillUpph = async (rows) => {
  const targets = rows.filter(r => r.itemNo && r.upph === undefined)
  if (targets.length === 0) return
  // 去重：同一品号只查一次
  const itemNos = [...new Set(targets.map(r => r.itemNo))]
  await Promise.all(itemNos.map(async (imae001) => {
    if (upphCache[imae001] !== undefined) return
    try {
      const res = await queryItemBasicInfo(imae001)
      const rec = res.data?.data?.[0] ?? {}
      upphCache[imae001] = rec.UPPH ?? rec.upph ?? ''
    } catch (e) {
      upphCache[imae001] = ''
    }
  }))
  targets.forEach(r => { r.upph = upphCache[r.itemNo] ?? '' })
}

/** 为树节点生成唯一 id,便于 el-table 树形展开 */
const addTreeIds = (nodes) => {
  return (nodes || []).map(node => {
    treeSeq += 1
    return { ...node, id: `tree-${treeSeq}`, children: addTreeIds(node.children) }
  })
}

/** 数值格式化:去除多余小数位与尾随零 */
const formatQty = (row, column, cellValue) => {
  if (cellValue === undefined || cellValue === null || cellValue === '') return ''
  return Number(Number(cellValue).toFixed(6)).toString()
}

/** 状态码 sfaastus → 中文（与车间排程一致：F=已发放 / C=已结案 等） */
const formatStatus = (row, column, cellValue) => {
  if (!cellValue) return ''
  return WORK_ORDER_STATUS_MAP[cellValue] ?? cellValue
}

/** 补货策略 imaf013：1=采购件 / 2=自制件 / 3=委外件 */
const MAKE_TYPE_MAP = { '1': '采购件', '2': '自制件', '3': '委外件' }
const formatMakeType = (row, column, cellValue) => {
  if (!cellValue) return ''
  return MAKE_TYPE_MAP[cellValue] ?? cellValue
}

/** 是否已结案（成本结案 / 已结案）：用于行高亮与日期只读。
 * 兼容后端返回字母代码 M/C 以及已映射过的中文"成本结案"/"已结案"。 */
const CLOSED_STATUS_CODES = new Set(['M', 'C'])
const CLOSED_STATUS_NAMES = new Set(['成本结案', '已结案'])
const isClosed = (row) => {
  const raw = (row?.sfaastus ?? '').toString().trim()
  if (!raw) return false
  if (CLOSED_STATUS_CODES.has(raw)) return true
  if (CLOSED_STATUS_NAMES.has(raw)) return true
  // 也兼容形如"成本结案(已审核)"这种带后缀的情况
  return /^(成本结案|已结案)/.test(raw)
}

/** 日期格式化 YYYY-MM-DD（空则留空） */
const formatDate = (row, column, cellValue) => {
  if (!cellValue) return ''
  const s = String(cellValue).trim()
  // 后端可能是 datetime，截取前 10 位
  return s.length >= 10 ? s.slice(0, 10) : s
}

/** 把后端 datetime（2026-12-25 00:00:00）截取为 YYYY-MM-DD，空值返回空串 */
const toDateStr = (v) => {
  if (!v) return ''
  const s = String(v).trim()
  return s.length >= 10 ? s.slice(0, 10) : s
}

/** 解析 YYYY-MM-DD 为本地 Date */
const parseYMDDate = (s) => {
  if (!s) return null
  const [y, m, d] = String(s).split('-').map(Number)
  if (!y || !m || !d) return null
  return new Date(y, m - 1, d)
}
/** Date → YYYY-MM-DD */
const formatYMDDate = (d) => {
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}
/** 显示列头用 YYYY/M/D（与车间排程示例图一致） */
const formatDateColLabel = (date) => {
  if (!date) return ''
  const [y, m, d] = String(date).split('-')
  return `${parseInt(y, 10)}/${parseInt(m, 10)}/${parseInt(d, 10)}`
}
/** 周几中文（一/二/.../日） */
const weekdayOf = (date) => {
  if (!date) return ''
  const d = parseYMDDate(date)
  if (!d) return ''
  return ['日', '一', '二', '三', '四', '五', '六'][d.getDay()]
}

/** 遍历整棵树（含子节点）收集所有节点 */
const walkBomTree = (rows, cb) => {
  if (!Array.isArray(rows)) return
  for (const r of rows) {
    cb(r)
    if (Array.isArray(r?.children) && r.children.length) walkBomTree(r.children, cb)
  }
}

/** 左侧 BOM 树动态日期列：取整棵树中所有节点的 预计开工~预计完工 的并集 */
const bomDateColumns = computed(() => {
  if (!bomTree.value?.length) return []
  let minDate = ''
  let maxDate = ''
  walkBomTree(bomTree.value, (r) => {
    const start = toDateStr(r?.sfaa019)
    const end = toDateStr(r?.sfaa020)
    if (start && (!minDate || start < minDate)) minDate = start
    if (end && (!maxDate || end > maxDate)) maxDate = end
  })
  if (!minDate || !maxDate) return []
  const cols = []
  const cur = parseYMDDate(minDate)
  const last = parseYMDDate(maxDate)
  while (cur && last && cur.getTime() <= last.getTime()) {
    cols.push(formatYMDDate(cur))
    cur.setDate(cur.getDate() + 1)
  }
  return cols
})

/** 判断某行某日期是否处于该行的预计开工~预计完工区间内（仅含工单节点） */
const isBomInDateRange = (row, date) => {
  if (!row?.sfaadocno) return false
  const start = toDateStr(row.sfaa019)
  const end = toDateStr(row.sfaa020)
  return !!(start && end && date >= start && date <= end)
}

/** 获取某行某天计划数量，未填写时显示 0 */
const getBomDateValue = (row, date) => {
  if (!row.bomDailyPlan) row.bomDailyPlan = {}
  if (row.bomDailyPlan[date] === undefined || row.bomDailyPlan[date] === null || row.bomDailyPlan[date] === '') {
    row.bomDailyPlan[date] = 0
  }
  return row.bomDailyPlan[date]
}

/** 写入某行某天计划数量（输入为数字或数字字符串） */
const setBomDateValue = (row, date, v) => {
  if (!row.bomDailyPlan) row.bomDailyPlan = {}
  const num = Number(v)
  row.bomDailyPlan[date] = isNaN(num) ? 0 : num
}

/** 品号列（BOM 行）：queryOrderBom 返回的 ddkpsj（订单可排数量）<= 0 表示已排完 → 单元格变浅蓝 */
const cellClassForBomDone = ({ row }) => {
  const raw = row?.ddkpsj
  if (raw === null || raw === undefined || raw === '') return ''
  const v = Number(raw)
  return !isNaN(v) && v <= 0 ? 'bom-done-cell' : ''
}

/** 左侧 BOM 表：表格级 cell-class-name
 *  - 第 1 列（品号/树形目录列）ddkpsj <= 0 → bom-done-cell 浅蓝 */
const leftCellClassName = () => ''

/** 递归收集所有树节点 */
const flattenTree = (nodes, out = []) => {
  for (const node of nodes || []) {
    out.push(node)
    if (node.children?.length) flattenTree(node.children, out)
  }
  return out
}

const toggleExpand = () => {
  expandAll.value = !expandAll.value
  nextTick(rebindDrag)
}

/** 中间表数据：树形模式用原始结构，平铺模式把子节点展开成扁平列表 */
const displayData = computed(() => {
  if (treeMode.value) return bomTree.value
  const out = []
  const walk = (list) => {
    list.forEach((n) => {
      const { children, ...rest } = n
      out.push(children && children.length ? rest : n)
      if (children && children.length) walk(children)
    })
  }
  walk(bomTree.value)
  return out
})

/** BOM 明细表默认列定义：与物料计划排程/请购追踪一致，支持排序、拖拽、冻结、隐藏、样式持久化 */
const defaultBomCols = () => [
  { key: 'bom', label: 'BOM 行', width: 200, tpl: 'bom' },
  { key: 'level', label: '层级', width: 35, align: 'center' },
  { key: 'check', label: '选取', width: 20, align: 'center', tpl: 'check' },
  { key: 'rowNo', label: '行号', width: 30, align: 'center', tpl: 'rowNo' },
  { key: 'ooefl003', label: '成本中心名称', width: 100, overflow: true },
  { key: 'imaal003', label: '品名', width: 160, overflow: true },
  { key: 'imaal004', label: '规格', width: 120, overflow: true },
  { key: '订单号', label: '订单号', width: 120 },
  { key: '订单序号', label: '订单序号', width: 65, align: 'center' },
  { key: 'bmba003', label: '品号', width: 95, overflow: true },
  { key: 'bmba009', label: '项序', width: 45, align: 'center' },
  { key: 'BOM用量', label: 'BOM量', width: 60, align: 'right', numeric: true, formatter: formatQty },
  { key: '实际用量', label: '实际量', width: 60, align: 'right', numeric: true, formatter: formatQty },
  { key: '订单需求用量', label: '订单需求量', width: 70, align: 'right', numeric: true, formatter: formatQty },
  { key: 'imaf013', label: '补货策略', width: 80, align: 'center', formatter: formatMakeType },
  { key: 'sfaa068', label: '成本中心', width: 60 },
  { key: 'xmdd011', label: '出货日期', width: 120 },
  { key: 'upph', label: 'UPPH', width: 80, align: 'right', numeric: true },
  { key: 'sfalucseq', label: '计算行号', width: 65, align: 'center' },
  { key: 'leadTime', label: '固定前置时间', width: 100, align: 'right', numeric: true },
  { key: 'sfaluc001', label: '上阶品号', width: 95, overflow: true },
  { key: 'sfaluc006', label: '计算需求日期', width: 110 },
  { key: 'sfaluc012', label: '计算预计开工', width: 110 },
  { key: 'sfaluc013', label: '计算预计完工', width: 110 },
  { key: 'stockQty', label: '预计结存量', width: 110, align: 'right', numeric: true, formatter: formatQty },
  { key: 'sfaluc016', label: '净需求数量', width: 100, align: 'right', numeric: true, formatter: formatQty }
]

const {
  cols: bomCols,
  visibleCols,
  sortState,
  menu: colMenu,
  colVisibility,
  colFixed,
  openMenu: openColMenu,
  closeMenu: closeColMenu,
  applyVisible: applyColVisible,
  setAllVisible: setAllColVisible,
  toggleFixed: toggleColFixed,
  setFixedSide: setColFixedSide,
  onHeaderResize,
  onSortClick,
  sortTitle,
  applySort,
  resetColumns: resetBomColumns,
  rebindDrag
} = useTableColumns({
  tableRef,
  prefix: 'demand_review_bom',
  defaultCols: defaultBomCols
})

const sortedBomData = computed(() => applySort(displayData.value))

/**
 * BOM 行（第一列）自适应列宽：按当前数据里「最宽的行」计算宽度。
 * Element Plus 不会按内容自动伸缩列宽，所以这里用 canvas 测量每行文字像素宽度，
 * 树形模式下再累加「层级缩进 + 展开箭头」，取最大值作为列宽。
 */
let _measureCtx = null
const bomColWidth = computed(() => {
  const list = displayData.value || []
  if (!list.length) return 170
  if (!_measureCtx) {
    _measureCtx = document.createElement('canvas').getContext('2d')
    _measureCtx.font = '13px Arial'   // 与表格正文字号一致
  }
  const INDENT = 16   // el-table 默认每层缩进
  const CARET = 18    // 带子节点的行前的展开箭头宽度
  const PAD = 20      // 单元格内边距
  let max = 0
  // 树形模式下子节点嵌套在 children 里，必须递归遍历所有层级；平铺模式下 list 已是扁平，
  // 递归到 children 为空自然停止，两种模式统一用递归即可。
  const visit = (nodes) => {
    for (const r of (nodes || [])) {
      const no = (r.level === 1 ? r.bmba001 : r.bmba003) || '-'
      let text = no
      if (r.bmba009) text += '/' + r.bmba009
      if (r.bmba010) text += '/' + r.bmba010
      let w = _measureCtx.measureText(text).width
      if (treeMode.value) {
        w += (Math.max(r.level || 1, 1) - 1) * INDENT
        if (r.children && r.children.length) w += CARET
      }
      if (w > max) max = w
      if (r.children && r.children.length) visit(r.children)
    }
  }
  visit(list)
  // 在「最大内容宽度」上 +10 文字余量，再加 PAD 单元格内边距，末位再 +10 应对数据多一位；
  // 下限 100（保证表头两个图标按钮能放下）；取消上限，超长品号也能完整显示
  return Math.max(Math.ceil(max) + 10 + PAD + 10, 100)
})

/** 在“树形目录”与“平铺”之间切换 */
const toggleTreeMode = () => {
  treeMode.value = !treeMode.value
  nextTick(rebindDrag)
}

/** 左侧勾选用：以 row.id 独立记录，不随树形级联 */
const leftCheckedIds = ref(new Set())
/** 把整棵树（含子节点）拍平成数组 */
const flattenBom = (rows, acc = []) => {
  if (!Array.isArray(rows)) return acc
  for (const r of rows) {
    acc.push(r)
    if (Array.isArray(r.children) && r.children.length) flattenBom(r.children, acc)
  }
  return acc
}
/** 行号：按树的展开顺序从 1 依次递增，id -> 行号 */
const bomRowNoMap = computed(() => {
  const map = new Map()
  flattenBom(bomTree.value).forEach((r, i) => map.set(r.id, i + 1))
  return map
})
const rowNoOf = (row) => bomRowNoMap.value.get(row?.id) ?? ''
/** 左侧表头全选：选中/取消所有行（不含级联逻辑） */
const allLeftChecked = computed(() => {
  const all = flattenBom(bomTree.value)
  return all.length > 0 && all.every((r) => leftCheckedIds.value.has(r.id))
})
const someLeftChecked = computed(() => leftCheckedIds.value.size > 0)

const onToggleLeftRow = (row, val) => {
  const s = new Set(leftCheckedIds.value)
  if (val) s.add(row.id)
  else s.delete(row.id)
  leftCheckedIds.value = s
}
const onToggleAllLeft = (val) => {
  const s = new Set()
  if (val) for (const r of flattenBom(bomTree.value)) s.add(r.id)
  leftCheckedIds.value = s
}

/** 最左侧未出货订单表行级 class：wpsl（未排数量）<= 0 → 浅蓝背景 */
const unfinishedRowClassName = ({ row }) => {
  const classes = []
  // 已计算过的订单行：浅蓝底（与 wpsl<=0 同色）
  const key = `${String(row?.xmdddocno ?? '').trim()}|${String(row?.xmddseq ?? '').trim()}`
  if (calculatedOrderKeys.value.has(key)) classes.push('calculated-row')
  const v = Number(row?.wpsl)
  if (row?.wpsl !== '' && row?.wpsl != null && !Number.isNaN(v) && v <= 0) classes.push('wpsl-zero-row')
  return classes.join(' ')
}

/**
 * 右键菜单：在左右明细表任意行上点右键弹出
 */
const ctxMenu = reactive({ visible: false, x: 0, y: 0, row: null })

/** el-table 的 row-contextmenu：(row, column, event) */
const onRowContextMenu = (row, column, event) => {
  event.preventDefault()
  ctxMenu.row = row
  ctxMenu.x = event.clientX
  ctxMenu.y = event.clientY
  ctxMenu.visible = true
}

/** 面板级右键：点到空白区域（非数据行）也弹菜单；数据行由 @row-contextmenu 负责，此处跳过 */
const onTableContextMenu = (event) => {
  // 点到数据行时交给 row-contextmenu 处理，避免重复打开
  if (event.target?.closest?.('.el-table__row')) return
  event.preventDefault()
  ctxMenu.row = null // 空白区无关联行，菜单命令均为面板布局类（不依赖行数据）
  ctxMenu.x = event.clientX
  ctxMenu.y = event.clientY
  ctxMenu.visible = true
}

const closeCtxMenu = () => {
  ctxMenu.visible = false
}

/** Esc 关闭右键菜单 */
const onEscClose = (e) => {
  if (e.key === 'Escape') closeCtxMenu()
}

/* ---- 命令 1：隐藏未出货订单（折叠为侧栏窄条，与工具栏按钮同一套状态） ---- */
const onHideUnfinished = () => {
  unfinishedCollapsed.value = true
  ElMessage.success('已隐藏未出货订单')
}

/* ---- 命令 2：显示未出货订单（按列宽合计展开，中间 BOM 表按比例同步收缩） ---- */
const onShowUnfinished = () => {
  unfinishedWidth.value = calcUnfinishedFitWidth()
  unfinishedCollapsed.value = false
  ElMessage.success('已显示未出货订单')
}

/**
 * 查询未出货订单明细（最左侧明细表）：调 /queryUnfinishedOrders。
 * 仅发送单头中已填写的条件（订单号/订单序号/品号 来自单头已有字段；
 * 交货日期/订单日期上下限、品名、业务员 来自新增的单头条件），空值不传后端。
 */
const loadUnfinishedOrders = async () => {
  unfinishedLoading.value = true
  try {
    // 备单来源：调 /queryBackupOrders（psab_t/psaa_t），返回键名与订单来源对齐（后端已映射）
    if (orderSource.value === 'backup') {
      const backupBody = {
        token: TOKEN,
        psabent: form.enterpriseCode || '60',
        psabsite: form.site || 'NBYL'
      }
      if (form.customerOrderNo) backupBody.psabdocno = form.customerOrderNo   // 备单号
      if (form.orderSeq) backupBody.psabseq = form.orderSeq                   // 备单序号
      if (form.itemNo) backupBody.psab001 = form.itemNo                       // 品号
      if (form.deliveryDateStart) backupBody.psab003_start = form.deliveryDateStart // 订单交期起
      if (form.deliveryDateEnd) backupBody.psab003_end = form.deliveryDateEnd       // 订单交期止
      if (form.productName) backupBody.imaal003 = form.productName            // 品名
      const backupRes = await queryBackupOrders(backupBody)
      const backupList = backupRes.data?.list ?? backupRes.data?.data?.list ?? []
      unfinishedList.value = Array.isArray(backupList) ? backupList : []
      return
    }
    const body = {
      token: TOKEN,
      xmddent: form.enterpriseCode || '60',
      xmddsite: form.site || 'NBYL',
      // 需求评审：左表查已送签订单（xmdastus='W'）；主计划排程仍走默认的已审核 'Y'
      xmdastus: 'W'
    }
    if (form.customerOrderNo) body.xmdddocno = form.customerOrderNo
    if (form.orderSeq) body.xmddseq = form.orderSeq
    if (form.itemNo) body.xmdd001 = form.itemNo
    if (form.deliveryDateStart) body.xmdd011_start = form.deliveryDateStart
    if (form.deliveryDateEnd) body.xmdd011_end = form.deliveryDateEnd
    if (form.orderDateStart) body.xmdadocdt_start = form.orderDateStart
    if (form.orderDateEnd) body.xmdadocdt_end = form.orderDateEnd
    if (form.productName) body.imaal003 = form.productName
    if (form.salesman) body.ooag011 = form.salesman
    if (form.replenishStrategy?.length) body.imaf013 = form.replenishStrategy.join(',')
    const res = await queryUnfinishedOrders(body)
    const list = res.data?.list ?? res.data?.data?.list ?? []
    unfinishedList.value = Array.isArray(list) ? list : []
  } catch (err) {
    ElMessage.error('获取未出货订单失败: ' + (err.response?.data?.message || err.message))
    unfinishedList.value = []
  } finally {
    unfinishedLoading.value = false
    // 查询完成（含失败）后显示记录条数
    unfinishedQueried.value = true
  }
}

/**
 * 查询按钮：仅刷新最左侧未出货订单明细表（/queryUnfinishedOrders）。
 * 中间 BOM 树表由点击最左侧未出货订单行触发（onUnfinishedRowClick）。
 */
const loadBomTree = async () => {
  await Promise.all([loadUnfinishedOrders(), loadCalculatedOrders()])
  // 清空中间表与计算结果，等待用户选择具体订单行
  bomTree.value = []
  sfalucList.value = []
  Object.assign(currentOrder, { orderNo: '', orderSeq: '', itemNo: '', deliveryDate: '' })
}

/**
 * 点击最左侧未出货订单明细行：用该行的 订单号(xmdddocno) + 订单序号(xmddseq)
 * 调 /queryOrderBom，结果填入中间 BOM 树表。
 */
const onUnfinishedRowClick = async (row) => {
  if (!row) return
  const orderNo = row.xmdddocno || ''
  const orderSeq = row.xmddseq || ''
  if (!orderNo) {
    ElMessage.warning('该行缺少订单号，无法查询 BOM')
    return
  }
  // 左表选中一行时，右侧 BOM 工单表自动展开显示
  middleCollapsed.value = false
  Object.assign(currentOrder, {
    orderNo,
    orderSeq,
    itemNo: row.xmdd001 ?? '',
    deliveryDate: row.xmdd011 ?? ''
  })
  await loadBomAndSchedule(orderNo, orderSeq, row.xmdd001 ?? '')
  // 右表关联 sfaluc_t：载入该订单已保存的计算结果（未计算时为空）
  await loadSfaluc()
}

/**
 * 按 订单号(xmdddocno) + 订单序号(xmddseq) 调 /queryOrderBom 载入中间 BOM 树，
 * 再为每行按品号查 /queryItemBasicInfo 补 UPPH。
 * 备单来源（orderSource='backup'）时改传 psabdocno/psabseq/psab001，
 * 后端按备单中的品号从 psab_t 取根节点展开 BOM，工单关联 sfaa022=备单号。
 */
const loadBomAndSchedule = async (orderNo, orderSeq, itemNo = '') => {
  treeLoading.value = true
  try {
    const bomReq = {
      xmdddocno: orderNo,
      xmddseq: orderSeq,
      // 需求评审：BOM 不再限制补货策略，采购件/自制件/委外件全部展开
      x_flag: form.hidePhantom ? 'N' : ''
    }
    if (orderSource.value === 'backup') {
      // 备单来源：根节点改从 psab_t 取，按备单中的品号展开（不传 xmdd* 条件）
      bomReq.xmdddocno = ''
      bomReq.xmddseq = ''
      bomReq.psabdocno = orderNo
      bomReq.psabseq = orderSeq
      if (itemNo) bomReq.psab001 = itemNo
    }
    const res = await fetchBomTree(bomReq)
    const rawTree = res.data?.tree ?? res.data?.data?.tree ?? []
    // 注意：不再复位 treeSeq —— 若复位会让新数据的 row-key(tree-N) 与上次相同，
    // Vue 复用旧 <tr>，el-table 按下标手工添加的 hover-row 灰底残留无法清除（表现为多行发灰）
    bomTree.value = addTreeIds(Array.isArray(rawTree) ? rawTree : [])
    if (bomTree.value.length === 0) {
      ElMessage.info('未查询到 BOM 结构数据')
    }
    // UPPH：按节点品号（level=1 取 bmba001，其余取 bmba003）查 queryItemBasicInfo，
    // 结果直接回填到节点对象的 upph 字段
    const allNodes = flattenTree(bomTree.value)
    for (const n of allNodes) {
      n.itemNo = n.level === 1 ? (n.bmba001 || '') : (n.bmba003 || '')
      // 成本中心 / 成本中心名为空时，用默认成本中心（imae035 / imae035Name）填补
      if (!n.sfaa068 && n.imae035) n.sfaa068 = n.imae035
      if (!n.ooefl003 && n.imae035Name) n.ooefl003 = n.imae035Name
    }
    await fillUpph(allNodes)
  } catch (err) {
    ElMessage.error('获取 BOM 结构失败: ' + (err.response?.data?.message || err.message))
  } finally {
    treeLoading.value = false
  }
}

/**
 * 把 sfaluc_t 计算结果按 订单号+订单序号+上阶品号(sfaluc001)+品号(sfaluc002)
 * 合并到 BOM 树节点上，与 BOM 展开显示在同一张明细表中；
 * 虚拟件上提时降级为 订单号+订单序号+品号 匹配。
 */
const applySfalucToTree = () => {
  const index = new Map()
  const itemIndex = new Map()
  for (const r of (sfalucList.value || [])) {
    const key = [r.sfaluc004, r.sfaluc005, r.sfaluc001, r.sfaluc002].map(v => String(v ?? '').trim()).join('|')
    const itemKey = [r.sfaluc004, r.sfaluc005, r.sfaluc002].map(v => String(v ?? '').trim()).join('|')
    index.set(key, r)
    if (!itemIndex.has(itemKey)) itemIndex.set(itemKey, r)
  }
  const walk = (nodes) => {
    for (const n of nodes || []) {
      const key = [n['订单号'], n['订单序号'], n.bmba001, n.bmba003].map(v => String(v ?? '').trim()).join('|')
      const itemKey = [n['订单号'], n['订单序号'], n.bmba003].map(v => String(v ?? '').trim()).join('|')
      const calc = index.get(key) || itemIndex.get(itemKey)
      n.sfalucseq = calc?.sfalucseq ?? ''
      n.leadTime = calc?.leadTime ?? ''
      n.sfaluc001 = calc?.sfaluc001 || n.bmba001 || ''
      n.sfaluc006 = calc?.sfaluc006 ?? ''
      n.sfaluc012 = calc?.sfaluc012 ?? ''
      n.sfaluc013 = calc?.sfaluc013 ?? ''
      n.sfaluc016 = calc?.sfaluc016 ?? ''
      if (n.children?.length) walk(n.children)
    }
  }
  walk(bomTree.value)
}

/** 查询已计算过的订单号+序号，左表行据此标浅蓝底 */
const loadCalculatedOrders = async () => {
  try {
    const res = await queryCalculatedOrders({
      ent: form.enterpriseCode || '60',
      site: form.site || 'NBYL'
    })
    const list = res.data?.list ?? res.data?.data?.list ?? []
    const keys = new Set()
    for (const r of (Array.isArray(list) ? list : [])) {
      keys.add(`${String(r.docNo ?? '').trim()}|${String(r.seq ?? '').trim()}`)
    }
    calculatedOrderKeys.value = keys
  } catch (err) {
    calculatedOrderKeys.value = new Set()
  }
}

/** 读取该订单已保存的 sfaluc_t 计算结果，并合并到 BOM 明细表 */
const loadSfaluc = async () => {
  if (!currentOrder.orderNo) {
    sfalucList.value = []
    applySfalucToTree()
    return
  }
  try {
    const res = await querySfaluc({
      ent: form.enterpriseCode || '60',
      site: form.site || 'NBYL',
      xmdddocno: currentOrder.orderNo,
      xmddseq: currentOrder.orderSeq
    })
    const list = res.data?.list ?? res.data?.data?.list ?? []
    sfalucList.value = Array.isArray(list) ? list : []
  } catch (err) {
    sfalucList.value = []
    ElMessage.error('获取计算结果失败: ' + (err.response?.data?.message || err.message))
  }
  applySfalucToTree()
}

/** 进度条：后端单次请求无真实百分比，用平滑递增表示进行中，并保证最短展示 900ms */
const startCalcProgress = () => {
  if (calcTimer) clearInterval(calcTimer)
  calcStartAt = Date.now()
  calcPercent.value = 0
  calcTimer = setInterval(() => {
    calcPercent.value = Math.min(90, Math.round(calcPercent.value + Math.random() * 6 + 2))
  }, 120)
}
const finishCalcProgress = async () => {
  if (calcTimer) { clearInterval(calcTimer); calcTimer = null }
  calcPercent.value = 100
  const rest = 900 - (Date.now() - calcStartAt)
  if (rest > 0) await new Promise(resolve => setTimeout(resolve, rest))
  await new Promise(resolve => setTimeout(resolve, 250))
  calculating.value = false
  calcPercent.value = 0
}

/** 计算：与左表同一棵 BOM 自上而下倒推日期/净需求，结果落 sfaluc_t 并回填右表 */
const onCalculate = async () => {
  if (!currentOrder.orderNo) {
    ElMessage.warning('请先选择左侧订单行')
    return
  }
  calculating.value = true
  startCalcProgress()
  try {
    const params = {
      ent: form.enterpriseCode || '60',
      site: form.site || 'NBYL',
      xmdddocno: currentOrder.orderNo,
      xmddseq: currentOrder.orderSeq,
      xmdd001: currentOrder.itemNo,
      x_flag: form.hidePhantom ? 'N' : '',
      deliveryDate: currentOrder.deliveryDate,
      source: orderSource.value
    }
    if (orderSource.value === 'backup') {
      params.psabdocno = currentOrder.orderNo
      params.psabseq = currentOrder.orderSeq
      params.psab001 = currentOrder.itemNo
    }
    const res = await calculateSfaluc(params)
    if (res.data?.success === false) {
      ElMessage.error(res.data?.message || '计算失败')
      return
    }
    const list = res.data?.list ?? res.data?.data?.list ?? []
    sfalucList.value = Array.isArray(list) ? list : []
    applySfalucToTree()
    // 立即把该订单标为已计算，左表对应行变浅蓝
    const key = `${String(currentOrder.orderNo).trim()}|${String(currentOrder.orderSeq).trim()}`
    if (!calculatedOrderKeys.value.has(key)) {
      const keys = new Set(calculatedOrderKeys.value)
      keys.add(key)
      calculatedOrderKeys.value = keys
    }
    const deleted = Number(res.data?.deleted ?? res.data?.data?.deleted ?? 0)
    ElMessage.success(deleted > 0
      ? `已清空上次 ${deleted} 条结果，重新计算完成`
      : '计算完成，结果已写入 sfaluc_t')
  } catch (err) {
    ElMessage.error('计算失败: ' + (err.response?.data?.message || err.message))
  } finally {
    await finishCalcProgress()
  }
}
</script>

<style scoped>
.schedule-page {
  height: 100%;
  padding: 0px;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: #f5f7fa;
}

.basic-card,
.tree-card {
  flex-shrink: 0;
  margin-bottom: 0;
  padding: 0px;
}

.basic-card {
  /* 高度随表头字段自动增长（现已包含未出货订单查询条件） */
  height: auto;
  border: none;
  box-shadow: none;
}

/* 去除卡片内边距，第一行与卡片边框贴紧 */
.basic-card :deep(.el-card__body) {
  padding-top: 0;
  padding-bottom: 0;
}

/* 单身字体 12px */
.tree-card :deep(.el-table) {
  font-size: 12px;
}

.tree-card {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
}

.tree-card :deep(.el-table) {
  flex: none;
}

/* 左右双表并排：左订单 + 右 BOM 树 */
.tables-wrap {
  display: flex;
  flex: 1;
  min-height: 0;
  width: 100%;
}

.tables-wrap .left-panel {
  flex: 1 1 0%;
  min-width: 0;
  overflow: hidden;
  background: #fff;
  display: flex;
  flex-direction: column;
}

/* 最左侧未出货订单明细表面板 */
.tables-wrap .unfinished-panel {
  flex: 0 0 auto;
  min-width: 0;
  overflow: hidden;
  background: #fff;
  display: flex;
  flex-direction: column;
}

/* 左表与 BOM 明细表的底部横向滚动条常显（Element Plus 默认只在 hover/滚动时淡入） */
.tables-wrap :deep(.el-table .el-scrollbar__bar.is-horizontal) {
  opacity: 1 !important;
  bottom: 0;
}
.tables-wrap :deep(.el-table .el-scrollbar__thumb) {
  background-color: #c0c4cc;
}

/* 常驻原生横向滚动条：固定在表底部，与表格内部滚动双向同步 */
.dr-hscroll {
  flex: 0 0 14px;
  height: 14px;
  overflow-x: scroll;
  overflow-y: hidden;
  background: #f5f7fa;
  border-top: 1px solid #dcdfe6;
  box-sizing: border-box;
}
.dr-hscroll-inner {
  height: 1px;
}
.dr-hscroll::-webkit-scrollbar {
  height: 12px;
}
.dr-hscroll::-webkit-scrollbar-track {
  background: #f5f7fa;
}
.dr-hscroll::-webkit-scrollbar-thumb {
  background: #c0c4cc;
  border-radius: 6px;
}
.dr-hscroll::-webkit-scrollbar-thumb:hover {
  background: #909399;
}

/* 约束表格不溢出所在面板，避免遮挡中间的拖拽把手 */
.tables-wrap .left-panel > :deep(.el-table) {
  width: 100% !important;
  max-width: 100% !important;
}

/* 拖拽把手：位于两表之间，拖动调整左表宽度（与车间计划排程同款） */
.tables-wrap .splitter {
  flex: 0 0 6px;
  cursor: col-resize;
  background: transparent;
  transition: background-color 0.2s;
}
.tables-wrap .splitter:hover,
.tables-wrap .splitter:active {
  background: #409eff;
}

/* 折叠态侧栏窄条：26px 竖条，竖排文字 + 箭头，点击展开 */
.tables-wrap .collapsed-strip {
  flex: 0 0 26px;
  width: 26px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  cursor: pointer;
  background: #f5f7fa;
  border: 1px solid #ebeef5;
  color: #909399;
  transition: background-color 0.2s, color 0.2s;
}
.tables-wrap .collapsed-strip:hover {
  background: #ecf5ff;
  color: #409eff;
}
.tables-wrap .collapsed-strip .strip-text {
  writing-mode: vertical-rl;
  font-size: 12px;
  letter-spacing: 2px;
}

/* 让 el-table 自带的横向滚动条始终显示，
   避免竖向滚动到底才看到横向滚动条。
   仅在列宽总和超过容器时生效。 */
.tree-card :deep(.el-table__body-wrapper),
.tree-card :deep(.el-table__inner-wrapper),
.tree-card :deep(.el-scrollbar__wrap) {
  overflow-x: auto;
}

/* 去除卡片内边距，单身表与卡片边框贴紧 */
.tree-card :deep(.el-card__body) {
  padding: 0;
  display: flex;
  flex: 1;
  min-height: 0;
}

/* 明细表（未出货/BOM）表头背景蓝色 */
.tables-wrap :deep(.el-table th.el-table__cell) {
  background-color: #1e90ff !important;
  color: #fff;
}

/* 表单行高 30px：输入框 20px，行间距为 0 */
.basic-form :deep(.el-form-item) {
  margin-bottom: 0;
}

/* 单头字段紧凑：列宽收缩到内容宽度，字段之间零空隙 */
.basic-form :deep(.el-row.tight-row) {
  flex-wrap: wrap;
  margin: 0;
  padding: 0;
}
.basic-form :deep(.el-row.tight-row) > .el-col {
  flex: 0 0 auto;
  width: auto;
  max-width: none;
  margin: 0;
  padding: 0;
}
.basic-form :deep(.el-row.tight-row) .el-form-item {
  margin: 0;
  padding: 0;
  align-items: center;
}
.basic-form :deep(.el-row.tight-row) .el-form-item__label {
  margin: 0;
  padding: 0;
  height: 25px;
  line-height: 25px;
  display: inline-flex;
  align-items: center;
  justify-content: flex-start;
  /* 覆盖 Element 按最长标签统一设的 label-width:auto 内联宽度，
     让每个标签宽度随自身文字收缩，消除标签与文本框之间的空隙 */
  width: auto !important;
  max-width: none !important;
}
.basic-form :deep(.el-row.tight-row) .el-form-item__content {
  margin: 0;
  padding: 0;
  align-items: center;
  line-height: 25px;
}
/* 日期选择器外层容器高度与输入框保持一致，避免标签与文本框上下错位 */
.basic-form :deep(.el-row.tight-row) .el-date-editor {
  height: 25px;
  min-height: 25px;
  line-height: 25px;
}

/* 单头字体 12px */
.basic-form :deep(.el-form-item__label),
.basic-form :deep(.el-input__inner),
.basic-form :deep(.el-input),
.basic-form :deep(.el-date-picker),
.basic-form :deep(.el-date-editor),
.basic-form :deep(.el-select),
.basic-form :deep(.el-select__wrapper),
.basic-form :deep(.el-select-v2),
.basic-form :deep(.el-button) {
  font-size: 12px;
}

/* 日期起止之间的分隔符 */
.range-sep {
  margin: 0 4px;
  color: #909399;
}

/* 文本框 / 选择框 高度 25px */
.basic-form :deep(.el-input__wrapper),
.basic-form :deep(.el-select__wrapper),
.basic-form :deep(.el-select-v2__wrapper),
.basic-form :deep(.el-date-editor.el-input__wrapper) {
  min-height: 25px;
  height: 25px;
  padding-top: 0;
  padding-bottom: 0;
}

/* 表格紧凑：减小单元格内边距 */
.tree-card :deep(.el-table .cell) {
  padding: 0 4px;
}

.tree-card :deep(.el-table th.el-table__cell) {
  padding: 0;
}

/* 标题行高 40px */
.tree-card :deep(.el-table th.el-table__cell > .cell) {
  height: 40px;
  line-height: 40px;
}

/* 左侧 BOM 表动态日期列：表头（日期+周几） */
.schedule-page :deep(.el-table .date-col-header) {
  display: flex;
  flex-direction: column;
  align-items: center;
  line-height: 1.2;
}
.schedule-page :deep(.el-table .date-col-date) {
  font-weight: 600;
}
.schedule-page :deep(.el-table .date-col-week) {
  font-size: 12px;
  color: #fff;
}

/* 左侧 BOM 表动态日期列单元格：蓝色背景文本框 */
.schedule-page :deep(.el-table .bom-date-cell .el-input__wrapper),
.schedule-page :deep(.el-table .bom-date-cell .el-input__inner) {
  background-color: #cfe3ff !important;
  text-align: center;
  font-weight: 600;
  padding: 0 4px;
}
.schedule-page :deep(.el-table .bom-date-cell .el-input__wrapper:hover) {
  box-shadow: 0 0 0 1px #6aa8ff inset;
}

/* 最左侧未出货订单表：wpsl <= 0 的行 → 浅蓝背景 */
.tables-wrap .unfinished-panel :deep(.el-table .wpsl-zero-row > td.el-table__cell) {
  background-color: #cfe3ff !important;
}

/* 已计算过的订单行：浅蓝底（与 wpsl<=0 同色） */
.tables-wrap .unfinished-panel :deep(.el-table .calculated-row > td.el-table__cell) {
  background-color: #cfe3ff !important;
}

/* 中间 BOM 表：关闭 hover 变灰。
 * element-plus 对 hover-row 是按行下标直接改 DOM class（树形表展开/收起或数据刷新后行序变化会残留，
 * 表现为多行浅灰底），且与「只有当前选中行才灰色」的预期不符，故 hover 不再变色，选中态只用 current-row 灰底 */
.tables-wrap .left-panel :deep(.el-table__body tr.hover-row > td.el-table__cell),
.tables-wrap .left-panel :deep(.el-table__body tr:hover > td.el-table__cell) {
  background-color: transparent;
}

/* 单击选中的当前行：灰色背景（优先级高于结案蓝，最后点击的为准） */
.tree-card :deep(.el-table__body tr.current-row > td.el-table__cell),
.tree-card :deep(.el-table .current-row),
.tree-card :deep(.el-table .current-row td) {
  background-color: #e0e0e0 !important;
}

/* BOM 明细表（右表）所有行背景保持透明：覆盖上方 current-row 灰底 */
.tables-wrap .left-panel :deep(.el-table__body tr.current-row > td.el-table__cell),
.tables-wrap .left-panel :deep(.el-table .current-row),
.tables-wrap .left-panel :deep(.el-table .current-row td),
.tables-wrap .left-panel :deep(.el-table__body tr.hover-row > td.el-table__cell),
.tables-wrap .left-panel :deep(.el-table__body tr:hover > td.el-table__cell) {
  background-color: transparent !important;
}
/* fixed 列有独立的表格 DOM，单独覆盖；同时清掉 CSS 变量与 .cell 上的 hover 底色 */
.tables-wrap .left-panel :deep(.el-table) {
  --el-table-row-hover-bg-color: transparent;
}
.tables-wrap .left-panel :deep(.el-table__fixed tr.hover-row > td.el-table__cell),
.tables-wrap .left-panel :deep(.el-table__fixed tr:hover > td.el-table__cell),
.tables-wrap .left-panel :deep(.el-table__fixed-right tr.hover-row > td.el-table__cell),
.tables-wrap .left-panel :deep(.el-table__fixed-right tr:hover > td.el-table__cell),
.tables-wrap .left-panel :deep(.el-table__body tr.hover-row > td.el-table__cell .cell),
.tables-wrap .left-panel :deep(.el-table__body tr:hover > td.el-table__cell .cell),
.tables-wrap .left-panel :deep(.el-table__fixed tr.hover-row > td.el-table__cell .cell),
.tables-wrap .left-panel :deep(.el-table__fixed tr:hover > td.el-table__cell .cell) {
  background-color: transparent !important;
}

/* BOM 行表头：按钮靠左 */
.tree-card :deep(.el-table th.el-table__cell > .cell > .el-button) {
  vertical-align: middle;
}

.tree-card :deep(.el-table td.el-table__cell) {
  padding: 2px 0;
}

.tree-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

/* 所有表头文字居中（单元格数据的对齐方式保持不变） */
.tree-card :deep(.el-table th.el-table__cell > .cell) {
  text-align: center;
}

.item-no {
  font-weight: 600;
}

.item-sep {
  color: #c0c4cc;
  margin: 0 6px;
}

.item-name {
  color: #303133;
}

.item-seq {
  color: #606266;
}

.item-unit {
  color: #67c23a;
  font-weight: 500;
}

/* 动态表头：排序图标 + 右键列设置入口（与物料计划排程一致） */
.schedule-page :deep(.el-table th.el-table__cell .cell) {
  display: flex;
  align-items: center;
  justify-content: center;
}
.schedule-page :deep(.col-th) {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  line-height: 1;
  max-width: 100%;
}
.schedule-page :deep(.col-th-label) {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.schedule-page :deep(.col-sort) {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
  cursor: pointer;
  color: rgba(255, 255, 255, 0.7);
  font-size: 12px;
  line-height: 1;
  user-select: none;
}
.schedule-page :deep(.col-sort:hover),
.schedule-page :deep(.col-sort.is-active),
.schedule-page :deep(.col-sort.is-asc),
.schedule-page :deep(.col-sort.is-desc) {
  color: #fff;
  font-weight: 700;
}

.card-title {
  font-weight: 600;
  font-size: 16px;
}

.basic-form {
  padding-right: 16px;
}

/* 计算进度遮罩 */
.calc-progress-mask {
  position: fixed;
  inset: 0;
  z-index: 3000;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(0, 0, 0, 0.35);
}
.calc-progress-card {
  width: 360px;
  padding: 22px 24px 18px;
  background: #fff;
  border-radius: 6px;
  box-shadow: 0 8px 30px rgba(0, 0, 0, 0.2);
}
.calc-progress-title {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 16px;
}
.calc-progress-tip {
  font-size: 12px;
  color: #909399;
  margin-top: 12px;
  text-align: center;
}

.form-btn-row {
  display: grid;
  grid-template-columns: 1fr auto 1fr;
  align-items: center;
}

/* 操作按钮成组并居中 */
.form-btn-row .op-btns {
  grid-column: 2;
  display: inline-flex;
  align-items: center;
  justify-self: center;
}

/* 查询结果条数 */
.form-btn-row .result-count {
  margin-left: 8px;
  font-size: 12px;
  color: #606266;
  white-space: nowrap;
}

/* 必填项粉色背景 */
.required-field :deep(.el-input__wrapper) {
  background-color: #ffc0cb;
  box-shadow: 0 0 0 1px #ff69b4 inset;
}

/* 右键菜单 */
.ctx-menu {
  position: fixed;
  z-index: 3000;
  min-width: 170px;
  background: #fff;
  border: 1px solid #e4e7ed;
  border-radius: 4px;
  box-shadow: 0 2px 12px 0 rgba(0, 0, 0, 0.12);
  padding: 4px 0;
  font-size: 12px;
}

.ctx-menu-item {
  padding: 7px 16px;
  cursor: pointer;
  white-space: nowrap;
  color: #303133;
}

.ctx-menu-item:hover {
  background: #ecf5ff;
  color: #409eff;
}

/* BOM 行列头单元格：按钮水平 + 垂直居中（表头行被其它列撑高时仍居中） */
:deep(.bom-head-cell) {
  vertical-align: middle;
}

:deep(.bom-head-cell .cell) {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 32px;
}
</style>

<!-- 补货策略等下拉框弹出层会被 teleport 到 body，scoped 样式无法命中，需全局规则 -->
<style>
.el-select-dropdown__item {
  font-size: 12px;
}
</style>
