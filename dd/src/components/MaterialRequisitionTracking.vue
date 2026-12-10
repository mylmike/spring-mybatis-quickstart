<template>
  <div class="mrt-page">
    <!-- 单头查询条件：默认折叠，需要时展开；收起时显示当前生效的条件摘要 -->
    <div class="mrt-query-bar" :class="{ 'is-open': queryExpanded }">
      <span class="mrt-query-bar-title">查询条件</span>
      <span class="mrt-query-bar-summary" :title="activeConds.join('；')">
        <template v-if="activeConds.length">已设置 {{ activeConds.length }} 项：{{ activeConds.slice(0, 3).join('、') }}{{ activeConds.length > 3 ? '…' : '' }}</template>
        <template v-else>默认条件</template>
      </span>
      <el-button link type="primary" size="small" @click="queryExpanded = !queryExpanded">
        {{ queryExpanded ? '收起' : '展开' }}<span class="mrt-caret" :class="{ 'is-open': queryExpanded }">▾</span>
      </el-button>
    </div>
    <el-form v-show="queryExpanded" :inline="true" size="small" class="mrt-query" :class="{ 'is-open': queryExpanded }" @submit.prevent>
      <el-form-item label="料号">
        <el-input v-model="form.itemNo" placeholder="物料料号(模糊)" clearable style="width:120px" />
      </el-form-item>
      <el-form-item label="品名">
        <el-input v-model="form.itemName" placeholder="品名(模糊)" clearable style="width:120px" />
      </el-form-item>
      <el-form-item label="规格">
        <el-input v-model="form.spec" placeholder="规格(模糊)" clearable style="width:110px" />
      </el-form-item>
      <el-form-item label="采购单号">
        <el-input v-model="form.poNo" placeholder="采购单号" clearable style="width:140px" />
      </el-form-item>
      <el-form-item label="采购员">
        <el-input v-model="form.buyerName" placeholder="采购员" clearable style="width:90px" />
      </el-form-item>
      <el-form-item label="供应商编码">
        <el-input v-model="form.supplierCode" placeholder="供应商编码" clearable style="width:110px" />
      </el-form-item>
      <el-form-item label="供应商名称">
        <el-input v-model="form.supplierName" placeholder="供应商名称(模糊)" clearable style="width:130px" />
      </el-form-item>
      <el-form-item label="采购日期">
        <el-date-picker v-model="form.purchaseDateStart" type="date" value-format="YYYY-MM-DD" placeholder="起" style="width:110px" />
        <span class="mrt-date-sep">~</span>
        <el-date-picker v-model="form.purchaseDateEnd" type="date" value-format="YYYY-MM-DD" placeholder="止" style="width:110px" />
      </el-form-item>
      <el-form-item label="请购单号">
        <el-input v-model="form.reqNo" placeholder="请购单号" clearable style="width:150px" />
      </el-form-item>
      <el-form-item label="请购日期">
        <el-date-picker v-model="form.reqDateStart" type="date" value-format="YYYY-MM-DD" placeholder="起" style="width:110px" />
        <span class="mrt-date-sep">~</span>
        <el-date-picker v-model="form.reqDateEnd" type="date" value-format="YYYY-MM-DD" placeholder="止" style="width:110px" />
      </el-form-item>
      <el-form-item label="需求日期">
        <el-date-picker v-model="form.needDateStart" type="date" value-format="YYYY-MM-DD" placeholder="起" style="width:110px" />
        <span class="mrt-date-sep">~</span>
        <el-date-picker v-model="form.needDateEnd" type="date" value-format="YYYY-MM-DD" placeholder="止" style="width:110px" />
      </el-form-item>
      <el-form-item label="来源单号">
        <el-input v-model="form.sourceNo" placeholder="来源单号" clearable style="width:140px" />
      </el-form-item>
      <el-form-item label="预警天数">
        <el-input-number v-model="form.warningDays" :min="0" :max="365" controls-position="right" style="width:90px" />
      </el-form-item>
      <el-form-item label="最多返回记录条数">
        <el-input-number v-model="form.rowLimit" :min="1" :max="10000" :step="100" controls-position="right" style="width:110px" />
      </el-form-item>
      <el-form-item label="未交筛选">
        <el-checkbox v-model="form.onlyOpenQty" size="small">只看未交数量&gt;0</el-checkbox>
        <el-checkbox v-model="form.excludeClosed" size="small">不看已结案请购单</el-checkbox>
        <el-checkbox v-model="form.excludeNotTransferred" size="small">不看未转采购的请购单(部分转采的会显示)</el-checkbox>
      </el-form-item>
    </el-form>

    <!-- 操作按钮（同一行，居中） -->
    <div class="mrt-tip-row">
      <span class="mrt-btns">
        <el-button type="primary" size="small" :loading="loading" @click="onQuery">查询</el-button>
        <el-button size="small" @click="onReset">重置</el-button>
        <el-button type="success" size="small" :disabled="!tableData.length" @click="onExport">导出Excel</el-button>
        <el-button size="small" @click="onResetCols" title="恢复默认列顺序">重置列顺序</el-button>
        <reply-save-button :state="replyState" :loading="replySaveLoading" @save="onSaveReplies" />
        <el-button type="warning" size="small" :loading="importing" @click="onImportExcel">导入Excel更新备注</el-button>
        <el-button type="info" size="small" @click="onDownloadTemplate">导入模板下载</el-button>
        <input ref="fileInputRef" type="file" accept=".xlsx,.xls" style="display:none" @change="onFileChange" />
        <el-button v-if="hasActiveFilter" size="small" type="warning" plain @click="clearAllFilters">清除筛选{{ filterCount > 1 ? '(' + filterCount + ')' : '' }}</el-button>
      </span>
      <!-- 前端分页：与操作按钮同一行，跟在按钮后面 -->
      <div class="mrt-pager">
        <el-pagination
          v-model:current-page="page.no"
          v-model:page-size="page.size"
          :page-sizes="[100, 200, 500, 1000]"
          :total="tableData.length"
          layout="total, sizes, prev, pager, next, jumper"
          background
          small
        />
      </div>
    </div>
    <!-- 查询进度：后端单次请求无真实百分比，用平滑递增表示进行中 -->
    <div v-if="querying" class="mrt-query-progress-mask">
      <div class="mrt-query-progress-card">
        <div class="mrt-query-progress-title">正在查询物料请购追踪…</div>
        <el-progress :percentage="queryPercent" :stroke-width="12" :format="() => queryPercent + '%'" />
        <div class="mrt-query-progress-tip">查询请购明细与委外工单、计算交期状态，请稍候</div>
      </div>
    </div>
    <!-- 明细表 -->
    <div class="mrt-table-wrap">
      <el-table
        ref="mainTable"
        :data="pagedData"
        border
        stripe
        size="small"
        height="100%"
        show-summary
        :summary-method="getMainSummary"
        @header-dragend="onMainColResize"
        v-loading="loading"
        scrollbar-always-on
        highlight-current-row
        @row-click="onRowClick"
      >
        <el-table-column
          v-for="col in visibleMainCols"
          :key="col.key"
          :type="col.type"
          :index="mainIndexMethod"
          :prop="col.key"
          :label="col.label"
          :width="col.width"
          :align="col.align || 'left'"
          :fixed="col.fixed"
          :formatter="col.formatter"
          :cell-style="col.cellStyle"
          :show-overflow-tooltip="col.showOverflow"
        >
          <template #header>
            <!-- 2026-12-01 与主计划表对齐：表头只保留右下角一个蓝色三角，点开后同时提供排序和值勾选筛选 -->
            <span class="hdr-inner" @contextmenu.prevent="openColMenu">
              <span class="hdr-label">
                <!-- 同时保留 mrt-th-label 供原有列头拖拽识别；data-colkey 避免同名列串列 -->
                <span class="hdr-label-text mrt-th-label" :data-colkey="col.key">{{ col.label }}</span>
              </span>
              <el-popover v-if="col.type !== 'index'" placement="bottom" :width="250" trigger="click" popper-class="hdr-auto-pop">
                <template #reference>
                  <span
                    class="hdr-auto"
                    :class="{ 'is-active': hasFilterVal(filters[col.key]) || sortState.prop === col.key }"
                    title="排序和筛选"
                  >▾</span>
                </template>
                <div class="hdr-auto-body">
                  <div class="hdr-auto-actions">
                    <el-button link size="small" @click="setSort(col.key, 'asc')">↑ 升序</el-button>
                    <el-button link size="small" @click="setSort(col.key, 'desc')">↓ 降序</el-button>
                    <el-button link size="small" @click="setSort(col.key, '')">取消排序</el-button>
                  </div>
                  <div class="hdr-auto-sep"></div>
                  <div class="hdr-auto-sub">按此列值筛选（可多选）</div>
                  <el-input v-model="hdrValueSearch[col.key]" size="small" clearable placeholder="搜索值" />
                  <div class="hdr-auto-checks">
                    <el-checkbox
                      :model-value="(distinctValues(col.key).filter(v => v.includes(hdrValueSearch[col.key] || '')).length > 0) && distinctValues(col.key).filter(v => v.includes(hdrValueSearch[col.key] || '')).every(v => (filters[col.key].vals || []).includes(v))"
                      @change="v => setAllValues(col.key, distinctValues(col.key).filter(x => x.includes(hdrValueSearch[col.key] || '')), v)"
                    >全选</el-checkbox>
                    <el-checkbox
                      v-for="v in distinctValues(col.key).filter(v => v.includes(hdrValueSearch[col.key] || ''))"
                      :key="v"
                      :model-value="(filters[col.key].vals || []).includes(v)"
                      @change="c => toggleValue(col.key, v, c)"
                    >{{ v }}</el-checkbox>
                  </div>
                  <div class="hdr-auto-foot"><el-button size="small" @click="clearFilter(col.key)">清除筛选</el-button></div>
                </div>
              </el-popover>
            </span>
          </template>
          <template v-if="col.slot === 'reqDate'" #default="{ row }">
            <el-tooltip
              :disabled="!Number(row['需求变更次数'])"
              placement="top"
              :content="'需求变更 ' + row['需求变更次数'] + ' 次；最后变更：' + (row['最后变更需求时间'] || '-')"
            >
              <span style="display:block;width:100%">{{ row['需求日期'] }}</span>
            </el-tooltip>
          </template>
          <template v-else-if="col.slot === 'status'" #default="{ row }">
            <el-tag :type="statusTagType(row.状态)" size="small" effect="dark">{{ row.状态 || '-' }}</el-tag>
          </template>
          <template v-else-if="col.editable" #default="{ row, $index }">
            <!-- 只在点击的行渲染输入框，其余行是纯文本，降低千行表格的组件开销。
                 编辑态用行下标 $index 标记（不能用 row 引用比较：el-table 传入的是响应式代理，
                 与 pagedData 里的原始对象不相等，会导致方向键导航 indexOf 失败）。 -->
            <el-input
              v-if="editingIdx === $index"
              :ref="setReplyInputRef"
              v-model="row[col.key]"
              class="mrt-cell-edit"
              size="small"
              @input="recalcReplyDirty"
              @keyup.enter="exitEditReply"
              @keydown.esc="exitEditReply"
              @keydown.up.prevent="moveEdit($index, -1)"
              @keydown.down.prevent="moveEdit($index, 1)"
            />
            <div
              v-else
              class="mrt-reply-view"
              :class="{ 'is-empty': !row[col.key] }"
              title="点击编辑备注"
              @mousedown.prevent="startEdit($index)"
            >{{ row[col.key] || '点击填写' }}</div>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 可拖动分隔条：调整主表/子表高度（子表有记录时才显示） -->
    <div v-show="showSub" class="mrt-splitter" title="拖动调整表格高度" @mousedown="onSplitterDown"></div>

    <!-- 右键列头弹出的「字段显示/隐藏」菜单 -->
    <div
      v-if="colMenu.show"
      ref="menuRef"
      class="mrt-colmenu"
      :style="{ left: colMenu.x + 'px', top: colMenu.y + 'px' }"
    >
      <div class="mrt-colmenu-head">
        <span>显示列（取消勾选即隐藏）</span>
        <span class="mrt-colmenu-ops">
          <el-button link size="small" type="primary" @click="setAllCol(true)">全选</el-button>
          <el-button link size="small" type="primary" @click="setAllCol(false)">全不选</el-button>
        </span>
      </div>
      <div class="mrt-colmenu-body">
        <div v-for="c in colMenuList" :key="c.key" class="mrt-colmenu-item">
          <el-checkbox
            v-model="colVisibility[c.key]"
            @change="(v) => applyColVisible(c.key, v)"
          >{{ c.label }}</el-checkbox>
          <span class="mrt-colmenu-fixed">
            <el-checkbox
              :model-value="!!colFixed[c.key]"
              title="冻结该列（默认左侧；勾选后可选择左/右）"
              @change="(v) => toggleColFixed(c.key, v)"
            >冻结</el-checkbox>
            <el-radio-group
              v-if="colFixed[c.key]"
              :model-value="colFixed[c.key]"
              size="small"
              @change="(v) => setColFixedSide(c.key, v)"
            >
              <el-radio-button label="left">左</el-radio-button>
              <el-radio-button label="right">右</el-radio-button>
            </el-radio-group>
          </span>
        </div>
      </div>
      <div class="mrt-colmenu-foot">
        <el-button size="small" @click="colMenu.show = false">关闭</el-button>
      </div>
    </div>

    <!-- 记录数/耗时始终显示；子表标题与导出按钮仅在子表展开时显示 -->
    <div class="mrt-sub-head">
      <span v-if="showSub" class="mrt-sub-title">收货 / 检验明细（点击上方明细行查看）</span>
      <span class="mrt-tip-info" v-if="total > 0 || displayData.length">
        <template v-if="hasActiveFilter">显示 {{ displayData.length }} / 共 {{ total }} 条（列头筛选生效）</template>
        <template v-else>共 {{ total }} 条</template>
        <span class="mrt-sep">·</span>
        <span>查询耗时 {{ queryDuration.toFixed(2) }} 秒</span>
        <!-- 临时性能打点：定位完成后删除此行即可 -->
        <span v-if="perfMarks" class="mrt-perf">
          打点 接口 {{ perfMarks.api }}ms / 赋值 {{ perfMarks.assign }}ms / 渲染 {{ perfMarks.render }}ms / 子表 {{ perfMarks.sub }}ms / 就绪 {{ perfMarks.subReady }}ms
        </span>
        <span class="mrt-warn" v-if="truncated">（已达上限，结果已截断，请追加筛选条件缩小范围）</span>
      </span>
      <el-button v-if="showSub" type="success" size="small" @click="onExportSub">导出子表Excel</el-button>
    </div>
    <div v-show="showSub" class="mrt-sub-wrap" :style="{ height: subHeight + 'px' }">
      <el-table
        ref="subTable"
        :data="subData"
        border
        stripe
        size="small"
        height="100%"
        show-summary
        :summary-method="getSubSummary"
        v-loading="subLoading"
        scrollbar-always-on
        @header-dragend="onSubColResize"
      >
        <el-table-column type="index" label="#" width="50" align="center" />
        <el-table-column
          v-for="col in subCols"
          :key="col.key"
          :prop="col.key"
          :label="col.label"
          :width="col.width"
          :align="col.align || 'left'"
          :show-overflow-tooltip="col.showOverflow"
        >
          <template #header>
            <span class="mrt-th-inner">
              <span class="mrt-th-label">{{ col.label }}</span>
            </span>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<script setup>
import { reactive, ref, shallowRef, computed, watch, onMounted, onBeforeUnmount, nextTick } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { queryMaterialRequisitionTracking, queryRequisitionReceiveDetail, updateRequisitionReply, importRequisitionReply, WORK_ORDER_STATUS_MAP } from '../api/pendingOrders.js'
import ReplySaveButton from './ReplySaveButton.vue'

const form = reactive({
  reqNo: '', itemNo: '', poNo: '', buyerName: '', supplierCode: '',
  supplierName: '', itemName: '', spec: '', purchaseDateStart: '', purchaseDateEnd: '',
  reqDateStart: '', reqDateEnd: '', needDateStart: '', needDateEnd: '', sourceNo: '', warningDays: 7, rowLimit: 5000,
  onlyOpenQty: true, excludeClosed: true, excludeNotTransferred: true
})
// 查询条件默认折叠：收起时顶部条显示当前生效的条件摘要，避免用户看不见筛选状态
const queryExpanded = ref(false)
const COND_LABELS = [
  ['itemNo', '料号'], ['itemName', '品名'], ['spec', '规格'], ['poNo', '采购单号'],
  ['buyerName', '采购员'], ['supplierCode', '供应商编码'], ['supplierName', '供应商名称'],
  ['reqNo', '请购单号'], ['sourceNo', '来源单号'],
  ['purchaseDateStart', '采购日期起'], ['purchaseDateEnd', '采购日期止'],
  ['reqDateStart', '请购日期起'], ['reqDateEnd', '请购日期止'],
  ['needDateStart', '需求日期起'], ['needDateEnd', '需求日期止']
]
const activeConds = computed(() => COND_LABELS
  .filter(([k]) => String(form[k] ?? '').trim() !== '')
  .map(([k, label]) => label + ':' + String(form[k]).trim()))
const loading = ref(false)
const queryDuration = ref(0)
// 查询进度条：单次请求无真实百分比，平滑递增表示进行中，并保证最短展示时间避免闪烁
const querying = ref(false)
const queryPercent = ref(0)
let queryTimer = null
let queryStartAt = 0
// 临时性能打点：分段记录 接口 / 赋值 / 渲染 / 子表就绪（定位完成后可整体移除）
const perfMarks = ref(null)
let perfSeq = 0
const setPerf = (seq, k, v) => {
  if (seq === perfSeq && perfMarks.value) perfMarks.value = { ...perfMarks.value, [k]: Math.round(v) }
}
let perfT0 = 0
let perfAutoSub = 0
const openSplitFlag = new URLSearchParams(location.search).get('openSplit') === 'on' ? 'on' : ''
// 大列表用 shallowRef：只跟踪数组引用变化，避免把 500×30 个字段全部变成响应式代理
const tableData = shallowRef([])
const total = ref(0)
const truncated = ref(false)
const subData = shallowRef([])
const subLoading = ref(false)
const selectedRow = ref(null)
// 子表默认隐藏：主表选中某行且该行确实有子表记录时才展开，避免空表占位
const showSub = computed(() => !!selectedRow.value && subData.value.length > 0)
const mainTable = ref(null)
const subTable = ref(null)

// 右键列头 → 字段显隐菜单（默认全选；取消勾选则隐藏该列；状态持久化）
const menuRef = ref(null)
const colMenu = reactive({ show: false, x: 0, y: 0 })
const colVisibility = reactive({}) // key -> bool（勾选=显示）
const colMenuList = computed(() => mainCols.value.filter(c => c.type !== 'index'))
function openColMenu(e) {
  e.preventDefault()
  mainCols.value.forEach(c => { colVisibility[c.key] = c.visible !== false })
  colMenu.x = e.clientX
  colMenu.y = e.clientY
  colMenu.show = true
}
function applyColVisible(key, val) {
  const col = mainCols.value.find(c => c.key === key)
  if (col) col.visible = val
  saveVisibility(mainCols, mainVisKey)
  rebindDrag()
}
function setAllCol(val) {
  mainCols.value.forEach(c => {
    if (c.type !== 'index') { colVisibility[c.key] = val; c.visible = val }
  })
  saveVisibility(mainCols, mainVisKey)
  rebindDrag()
}
// 列冻结：colFixed[key] = 'left' | 'right'（勾选冻结默认左侧；可切换左/右）；状态持久化
const colFixed = reactive({})
const mainFixedKey = 'mrt_main_col_fixed'
function loadFixed(colsRef, storageKey) {
  const user = currentUser()
  const raw = localStorage.getItem(`${storageKey}_${user}`)
  if (!raw) return
  try {
    const obj = JSON.parse(raw)
    colsRef.value.forEach(c => {
      if (c.type === 'index') return
      if (obj[c.key] === 'left' || obj[c.key] === 'right') {
        colFixed[c.key] = obj[c.key]
        c.fixed = obj[c.key]
      }
    })
  } catch (e) { /* ignore */ }
}
function saveFixed() {
  const user = currentUser()
  const obj = {}
  mainCols.value.forEach(c => { if (colFixed[c.key]) obj[c.key] = colFixed[c.key] })
  localStorage.setItem(`${mainFixedKey}_${user}`, JSON.stringify(obj))
}
const toggleColFixed = (key, val) => {
  if (val) colFixed[key] = 'left' // 勾选冻结默认冻结在左
  else delete colFixed[key]
  const col = mainCols.value.find(c => c.key === key)
  if (col) col.fixed = colFixed[key]
  saveFixed()
  rebindDrag()
}
const setColFixedSide = (key, side) => {
  colFixed[key] = side
  const col = mainCols.value.find(c => c.key === key)
  if (col) col.fixed = side
  saveFixed()
  rebindDrag()
}
function onDocMouseDown(e) {
  if (colMenu.show && menuRef.value && !menuRef.value.contains(e.target)) colMenu.show = false
  // 点击备注编辑区以外才退出编辑态（不监听 blur，避免浏览器默认焦点动作误触发）
  if (editingIdx.value >= 0 && !e.target?.closest?.('.mrt-cell-edit, .mrt-reply-view')) exitEditReply()
}

// 2026-12-01 主表列头筛选改为与主计划表一致的 Excel 式值勾选：
// 表头只露出一个三角，展开后提供排序按钮 + 该列去重值勾选（单选/多选均可），列内 OR、跨列 AND。
// 供应商名称也走同一套值勾选，候选值就是该列在当前主表数据中的去重结果，不再单独维护 el-select。
const DATE_COLS = new Set(['审核日期', '采购日期', '需求日期', '最后变更需求时间', '最后一次收货日期'])
const isDateCol = (col) => !!col && (col.date === true || DATE_COLS.has(col.key))
const filters = reactive({})
const isNumCol = (col) => col.numeric === true || col.align === 'right'
const hdrValueSearch = reactive({}) // 每个列头的「搜索值」输入框独立保存
// 一次性从全量 tableData 建去重值缓存：避免每个复选框渲染都重复扫描千行数据；
// 源数据用 tableData 而非 displayData，勾选过程中候选列表保持稳定，不会选一项后其余选项消失。
const distinctValueMap = computed(() => {
  const map = {}
  mainCols.value.forEach(c => {
    if (c.type === 'index') return
    const set = new Set()
    tableData.value.forEach(row => {
      const v = row?.[c.key]
      if (v == null || v === '') return
      // 日期列可能带时分秒，候选值统一截取到日，筛选时按同样口径比较
      set.add(isDateCol(c) ? String(v).slice(0, 10) : String(v))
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
  f.val = '' // 值勾选与旧文本筛选互斥：勾选模式优先，避免两种条件叠加把数据全滤掉
}
const setAllValues = (key, values, checked) => { values.forEach(v => toggleValue(key, v, checked)) }
// 有勾选值就视为筛选生效；否则兼容旧的字符串/数值筛选状态
const hasFilterVal = (f) => {
  if (!f) return false
  if ((f.vals || []).length > 0) return true
  return f.val != null && String(f.val).trim() !== ''
}
// 筛选防抖：勾选值变化后 200ms 才重算过滤，避免连续勾选时反复重渲染整表
const filterSnap = shallowRef({})
let filterTimer = null
const syncFilterSnap = () => {
  const snap = {}
  // vals 必须复制一份：否则快照和 filters 共用同一个数组引用，清除筛选时快照会被就地改掉
  Object.keys(filters).forEach(k => {
    snap[k] = { op: filters[k].op, val: filters[k].val, vals: [...(filters[k].vals || [])] }
  })
  filterSnap.value = snap
}
watch(filters, () => {
  if (filterTimer) clearTimeout(filterTimer)
  filterTimer = setTimeout(syncFilterSnap, 200)
}, { deep: true })

const displayData = computed(() => {
  const snap = filterSnap.value
  const active = mainCols.value.filter(c => hasFilterVal(snap[c.key]))
  if (!active.length) return tableData.value
  return tableData.value.filter(row => active.every(c => {
    const f = snap[c.key]
    // Excel 式值勾选优先：勾选了若干值 → 只保留这些值；日期列按截断到日的口径比较
    if ((f.vals || []).length) {
      const v = row[c.key]
      return f.vals.includes(isDateCol(c) ? String(v ?? '').slice(0, 10) : String(v ?? ''))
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
const filterCount = computed(() => mainCols.value.filter(c => hasFilterVal(filters[c.key])).length)
const hasActiveFilter = computed(() => filterCount.value > 0)
// 仅渲染可见列（visible !== false 即视为显示）；index 固定列始终显示
const visibleMainCols = computed(() => mainCols.value.filter(c => c.visible !== false))
const clearFilterValue = (f) => { if (f) { f.val = ''; f.vals = [] } }
const clearFilter = (key) => { clearFilterValue(filters[key]); syncFilterSnap() }
const clearAllFilters = () => { Object.keys(filters).forEach(k => clearFilterValue(filters[k])); syncFilterSnap() }

// 主表列头排序：三角菜单里的显式按钮调用 setSort；排序状态仍驱动 sortedData（空值恒置末尾）
const sortState = ref({ prop: '', order: '' }) // order: '' | 'asc' | 'desc'
const setSort = (key, order) => { sortState.value = { prop: key, order: order || '' } }
const sortedData = computed(() => {
  const { prop, order } = sortState.value
  if (!prop || !order) return displayData.value
  const col = mainCols.value.find(c => c.key === prop)
  const numeric = col ? isNumCol(col) : false
  const dir = order === 'asc' ? 1 : -1
  return [...displayData.value].sort((a, b) => {
    const va = a[prop], vb = b[prop]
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
    return String(va).localeCompare(String(vb), 'zh') * dir
  })
})
// 前端分页：全量数据已取回，按页切片渲染，避免千行 el-input 的渲染/重排卡顿。
// 合计行仍基于全量(sortedData)，编辑/保存也遍历全量，翻页不丢未保存的修改。
const page = reactive({ no: 1, size: 100 })
const pagedData = computed(() => {
  const src = sortedData.value
  const start = (page.no - 1) * page.size
  return src.slice(start, start + page.size)
})
const mainIndexMethod = (i) => (page.no - 1) * page.size + i + 1
// 分页/编辑态的 watch 定义在文件后部（所有响应式依赖初始化之后），见下方说明
// 主表底部合计行：对所有数字列（右对齐列）求和，统计当前显示（筛选+排序后）的行
const getMainSummary = ({ columns }) => {
  const rows = sortedData.value
  return columns.map((column, i) => {
    const key = column.property
    const col = key ? mainCols.value.find(c => c.key === key) : null
    if (!col) return i === 0 ? '合计' : ''
    if (col.type === 'index') return '合计'
    // 序号类列（noSum）不参与合计
    if (!isNumCol(col) || col.noSum) return ''
    let s = 0
    rows.forEach(r => {
      const v = Number(r[key])
      if (r[key] !== '' && r[key] != null && !Number.isNaN(v)) s += v
    })
    return Math.round(s * 100) / 100
  })
}

// 子表（收货/检验明细）底部合计行：对所有数字列求和，统计当前显示的行
const getSubSummary = ({ columns }) => {
  const rows = subData.value
  return columns.map((column, i) => {
    if (i === 0) return '合计' // 序号列承载“合计”标签
    const key = column.property
    const col = key ? subCols.value.find(c => c.key === key) : null
    if (!col) return ''
    if (col.type === 'index') return '合计'
    // 序号类列（noSum）不参与合计
    if (!isNumCol(col) || col.noSum) return ''
    let s = 0
    rows.forEach(r => {
      const v = Number(r[key])
      if (r[key] !== '' && r[key] != null && !Number.isNaN(v)) s += v
    })
    return Math.round(s * 100) / 100
  })
}

// 采购员筛选默认当前登录用户中文名（登录时写入 localStorage.deptInfo.userName）
const defaultBuyerName = () => {
  try {
    const info = JSON.parse(localStorage.getItem('deptInfo') || '{}')
    return info && info.userName ? info.userName : ''
  } catch (e) { return '' }
}
onMounted(() => {
  form.buyerName = defaultBuyerName()
  loadCols(mainCols, mainStorageKey)
  loadCols(subCols, subStorageKey)
  loadVisibility(mainCols, mainVisKey) // 恢复上次隐藏的列
  loadFixed(mainCols, mainFixedKey) // 恢复上次冻结的列与位置
  loadWidths(mainCols, mainWidthKey) // 恢复上次调整的列宽
  loadWidths(subCols, subWidthKey)   // 恢复子表列宽
  rebindDrag()
  document.addEventListener('mousedown', onDocMouseDown)
})
onBeforeUnmount(() => {
  document.removeEventListener('mousedown', onDocMouseDown)
})

const ROW_STATUS = { '1': '一般', '2': '正常结案', '3': '长结', '4': '短结', '5': '留置', '6': '已排产' }
// 行状态：请购来源用 pmdb032 结案码(1~6)，委外来源用 sfaa_t 的 sfaastus 工单码(M/C/F/N/X/Y)。
// 两者共用同一列，这里合并权威映射（WORK_ORDER_STATUS_MAP 来自 pendingOrders.js）。
const STATUS_MAP = { ...ROW_STATUS, ...WORK_ORDER_STATUS_MAP }
const fmtRowStatus = (row, column, value) => {
  const v = value == null ? '' : String(value).trim()
  if (!v) return '一般' // 空值按未结案归为“一般”，避免整列空白
  return STATUS_MAP[v] || v
}
// pmdn045 结案类型（1.一般 2.正常结案 3.长结 4.短结 5.留置 6.已排产），与行状态同一套枚举
const fmtPmdn045 = (row, column, value) => ROW_STATUS[String(value)] || ''

const statusTagType = (s) => {
  if (s === '延期') return 'danger'
  if (s === '按期') return 'success'
  if (s === '即将到期') return 'warning'
  return 'info'
}

// ===== 列定义（数据驱动）：支持表头拖拽排序 + 按用户保存顺序 =====
const currentUser = () => {
  try {
    return localStorage.getItem('USER_NAME') ||
      (JSON.parse(localStorage.getItem('DEPT_KEY') || '{}').userName) ||
      localStorage.getItem('USER_KEY') ||
      'default'
  } catch (e) { return 'default' }
}

const defaultMainCols = () => [
  { key: '__index', type: 'index', label: '#', width: 50, fixed: 'left' },
  { key: '来源单号', label: '来源单号', width: 120, showOverflow: true },
  { key: '审核日期', label: '审核日期', width: 100 },
  { key: '请购单备注', label: '请购单备注', width: 160, showOverflow: true },
  { key: '请购单号', label: '请购单号', width: 140 },
  // seq 列（项次/序号）是数值型：numeric 标记用于数值排序/数值筛选，noSum 表示不参与合计
  { key: '请购号', label: '请购序号', width: 70, numeric: true, align: 'right', noSum: true },
  { key: '请购物料', label: '请购物料', width: 130 },
  { key: '品名', label: '品名', width: 150, showOverflow: true },
  { key: '规格', label: '规格', width: 120, showOverflow: true },
  { key: '计划员', label: '计划员', width: 90 },
  { key: '需求日期', label: '需求日期', width: 100, slot: 'reqDate',
    cellStyle: ({ row }) => Number(row['需求变更次数']) > 0
      ? { background: '#ff4d4f', color: '#fff', fontWeight: 'bold' } : {} },
  { key: '需求变更次数', label: '需求变更次数', width: 100, align: 'right' },
  { key: '最后变更需求时间', label: '最后变更需求时间', width: 160 },
  { key: '行状态', label: '行状态', width: 90, formatter: fmtRowStatus },
  { key: '采购单号', label: '采购单号', width: 140 },
  { key: '采购日期', label: '采购日期', width: 100 },
  { key: '采购序号', label: '采购序号', width: 80, numeric: true, align: 'right', noSum: true },
  { key: '采购项序', label: '采购项序', width: 80, numeric: true, align: 'right', noSum: true },
  { key: '采购员', label: '采购员', width: 90 },
  { key: '供应商', label: '供应商', width: 110 },
  { key: '供应商名称', label: '供应商名称', width: 150, showOverflow: true },
  { key: '采购回复备注', label: '采购回复备注', width: 160, editable: true },
  { key: '请购需求数量', label: '请购需求数量', width: 100, align: 'right' },
  { key: '采购数量', label: '采购数量', width: 90, align: 'right' },
  { key: '分批采购数', label: '分批采购数', width: 90, align: 'right' },
  { key: '已收货数量', label: '已收货数量', width: 90, align: 'right' },
  { key: '验退数量', label: '验退数量', width: 90, align: 'right' },
  { key: 'pmdo019', label: '已入库数量', width: 100, align: 'right' },
  { key: 'stockin_n', label: '已收货未入库数量', width: 130, align: 'right' },
  { key: '已请未转量', label: '已请未转量', width: 90, align: 'right' },
  { key: '采购未交量', label: '采购未交量', width: 90, align: 'right' },
  { key: 'pmdn045', label: '结案类型', width: 100, formatter: fmtPmdn045 },
  { key: 'pmdt020', label: '收货数量', width: 100, align: 'right' },
  { key: '最后一次收货日期', label: '最后收货日期', width: 110 },
  { key: '状态', label: '状态', width: 90, slot: 'status' },
  { key: '延误天数', label: '延误天', width: 54, align: 'right' }
]
const defaultSubCols = () => [
  { key: '采购数量', label: '采购数量', width: 100, align: 'right' },
  { key: '收货单号', label: '收货单号', width: 150 },
  { key: '收货序号', label: '收货序号', width: 90, numeric: true, align: 'right', noSum: true },
  { key: '收货数量', label: '收货数量', width: 100, align: 'right' },
  { key: '料件编号', label: '料件编号', width: 130 },
  { key: '供应商编号', label: '供应商编号', width: 110 },
  { key: '供应商名称', label: '供应商名称', width: 150, showOverflow: true },
  { key: '检验单号', label: '检验单号', width: 150 },
  { key: '待检量', label: '待检量', width: 90, align: 'right' },
  { key: '送验量', label: '送验量', width: 90, align: 'right' },
  { key: '合格量', label: '合格量', width: 90, align: 'right' },
  { key: '检验不良', label: '检验不良', width: 90, align: 'right' },
  { key: '检验日期', label: '检验日期', width: 110 },
  { key: '检验耗时', label: '检验耗时(小时)', width: 110, align: 'right' },
  { key: '入库单号', label: '入库单号', width: 150 },
  { key: '入库数量', label: '入库数量', width: 100, align: 'right' },
  { key: '入库日期', label: '入库日期', width: 110 },
  { key: '批次号', label: '批次号', width: 120 }
]
const mainCols = ref(defaultMainCols())
const subCols = ref(defaultSubCols())
// 初始化每列的筛选状态对象：val 兼容旧文本/数值条件，vals 承载三角菜单里的值勾选（单选/多选）
mainCols.value.forEach(c => { filters[c.key] = { op: isNumCol(c) ? '=' : 'contains', val: '', vals: [] } })
const mainStorageKey = 'mrt_main_col_order'
const subStorageKey = 'mrt_sub_col_order'

function loadCols(colsRef, storageKey) {
  const user = currentUser()
  const raw = localStorage.getItem(`${storageKey}_${user}`)
  if (!raw) return
  try {
    const order = JSON.parse(raw)
    if (Array.isArray(order) && order.length) {
      const src = colsRef.value
      const map = new Map(src.map(c => [c.key, c]))
      const ordered = order.map(k => map.get(k)).filter(Boolean)
      src.forEach((c, idx) => {
        if (order.includes(c.key)) return
        // 版本新增列：插到默认顺序中它前面最后一个已存在的列之后，保持相对位置；只迁移一次
        let insertAt = ordered.length
        for (let i = idx - 1; i >= 0; i--) {
          const at = ordered.findIndex(x => x.key === src[i].key)
          if (at >= 0) { insertAt = at + 1; break }
        }
        ordered.splice(insertAt, 0, c)
      })
      colsRef.value = ordered
    }
  } catch (e) { /* ignore */ }
}
function saveCols(colsRef, storageKey) {
  const user = currentUser()
  localStorage.setItem(`${storageKey}_${user}`, JSON.stringify(colsRef.value.map(c => c.key)))
}
// 列显示/隐藏状态持久化：保存 { key: visible布尔 } 映射
const mainVisKey = 'mrt_main_col_visible'
function loadVisibility(colsRef, storageKey) {
  const user = currentUser()
  const raw = localStorage.getItem(`${storageKey}_${user}`)
  if (!raw) return
  try {
    const vis = JSON.parse(raw)
    colsRef.value.forEach(c => { if (typeof vis[c.key] === 'boolean') c.visible = vis[c.key] })
  } catch (e) { /* ignore */ }
}
function saveVisibility(colsRef, storageKey) {
  const user = currentUser()
  const obj = {}
  colsRef.value.forEach(c => { obj[c.key] = c.visible !== false })
  localStorage.setItem(`${storageKey}_${user}`, JSON.stringify(obj))
}
// 列宽持久化：用户拖拽列头调整宽度后保存 { key: 宽度 }，下次打开恢复
const mainWidthKey = 'mrt_main_col_width'
function loadWidths(colsRef, storageKey) {
  const user = currentUser()
  const raw = localStorage.getItem(`${storageKey}_${user}`)
  if (!raw) return
  try {
    const w = JSON.parse(raw)
    colsRef.value.forEach(c => {
      if (typeof w[c.key] === 'number' && w[c.key] >= 40) c.width = w[c.key]
    })
  } catch (e) { /* ignore */ }
}
function saveWidths(colsRef, storageKey) {
  const user = currentUser()
  const obj = {}
  colsRef.value.forEach(c => { if (typeof c.width === 'number') obj[c.key] = c.width })
  localStorage.setItem(`${storageKey}_${user}`, JSON.stringify(obj))
}
const onMainColResize = (newWidth, oldWidth, column) => {
  const key = column && column.property
  if (!key) return
  const col = mainCols.value.find(c => c.key === key)
  if (!col) return
  col.width = Math.round(newWidth)
  saveWidths(mainCols, mainWidthKey)
}
// 子表列宽持久化（与主表同一套机制）
const subWidthKey = 'mrt_sub_col_width'
const onSubColResize = (newWidth, oldWidth, column) => {
  const key = column && column.property
  if (!key) return
  const col = subCols.value.find(c => c.key === key)
  if (!col) return
  col.width = Math.round(newWidth)
  saveWidths(subCols, subWidthKey)
}
function reorderCols(colsRef, srcKey, tgtKey, pos) {
  const arr = colsRef.value
  const si = arr.findIndex(c => c.key === srcKey)
  if (si < 0) return
  const [moved] = arr.splice(si, 1)
  let ti = arr.findIndex(c => c.key === tgtKey)
  if (ti < 0) { arr.push(moved); return }
  const idx = pos === 'after' ? ti + 1 : ti
  arr.splice(idx, 0, moved)
}
// 表头原生拖拽：仅在非固定列区域启用
function bindColumnDrag(tableRef, colsRef, storageKey) {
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
    // 按「列头文字」匹配列，避免因表头混入固定列/序号列导致下标错位、colkey 标错列
    const visibleCols = colsRef.value.filter(c => c.visible !== false)
    ths.forEach(th => {
      const labelEl = th.querySelector('.mrt-th-label')
      const label = labelEl ? labelEl.textContent.trim() : ''
      const col = visibleCols.find(c => c.label === label)
      if (!col || col.fixed) { delete th.dataset.colkey; return }
      th.removeAttribute('draggable')
      th.dataset.colkey = col.key
    })
    if (wrap.__colDragBound) return
    wrap.__colDragBound = true
    let indicatorEl = null
    let ghostEl = null
    let pendingDrop = null
    // 「放置位置」指示条：挂在 body 上的 position:fixed 浮层（视口坐标直接定位，
    // 不受任何容器 overflow/层叠影响，必定可见）。动态元素不含 scoped 属性，全部用内联样式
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
    // 经过的列表头高亮浅蓝（th 由 el-table 内部渲染，不受 scoped 控制，故用内联样式）
    let hoverTh = null
    const setHover = (th) => {
      const t = th || null
      if (hoverTh === t) return
      if (hoverTh) hoverTh.style.backgroundColor = ''
      hoverTh = t
      if (hoverTh) hoverTh.style.backgroundColor = '#e6f2ff'
    }
    // —— 鼠标拖拽（替代原生 HTML5 DnD，指示条必定可见）——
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
      // 跟随光标的列名浮标
      const label = (colsRef.value.find(c => c.key === dragCtx.key) || {}).label || ''
      const ghost = ensureGhost(label)
      ghost.style.left = (e.clientX + 12) + 'px'
      ghost.style.top = (e.clientY + 10) + 'px'
      // 计算落点：光标落在哪个列表头（允许上下一定容差），按列中线判定前/后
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
        reorderCols(colsRef, ctx.key, pendingDrop.tgtKey, pendingDrop.pos)
        saveCols(colsRef, storageKey)
        nextTick(() => bindColumnDrag(tableRef, colsRef, storageKey))
      }
      clearIndicator()
      setHover(null)
    }
    wrap.addEventListener('mousedown', (e) => {
      if (e.button !== 0) return
      const th = e.target.closest('th')
      if (!th || !th.dataset.colkey) return
      // 2026-12-01 不干扰右下角三角的点击：点到三角时只弹出菜单，不启动列拖拽
      if (e.target.closest('.hdr-auto, .mrt-filter, .mrt-sort')) return
      dragCtx = { key: th.dataset.colkey, th, startX: e.clientX, startY: e.clientY, started: false }
      document.addEventListener('mousemove', onDocMouseMove)
      document.addEventListener('mouseup', onDocMouseUp)
    })
  })
}
function rebindDrag() {
  nextTick(() => {
    bindColumnDrag(mainTable, mainCols, mainStorageKey)
    bindColumnDrag(subTable, subCols, subStorageKey)
  })
}
const onResetCols = () => {
  const user = currentUser()
  localStorage.removeItem(`${mainStorageKey}_${user}`)
  localStorage.removeItem(`${subStorageKey}_${user}`)
  localStorage.removeItem(`${mainVisKey}_${user}`)
  localStorage.removeItem(`${mainFixedKey}_${user}`)
  localStorage.removeItem(`${mainWidthKey}_${user}`)
  localStorage.removeItem(`${subWidthKey}_${user}`)
  Object.keys(colFixed).forEach(k => { delete colFixed[k] })
  mainCols.value = defaultMainCols()
  subCols.value = defaultSubCols()
  ElMessage.success('已恢复默认列顺序与显示')
  rebindDrag()
}

// 点击主表明细行 → 加载该行对应的收货/检验子表
const onRowClick = (row) => {
  selectedRow.value = row
  loadReceiveDetail(row)
}

// 采购回复备注编辑：手动保存——录入时只统计修改，点「保存备注」才更新到采购单 pmdn_t.pmdnud002
const replyOrig = {}   // key(采购单号|采购序号) -> 载入时的原始值
// 未保存条数放 reactive 对象、由 ReplySaveButton 子组件订阅：
// 父组件不依赖它，输入时计数变化不会触发整张主表重渲染（千行表格打字卡顿的根因）
const replyState = reactive({ dirty: 0 })
// 备注列点击编辑：同一时刻最多一行处于编辑态，其余行纯文本渲染。
// 编辑态不由 blur 决定：mousedown 的默认动作会让刚聚焦的输入框立刻失焦，用 blur 退出会"闪一下变回只读"。
// 统一由 document mousedown（点在编辑区外）、Enter/Esc、翻页/查询等显式动作退出。
const editingIdx = ref(-1) // 当前编辑行在当前页（pagedData）中的下标，-1 表示无编辑
const replyInputRef = ref(null)
// 用函数 ref 在输入框挂载瞬间立即聚焦。不能用 nextTick 聚焦：el-table 内部渲染晚于
// 父组件的 nextTick，那一刻 el-input 还没挂载，focus 被静默跳过，表现为"要点两下才能录入"。
const setReplyInputRef = (el) => {
  replyInputRef.value = el
  if (el?.focus) el.focus()
}
const startEdit = (idx) => {
  editingIdx.value = idx
  nextTick(() => replyInputRef.value?.focus())
}
const exitEditReply = () => {
  if (editingIdx.value < 0) return
  editingIdx.value = -1
  recalcReplyDirty()
}
// 编辑框内 ↑/↓ 移动到上/下一行的备注框直接录入（当前页内，页边界停住）
const moveEdit = (idx, dir) => {
  const next = idx + dir
  if (next < 0 || next >= pagedData.value.length) return
  editingIdx.value = next
  nextTick(() => replyInputRef.value?.focus())
}
// watch 注册时会立即求值源 computed。这里必须放在 mainCols（658 行附近）等依赖全部初始化之后，
// 否则 setup 阶段就会抛 "Cannot access 'mainCols' before initialization"，render 连带失败导致整页空白。
watch(sortedData, () => { page.no = 1; editingIdx.value = -1 }) // 筛选/排序/重新查询回第 1 页
watch(() => page.no, () => { editingIdx.value = -1 })            // 翻页退出备注编辑态
const recalcReplyDirty = () => {
  const seen = new Set()
  let n = 0
  tableData.value.forEach(r => {
    const poNo = r['采购单号'], poSeq = r['采购序号']
    if (!poNo || poSeq == null || String(poSeq) === '') return
    const key = String(poNo) + '|' + String(poSeq)
    if (seen.has(key)) return
    seen.add(key)
    if (replyOrig[key] !== undefined && String(r['采购回复备注'] ?? '') !== replyOrig[key] && canEditReply(r)) n++
  })
  replyState.dirty = n
}
const replySaveLoading = ref(false)
const onSaveReplies = async () => {
  const changes = []
  const seen = new Set()
  tableData.value.forEach(r => {
    const poNo = r['采购单号'], poSeq = r['采购序号']
    if (!poNo || poSeq == null || String(poSeq) === '') return
    const key = String(poNo) + '|' + String(poSeq)
    if (seen.has(key)) return // 同 key 取最后一行的值，保存后同步显示到同 key 的所有行
    seen.add(key)
    if (!canEditReply(r)) return
    const val = String(r['采购回复备注'] ?? '')
    if (replyOrig[key] === val) return
    changes.push({ key, poNo: String(poNo), poSeq: String(poSeq), reply: val })
  })
  if (!changes.length) {
    replyState.dirty = 0
    ElMessage.info('没有需要保存的修改')
    return
  }
  replySaveLoading.value = true
  let ok = 0
  const fails = []
  for (const c of changes) {
    try {
      const res = await updateRequisitionReply({ poNo: c.poNo, poSeq: c.poSeq, reply: c.reply, operatorName: currentUser() })
      if (res.data?.success === false) throw new Error(res.data?.message || '保存失败')
      replyOrig[c.key] = c.reply
      // 同一采购单行可能对应多条请购行，同步其它行的显示值
      tableData.value.forEach(r => {
        if (String(r['采购单号'] ?? '') === c.poNo && String(r['采购序号'] ?? '') === c.poSeq) {
          r['采购回复备注'] = c.reply
        }
      })
      ok++
    } catch (e) {
      fails.push(c.poNo + '-' + c.poSeq + '：' + (e.message || e))
    }
  }
  replySaveLoading.value = false
  recalcReplyDirty()
  if (fails.length) {
    ElMessage.error(`保存完成：成功 ${ok} 条，失败 ${fails.length} 条（${fails[0]}${fails.length > 1 ? ' 等' : ''}）`)
  } else {
    ElMessage.success(`已保存 ${ok} 条采购回复备注`)
  }
}
// 查询/重置会丢弃未保存的修改，先确认
const confirmDiscardReplies = async () => {
  const dirty = replyState.dirty
  if (!dirty) return true
  try {
    await ElMessageBox.confirm(
      `有 ${dirty} 条采购回复备注未保存，继续将丢弃这些修改，是否继续？`,
      '未保存的备注', { type: 'warning', confirmButtonText: '继续', cancelButtonText: '返回' }
    )
    return true
  } catch (e) { return false }
}
const loadReceiveDetail = async (row) => {
  const t0 = performance.now()
  const isAuto = perfAutoSub // 查询后自动加载首行时的打点序号，0 表示用户手动点行
  perfAutoSub = 0
  const poNo = row['采购单号']
  const poSeq = row['采购序号']
  if (!poNo || !poSeq) {
    subData.value = []
    setPerf(isAuto, 'sub', performance.now() - t0)
    if (isAuto) setPerf(isAuto, 'subReady', performance.now() - perfT0)
    return
  }
  subLoading.value = true
  try {
    const res = await queryRequisitionReceiveDetail({ poNo, poSeq, poSeq1: row['采购项序'] })
    if (res.data?.success === false) {
      ElMessage.error('子表查询失败: ' + (res.data?.message || '未知错误'))
      subData.value = []
      return
    }
    const sub = res.data?.data ?? []
    // 采购数量/料件编号 取自主表点击行（与 PO 行一致），避免子查询重复取数导致列名歧义
    const pQty = row['采购数量']
    const item = row['请购物料']
    sub.forEach(x => { x['采购数量'] = pQty; x['料件编号'] = item })
    subData.value = sub.map(x => Object.freeze(x))
  } catch (err) {
    ElMessage.error('子表查询失败: ' + (err.response?.data?.message || err.message))
    subData.value = []
  } finally {
    subLoading.value = false
    setPerf(isAuto, 'sub', performance.now() - t0)
    if (isAuto) setPerf(isAuto, 'subReady', performance.now() - perfT0)
  }
}

// 分隔条拖拽：调整主表/子表高度（向上拖增大子表）
const subHeight = ref(100)
const onSplitterDown = (e) => {
  const startY = e.clientY
  const startH = subHeight.value
  const move = (ev) => {
    const h = startH + (startY - ev.clientY)
    subHeight.value = Math.min(Math.max(h, 80), Math.floor(window.innerHeight * 0.7))
  }
  const up = () => {
    document.body.style.cursor = ''
    document.body.style.userSelect = ''
    window.removeEventListener('mousemove', move)
    window.removeEventListener('mouseup', up)
  }
  document.body.style.cursor = 'row-resize'
  document.body.style.userSelect = 'none'
  window.addEventListener('mousemove', move)
  window.addEventListener('mouseup', up)
}

const startQueryProgress = () => {
  if (queryTimer) clearInterval(queryTimer)
  queryStartAt = Date.now()
  queryPercent.value = 0
  querying.value = true
  queryTimer = setInterval(() => {
    queryPercent.value = Math.min(90, Math.round(queryPercent.value + Math.random() * 6 + 2))
  }, 120)
}
const finishQueryProgress = async () => {
  if (queryTimer) { clearInterval(queryTimer); queryTimer = null }
  queryPercent.value = 100
  const rest = 700 - (Date.now() - queryStartAt)
  if (rest > 0) await new Promise(resolve => setTimeout(resolve, rest))
  querying.value = false
  queryPercent.value = 0
}

const onQuery = async () => {
  if (!(await confirmDiscardReplies())) return
  loading.value = true
  startQueryProgress()
  const t0 = performance.now()
  const seq = ++perfSeq
  perfT0 = t0
  perfMarks.value = { api: 0, assign: 0, render: 0, sub: 0, subReady: 0 }
  try {
    const res = await queryMaterialRequisitionTracking({ ...form, openSplit: openSplitFlag })
    const tApi = performance.now()
    setPerf(seq, 'api', tApi - t0)
    if (res.data?.success === false) {
      ElMessage.error('查询失败: ' + (res.data?.message || '未知错误'))
      tableData.value = []
      return
    }
    // shallowRef 已避免 Vue 为每行建响应式代理；行对象保持可变（采购回复备注列需 v-model 编辑）
    tableData.value = res.data?.data ?? []
    total.value = res.data?.total ?? tableData.value.length
    truncated.value = !!res.data?.truncated
    // 记录每行载入时的原始备注（按 采购单号|采购序号），供「保存备注」按钮比较并统计未保存条数
    Object.keys(replyOrig).forEach(k => delete replyOrig[k])
    tableData.value.forEach(r => {
      const k = String(r['采购单号'] ?? '') + '|' + String(r['采购序号'] ?? '')
      replyOrig[k] = String(r['采购回复备注'] ?? '')
    })
    recalcReplyDirty()
    rebindDrag()
    const tData = performance.now()
    setPerf(seq, 'assign', tData - tApi)
    // 不阻塞主流程，等 DOM 更新 + 下一帧绘制后记「渲染」耗时
    nextTick(() => requestAnimationFrame(() => setPerf(seq, 'render', performance.now() - tData)))
    // 子表默认隐藏：查询后不自动选中首行，用户点击主表行且该行有子表记录时才展开
    selectedRow.value = null
    subData.value = []
  } catch (err) {
    ElMessage.error('查询失败: ' + (err.response?.data?.message || err.message))
    tableData.value = []
    total.value = 0
    truncated.value = false
  } finally {
    queryDuration.value = (performance.now() - t0) / 1000
    loading.value = false
    await finishQueryProgress()
  }
}

const onReset = async () => {
  if (!(await confirmDiscardReplies())) return
  form.reqNo = ''
  form.itemNo = ''
  form.poNo = ''
  form.buyerName = ''
  form.supplierCode = ''
  form.supplierName = ''
  form.itemName = ''
  form.spec = ''
  form.purchaseDateStart = ''
  form.purchaseDateEnd = ''
  form.reqDateStart = ''
  form.reqDateEnd = ''
  form.needDateStart = ''
  form.needDateEnd = ''
  form.sourceNo = ''
  form.warningDays = 7
  form.rowLimit = 5000
  form.onlyOpenQty = true
  form.excludeClosed = true
  form.excludeNotTransferred = true
  tableData.value = []
  subData.value = []
  selectedRow.value = null
}

// 按需加载 xlsx：不导出时不会下载该库，主包更小、首屏更快
let xlsxMod = null
const loadXLSX = async () => {
  if (!xlsxMod) xlsxMod = await import('xlsx')
  return xlsxMod
}

// 导出列顺序跟随当前展示列顺序（含拖拽后的自定义顺序）
const onExport = async () => {
  if (!sortedData.value.length) {
    ElMessage.warning('暂无数据，无法导出')
    return
  }
  let XLSX
  try {
    XLSX = await loadXLSX()
  } catch (e) {
    ElMessage.error('导出组件加载失败，请重试')
    return
  }
  const rows = sortedData.value.map((row, idx) => {
    const o = { '序号': idx + 1 }
    mainCols.value.forEach(c => {
      if (c.type === 'index') return
      o[c.label] = c.formatter ? c.formatter(null, null, row[c.key]) : (row[c.key] ?? '')
    })
    return o
  })
  const ws = XLSX.utils.json_to_sheet(rows)
  const wb = XLSX.utils.book_new()
  XLSX.utils.book_append_sheet(wb, ws, '物料请购追踪')
  XLSX.writeFile(wb, `物料请购追踪_${form.reqNo || 'all'}.xlsx`)
}

// 子表（收货/检验明细）导出 Excel
const onExportSub = async () => {
  if (!subData.value.length) {
    ElMessage.warning('暂无所选行的收货/检验明细，无法导出')
    return
  }
  let XLSX
  try {
    XLSX = await loadXLSX()
  } catch (e) {
    ElMessage.error('导出组件加载失败，请重试')
    return
  }
  const rows = subData.value.map((row, idx) => {
    const o = { '序号': idx + 1 }
    subCols.value.forEach(c => { o[c.label] = row[c.key] ?? '' })
    return o
  })
  const ws = XLSX.utils.json_to_sheet(rows)
  const wb = XLSX.utils.book_new()
  XLSX.utils.book_append_sheet(wb, ws, '收货检验明细')
  const po = (selectedRow.value && selectedRow.value['采购单号']) || 'row'
  XLSX.writeFile(wb, `收货检验明细_${po}.xlsx`)
}

// ===== 导入 Excel 批量更新「采购回复备注」 =====
// 权限：只有该采购单的采购员（采购员列=登录账号中文名）本人可改，非本人的行会在后端跳过
const importing = ref(false)
const fileInputRef = ref(null)
const onImportExcel = () => { fileInputRef.value && fileInputRef.value.click() }

// 下载导入模板：把当前主表查询结果的对应字段写入模板，用户直接改「采购回复备注」列后导入
// （采购单号/采购序号/采购回复备注 必填用于定位更新；品号/品名等列为辅助参考，导入时忽略）
const onDownloadTemplate = async () => {
  if (!tableData.value.length) {
    ElMessage.warning('当前没有查询数据，请先查询后再下载模板')
    return
  }
  try {
    const XLSX = await loadXLSX()
    const header = ['采购单号', '采购序号', '品号', '品名', '规格', '需求日期', '供应商编号', '供应商名称', '采购回复备注']
    const data = tableData.value.map(r => [
      r['采购单号'] ?? '',
      r['采购序号'] ?? '',
      r['请购物料'] ?? '',   // 品号
      r['品名'] ?? '',
      r['规格'] ?? '',
      r['需求日期'] ?? '',
      r['供应商'] ?? '',      // 供应商编号
      r['供应商名称'] ?? '',
      r['采购回复备注'] ?? ''
    ])
    const ws = XLSX.utils.aoa_to_sheet([header, ...data])
    ws['!cols'] = [{ wch: 20 }, { wch: 10 }, { wch: 14 }, { wch: 16 }, { wch: 16 }, { wch: 12 }, { wch: 14 }, { wch: 18 }, { wch: 30 }]
    const wb = XLSX.utils.book_new()
    XLSX.utils.book_append_sheet(wb, ws, '采购回复备注')
    XLSX.writeFile(wb, '采购回复备注导入模板.xlsx')
  } catch (err) {
    ElMessage.error('模板下载失败: ' + (err.message || err))
  }
}

const canEditReply = () => true // 权限放开：所有 tiptop 用户均可编辑全部记录的采购回复备注（后端同步放开，operatorName 仅记日志）

const onFileChange = async (e) => {
  const file = e.target.files && e.target.files[0]
  e.target.value = '' // 允许重复选择同一文件
  if (!file) return
  importing.value = true
  try {
    const XLSX = await loadXLSX()
    const buf = await file.arrayBuffer()
    const wb = XLSX.read(buf, { type: 'array' })
    const ws = wb.Sheets[wb.SheetNames[0]]
    const raw = XLSX.utils.sheet_to_json(ws, { defval: '' })
    const pick = (r, keys) => {
      for (const k of keys) {
        if (r[k] !== undefined && r[k] !== null && String(r[k]).trim() !== '') return String(r[k]).trim()
      }
      return ''
    }
    const rows = raw.map(r => ({
      poNo: pick(r, ['采购单号', 'poNo', 'PO_NO', '采购单']),
      poSeq: pick(r, ['采购序号', 'poSeq', 'PO_SEQ', '序号']),
      reply: pick(r, ['采购回复备注', 'reply', 'REPLY', '备注'])
    })).filter(r => r.poNo && r.poSeq)
    if (!rows.length) {
      ElMessage.warning('未从 Excel 解析到有效的「采购单号 / 采购序号」行')
      return
    }
    const res = await importRequisitionReply({ rows, operatorName: currentUser() })
    const d = res.data || {}
    if (d.success === false) throw new Error(d.message || '导入失败')
    const skip = d.skipped || []
    let msg = `成功更新 ${d.updated ?? 0} 行`
    if (skip.length) msg += `，跳过 ${skip.length} 行（非本人采购单等）`
    ElMessage.success(msg)
    if (skip.length) {
      const detail = skip.slice(0, 12).map(s => `${s.poNo} / ${s.poSeq} : ${s.reason}`).join('\n')
      await ElMessageBox.alert(detail + (skip.length > 12 ? '\n…' : ''), `跳过 ${skip.length} 行明细`, { type: 'warning' })
    }
    await onQuery() // 刷新备注显示
  } catch (err) {
    ElMessage.error('导入失败: ' + (err.message || err))
  } finally {
    importing.value = false
  }
}
</script>

<style scoped>
.mrt-page {
  /* 全出血：内容区与菜单/浏览器边缘间距为 0（页面自行控制留白） */
  padding: 4px 0;
  height: 100%;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  background: #f0f2f5;
}
.mrt-date-sep {
  margin: 0 4px;
  color: #606266;
}
/* 查询条件折叠条 */
.mrt-query-bar {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 3px 10px;
  margin-bottom: 6px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 4px;
  font-size: 12px;
  color: #606266;
}
.mrt-query-bar.is-open {
  margin-bottom: 0;
  border-bottom: none;
  border-radius: 4px 4px 0 0;
}
.mrt-query-bar-title {
  font-weight: 600;
  color: #303133;
  white-space: nowrap;
}
.mrt-query-bar-summary {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #909399;
}
.mrt-caret {
  display: inline-block;
  margin-left: 2px;
  transition: transform 0.2s;
}
.mrt-caret.is-open {
  transform: rotate(180deg);
}
.mrt-query {
  margin-bottom: 10px;
  padding: 8px 12px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 4px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
}
.mrt-query.is-open {
  border-radius: 0 0 4px 4px;
}
.mrt-query :deep(.el-form-item) {
  margin-bottom: 0;
  margin-right: 14px;
}
.mrt-query :deep(.el-form-item__label) {
  font-size: 13px;
  padding-right: 6px;
}
.mrt-table-wrap {
  flex: 1;
  min-height: 0;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 4px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
  overflow: hidden;
}
/* 前端分页条：与按钮同排，紧跟在按钮组后面 */
.mrt-pager {
  flex-shrink: 0;
  display: flex;
  align-items: center;
}
/* 备注列：点击进入编辑前的只读展示态 */
.mrt-reply-view {
  min-height: 24px;
  line-height: 24px;
  padding: 0 4px;
  cursor: text;
  white-space: pre-wrap;
  word-break: break-all;
  border-radius: 3px;
}
.mrt-reply-view:hover {
  background: #f5f7fa;
}
.mrt-reply-view.is-empty {
  color: #c0c4cc;
}
/* 主表底部合计行 */
.mrt-table-wrap :deep(.el-table__footer .el-table__cell) {
  background: #f5f7fa;
  font-weight: 600;
  color: #303133;
}
/* 子表底部合计行（与主表一致） */
.mrt-sub-wrap :deep(.el-table__footer .el-table__cell) {
  background: #f5f7fa;
  font-weight: 600;
  color: #303133;
}
/* 主表：鼠标单击选中的行 → 浅蓝背景（用 !important 覆盖斑马纹/悬停，未选中行保持原色） */
.mrt-table-wrap :deep(.el-table__body tr.current-row > td.el-table__cell) {
  background: #bdddff !important;
}
.mrt-splitter {
  height: 6px;
  margin: 4px 0 0;
  flex-shrink: 0;
  border-radius: 3px;
  background: #e4e7ed;
  cursor: row-resize;
  transition: background 0.15s;
}
.mrt-splitter:hover {
  background: #409eff;
}
.mrt-sub-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin: 4px 0;
}
.mrt-sub-title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: #1f2d3d;
}
.mrt-sub-wrap {
  flex-shrink: 0;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 4px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
  overflow: hidden;
}
/* 记录数/耗时：占据子表标题行中间区域并居中 */
.mrt-tip-info {
  flex: 1;
  min-width: 0;
  text-align: center;
  font-size: 12px;
  color: #909399;
}
/* 顶部操作按钮行，整体居中 */
/* 查询进度遮罩 */
.mrt-query-progress-mask {
  position: fixed;
  inset: 0;
  z-index: 3000;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(0, 0, 0, 0.3);
}
.mrt-query-progress-card {
  width: 380px;
  padding: 22px 24px 18px;
  background: #fff;
  border-radius: 6px;
  box-shadow: 0 8px 30px rgba(0, 0, 0, 0.2);
}
.mrt-query-progress-title {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 16px;
}
.mrt-query-progress-tip {
  font-size: 12px;
  color: #909399;
  margin-top: 12px;
  text-align: center;
}

.mrt-tip-row {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 8px;
  margin: 2px 0 6px;
}
.mrt-btns {
  display: inline-flex;
  gap: 5px;
}
.mrt-btns .el-button {
  margin-left: 0;
}
.mrt-sep {
  margin: 0 6px;
  color: #dcdfe6;
}
.mrt-warn {
  color: #e6a23c;
}
/* 临时性能打点 */
.mrt-perf {
  margin-left: 8px;
  color: #909399;
  font-size: 11px;
}
.mrt-th-inner {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  line-height: 1;
}
/* 2026-12-01 表头风格对齐主计划表：文字占满剩余空间，右下角只放一个蓝色三角 */
.hdr-inner {
  position: relative;
  display: flex;
  align-items: center;
  width: 100%;
  height: 100%;
  cursor: move;
  user-select: none;
}
.hdr-label {
  flex: 1 1 auto;
  min-width: 0;
  padding-right: 10px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
/* 绝对定位到单元格右下角，不参与文字排布，也不占字符宽度 */
.hdr-auto {
  position: absolute;
  right: 0;
  bottom: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 12px;
  height: 12px;
  cursor: pointer;
  color: #409eff;
  font-size: 10px;
  line-height: 1;
}
.hdr-auto:hover { color: #409eff; font-weight: 700; }
.hdr-auto.is-active { color: #409eff; font-weight: 700; }
.hdr-auto-body { display: flex; flex-direction: column; gap: 6px; }
.hdr-auto-actions { display: flex; align-items: center; justify-content: space-between; }
.hdr-auto-sep { height: 1px; background: #ebeef5; margin: 2px 0; }
.hdr-auto-sub { font-size: 12px; color: #606266; }
.hdr-auto-checks { display: flex; flex-direction: column; gap: 2px; max-height: 220px; overflow-y: auto; padding: 4px 2px; }
.hdr-auto-checks .el-checkbox { height: 22px; margin-right: 0; }
.hdr-auto-foot { display: flex; justify-content: flex-end; border-top: 1px solid #ebeef5; padding-top: 6px; }
.mrt-colmenu {
  position: fixed;
  z-index: 3000;
  min-width: 268px;
  max-height: 420px;
  display: flex;
  flex-direction: column;
  background: #fff;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.16);
  overflow: hidden;
}
.mrt-colmenu-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 12px;
  font-size: 12px;
  font-weight: 600;
  color: #303133;
  background: #f5f7fa;
  border-bottom: 1px solid #ebeef5;
}
.mrt-colmenu-ops {
  display: inline-flex;
  gap: 2px;
}
.mrt-colmenu-body {
  flex: 1;
  overflow-y: auto;
  padding: 6px 12px;
}
.mrt-colmenu-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 4px 0;
  font-size: 13px;
  cursor: pointer;
}
.mrt-colmenu-item:hover {
  background: #f5f7fa;
}
.mrt-colmenu-fixed {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}
.mrt-colmenu-foot {
  display: flex;
  justify-content: flex-end;
  padding: 6px 12px;
  border-top: 1px solid #ebeef5;
}
.mrt-filter {
  display: inline-flex;
  align-items: center;
  cursor: pointer;
  color: #c0c4cc;
  transition: color 0.15s;
}
.mrt-filter:hover {
  color: #409eff;
}
.mrt-filter.is-active {
  color: #409eff;
}
.mrt-sort {
  display: inline-flex;
  align-items: center;
  margin-left: 4px;
  cursor: pointer;
  color: #c0c4cc;
  font-size: 12px;
  line-height: 1;
  user-select: none;
  transition: color 0.15s;
}
.mrt-sort:hover {
  color: #409eff;
}
.mrt-sort.is-active {
  color: #409eff;
}
.mrt-sort.is-asc,
.mrt-sort.is-desc {
  color: #409eff;
  font-weight: 700;
}
.mrt-filter-body {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.mrt-filter-row {
  display: flex;
  align-items: center;
  gap: 6px;
}
.mrt-filter-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.mrt-filter-cnt {
  font-size: 12px;
  color: #909399;
}
.mrt-page :deep(.el-table) {
  font-size: 12px;
  border-radius: 4px;
}
.mrt-page :deep(.el-table th.el-table__cell) {
  background: #f5f7fa;
  color: #303133;
  font-weight: 600;
  padding: 4px 0;
}
.mrt-page :deep(.el-table td.el-table__cell) {
  padding: 3px 0;
}
.mrt-page :deep(.el-table .cell) {
  padding: 0 8px;
  line-height: 20px;
}
.mrt-page :deep(.el-button) {
  margin-left: 0;
}
.mrt-page :deep(.el-table--striped .el-table__body tr.el-table__row--striped td.el-table__cell) {
  background: #fafafa;
}
</style>
