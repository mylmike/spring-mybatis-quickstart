<template>
  <div class="mps-page">
    <!-- 单头：复制车间计划排程的查询条件 -->
    <el-card class="basic-card" shadow="never">
      <el-form :model="form" label-width="90px" class="basic-form">
        <el-row class="compact-row no-gutter-row">
          <el-col class="tight-col" style="display: none">
            <el-form-item label="企业代码" required class="required-field">
              <el-input v-model="form.enterpriseCode" style="width: 40px" />
            </el-form-item>
          </el-col>
          <el-col class="tight-col" style="display: none">
            <el-form-item label="营运据点">
              <el-input v-model="form.site" clearable style="width: 78px" />
            </el-form-item>
          </el-col>
          <el-col class="tight-col">
            <el-form-item label="成本中心">
              <div class="dept-select">
                <el-select-v2
                  v-model="form.costCenter"
                  multiple
                  collapse-tags
                  filterable
                  clearable
                  :loading="deptLoading"
                  :options="deptOptions"
                  placeholder="请输入或选择"
                  class="dept-select-input"
                  @change="handleCostCenterChange"
                  @visible-change="handleCostCenterVisible"
                />
                <span v-if="deptName" class="dept-name-tag">{{ deptName }}</span>
              </div>
            </el-form-item>
          </el-col>
          <el-col class="tight-col">
            <el-form-item label="订单号">
              <el-input v-model="form.customerOrderNo" clearable placeholder="请输入订单号" style="width: 150px" @keyup.enter="onQuery" />
            </el-form-item>
          </el-col>
          <el-col class="tight-col">
            <el-form-item label="订单序号">
              <el-input v-model="form.orderSeq" clearable style="width: 48px" @keyup.enter="onQuery" />
            </el-form-item>
          </el-col>
          <el-col class="tight-col">
            <el-form-item label="工单号">
              <el-input v-model="form.workOrderNo" clearable style="width: 150px" @keyup.enter="onQuery" />
            </el-form-item>
          </el-col>
          <el-col class="tight-col">
            <el-form-item label="生产料号">
              <el-input v-model="form.itemNo" clearable style="width: 110px" @keyup.enter="onQuery" />
            </el-form-item>
          </el-col>
          <el-col class="tight-col">
            <el-form-item label="开单日期">
              <el-date-picker v-model="form.docDateStart" type="date" placeholder="起" value-format="YYYY-MM-DD" style="width: 112px" />
              <span class="range-sep">~</span>
              <el-date-picker v-model="form.docDateEnd" type="date" placeholder="止" value-format="YYYY-MM-DD" style="width: 112px" />
            </el-form-item>
          </el-col>
          <el-col class="tight-col">
            <el-form-item label="预计开工">
              <el-date-picker v-model="form.planStartStart" type="date" placeholder="起" value-format="YYYY-MM-DD" style="width: 112px" />
              <span class="range-sep">~</span>
              <el-date-picker v-model="form.planStartEnd" type="date" placeholder="止" value-format="YYYY-MM-DD" style="width: 112px" />
            </el-form-item>
          </el-col>
          <el-col class="tight-col">
            <el-form-item label="预计完工">
              <el-date-picker v-model="form.planEndStart" type="date" placeholder="起" value-format="YYYY-MM-DD" style="width: 112px" />
              <span class="range-sep">~</span>
              <el-date-picker v-model="form.planEndEnd" type="date" placeholder="止" value-format="YYYY-MM-DD" style="width: 112px" />
            </el-form-item>
          </el-col>
          <el-col class="tight-col">
            <el-form-item label="状态码">
              <el-select v-model="form.workOrderStatus" multiple clearable collapse-tags collapse-tags-tooltip placeholder="全部" class="status-select">
                <el-option v-for="opt in statusOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
              </el-select>
            </el-form-item>
          </el-col>

        </el-row>
      </el-form>
    </el-card>

    <!-- 左：车间计划排程右表；右：物料齐套性检查右表 -->
    <div class="mps-tables" ref="tablesWrapRef">
      <div class="mps-panel mps-left" v-show="leftVisible" :style="{ width: rightVisible ? leftWidth + 'px' : '100%' }">
        <div class="mps-panel-title mps-title-center">
          <span class="mps-title-text">车间计划排程</span>
          <span class="mps-title-actions">
            <el-button type="primary" size="small" icon="Search" :loading="leftQuerying" style="height: 20px; padding: 0 14px; font-size: 13px;" v-if="canPlanFunc(FUNC.QUERY)" @click="onQuery">查询</el-button>
            <el-button color="#f0d2a0" size="small" :loading="expanding" style="height: 20px; padding: 0 14px; font-size: 13px; color: #fff;" v-if="canPlanFunc(FUNC.EDIT)" @click="onExpandToRight">&gt;</el-button>
            <el-button type="warning" size="small" :loading="calc.running" style="height: 20px; padding: 0 14px; font-size: 13px;" v-if="canPlanFunc(FUNC.EDIT)" @click="openAutoCalculate">自动计算物料齐套性</el-button>
            <!-- 2026-12-06 与主计划批处理同款：一键提交后台，关闭页面也能跑完，进度用轮询查看 -->
            <el-button type="success" size="small" :loading="kitBatch.submitting" style="height: 20px; padding: 0 14px; font-size: 13px;" v-if="canPlanFunc(FUNC.EDIT)" @click="onSubmitKitBatch">齐套后台提交</el-button>
            <!-- 2026-12-07 后台进度按钮统一带实时进度条 -->
            <ProgressButton label="后台进度" :percent="kitBatch.dialog.percent" :status="kitBatch.dialog.status" @click="kitBatch.dialog.visible = true" />
            <el-button size="small" type="info" plain style="height: 20px; padding: 0 10px; font-size: 13px;" @click="rightVisible = !rightVisible">{{ rightVisible ? '隐藏右表' : '显示右表' }}</el-button>
          </span>
        </div>
        <div v-if="leftQuerying" class="mps-query-progress">
          <span class="mps-query-progress-label">正在查询车间排程…</span>
          <el-progress :percentage="leftQueryPercent" :stroke-width="8" :format="() => leftQueryPercent + '%'" />
        </div>
        <div class="mps-panel-body">
          <ShopSchedule embedded readonly ref="shopRef" @row-click="onShopRowClick" />
          <!-- 常驻横向滚动条：固定在面板底部，竖向滚动到任何位置都可见、可拖动 -->
          <div class="mps-hscroll" ref="leftHScrollRef">
            <div class="mps-hscroll-inner" :style="{ width: leftHScrollWidth + 'px' }"></div>
          </div>
        </div>
      </div>
      <div class="mps-splitter" v-show="rightVisible && leftVisible" title="拖拽调整左表宽度" @mousedown="startDrag"></div>
      <div class="mps-panel mps-right" v-show="rightVisible">
        <div class="mps-panel-title mps-title-center">
          <span class="mps-title-text">物料齐套性检查</span>
          <span class="mps-title-actions">
            <el-button type="primary" size="small" icon="Search" :loading="rightQuerying" style="height: 20px; padding: 0 14px; font-size: 13px;" v-if="canPlanFunc(FUNC.QUERY)" @click="queryMaterial">查询</el-button>
            <el-button color="#f0d2a0" size="small" style="height: 20px; padding: 0 14px; font-size: 13px; color: #fff;" v-if="canPlanFunc(FUNC.EDIT)" @click="removeMaterial">&lt;</el-button>
            <el-button color="#95d3af" size="small" style="height: 20px; padding: 0 14px; font-size: 13px; color: #fff;" v-if="canPlanFunc(FUNC.SAVE)" @click="saveMaterial">保存</el-button>
            <el-button type="danger" size="small" style="height: 20px; padding: 0 14px; font-size: 13px;" v-if="canFunc(MODULE.MATERIAL_PLAN_SCHEDULE, FUNC.SAVE)" @click="auditMaterial">审核</el-button>
            <!-- 导出右表：取当前可见列 + 当前筛选/排序结果，逻辑在 MaterialSchedule.exportExcel -->
            <el-button type="success" size="small" icon="Download" style="height: 20px; padding: 0 10px; font-size: 13px;" @click="matRef?.exportExcel?.()">导出EXCEL</el-button>
            <el-button v-if="filterWo" size="small" type="info" plain style="height: 20px; padding: 0 10px; font-size: 12px;" :title="`当前仅显示工单 ${filterWo} 的物料行，点击按当前条件重新载入全部`" @click="cancelWoFilter">仅 {{ filterWo }} ×</el-button>
            <el-button size="small" type="info" plain style="height: 20px; padding: 0 10px; font-size: 13px;" @click="leftVisible = !leftVisible">{{ leftVisible ? '隐藏左表' : '显示左表' }}</el-button>
          </span>
        </div>
        <div v-if="rightQuerying" class="mps-query-progress">
          <span class="mps-query-progress-label">正在查询物料齐套性…</span>
          <el-progress :percentage="rightQueryPercent" :stroke-width="8" :format="() => rightQueryPercent + '%'" />
        </div>
        <div class="mps-panel-body">
          <MaterialSchedule embedded ref="matRef" :render-table="rightVisible" />
          <!-- 常驻横向滚动条：固定在面板底部，竖向滚动到任何位置都可见、可拖动 -->
          <div class="mps-hscroll" ref="rightHScrollRef">
            <div class="mps-hscroll-inner" :style="{ width: rightHScrollWidth + 'px' }"></div>
          </div>
        </div>
      </div>
    </div>

    <!-- 自动计算物料齐套性（增量）：分析范围 → 查询 → 展开 → 加入右表 → 按组更新 → 全程进度条 -->
    <el-dialog
      v-model="calc.visible"
      title="自动计算物料齐套性"
      width="560px"
      :close-on-click-modal="false"
      :close-on-press-escape="false"
      :show-close="!calc.running"
    >
      <div v-if="!calc.running && !calc.done" class="calc-intro">
        <p>按全量车间排程工单（querySfahuc，不录任何条件）依次展开工单单身 sfba_t，自动加入右表并保存。</p>
        <p>工单号为「库存」/「可供应库存」的行不展开：直接复制左表字段加入右表，需求日期/开工日期取左表需求日期，可供应量/成套数/齐套标志按库存占用规则计算。</p>
        <p>采购件按订单关联请购单；自制件（'2'）、委外件（'3'）用对应生产工单代请购单（请购序号 0，查不到写「无对应工单」）。</p>
        <p>同时计算库存可供应量、成套数，回写各工单齐套数（sfahuc017），并按规则回写两档「是否齐套」标志（sfakuc019 / sfahuc019）。</p>
        <p>物料计划档审核码（sfakucstus）取对应工单 sfahuc_t.sfahucstus 的值一并写入。</p>
        <p>另按采购件维度回写「采购件齐套数」（sfahuc020，取该工单所有采购件 imaf013='1' 的最小成套数）与「采购件是否齐套」（sfahuc021，所有采购件都齐套为 Y，否则 N）。</p>
        <!-- 全量重算为唯一模式（原增量模式实测更慢：要重算的工单比全量还多，且多读一遍旧行，已移除） -->
        <p class="calc-warn">全部重算：先清空当前账套/据点的物料计划档 sfakuc_t（排程工单档 sfahuc_t 不能清空，否则无从展开），再把全部工单展开重算，完成后把当前日期时间写入每张工单的 sfahuc024。</p>
        <!-- 全量重算时「仅处理未完成」恒禁用：清表后必须写入全部工单，否则已结案工单记录会丢失 -->
        <el-checkbox v-model="calc.onlyOpen" disabled>仅处理未结案 / 未完成工单（sfaastus='F' 且 余量 &gt; 0）</el-checkbox>
        <el-checkbox v-model="calc.forceUnmatched">强制处理采购件未关联请购单情况（库存 / 请购单 / 兜底自动匹配）</el-checkbox>
        <p class="calc-hint">勾选时按 A 库存 → B/C/D 请购单 → 兜底自动补请购单号与序号并落库；不勾选则只标示「是否关联请购单」Y/N，未关联行仍不落库。</p>
      </div>
      <div v-else>
        <el-progress :percentage="calc.percent" :status="calc.done ? (calc.failed ? 'exception' : 'success') : undefined" :stroke-width="16" />
        <p class="calc-stage">{{ calc.stage }}<span v-if="calc.elapsed" class="calc-elapsed">已用 {{ calc.elapsed }}</span></p>
        <ul class="calc-tasks">
          <li v-for="t in calcTasks" :key="t.key" :class="['calc-task', calcTaskStatus[t.key] || 'pending']">
            <span class="calc-task-dot"></span>
            <span class="calc-task-label">{{ t.label }}</span>
            <span v-if="calcTaskDetail[t.key]" class="calc-task-detail">{{ calcTaskDetail[t.key] }}</span>
            <span v-if="calcTaskElapsed[t.key]" class="calc-task-elapsed">{{ calcTaskElapsed[t.key] }}</span>
            <span v-if="calcTaskStatus[t.key] === 'done'" class="calc-task-check">✓</span>
            <el-progress
              v-if="calcTaskStatus[t.key] && calcTaskStatus[t.key] !== 'pending'"
              class="calc-task-bar"
              :percentage="calcTaskPercent[t.key] || 0"
              :indeterminate="calcTaskStatus[t.key] === 'active' && !(calcTaskPercent[t.key] > 0)"
              :duration="2"
              :stroke-width="4"
              :show-text="false"
              :status="calcTaskStatus[t.key] === 'done' ? 'success' : undefined"
            />
          </li>
        </ul>
        <p v-if="calc.summary" class="calc-summary">{{ calc.summary }}</p>
        <div v-if="calc.done && calc.skippedList.length" class="calc-skipped">
          <div class="calc-skipped-head">
            <span>以下 {{ calc.skippedList.length }} 行采购件未关联请购单，未写入 sfakuc_t</span>
            <el-button link type="primary" size="small" @click="calc.showSkipped = !calc.showSkipped">{{ calc.showSkipped ? '收起' : '查看清单' }}</el-button>
            <el-button link type="primary" size="small" @click="copySkippedList">复制</el-button>
          </div>
          <div v-if="calc.showSkipped" class="calc-skipped-body">
            <div v-for="(s, i) in calc.skippedList" :key="i" class="calc-skipped-row">
              {{ i + 1 }}. {{ s.sfaadocno }} / 项次 {{ s.sfbaseq }} / {{ s.itemno }} / {{ s.orderno }}-{{ s.orderseq }}
            </div>
          </div>
          <p class="calc-skipped-tip">这些行在计算完成时仍在右表，重新点「查询」后会消失；请在右表补选请购单后重新计算。</p>
        </div>
      </div>
      <template #footer>
        <el-button v-if="!calc.running && !calc.done" @click="calc.visible = false">取消</el-button>
        <el-button v-if="!calc.running && !calc.done" type="primary" @click="runAutoCalculate">开始计算</el-button>
        <el-button v-if="calc.running" @click="calc.cancelRequested = true">中止</el-button>
        <el-button v-if="calc.done && calc.failed && canRetryFlags" @click="retryKitFlags">仅重算齐套标志</el-button>
        <el-button v-if="calc.done" type="primary" @click="calc.visible = false">完成</el-button>
      </template>
    </el-dialog>

    <!-- 2026-12-06 物料齐套后台批处理进度（与主计划批处理进度窗口同款） -->
    <el-dialog
      v-model="kitBatch.dialog.visible"
      title="物料齐套后台计算进度"
      width="520px"
      :close-on-click-modal="false"
    >
      <el-progress :percentage="kitBatch.dialog.percent" :status="kitBatch.dialog.progressStatus" :stroke-width="16" />
      <p class="calc-stage">
        任务 {{ kitBatch.dialog.taskId || '—' }} · {{ kitBatch.dialog.stage || '等待处理' }}
        <span v-if="kitBatch.dialog.elapsedMs" class="calc-elapsed">已用 {{ formatKitBatchElapsed(kitBatch.dialog.elapsedMs) }}</span>
      </p>
      <p v-if="kitBatch.dialog.result" class="calc-summary">{{ kitBatch.dialog.result }}</p>
      <template #footer>
        <el-button @click="kitBatch.dialog.visible = false">关闭</el-button>
        <el-button v-if="kitBatch.dialog.cancelable" :loading="kitBatch.cancelling" @click="onCancelKitBatch">终止任务</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { reactive, ref, onMounted, onBeforeUnmount, nextTick } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import ProgressButton from './ProgressButton.vue' // 2026-12-07 后台进度按钮统一带实时进度条
import ShopSchedule from './ShopSchedule.vue'
import MaterialSchedule from './MaterialSchedule.vue'
import { WORK_ORDER_STATUS_MAP, queryWorkOrdersBatch, queryRequisitionByOrder, queryRequisitionByOrderBatch, fetchSavedSchedule, querySfakucColumns, querySubWorkOrder, querySubWorkOrderBatch, saveWorkOrderKits, calculateKitFlags, markKitFlagsY, clearMaterialPlan, queryCalcScope, deleteSfakucByWorkOrders, updateStockRowKits, updateSfahucCalcDate, submitMaterialKitBatch, queryMaterialKitBatchProgress, queryLatestMaterialKitBatch, cancelMaterialKitBatch } from '../api/pendingOrders.js'
import { queryDept } from '../api/budget.js'
import { canFunc, MODULE, FUNC } from '../permission.js'

/** 生成默认单号：年月日 + 001（与车间计划排程一致） */
const genDocNo = () => {
  const d = new Date()
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}${m}${day}001`
}

/**
 * 本地日期转 YYYY-MM-DD：与 el-date-picker 的 value-format 保持一致。
 * 坑点：不能用 toISOString()，它按 UTC 转换，东八区凌晨会偏移成前一天。
 */
const formatLocalDate = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`

/**
 * 2026-12-05 需求：物料计划排程单头「预计开工」默认 起=当天、止=当天+7天。
 * 口径：页面初始化时按浏览器当天动态算一次（不写死日期），仅作为查询默认值，用户仍可手动改/清空；
 * 起止用同一个基准日期计算，避免跨零点两次取 Date 导致范围错位。
 */
const defaultPlanStartRange = (() => {
  const start = new Date()
  const end = new Date(start)
  end.setDate(end.getDate() + 7)   // 自然日加 7 天，setDate 会自动处理跨月/跨年
  return { start: formatLocalDate(start), end: formatLocalDate(end) }
})()

/** 单头查询条件：与车间计划排程完全一致（仅预计开工默认范围按本页需求覆盖） */
const form = reactive({
  orderNo: genDocNo(),
  costCenter: [],
  customerOrderNo: '',
  orderSeq: '',
  site: 'NBYL',
  enterpriseCode: '60',
  workOrderNo: '',
  itemNo: '',
  // 新页面左右两表：both=都查；left=只查左侧车间排程表；right=只查右侧物料齐套表
  queryTarget: 'both',
  docDateStart: '',
  docDateEnd: '',
  // 预计开工范围：默认今天 ~ 今天+7天；查询时由 queryRight(cond) 同步给嵌入的车间排程表
  planStartStart: defaultPlanStartRange.start,
  planStartEnd: defaultPlanStartRange.end,
  planEndStart: '',
  planEndEnd: '',
  workOrderStatus: ['F', 'N']
})

const statusOptions = Object.keys(WORK_ORDER_STATUS_MAP).map(k => ({ value: k, label: WORK_ORDER_STATUS_MAP[k] }))

/** 成本中心下拉：与车间计划排程同源（/queryDept，ooeg003='3'） */
const deptOptions = ref([])
const deptLoading = ref(false)
const deptName = ref('')
let deptLoaded = false
let deptLoadPromise = null
const fetchAllDepts = async () => {
  if (deptLoaded) return deptLoadPromise
  if (deptLoading.value) return deptLoadPromise
  deptLoading.value = true
  deptLoadPromise = (async () => {
    try {
      const res = await queryDept({ ooefl001: '', ooefl003: '', ooeg003: '3' })
      const list = res.data?.master ?? res.data?.data ?? []
      const get = (obj, ...keys) => {
        for (const k of keys) {
          const hit = Object.keys(obj).find(x => x.toLowerCase() === k.toLowerCase())
          if (hit && obj[hit] != null && obj[hit] !== '') return obj[hit]
        }
        return ''
      }
      const options = list.map(item => {
        const code = get(item, 'ooefl001')
        const name = get(item, 'ooefl003')
        return { value: code, label: `${code} - ${name}` }
      })
      if (options.length) {
        deptOptions.value = options
        deptLoaded = true
      }
    } catch (err) {
      console.warn('加载成本中心失败:', err?.message || err)
      deptLoaded = false
    } finally {
      deptLoading.value = false
    }
  })()
  return deptLoadPromise
}
const handleCostCenterChange = (val) => {
  const vals = Array.isArray(val) ? val : (val ? [val] : [])
  const names = vals.map(v => {
    const found = deptOptions.value.find(o => o.value === v)
    return found ? found.label.split(' - ').slice(1).join(' - ') : v
  }).filter(Boolean)
  deptName.value = names.join(' / ')
}
const handleCostCenterVisible = (visible) => {
  if (visible) fetchAllDepts()
}

const shopRef = ref(null)
const matRef = ref(null)
const leftQuerying = ref(false)
const rightQuerying = ref(false)
const leftQueryPercent = ref(0)
const rightQueryPercent = ref(0)
const queryTimers = { left: null, right: null }
const queryStartAt = { left: 0, right: 0 }
const expanding = ref(false)

/** ERP 日期形如 'YYYY-MM-DD HH:mm:ss'，截到日期 */
const toDateStr = (v) => String(v ?? '').slice(0, 10)
/**
 * 2026-12-06 虚拟库存供应行口径：「库存」与「可供应库存」是同一类伪工单，
 * sfaa_t 无主档、无 BOM 可展开，齐套计算/左表点选联动一律同口径处理。
 * 集中成 Set 避免各处漏改（此前只判断「库存」，导致可供应库存行走真实工单分支查不到右表）。
 */
const STOCK_WORK_ORDERS = new Set(['库存', '可供应库存'])
const isStockWorkOrder = (wo) => STOCK_WORK_ORDERS.has(String(wo ?? '').trim())

/**
 * 左表工单号为「库存」/「可供应库存」的行不需要展开 BOM：直接把左表字段复制过来生成右表行。
 *   订单号/项次/审核码/品号/排程数量 原样带出；需求日期 = 左表需求日期(sfahuc022，缺省取开工日期)；
 *   开工日期 = 左表需求日期；成套数/是否齐套由 computeAvailability 按库存行公式算（2026-11-23 起不再固定 0/Y）；
 *   请购单号填「库存」、序号 0；可供应量由 computeAvailability 按
 *   M = 库存总量 − 更早开工/更高优先级（含锁定行）占用 合计、再按排程数量封顶 统一计算。
 * 排程数量落在 orderqty 且 sfba016=0：未领量口径 = 排程数量，库存行据此占用/封顶库存供应。
 * 坑点：sfaadocno 必须保留左表原始工单号（「库存」或「可供应库存」），否则点左表行按四键查右表时
 *       后端 sfakuc010 与左表工单号对不上，右表空；pmdocno 仍统一用「库存」占位（无真实请购单）。
 */
const buildStockRows = (selected = []) =>
  (Array.isArray(selected) ? selected : [])
    .filter(r => isStockWorkOrder(r?.workOrderNo))
    .map(r => {
      const qty = r.scheduleQty ?? ''
      const demand = toDateStr(r.sfahuc022 || r.estimatedStartDate)
      return {
        orderno: String(r.sourceOrderNo ?? '').trim(),
        orderseq: String(r.seq ?? '').trim(),
        sfaadocno: String(r.workOrderNo ?? '').trim(),
        sfaa019: demand,                    // 开工日期 = 左表需求日期
        sfaa020: '',
        sfbaseq: '',
        sfahucseq: String(r.sfahucseq ?? '').trim(),
        sfakucstus: String(r.sfahucstus ?? '').trim() || 'N',
        imaf013: '',                        // 补货策略右表按品号补齐（fillMakeType）
        produceQty: '',                     // 库存行不成套，公式不适用
        itemno: String(r.itemNo ?? '').trim(),
        orderqty: qty,                      // 排程数量：兼作可供应量封顶口径
        sfba016: 0,                         // 无已发料量 → 未领量 = 排程数量
        itemName: '',
        itemSpec: '',
        pmdocno: '库存',
        pmseq: '0',
        planqty: qty,
        reqdate: demand,                    // 需求日期 = 左表需求日期
        pmdbqty: '',
        recvqty: '',
        isStockRow: true
      }
    })
    .filter(r => r.itemno)

/**
 * 按 sfba_t 展开工单单身 → 组装右表行。
 * 采购件 imaf013='1'：按 订单号+订单序号+品号 关联请购单 pmdb_t。
 * 自制件('2') / 委外件('3') 及其他：按同样条件查对应生产工单 sfaa_t 代请购单
 *   （工单号→请购单号、sfaa012→请购数量、sfaa050→已收货数量、请购序号=0；查不到写「无对应工单」）。
 * 工单号为「库存」/「可供应库存」的左表行不展开，由 buildStockRows 直接生成右表行一并返回。
 * 手动「>」与「自动计算物料齐套性」共用，保证两种入口结果一致。
 * onProgress(ratio, text) 可选；stats 可选：回写采购/自制委外件行数、无对应工单数。
 */
const buildExpandedRows = async (selected, onProgress = null, stats = null) => {
  const stockRows = buildStockRows(selected)
  const valid = selected.filter(r => {
    const wo = String(r?.workOrderNo ?? '').trim()
    return wo && !isStockWorkOrder(wo)
  })
  if (!valid.length) return stockRows
  const ent = form.enterpriseCode || '60'
  const site = form.site || 'NBYL'

  // 1) 按工单号批量查 sfba_t 单身（/queryWorkOrdersBatch，一次传多张工单）。
  //    原实现逐工单一次请求、并发 6（浏览器同域 HTTP/1.1 连接上限），1201 张工单约 200 轮往返 ≈ 80s。
  //    改为每批 150 张、3 路并发，1201 张只需约 3 轮，往返次数从 1201 降到约 9。
  const headMap = new Map()
  const WO_BATCH = 150
  const WO_CONCURRENCY = 3
  let failedBatches = 0
  const woList = valid.map(r => String(r.workOrderNo).trim())
  const batches = []
  for (let i = 0; i < woList.length; i += WO_BATCH) batches.push(woList.slice(i, i + WO_BATCH))
  for (let i = 0; i < batches.length; i += WO_CONCURRENCY) {
    await Promise.all(batches.slice(i, i + WO_CONCURRENCY).map(async (batch) => {
      try {
        const res = await queryWorkOrdersBatch({ ent, site, workOrders: batch })
        if (res.data?.success === false) throw new Error(res.data?.message || '批量查询工单失败')
        const byWo = new Map()
        for (const h of (res.data?.head ?? [])) byWo.set(String(h.sfaadocno ?? '').trim(), h)
        for (const wo of batch) headMap.set(wo, byWo.get(wo) || null)
      } catch (err) {
        failedBatches++
        for (const wo of batch) headMap.set(wo, null)
      }
    }))
    const done = Math.min((i + WO_CONCURRENCY) * WO_BATCH, woList.length)
    if (onProgress) await onProgress(0.5 * done / woList.length, `展开工单单身 ${done}/${woList.length}`)
  }
  if (failedBatches) {
    ElMessage.warning(`展开工单单身有 ${failedBatches} 批请求失败，部分物料行可能缺失，请检查后端日志`)
  }

  // 2) 整理展开物料：按补货策略分采购件 / 自制委外件两路
  const pending = []
  let subCount = 0
  for (const r of valid) {
    const wo = String(r.workOrderNo).trim()
    const head = headMap.get(wo)
    const orderNo = String(r.sourceOrderNo ?? head?.sfaa022 ?? '').trim()
    const orderSeq = String(r.seq ?? head?.sfaa023 ?? '').trim()
    for (const d of (head?.detail || [])) {
      const itemNo = String(d.sfba006 ?? '').trim()
      if (!itemNo) continue
      const isPurchase = String(d.imaf013 ?? '').trim() === '1'
      if (!isPurchase) subCount++
      pending.push({
        wo, orderNo, orderSeq, itemNo, isPurchase,
        imaf013: d.imaf013 ?? '',                    // 补货策略：2=自制件，其需求日期取工单预计完工日
        sfbaseq: d.sfbaseq ?? '',                    // 工单项次
        sfahucseq: String(r.sfahucseq ?? '').trim(), // 工单优先级 → sfakuc015
        sfahucstus: String(r.sfahucstus ?? '').trim(), // 工单审核码 → sfakucstus
        qty: d.sfba013 ?? '',                        // 工单总应发量 sfba013
        issued: d.sfba016 ?? '',                     // 工单已发料量 sfba016
        produceQty: head?.sfaa012 ?? '',             // 主件生产数量 sfaa012（成套数公式，用但不落库）
        sfaa019: toDateStr(head?.sfaa019),
        sfaa020: toDateStr(head?.sfaa020)
      })
    }
  }
  if (stats) {
    stats.purchaseCount = pending.length - subCount
    stats.subWorkOrderCount = subCount
    stats.noSubWorkOrderCount = 0
  }
  if (!pending.length) return stockRows

  // 3) 关联：采购件→请购单；自制/委外件→对应生产工单。
  //    自制/委外件已批量（querySubWorkOrderBatch，ROW_NUMBER 一次算完）；
  //    采购件仍按「订单号+订单序号」去重逐个查（A1 再批量优化）。
  const keyOf = (p) => `${p.orderNo}||${p.orderSeq}||${p.itemNo}`
  const reqMap = new Map()
  const subMap = new Map()

  // 3a) 自制/委外件：收集去重 (订单号,序号,品号) key，分批 300 批量查询
  const subKeys = []
  const seenSub = new Set()
  for (const p of pending) {
    if (p.isPurchase) continue
    const k = keyOf(p)
    if (!seenSub.has(k)) {
      seenSub.add(k)
      subKeys.push({ orderno: p.orderNo, orderseq: p.orderSeq, itemno: p.itemNo })
    }
  }
  const SUB_BATCH = 300
  for (let i = 0; i < subKeys.length; i += SUB_BATCH) {
    const batch = subKeys.slice(i, i + SUB_BATCH)
    try {
      const res = await querySubWorkOrderBatch({ ent, site, keys: batch })
      const arr = res.data?.data ?? []
      for (const q of (Array.isArray(arr) ? arr : [])) {
        const k = `${String(q.orderno ?? '').trim()}||${String(q.orderseq ?? '').trim()}||${String(q.itemno ?? '').trim()}`
        if (!subMap.has(k)) subMap.set(k, q)
      }
    } catch (err) {
      // 失败批次不建 key，组装时按「无对应工单」处理（与原 catch 置 null 等价）
    }
    const done = Math.min(i + SUB_BATCH, subKeys.length)
    if (onProgress) await onProgress(0.5 + 0.25 * done / Math.max(subKeys.length, 1), `关联对应工单 ${done}/${subKeys.length}`)
  }

  // 3b) 采购件：按「订单号+订单序号」去重，分批 100 批量查该订单项次下全部品号的请购单，再按品号拆分回 reqMap
  //     （原实现逐个订单项次请求，全量时几百次往返；批量版 SQL 口径与单条版一致）
  const reqKeys = []
  const seenReqOrder = new Set()
  for (const p of pending) {
    if (!p.isPurchase) continue
    const ko = `${p.orderNo}||${p.orderSeq}`
    if (!seenReqOrder.has(ko)) { seenReqOrder.add(ko); reqKeys.push({ k: ko, orderno: p.orderNo, orderseq: p.orderSeq }) }
  }
  const normKo = (no, seq) => `${String(no ?? '').trim()}||${String(seq ?? '').trim()}`
  const REQ_BATCH = 100
  for (let i = 0; i < reqKeys.length; i += REQ_BATCH) {
    const batch = reqKeys.slice(i, i + REQ_BATCH)
    // 用去重时原始 key 回填，保证与 keyOf(p) 完全一致（不受 TRIM/空格差异影响）
    const origByNorm = new Map(batch.map((b) => [normKo(b.orderno, b.orderseq), b.k]))
    try {
      const res = await queryRequisitionByOrderBatch({ ent, site, keys: batch.map((b) => ({ orderno: b.orderno, orderseq: b.orderseq })) })
      const arr = res.data?.data ?? []
      for (const q of (Array.isArray(arr) ? arr : [])) {
        const item = String(q.itemno ?? '').trim()
        if (!item) continue
        const ko = origByNorm.get(normKo(q.orderno, q.orderseq)) ?? normKo(q.orderno, q.orderseq)
        const rk = `${ko}||${item}`
        if (!reqMap.has(rk)) reqMap.set(rk, [])
        reqMap.get(rk).push(q)
      }
    } catch (err) {
      // 失败批次不建 key，组装时按「无请购单」处理
    }
    const done = Math.min(i + REQ_BATCH, reqKeys.length)
    if (onProgress) await onProgress(0.75 + 0.25 * done / Math.max(reqKeys.length, 1), `关联请购单 ${done}/${reqKeys.length}`)
  }

  // 4) 组装右表行
  const rows = []
  let noSub = 0
  for (const p of pending) {
    const k = keyOf(p)
    const makeRow = (q, isSub) => ({
      orderno: p.orderNo,
      orderseq: p.orderSeq,
      sfaadocno: p.wo,
      sfaa019: p.sfaa019,
      sfaa020: p.sfaa020,
      sfbaseq: p.sfbaseq,
      sfahucseq: p.sfahucseq,
      sfakucstus: p.sfahucstus || 'N', // 审核码取自 sfahuc_t.sfahucstus，随保存落 sfakuc_t
      imaf013: p.imaf013 ?? '',    // 补货策略：展开来源已带，直接透传
      produceQty: p.produceQty,    // 供成套数计算，不落库
      itemno: p.itemNo,
      orderqty: p.qty,
      sfba016: p.issued,
      itemName: '',
      itemSpec: '',
      pmdocno: q?.pmdocno ?? '',
      pmseq: q?.pmseq ?? '',
      planqty: p.qty,
      reqdate: q?.reqdate ?? '',
      pmdbqty: q?.reqqty ?? '',
      recvqty: q?.recvqty ?? '',
      isSubWorkOrder: !!isSub    // 标记：sfakuc009 落库工单入库数
    })
    if (p.isPurchase) {
      const reqs = reqMap.get(k) || []
      if (Array.isArray(reqs) && reqs.length) {
        for (const q of reqs) rows.push(makeRow(q, false))
      } else {
        rows.push(makeRow(null, false))  // 无请购单仍保留物料行，供后续手工选请购单
      }
    } else {
      const sub = subMap.get(k)
      if (!sub?.sfaadocno) noSub++
      // 自制件(imaf013='2')：需求日期取该物料对应生产工单的预计完工日(sfaa020)；
      // 否则（委外件等）沿用原行为，需求日期留空由用户后续维护
      const reqdate = String(p.imaf013 ?? '').trim() === '2' ? toDateStr(sub?.sfaa020) : ''
      rows.push(makeRow({
        pmdocno: sub?.sfaadocno || '无对应工单',
        pmseq: '0',
        reqdate,
        reqqty: sub?.sfaa012 ?? '',
        recvqty: sub?.sfaa050 ?? ''
      }, true))
    }
  }
  if (stats) stats.noSubWorkOrderCount = noSub
  // 排程数量为 0 的明细行不落库、不参与计算（sfakuc016 落库值即 planqty；空值视为未填保留）。
  // 全量模式已先清空 sfakuc_t，历史 sfakuc016=0 旧行随之删除；此处保证本次计算后也不再写回 0 行。
  const notZeroSchedule = (r) => {
    const v = r?.planqty
    const empty = (v === null || v === undefined || String(v).trim() === '')
    return empty || Number(v) !== 0
  }
  return [...stockRows, ...rows].filter(notZeroSchedule)
}

/** 左表「>」：把勾选工单的展开结果追加到右表（不写库，点右表「保存」才落 sfakuc_t） */
const onExpandToRight = async () => {
  const selected = shopRef.value?.getSelectedRows?.() || []
  if (!selected.length) {
    ElMessage.warning('请先在左侧车间计划排程表勾选工单行')
    return
  }

  // 余量为 0 = 已入库完成：不展开物料，直接把这批工单的「齐套」「采购件齐套」置 Y
  const isDone = (r) => String(r.balanceQty ?? '').trim() !== '' && Number(r.balanceQty) <= 0
  const doneRows = selected.filter(isDone)
  const todoRows = selected.filter((r) => !isDone(r))
  let markedCount = 0
  if (doneRows.length) {
    try {
      const res = await markKitFlagsY({
        ent: form.enterpriseCode || '60',
        site: form.site || 'NBYL',
        workOrders: doneRows.map((r) => String(r.workOrderNo || '').trim()).filter(Boolean)
      })
      if (res?.data?.success) markedCount = doneRows.length
    } catch (e) {
      console.warn('[展开] 置齐套标志失败', e)
    }
  }
  if (!todoRows.length) {
    ElMessage.success(`勾选的 ${markedCount} 张工单已入库完成（余量 0），已直接置齐套 Y，无需展开物料`)
    return
  }

  clearWoFilter()   // 展开后能看到新增的物料行
  rightVisible.value = true   // 右表默认隐藏，展开时自动显示
  expanding.value = true
  try {
    const rows = await buildExpandedRows(todoRows)
    if (!rows.length) {
      ElMessage.warning('勾选的工单未查到 sfba_t 下阶物料')
      return
    }
    const added = await matRef.value?.addRows?.(rows) || 0
    const doneTip = markedCount ? `（另有 ${markedCount} 张已入库完成，已置齐套 Y）` : ''
    ElMessage.success(`已展开 ${todoRows.length} 张工单，新增 ${added} 行物料${rows.length > added ? `（跳过 ${rows.length - added} 行重复）` : ''}${doneTip}`)
  } finally {
    expanding.value = false
  }
}

/** 自动计算物料齐套性：进度对话框状态 */
const calc = reactive({
  visible: false, running: false, done: false, failed: false, cancelRequested: false,
  // fullRebuild=true 走全量重算（2026-11-23 起默认）：先清空 sfakuc_t 再全量展开，不走范围分析；false 走增量
  fullRebuild: true, onlyOpen: true, forceUnmatched: true, percent: 0, stage: '', summary: '',
  elapsed: '', skippedList: [], showSkipped: false
})
const openAutoCalculate = () => {
  if (calc.running) return
  calc.visible = true
  calc.done = false
  calc.failed = false
  calc.cancelRequested = false
  calc.percent = 0
  calc.stage = ''
  calc.elapsed = ''
  calc.summary = ''
  calc.skippedList = []
  calc.showSkipped = false
  calc.onlyOpen = true   // 每次打开都默认勾选「仅处理未结案/未完成工单」（全量重算模式下会被忽略并禁用）
  calc.fullRebuild = true   // 每次打开都默认全量重算（速度已优化），仍可手动取消改走增量
  resetCalcTasks()
}
/** 复制未落库清单（HTTP 环境下 navigator.clipboard 可能不可用，退化到临时 textarea） */
const copySkippedList = async () => {
  const header = '序号\t工单号\t工单项次\t品号\t订单号\t订单序号'
  const lines = calc.skippedList.map((s, i) => `${i + 1}\t${s.sfaadocno}\t${s.sfbaseq}\t${s.itemno}\t${s.orderno}\t${s.orderseq}`)
  const text = [header, ...lines].join('\n')
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text)
    } else {
      const ta = document.createElement('textarea')
      ta.value = text
      ta.style.position = 'fixed'
      ta.style.opacity = '0'
      document.body.appendChild(ta)
      ta.select()
      document.execCommand('copy')
      document.body.removeChild(ta)
    }
    ElMessage.success(`已复制 ${calc.skippedList.length} 行清单`)
  } catch (e) {
    ElMessage.warning('复制失败，请展开清单手动选取')
  }
}
/** 更新进度并让出一帧，保证进度条可见地推进 */
let lastProgressTickAt = 0
const setCalcProgress = async (percent, stage) => {
  calc.percent = Math.max(0, Math.min(100, Math.round(percent)))
  if (stage) calc.stage = stage
  // 上千批回调时不必每批都 await nextTick：限制 120ms 一次，进度条仍平滑，主线程负担大幅下降
  const now = Date.now()
  if (now - lastProgressTickAt >= 120) {
    lastProgressTickAt = now
    await nextTick()
  }
}
const ensureNotCancelled = () => {
  if (calc.cancelRequested) throw new Error('已中止计算')
}
/** 自动计算的分段任务（进度对话框按任务展示，代替单一百分比，避免慢步骤「卡在 98%」无线索） */
const calcTasks = [
  { key: 'check', label: '检查数据库字段' },
  { key: 'scope', label: '分析工单计算范围' },
  { key: 'query', label: '查询车间排程工单' },
  // 清理已结案/已入完库工单在物料计划档 sfakuc_t 的残留行，并让这些工单不参与展开回写
  { key: 'clean', label: '清理已结案/已入库工单记录' },
  { key: 'expand', label: '展开工单单身并整理' },
  { key: 'replace', label: '加入右表并补齐联动列' },
  { key: 'compute', label: '计算可供应量与成套数' },
  { key: 'unmatched', label: '处理采购件未关联请购单' },
  { key: 'save', label: '分批保存物料计划' },
  { key: 'kits', label: '回写工单齐套数' },
  { key: 'flags', label: '计算是否齐套标志' },
  { key: 'stock-flag', label: '回写库存行齐套结果' },
  { key: 'calcdate', label: '回写工单计算日期' }
]
const calcTaskStatus = reactive({})
const calcTaskDetail = reactive({})
const calcTaskPercent = reactive({})   // 各任务子进度（0-100；分批任务随批次推进，单请求任务靠 indeterminate 动画）
const calcTaskElapsed = reactive({})   // 各任务耗时（进行中实时刷新，完成后定格）
const taskStartAt = {}
let calcStartedAt = 0
let elapsedTimer = null
const fmtElapsed = (ms) => {
  const sec = Math.max(0, ms) / 1000
  return sec < 60 ? `${sec.toFixed(1)}s` : `${Math.floor(sec / 60)}m${String(Math.round(sec % 60)).padStart(2, '0')}s`
}
const startElapsedTimer = () => {
  stopElapsedTimer()
  calcStartedAt = Date.now()
  calc.elapsed = '0.0s'
  elapsedTimer = setInterval(() => {
    calc.elapsed = fmtElapsed(Date.now() - calcStartedAt)
    const active = calcTasks.find(t => calcTaskStatus[t.key] === 'active')
    if (active && taskStartAt[active.key]) calcTaskElapsed[active.key] = fmtElapsed(Date.now() - taskStartAt[active.key])
  }, 500)
}
const stopElapsedTimer = () => {
  if (elapsedTimer) { clearInterval(elapsedTimer); elapsedTimer = null }
  if (calcStartedAt) {
    calc.elapsed = fmtElapsed(Date.now() - calcStartedAt)
    const active = calcTasks.find(t => calcTaskStatus[t.key] === 'active')
    if (active && taskStartAt[active.key]) calcTaskElapsed[active.key] = fmtElapsed(Date.now() - taskStartAt[active.key])
  }
}
const resetCalcTasks = () => {
  for (const t of calcTasks) {
    calcTaskStatus[t.key] = 'pending'
    calcTaskDetail[t.key] = ''
    calcTaskPercent[t.key] = 0
    calcTaskElapsed[t.key] = ''
    delete taskStartAt[t.key]
  }
}
/** 进入某阶段：把此前 active 的阶段置 done，本阶段置 active */
const enterCalcTask = (key, detail = '') => {
  for (const t of calcTasks) {
    if (calcTaskStatus[t.key] === 'active') calcTaskStatus[t.key] = 'done'
  }
  calcTaskStatus[key] = 'active'
  calcTaskPercent[key] = 0
  taskStartAt[key] = Date.now()
  calcTaskElapsed[key] = '0.0s'
  if (detail) calcTaskDetail[key] = detail
}
/** 更新某任务的子进度（ratio 0~1，封顶 99，满 100 由 finishCalcTask 置） */
const setCalcTaskPercent = (key, ratio) => {
  calcTaskPercent[key] = Math.min(99, Math.max(0, Math.round(ratio * 100)))
}
const finishCalcTask = (key, detail = '') => {
  calcTaskStatus[key] = 'done'
  calcTaskPercent[key] = 100
  if (taskStartAt[key]) calcTaskElapsed[key] = fmtElapsed(Date.now() - taskStartAt[key])
  if (detail) calcTaskDetail[key] = detail
}

/** 最后一次「是否齐套标志」的计算范围（用于失败后仅重算标志，无需重跑全流程） */
let lastFlagScope = null
const canRetryFlags = ref(false)

/**
 * 分批回写「是否齐套」标志：按本次计算的工单集合切片提交，
 * 把原来「整据点一次大事务」拆成多笔小事务，避免长时间行锁与卡在 96%。
 */
const runKitFlagBatches = async (ent, site, workOrders, onProgress) => {
  const scope = [...new Set((workOrders || []).map(v => String(v).trim()).filter(Boolean))]
  const BATCH = 200
  const total = { sfakuc: 0, sfahuc: 0, purchase: 0 }
  const apply = (data) => {
    if (data?.success === false) throw new Error(data?.message || '计算是否齐套失败')
    total.sfakuc += Number(data?.sfakucUpdated ?? 0)
    total.sfahuc += Number(data?.sfahucUpdated ?? 0)
    total.purchase += Number(data?.sfahucPurchaseUpdated ?? 0)
  }
  // 坑点：空集合绝不能调用 calculateKitFlags 不带 workOrders 的分支——
  // 后端会把该 ent/site 下全部工单的标志都重算一遍（越权更新）。
  // 纯三项计算场景下若本次没有工单，直接返回即可。
  if (!scope.length) return total
  for (let i = 0; i < scope.length; i += BATCH) {
    const batch = scope.slice(i, i + BATCH)
    apply((await calculateKitFlags({ ent, site, workOrders: batch })).data)
    onProgress?.(Math.min(i + BATCH, scope.length), scope.length)
  }
  return total
}

/**
 * 增量计算范围：
 *   - sfahuc024 为空（从未计算）的工单必须重算；
 *   - sfahuc024 <= sfahucmoddt（计算后被修改）的工单，其最早开工日期作为阈值 sfaa019_m；
 *     开工日期为空（排库存）的工单虽然也算被修改、自身要重算，但不参与最小开工日期阈值的计算；
 *   - 开工日期 >= 阈值的工单全部重算（它们排在修改工单之后，库存占用会受影响）；
 *   - 开工日期 < 阈值 且已计算未修改的工单不重算（不展开/不保存/不回写 sfahuc024），
 *     但仍要参与「计算可供应量与成套数 / 回写工单齐套数 / 计算是否齐套标志」三项（用户补充规则）；
 *   - 其余工单不重算，旧 sfakuc_t 记录保持不变。
 * 返回 needCalc / needCalcSet / earlyCalc / earlySet / groups(订单号+序号，按整组删旧行) / groupSet。
 */
const computeCalcScope = (list) => {
  const arr = Array.isArray(list) ? list : []
  const text = (v) => String(v ?? '').trim()
  let neverCount = 0, modifiedCount = 0
  const modifiedDates = []
  const modifiedWoSet = new Set()   // 被修改的工单（含开工日期为空的库存行），自身都要重算
  for (const r of arr) {
    const wo = text(r.wo)
    if (!wo) continue
    if (!text(r.calcDate)) { neverCount++; continue }
    if (text(r.modDate) && text(r.calcDate) <= text(r.modDate)) {
      modifiedCount++
      modifiedWoSet.add(wo)
      const d = text(r.workDate).slice(0, 10)
      // 开工日期为空 = 排了库存的工单，不能参与最小开工日期阈值计算
      if (/^\d{4}-\d{2}-\d{2}$/.test(d)) modifiedDates.push(d)
    }
  }
  modifiedDates.sort()
  const threshold = modifiedDates[0] || ''
  const needCalc = [], earlyCalc = [], groups = new Map()
  for (const r of arr) {
    const wo = text(r.wo)
    if (!wo) continue
    const calcDate = text(r.calcDate)
    const workDate = text(r.workDate).slice(0, 10)
    // 未计算 / 自身被修改 / 开工日期在阈值之后（开工日期为空者不参与阈值比较）
    const need = !calcDate || modifiedWoSet.has(wo) ||
      (!!threshold && /^\d{4}-\d{2}-\d{2}$/.test(workDate) && workDate >= threshold)
    if (!need) {
      // 早期工单：已计算、未修改、开工日期有效，且（有阈值时）早于阈值。
      // 用户规则：这类工单不重算展开，但三项齐套计算照做。
      // 坑点：无阈值（没有任何被修改工单）时，所有已计算且开工日期有效的工单都算早期工单，
      //       否则「分析范围 0 张」会短路掉整个流程，三项计算永远不执行（2026-11-23 实测问题）。
      //       开工日期为空（排库存）的工单仍不参与，保持与阈值口径一致。
      const validDate = /^\d{4}-\d{2}-\d{2}$/.test(workDate)
      if (validDate && (!threshold || workDate < threshold)) earlyCalc.push(wo)
      continue
    }
    needCalc.push(wo)
    const orderNo = text(r.orderNo), orderSeq = text(r.orderSeq)
    if (orderNo && orderSeq) {
      const k = `${orderNo}||${orderSeq}`
      if (!groups.has(k)) groups.set(k, { orderNo, orderSeq })
    }
  }
  const groupList = [...groups.values()]
  return {
    needCalc, needCalcSet: new Set(needCalc),
    earlyCalc, earlySet: new Set(earlyCalc), groups: groupList,
    groupSet: new Set(groupList.map(g => `${g.orderNo}||${g.orderSeq}`)),
    neverCount, modifiedCount, threshold
  }
}

/**
 * 自动计算物料齐套性：
 *  1) 全部重算模式（calc.fullRebuild=true，2026-11-23 起默认）：先清空当前账套/据点的 sfakuc_t，所有工单都参与展开；
 *     增量模式（取消勾选）：按 sfahuc024 / sfahucmoddt / sfaa019 分析需要重算的工单，不清空 sfakuc_t；
 *     坑点：清空的是物料计划档 sfakuc_t，排程工单档 sfahuc_t 绝不能清（清了就没有工单可展开）。
 *  2) 不录任何条件全量查询车间排程工单（用于库存占用计算；可选只取 sfaastus='F' 且余量>0）
 *  3) 展开工单单身 + 关联请购单，整体替换右表，计算可供应量/成套数
 *  4) 增量：按重算工单的「订单号+订单序号」整组删除旧记录再只保存这些组；
 *     全量：表已清空，直接保存全部行，跳过删旧步骤（避免无谓的 DELETE 往返）。
 *  5) 回写本次实际展开工单的 sfahuc024 = 当前时间（库存行「库存」不是真工单，排除）
 */
const runAutoCalculate = async () => {
  const ent = form.enterpriseCode || '60'
  const site = form.site || 'NBYL'
  try {
    await ElMessageBox.confirm(
      calc.fullRebuild
        ? `将先清空账套 ${ent} / 据点 ${site} 的物料计划档 sfakuc_t（排程工单档 sfahuc_t 不清空），再把全部工单展开重算，完成后回写每张工单的 sfahuc024。此操作耗时较长，确认继续？`
        : `将按工单最后计算日期(sfahuc024)与修改日期分析增量范围：只重算「从未计算」及「计算后被修改的工单所在开工日期之后」的工单，其余工单的物料计划档记录保持不变。确认继续？`,
      calc.fullRebuild ? '自动计算物料齐套性（全部重算）' : '自动计算物料齐套性（增量）',
      { type: 'warning', confirmButtonText: '确认计算', cancelButtonText: '取消' }
    )
  } catch (e) {
    return
  }
  clearWoFilter()   // 自动计算是全量重建，先取消过滤避免只看到单个工单
  calc.running = true
  startElapsedTimer()
  calc.done = false
  calc.failed = false
  calc.cancelRequested = false
  lastFlagScope = null
  canRetryFlags.value = false
  try {
    // 0) 前置检查：新增列必须齐备，否则写入会失败
    enterCalcTask('check')
    await setCalcProgress(2, '正在检查数据库字段 ...')
    const colRes = await querySfakucColumns()
    if (colRes.data?.success === false) throw new Error(colRes.data?.message || '字段检查失败')
    const missingCols = colRes.data?.missing ?? []
    if (missingCols.length) throw new Error('数据库缺少字段：' + missingCols.join('、') + '，请联系 DBA 加列后重试')
    finishCalcTask('check')

    // 1) 计算范围：全量重算先清空 sfakuc_t（只清物料计划档，sfahuc_t 工单档保留），
    //    跳过范围分析；增量模式维持原有分析逻辑，无任何需重算工单时直接结束。
    enterCalcTask('scope')
    let scope = null
    let clearedCount = 0
    if (calc.fullRebuild) {
      await setCalcProgress(4, '正在清空物料计划档 sfakuc_t ...')
      const clearRes = await clearMaterialPlan({ ent, site })
      if (clearRes.data?.success === false) throw new Error(clearRes.data?.message || '清空物料计划档失败')
      clearedCount = Number(clearRes.data?.deleteCount ?? 0)
      // needCalcSet=null 作为「全部工单都参与」的标记，后续统一用 shouldRecalc 判断
      scope = { needCalc: [], needCalcSet: null, neverCount: 0, modifiedCount: 0, threshold: '' }
      finishCalcTask('scope', `已清空 sfakuc_t ${clearedCount} 行，全部工单重算`)
    } else {
      await setCalcProgress(4, '正在分析工单计算范围 ...')
      const scopeRes = await queryCalcScope({ ent, site })
      if (scopeRes.data?.success === false) throw new Error(scopeRes.data?.message || '计算范围查询失败')
      scope = computeCalcScope(scopeRes.data?.list ?? [])
      finishCalcTask('scope', `需重算 ${scope.needCalc.length} 张（未计算 ${scope.neverCount} / 已修改 ${scope.modifiedCount} / 开工阈值 ${scope.threshold || '无'}）；三项计算 ${scope.earlyCalc.length} 张（早期工单）`)
      // 只有「既没有重算工单、也没有三项计算工单」才算真正无需计算。
      // 坑点：早期工单虽不展开/不保存，但仍需走后续 query→展开→compute→回写 流程才能算三项，
      //       所以只要 earlyCalc 非空就不能短路（2026-11-23 实测 0 重算时三项计算被跳过）。
      if (!scope.needCalc.length && !scope.earlyCalc.length) {
        await setCalcProgress(100, '无需重算')
        calc.summary = `账套 ${ent} / 据点 ${site}：没有需要重算或三项计算的工单，物料计划档未改动`
        calc.done = true
        ElMessage.success('没有需要计算的工单，物料计划档未改动')
        return
      }
    }
    // 是否参与「展开/保存/sfahuc024 回写」：全量重算时所有工单都算；增量时只算分析范围内的工单
    const shouldRecalc = (wo) => calc.fullRebuild || !!scope.needCalcSet.has(wo)
    // 是否参与「三项齐套计算」（可供应量成套数/齐套数回写/齐套标志）：
    // 在重算范围基础上，额外包含开工日期 < 阈值 的早期工单（用户补充规则）。
    // 坑点：全量重算模式下 earlySet 不存在（未分析范围），但此时 shouldRecalc 恒 true，已经全覆盖。
    const shouldCalcKits = (wo) => shouldRecalc(wo) || !!scope.earlySet?.has(wo)
    ensureNotCancelled()

    // 2) 不录任何条件，全量查询车间排程工单（querySfahuc）
    //    工单号为「库存」/「可供应库存」的行不参与展开，按左表字段直接生成右表行（buildStockRows）
    enterCalcTask('query')
    await setCalcProgress(8, '正在全量查询车间排程工单 ...')
    const res = await fetchSavedSchedule({ enterpriseCode: ent, site })
    const all = res.data?.master ?? res.data?.data ?? []
    const woMap = new Map()
    const stockEntries = []
    let zeroScheduleCount = 0
    for (const r of all) {
      const wo = String(r.sfahuc001 ?? '').trim()
      if (!wo) continue
      // 排程数量 sfahuc016 为 0 的行不参与计算（工单行与库存行都排除；空值视为未填、不排除）。
      // 全量模式开始已清空整张 sfakuc_t，历史上 sfakuc016=0 的旧行随之删除；此处保证计算后也不再写回 0 行。
      const schedRaw = r.sfahuc016
      const schedEmpty = (schedRaw === null || schedRaw === undefined || String(schedRaw).trim() === '')
      if (!schedEmpty && Number(schedRaw) === 0) { zeroScheduleCount++; continue }
      if (isStockWorkOrder(wo)) {
        stockEntries.push({
          workOrderNo: wo,
          sourceOrderNo: String(r.sfahuc004 ?? '').trim(),
          seq: String(r.sfahuc005 ?? '').trim(),
          itemNo: String(r.sfahuc002 ?? '').trim(),
          sfahucseq: String(r.sfahucseq ?? '').trim(),
          sfahucstus: String(r.sfahucstus ?? '').trim(),
          scheduleQty: r.sfahuc016 ?? '',
          sfahuc022: r.sfahuc022 ?? ''
        })
        continue
      }
      // 全部重算必须忽略「仅处理未完成」：表已清空，若仍按状态过滤，
      // 已结案工单的旧记录被清掉又不再写入，会直接丢数据。
      if (calc.onlyOpen && !calc.fullRebuild) {
        if (!(String(r.sfaastus ?? '').trim() === 'F' && Number(r['余量'] ?? 0) > 0)) continue
      }
      if (!woMap.has(wo)) {
        woMap.set(wo, {
          workOrderNo: wo,
          sourceOrderNo: String(r.sfahuc004 ?? '').trim(),
          seq: String(r.sfahuc005 ?? '').trim(),
          sfahucseq: String(r.sfahucseq ?? '').trim(),
          sfahucstus: String(r.sfahucstus ?? '').trim() // 工单审核码 → sfakuc_t.sfakucstus
        })
      }
    }
    // 2.5) 清理「已结案 / 已入完库」工单（sfaastus<>'F' 或 余量=sfaa012-sfaa050<=0）：
    //      用户规则：这些工单不应出现在物料计划档右表，自动计算开始时按 sfaa_t 现状清掉其 sfakuc_t 行，
    //      并且本次不参与展开 / 保存 / 齐套数 / 标志 / 计算日期回写。
    //      坑点：必须按工单号(sfakuc010)精确删，不能按订单项次整组删（会误删同组未完成工单）。
    enterCalcTask('clean')
    await setCalcProgress(9, '正在清理已结案 / 已入库工单的物料计划档记录 ...')
    const closedWorkOrders = []
    for (const r of all) {
      const wo = String(r.sfahuc001 ?? '').trim()
      if (!wo || isStockWorkOrder(wo)) continue
      const status = String(r.sfaastus ?? '').trim()
      const remain = Number(r['余量'] ?? 0) || 0
      if (status !== 'F' || remain <= 0) closedWorkOrders.push(wo)
    }
    const closedSet = new Set(closedWorkOrders)
    let cleanedCount = 0
    if (closedSet.size) {
      // 全部重算模式前面已 clearMaterialPlan 清空整表，无需再按工单删（但工单仍要排除，避免重新写入）
      if (!calc.fullRebuild) {
        const cleanRes = await deleteSfakucByWorkOrders({ ent, site, workOrders: closedWorkOrders })
        if (cleanRes.data?.success === false) throw new Error(cleanRes.data?.message || '清理结案工单记录失败')
        cleanedCount = Number(cleanRes.data?.deleted ?? 0)
      }
      for (const wo of closedSet) woMap.delete(wo)
    }
    ensureNotCancelled()
    finishCalcTask('clean', `排除 ${closedSet.size} 张（结案/已入库），清理旧行 ${cleanedCount} 行`)

    const selected = [...woMap.values(), ...stockEntries]
    if (!selected.length) throw new Error('没有可计算的工单 / 库存行')
    finishCalcTask('query', `查询到 ${woMap.size} 张工单、${stockEntries.length} 行库存；排除排程数量 0 的 ${zeroScheduleCount} 行`)
    ensureNotCancelled()

    // 3) 依次展开：采购件关联请购单，自制/委外件用对应工单代请购单
    enterCalcTask('expand')
    const expandStats = { purchaseCount: 0, subWorkOrderCount: 0, noSubWorkOrderCount: 0 }
    let rows = [], added = 0
    if (calc.fullRebuild) {
      // 全量模式：展开全部工单 + 整体替换右表（原逻辑）
      rows = await buildExpandedRows(selected, async (ratio, text) => {
        ensureNotCancelled()
        setCalcTaskPercent('expand', ratio)
        await setCalcProgress(8 + 47 * ratio, text)
      }, expandStats)
      if (!rows.length) throw new Error('库存行与工单展开均未产生物料行')
      ensureNotCancelled()
      finishCalcTask('expand', `展开 ${rows.length} 行`)

      // 4) 整体替换右表，补齐品名规格 / 库存总数量等联动列
      enterCalcTask('replace')
      await setCalcProgress(56, `正在把 ${rows.length} 行物料加入右表 ...`)
      added = await matRef.value?.replaceRows?.(rows, async (info) => {
        ensureNotCancelled()
        setCalcTaskPercent('replace', info.done / Math.max(1, info.total))
        await setCalcProgress(56 + 6 * info.done / Math.max(1, info.total), `补齐品名规格 ${info.done}/${info.total}`)
      }) || 0
      ensureNotCancelled()
      finishCalcTask('replace', `加入右表 ${added} 行`)
    } else {
      // 增量模式：不变工单的 BOM 结构/请购单关联从 sfakuc_t 复用（不重新展开），
      //           只重新展开「变更/新增」工单；但未领量 sfba016 不落库、车间实时变动，
      //           必须对所有工单全量刷新最新值，否则成套计算会用 sfakuc014 旧快照算错。
      // 3a) 加载 sfakuc_t 现有全部行到右表（行结构复用，省掉不变工单的 sfba_t 查询 + 请购单关联）
      await setCalcProgress(8, '正在加载已有物料计划行（行结构复用）...')
      const loaded = await matRef.value?.loadAllSfakucRowsForCalc?.(async () => {
        ensureNotCancelled()
        setCalcTaskPercent('expand', 0.2)
      }) ?? 0
      ensureNotCancelled()
      // 3b) 从右表删除「重算工单 + 库存/可供应库存」的旧行（为重新展开腾位，避免库存行重复），其余工单保留在内存中
      const removed = matRef.value?.removeRowsByWorkOrders?.([...scope.needCalcSet, ...STOCK_WORK_ORDERS]) ?? 0
      // 3c) 只展开重算工单 + 库存行（两类伪工单均无 BOM，每次轻量重建）
      const recalcSelected = selected.filter(o => {
        const wo = String(o.workOrderNo ?? '').trim()
        return isStockWorkOrder(wo) || shouldRecalc(wo)
      })
      let expandDetail = `加载已有行 ${loaded}，删除重算工单旧行 ${removed}`
      if (recalcSelected.length) {
        rows = await buildExpandedRows(recalcSelected, async (ratio, text) => {
          ensureNotCancelled()
          setCalcTaskPercent('expand', 0.2 + 0.8 * ratio)
          await setCalcProgress(8 + 47 * (0.2 + 0.8 * ratio), text)
        }, expandStats)
        expandDetail += `；展开 ${rows.length} 行（${recalcSelected.length} 张工单）`
      }
      if (!rows.length && !loaded) throw new Error('库存行与工单展开均未产生物料行')
      ensureNotCancelled()
      finishCalcTask('expand', expandDetail)

      // 4) 把重算工单的新展开行追加进右表（与加载的旧行合并），再全量刷新未领量 / 补优先级
      enterCalcTask('replace')
      let mergedCount = 0
      if (rows.length) {
        await setCalcProgress(56, `正在把 ${rows.length} 行重算工单物料合并入右表 ...`)
        mergedCount = await matRef.value?.addRowsForCalc?.(rows, async (info) => {
          ensureNotCancelled()
          setCalcTaskPercent('replace', info.done / Math.max(1, info.total))
          await setCalcProgress(56 + 3 * info.done / Math.max(1, info.total), `合并右表 ${info.done}/${info.total}`)
        }) || 0
      }
      ensureNotCancelled()
      // 全量刷新未领量：所有非库存工单（sfba016 实时变动，必须覆盖旧值，否则成套计算用 sfakuc014 旧快照算错）
      const allWoNos = [...woMap.keys()]
      const unissuedHit = allWoNos.length
        ? await matRef.value?.refreshUnissuedBatch?.(allWoNos, ent, site, async (info) => {
            ensureNotCancelled()
            await setCalcProgress(59 + 2 * info.hit / Math.max(1, info.total), `刷新未领量 ${info.hit}/${info.total}`)
          }) ?? 0
        : 0
      ensureNotCancelled()
      // 补优先级 sfahucseq（从 sfakuc_t 加载的旧行缺该字段，computeAvailability 排序依赖它）
      const woPriorityMap = {}
      for (const [wo, info] of woMap) woPriorityMap[wo] = info.sfahucseq
      matRef.value?.applyWoPriority?.(woPriorityMap)
      added = mergedCount
      finishCalcTask('replace', `合并 ${mergedCount} 行；刷新未领量 ${unissuedHit} 行`)
    }
    ensureNotCancelled()

    // 5) 计算库存可供应量(sfakuc017)、成套数(sfakuc018)与各工单最小套数
    enterCalcTask('compute')
    await setCalcProgress(64, '正在计算库存可供应量与成套数 ...')
    const kits = await matRef.value?.computeAvailability?.() || []
    ensureNotCancelled()
    finishCalcTask('compute', `算出 ${kits.length} 张工单齐套数`)

    // 5.5) 独立任务：是否强制处理采购件未关联请购单（对话框选项，默认勾选）。
    // 必须在 compute 之后（A 档要用 sfakuc017 库存可供应量）、save 之前（改写请购单号/序号后随保存落库）。
    enterCalcTask('unmatched')
    if (calc.forceUnmatched) {
      await setCalcProgress(65, '正在按 A→B→C→D→兜底 处理采购件未关联请购单 ...')
      const m = await matRef.value?.assignUnmatchedRequisitions?.({ force: true }) || {}
      ensureNotCancelled()
      finishCalcTask('unmatched', `未关联 ${m.total ?? 0} 行：库存 ${m.stock ?? 0} / 请购单 ${m.byReq ?? 0} / 兜底 ${m.fallback ?? 0}`)
    } else {
      // 不强制处理：右表在 replaceRows 阶段已标示 sfakuc020 的 Y/N，此处不改写请购单号/序号
      finishCalcTask('unmatched', '已跳过（未勾选，仅标示 Y/N）')
    }
    ensureNotCancelled()

    // 6) 保存：
    //    全量：表已清空（clearedCount），直接保存全部行、跳过逐行判重。
    //    增量：分两类 —— (a) 重算工单按工单号精确删旧行后快速 insert 新行；
    //                    (b) 不变工单（未重新展开）只回写齐套结果，且跳过落库值未变更的行（建议#2）。
    //    坑点：selected 里的「库存」/「可供应库存」是虚拟行，不是真工单，不能拿去回写 sfahuc024。
    const actualWorkOrders = selected.map(o => String(o.workOrderNo ?? '').trim())
      .filter(wo => wo && !isStockWorkOrder(wo) && shouldRecalc(wo))
    enterCalcTask('save')
    await setCalcProgress(66, '正在写入物料计划档 ...')
    let deletedCount = 0
    let stat
    if (calc.fullRebuild) {
      // 全量：表已清空，保存全部行、跳过逐行判重（撞主键后端兜底）
      stat = await matRef.value?.saveAllInBatches?.(async (info) => {
        ensureNotCancelled()
        setCalcTaskPercent('save', info.done / Math.max(1, info.total))
        await setCalcProgress(66 + 20 * info.done / Math.max(1, info.total), `保存 ${info.done}/${info.total} 行`)
      }, 500, true, null)
    } else {
      // 增量 (a)：重算工单 —— 按工单号精确删旧行（不误删同订单项次组的未变工单），再快速 insert 新行
      const recalcWoSet = new Set(actualWorkOrders)
      if (recalcWoSet.size) {
        const delRes = await deleteSfakucByWorkOrders({ ent, site, workOrders: [...recalcWoSet] })
        if (delRes.data?.success === false) throw new Error(delRes.data?.message || '删除重算工单旧记录失败')
        deletedCount = Number(delRes.data?.deleted ?? 0)
      }
      ensureNotCancelled()
      const statA = await matRef.value?.saveAllInBatches?.(async (info) => {
        ensureNotCancelled()
        setCalcTaskPercent('save', info.done / Math.max(1, info.total))
        await setCalcProgress(66 + 10 * info.done / Math.max(1, info.total), `保存重算工单 ${info.done}/${info.total} 行`)
      }, 500, true, null, recalcWoSet, false) ?? {}
      // 增量 (b)：不变工单（未重新展开）—— 只回写齐套结果，跳过落库值未变更的行（建议#2）
      const unchangedWoSet = new Set()
      for (const o of selected) {
        const wo = String(o.workOrderNo ?? '').trim()
        if (wo && !isStockWorkOrder(wo) && !shouldRecalc(wo)) unchangedWoSet.add(wo)
      }
      let statB = {}
      if (unchangedWoSet.size) {
        statB = await matRef.value?.saveAllInBatches?.(async (info) => {
          ensureNotCancelled()
          setCalcTaskPercent('save', info.done / Math.max(1, info.total))
          await setCalcProgress(76 + 10 * info.done / Math.max(1, info.total), `回写齐套结果 ${info.done}/${info.total} 行`)
        }, 500, false, null, unchangedWoSet, true) ?? {}
      }
      stat = {
        saved: (statA.saved ?? 0) + (statB.saved ?? 0),
        insertCount: (statA.insertCount ?? 0) + (statB.insertCount ?? 0),
        updateCount: (statA.updateCount ?? 0) + (statB.updateCount ?? 0),
        skipCount: (statA.skipCount ?? 0) + (statB.skipCount ?? 0),
        skipped: (statA.skipped ?? 0) + (statB.skipped ?? 0),
        skippedList: [...(statA.skippedList ?? []), ...(statB.skippedList ?? [])],
        merged: (statA.merged ?? 0) + (statB.merged ?? 0)
      }
    }
    ensureNotCancelled()
    finishCalcTask('save', `${calc.fullRebuild ? `清空旧行 ${clearedCount}` : `删除旧行 ${deletedCount}`}；保存 ${stat?.saved ?? 0} 行`)

    // 7) 回写工单齐套数 sfahuc017：三项计算范围 = 重算工单 + 开工日期<阈值的早期工单。
    //    早期工单不展开/不保存 sfakuc_t，但其右表行仍在内存中参与可供应量与成套数计算（上一步已算），
    //    因此这里把新的工单齐套数回写到 sfahuc_t.sfahuc017。
    const kitsToSave = kits.filter(k => shouldCalcKits(String(k.workOrderNo ?? '').trim()))
    enterCalcTask('kits', `回写 ${kitsToSave.length} 张工单齐套数`)
    let kitUpdated = 0
    if (kitsToSave.length) {
      // 后端已按批合并成一条 CASE UPDATE，批越大越省往返；200 个工单 / 条仍在安全范围内
      const BATCH = 200
      for (let i = 0; i < kitsToSave.length; i += BATCH) {
        ensureNotCancelled()
        const batch = kitsToSave.slice(i, i + BATCH)
        const kitRes = await saveWorkOrderKits({ ent, site, list: batch })
        if (kitRes.data?.success === false) throw new Error(kitRes.data?.message || '回写工单齐套数失败')
        kitUpdated += Number(kitRes.data?.updated ?? 0)
        const done = Math.min(i + BATCH, kitsToSave.length)
        calcTaskDetail.kits = `回写 ${done}/${kitsToSave.length} 张工单齐套数`
        setCalcTaskPercent('kits', done / kitsToSave.length)
        await setCalcProgress(86 + 6 * done / kitsToSave.length, `回写工单齐套数 ${done}/${kitsToSave.length}`)
      }
    }
    finishCalcTask('kits', `回写工单齐套数 ${kitUpdated} 张`)

    // 8) 计算「是否齐套」标志：sfakuc019 / sfahuc019（须在两档数值全部落库后）
    //    按本次工单集合分批回写，避免整账套/据点一次大事务长时间锁表
    enterCalcTask('flags')
    await setCalcProgress(92, '正在计算是否齐套 ...')
    // 标志回写范围与齐套数一致：重算工单 + 开工日期<阈值的早期工单；排除虚拟「库存」/「可供应库存」行。
    // 注意：早期工单 sfakuc_t 未重新保存，sfakuc019 只会更新其旧行（若存在），sfahuc019/020/021 按工单号更新 sfahuc_t 正常生效。
    lastFlagScope = { ent, site, workOrders: selected.map(o => String(o.workOrderNo ?? '').trim()).filter(wo => wo && !isStockWorkOrder(wo) && shouldCalcKits(wo)) }
    const flagTotal = await runKitFlagBatches(ent, site, lastFlagScope.workOrders, async (done, totalWo) => {
      ensureNotCancelled()
      calcTaskDetail.flags = `回写 ${done}/${totalWo} 张工单`
      setCalcTaskPercent('flags', done / Math.max(1, totalWo))
      await setCalcProgress(92 + 4 * done / Math.max(1, totalWo), `计算是否齐套 ${done}/${totalWo} 张工单`)
    })
    const flagKuc = flagTotal.sfakuc
    const flagHuc = flagTotal.sfahuc
    const flagPurchase = flagTotal.purchase
    finishCalcTask('flags', `齐套标志 sfakuc ${flagKuc} / sfahuc ${flagHuc} 行；采购件齐套 ${flagPurchase} 行`)

    // 8.5) 库存行（工单号='库存' / '可供应库存'）专项回写 sfahuc_t：
    //      这两类行没有真实工单号，上面按工单号的 sfahuc017/019/020/021 回写都排除了它们，
    //      这里按 订单号+订单序号+品号 定位 sfahuc_t 的库存行，写
    //      sfahuc018=成套数、sfahuc019=齐套标志、sfahuc020=成套数、sfahuc021=齐套标志、sfahuc024=当前时间。
    //      数据源是右表计算后的库存行明细（getStockRowKits），sfakuc_t 的 sfakuc018 已随本轮保存落库。
    const stockKits = matRef.value?.getStockRowKits?.() || []
    let stockFlagUpdated = 0
    enterCalcTask('stock-flag')
    if (stockKits.length) {
      const stockRes = await updateStockRowKits({ ent, site, rows: stockKits })
      if (stockRes.data?.success === false) throw new Error(stockRes.data?.message || '库存行齐套回写失败')
      stockFlagUpdated = Number(stockRes.data?.updated ?? 0)
    }
    finishCalcTask('stock-flag', `库存行回写 ${stockKits.length} 行（更新 ${stockFlagUpdated}）`)

    // 9) 回写本次重算工单的 sfahuc024（最后一次展开工单计算日期）
    enterCalcTask('calcdate')
    await setCalcProgress(97, '正在回写工单计算日期 sfahuc024 ...')
    const dateRes = await updateSfahucCalcDate({ ent, site, workOrders: actualWorkOrders })
    if (dateRes.data?.success === false) throw new Error(dateRes.data?.message || '回写工单计算日期失败')
    finishCalcTask('calcdate', `已回写 ${dateRes.data?.updated ?? 0} 张工单 sfahuc024`)

    await setCalcProgress(100, '计算完成')
    calc.skippedList = stat?.skippedList ?? []
    calc.showSkipped = false
    const skippedTotal = calc.skippedList.length + Number(stat?.skipCount ?? 0)
    const unmatchedNote = calc.forceUnmatched
      ? `未关联请购单已强制处理（库存/请购单/兜底）`
      : `未关联请购单未强制处理（仅标示 Y/N）`
    const mergedNote = stat?.merged ? `；主键重复合并 ${stat.merged} 行（表主键不含工单号）` : ''
    // 汇总文案区分两种模式：全量重算显示清表行数，增量显示范围分析结果与删旧行数
    const scopeNote = calc.fullRebuild
      ? `全部重算（清空 sfakuc_t ${clearedCount} 行后全量展开）`
      : `增量重算 ${scope.needCalc.length} 张工单（未计算 ${scope.neverCount} / 已修改 ${scope.modifiedCount} / 开工阈值 ${scope.threshold || '无'}）`
    const oldRowsNote = calc.fullRebuild ? `清空旧行 ${clearedCount}` : `删除旧行 ${deletedCount}`
    // 全量重算模式表已清空，没有旧行可删，只显示排除张数；增量模式显示实际删除行数
    const cleanNote = calc.fullRebuild
      ? `排除结案/已入库 ${closedSet.size} 张`
      : `清理结案/已入库 ${closedSet.size} 张（删旧行 ${cleanedCount}）`
    const earlyNote = calc.fullRebuild ? '' : `；早期工单三项计算 ${scope.earlyCalc.length} 张`
    calc.summary = `${scopeNote}；${cleanNote}；${oldRowsNote}；展开 ${selected.length} 张工单 / ${rows.length} 行物料（采购件 ${expandStats.purchaseCount ?? 0} / 自制委外件 ${expandStats.subWorkOrderCount ?? 0}，其中无对应工单 ${expandStats.noSubWorkOrderCount ?? 0}）；右表 ${added} 行；${unmatchedNote}；保存 ${stat?.saved ?? 0} 行（新增 ${stat?.insertCount ?? 0} / 更新 ${stat?.updateCount ?? 0} / 跳过 ${skippedTotal} 行）${mergedNote}；回写工单齐套数 ${kitUpdated} 张${earlyNote}；齐套标志 sfakuc ${flagKuc} 行 / sfahuc ${flagHuc} 行；采购件齐套数/标志 ${flagPurchase} 行；库存行 sfahuc018/019/020/021/024 已回写 ${stockFlagUpdated} 行；sfahuc024 已回写 ${dateRes.data?.updated ?? 0} 张`
    calc.done = true
    ElMessage.success(skippedTotal ? `自动计算完成，${skippedTotal} 行未关联请购单未保存` : '自动计算物料齐套性完成')
  } catch (err) {
    calc.failed = true
    // 若已进入标志回写阶段，允许仅重算标志（不必重跑分析/展开/保存）
    canRetryFlags.value = !!lastFlagScope
    calc.stage = err?.message === '已中止计算' ? '已中止计算' : '计算失败：' + (err?.message || '未知错误')
    calc.summary = lastFlagScope
      ? '物料数据与工单齐套数已落库；可点「仅重算齐套标志」补齐标志，无需重跑全流程'
      : '请按提示修正后重新计算；若已删除旧展开记录，对应订单项次的物料计划档可能暂时缺失'
    calc.done = true
    ElMessage.error(calc.stage)
  } finally {
    stopElapsedTimer()
    calc.running = false
  }
}

/** 仅重算齐套标志：复用最后一次计算范围，跳过分析 / 展开 / 保存 */
const retryKitFlags = async () => {
  if (!lastFlagScope || calc.running) return
  const { ent, site, workOrders } = lastFlagScope
  calc.running = true
  calc.failed = false
  calc.cancelRequested = false
  startElapsedTimer()
  try {
    enterCalcTask('flags')
    await setCalcProgress(96, '正在重算是否齐套 ...')
    const t = await runKitFlagBatches(ent, site, workOrders, async (done, totalWo) => {
      ensureNotCancelled()
      calcTaskDetail.flags = `回写 ${done}/${totalWo} 张工单`
      setCalcTaskPercent('flags', done / Math.max(1, totalWo))
      await setCalcProgress(96 + 3 * done / Math.max(1, totalWo), `重算是否齐套 ${done}/${totalWo} 张工单`)
    })
    finishCalcTask('flags', `齐套标志 sfakuc ${t.sfakuc} / sfahuc ${t.sfahuc} 行；采购件齐套 ${t.purchase} 行`)
    calc.summary = `齐套标志重算完成：sfakuc ${t.sfakuc} 行 / sfahuc ${t.sfahuc} 行 / 采购件 ${t.purchase} 行`
    calc.done = true
    canRetryFlags.value = false
    await setCalcProgress(100, '计算完成')
    ElMessage.success('齐套标志重算完成')
  } catch (e) {
    calc.failed = true
    calc.done = true
    calc.stage = e?.message === '已中止计算' ? '已中止计算' : '重算失败：' + (e?.message || '未知错误')
    ElMessage.error(calc.stage)
  } finally {
    stopElapsedTimer()
    calc.running = false
  }
}

/** 右表取数：只查物料计划档（sfakuc_t），不再先刷新左表；单头条件（订单/工单/料号/成本中心/日期/状态）直接下推给右表接口 */
const queryMaterialInner = async (cond) => {
  clearWoFilter()   // 查询重载后右表恢复全量展示
  await matRef.value?.queryRight?.(cond)
}

/** 查询进度条：后端是单次请求没有真实百分比，平滑递增表示进行中（与请购追踪页一致） */
const startQueryProgress = (side) => {
  const isLeft = side === 'left'
  const active = isLeft ? leftQuerying : rightQuerying
  const percent = isLeft ? leftQueryPercent : rightQueryPercent
  if (queryTimers[side]) clearInterval(queryTimers[side])
  queryStartAt[side] = Date.now()
  percent.value = 0
  active.value = true
  queryTimers[side] = setInterval(() => {
    percent.value = Math.min(90, Math.round(percent.value + Math.random() * 6 + 2))
  }, 120)
}
const stopQueryProgress = (side) => {
  const isLeft = side === 'left'
  if (queryTimers[side]) { clearInterval(queryTimers[side]); queryTimers[side] = null }
  ;(isLeft ? leftQuerying : rightQuerying).value = false
  ;(isLeft ? leftQueryPercent : rightQueryPercent).value = 0
}
const finishQueryProgress = async (side) => {
  if (queryTimers[side]) { clearInterval(queryTimers[side]); queryTimers[side] = null }
  ;(side === 'left' ? leftQueryPercent : rightQueryPercent).value = 100
  const rest = 400 - (Date.now() - queryStartAt[side])
  if (rest > 0) await new Promise(resolve => setTimeout(resolve, rest))
  stopQueryProgress(side)
}

/**
 * 左表「查询」：只刷新左侧车间计划排程，不触发右表（右表由自己的「查询」按钮负责）。
 * 2026-11-28 记录查询时的单头条件快照：右表「查询」的 leftKeys 来自左表内存数据，
 * 必须能判断「左表范围是否还和当前单头一致」，否则右表会带出左表没有的订单（见 queryMaterial 注释）。
 */
const onQuery = async () => {
  const cond = { ...form }
  startQueryProgress('left')
  try {
    await shopRef.value?.queryRight?.(cond)
    lastLeftCondSnapshot.value = snapshotCond(form)
  } finally {
    if (leftQuerying.value) await finishQueryProgress('left')
  }
}

/** 右表「查询」参与范围判断的单头条件字段（决定左表查询结果的全部条件） */
const LEFT_COND_KEYS = [
  'costCenter', 'customerOrderNo', 'orderSeq', 'workOrderNo', 'itemNo',
  'workOrderStatus', 'docDateStart', 'docDateEnd',
  'planStartStart', 'planStartEnd', 'planEndStart', 'planEndEnd',
  'enterpriseCode', 'site'
]
/** 单头条件归一化快照：数组排序后拼接，保证同内容不同引用比较结果一致 */
const snapshotCond = (f) => JSON.stringify(
  LEFT_COND_KEYS.map((k) => Array.isArray(f[k]) ? [...f[k]].sort().join(',') : String(f[k] ?? '').trim())
)
/** 左表上次查询时的单头条件快照（空串 = 左表还没用当前会话查过） */
const lastLeftCondSnapshot = ref('')

/** 新模块 00104 未单独授权时，回退沿用齐套性检查模块 00103 的功能权限 */
const canPlanFunc = (func) => canFunc(MODULE.MATERIAL_PLAN_SCHEDULE, func) || canFunc(MODULE.MATERIAL_SCHEDULE, func)

/** 右表「审核」：把勾选行的审核码置 Y 并保存 */
const auditMaterial = () => matRef.value?.auditCheckedRows?.()
/** 右表自带的 查询 / < / 保存：都落到嵌入的物料齐套性检查表 */
/** 右表查询至少需要一个能缩小范围的单头条件，避免无条件全表扫描超时 */
const hasNarrowCond = (f) => {
  const textKeys = ['workOrderNo', 'itemNo', 'customerOrderNo']
  if (textKeys.some((k) => String(f[k] ?? '').trim() !== '')) return true
  if (Array.isArray(f.costCenter) ? f.costCenter.length > 0 : String(f.costCenter ?? '').trim() !== '') return true
  if (Array.isArray(f.workOrderStatus) ? f.workOrderStatus.length > 0 : String(f.workOrderStatus ?? '').trim() !== '') return true
  const dateKeys = ['docDateStart', 'docDateEnd', 'planStartStart', 'planStartEnd', 'planEndStart', 'planEndEnd']
  return dateKeys.some((k) => String(f[k] ?? '').trim() !== '')
}
const queryMaterial = async () => {
  // 2026-11-27 口径：右表「查询」始终优先按左表当前记录的三键（工单号+订单号+订单序号）取数，
  // 即「右表跟着左表走」。原逻辑只要单头填了任一条件（如只填订单号、序号为空）就改按单头查，
  // 而后端订单号条件要求 orderNo+orderSeq 成对、序号空时整条丢弃，再叠加成本中心等条件就查 0 行；
  // 点左表行能出数据是因为那条路径额外传了工单号，走了另一个 SQL 分支——两种入口结果不一致。
  // 现在单头条件不再决定查询范围：有左表记录就按左表三键查（getLeftKeys 取全量，不受左表分页影响）；
  // 左表还没查过（无三键）才回退到单头条件，单头也为空才提示。
  //
  // 2026-11-28 修复「右表出现左表没有的订单」（如左表限定喷洒部却查出 YLS103-260900124）：
  // 根因是 leftKeys 取自左表【上一次查询】留在内存里的数据。用户改了单头条件（如把成本中心
  // 改成喷洒部）后直接点右表「查询」而没重查左表时，三键还是旧范围（含其他部门工单）的键，
  // 右表就会带出旧范围里的订单。修复：对比 onQuery 记录的单头条件快照，不一致就先按当前
  // 单头条件重查左表，再取三键——保证右表范围永远不超出「当前单头条件下的左表」。
  clearWoFilter()   // 查询重载后右表恢复全量展示
  const condSnapshot = snapshotCond(form)
  if ((shopRef.value?.getLeftKeys?.() || []).length && lastLeftCondSnapshot.value !== condSnapshot) {
    startQueryProgress('left')
    try {
      await shopRef.value?.queryRight?.({ ...form })
      lastLeftCondSnapshot.value = condSnapshot
    } finally {
      if (leftQuerying.value) await finishQueryProgress('left')
    }
  }
  const leftKeys = shopRef.value?.getLeftKeys?.() || []
  startQueryProgress('right')
  try {
    if (leftKeys.length) {
      // 只传账套/据点：不套用单头高级条件，避免与左表结果范围冲突（后端按 300 组自动分批）
      await matRef.value?.queryByLeftKeys?.(leftKeys, { ent: form.enterpriseCode, site: form.site })
    } else if (hasNarrowCond(form)) {
      await queryMaterialInner({ ...form })
    } else {
      ElMessage.warning('请先查询左侧车间排程，或填写 工单号 / 生产料号 / 订单号 / 成本中心 / 状态码 / 日期 中的一项')
    }
  } finally {
    if (rightQuerying.value) await finishQueryProgress('right')
  }
}
const removeMaterial = () => matRef.value?.moveToLeft?.()
const saveMaterial = () => {
  clearWoFilter()   // 保存会重载右表，同步清除过滤状态
  return matRef.value?.save?.()
}
/** 左表当前点选的工单号（空 = 右表展示全部） */
const filterWo = ref('')
/** 恢复右表全量展示（同时同步标题栏按钮状态） */
const clearWoFilter = () => {
  filterWo.value = ''
  shopRef.value?.clearRowSelection?.()
  matRef.value?.setHighlightWorkOrder?.('')
}
/** 点「仅 XX ×」：清除过滤，并按当前单头条件重新载入右表全量 */
const cancelWoFilter = async () => {
  filterWo.value = ''
  shopRef.value?.clearRowSelection?.()
  matRef.value?.setHighlightWorkOrder?.('')
  startQueryProgress('right')
  try {
    await matRef.value?.queryRight?.({ ...form })
  } finally {
    if (rightQuerying.value) await finishQueryProgress('right')
  }
}
/** 左表点选行（再点同一行传 null）：右表只查该工单的物料计划档；取消选中恢复全部 */
const onShopRowClick = async (row) => {
  const no = String(row?.workOrderNo ?? '').trim()
  // 点任意行就马上显示右表（右表默认隐藏）：让用户立刻看到该工单的物料齐套情况，
  // 与「>展开」和「自动计算」的自动显示行为保持一致。
  // 放在工单号判断之后：点到空行（取消选中）时不强制弹出右表。
  if (no) rightVisible.value = true
  if (!no) {
    filterWo.value = ''
    matRef.value?.setHighlightWorkOrder?.('')
    return
  }
  filterWo.value = no
  // 右表有未保存的新增/编辑/待删除行时只做前端过滤，避免重查把未保存数据冲掉
  if (matRef.value?.hasUnsavedRows?.()) {
    matRef.value?.setHighlightWorkOrder?.(no)
    return
  }
  startQueryProgress('right')
  try {
    // 库存项（工单号='库存' / '可供应库存'）没有下阶 BOM、也不对应真实工单，按工单号查会把所有订单的库存行都带出来，
    // 看不出「这一项」的展开结果。改为按该左表行的 工单号+订单号+序号+品号 四键精确定位右表对应库存行，
    // 即「左表是库存项时，右表直接展示对应的库存项」。两类伪工单必须走同一分支：
    // 原来只判断「库存」，可供应库存行会落到 queryRight(workOrderNo) 分支，右表按 sfakuc010 查不到行。
    if (isStockWorkOrder(no)) {
      const key = {
        workOrderNo: no,
        orderNo: String(row?.sourceOrderNo ?? '').trim(),
        orderSeq: String(row?.seq ?? '').trim(),
        itemNo: String(row?.itemNo ?? '').trim()
      }
      await matRef.value?.queryByLeftKeys?.([key], { ent: form.enterpriseCode, site: form.site })
    } else {
      await matRef.value?.queryRight?.({ ...form, workOrderNo: no })
    }
  } finally {
    if (rightQuerying.value) await finishQueryProgress('right')
  }
}

/**
 * 常驻横向滚动条：Element Plus 表格的横向滚动条位于 body-wrapper 底部，表格高度被
 * max-height / 内容撑开后会落到内容最下方，必须竖向滚到底才看得见。
 * 这里在左右面板底部各放一条固定高度的横向滚动条（flex 布局，永远留在可视区底部），
 * 与表格内部 .el-scrollbar__wrap 双向同步 scrollLeft：
 *   - 拖动常驻条 → 设置表格内部滚动区 scrollLeft（Element Plus 会自行同步表头）
 *   - 表格内部横向滚动（滚轮/触控板/自带滚动条）→ 回填常驻条 scrollLeft
 * 用捕获式 scroll 监听，表格 DOM 重建后无需重新绑定；ResizeObserver 负责列宽/面板宽度变化测量。
 */
const leftHScrollRef = ref(null)
const rightHScrollRef = ref(null)
const leftHScrollWidth = ref(0)
const rightHScrollWidth = ref(0)
let hscrollRO = null
let hscrollMO = null
let hscrollTimer = 0
const hscrollCleanups = []

const setupHScroll = () => {
  const targets = []
  for (const cfg of [
    { bar: leftHScrollRef.value, width: leftHScrollWidth },
    { bar: rightHScrollRef.value, width: rightHScrollWidth }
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
      // 让常驻条与表格内部滚动区拥有相同的最大 scrollLeft：
      // innerWidth - bar.clientWidth === wrap.scrollWidth - wrap.clientWidth
      cfg.width.value = wrap
        ? Math.max(0, wrap.scrollWidth - wrap.clientWidth + bar.clientWidth)
        : 0
    }
    const onBarScroll = () => {
      if (syncing) return
      const wrap = getWrap()
      if (!wrap) return
      syncing = true
      wrap.scrollLeft = bar.scrollLeft
      requestAnimationFrame(() => { syncing = false })
    }
    // scroll 事件不冒泡，但捕获阶段会经过祖先，故在 panel 上用 capture 接收内部滚动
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
  // 节流：列显隐 / 数据行 / 面板宽度变化都会触发，避免大表格下频繁读 scrollWidth 造成强制重排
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

/** 左右面板拖拽分隔条 */
const tablesWrapRef = ref(null)
const leftWidth = ref(760)
/** 右表（物料齐套性检查）是否显示：默认隐藏，只显示左表 */
const rightVisible = ref(false)
/** 左表（车间计划排程）是否显示 */
const leftVisible = ref(true)
const dragging = ref(false)
const onDrag = (e) => {
  if (!dragging.value) return
  const wrap = tablesWrapRef.value
  if (!wrap) return
  const rect = wrap.getBoundingClientRect()
  // 拖动宽度不受限制：下限 0（左表可完全收起），上限只受容器物理宽度约束
  // （扣掉 6px 分隔条），右表随之收窄到 0；不再为左右面板各保留 320px 最小宽度。
  const max = Math.max(0, wrap.clientWidth - 6)
  leftWidth.value = Math.min(Math.max(e.clientX - rect.left, 0), max)
}
const stopDrag = () => {
  dragging.value = false
  document.body.style.cursor = ''
  document.body.style.userSelect = ''
  document.removeEventListener('mousemove', onDrag)
  document.removeEventListener('mouseup', stopDrag)
}
const startDrag = (e) => {
  dragging.value = true
  document.body.style.cursor = 'col-resize'
  document.body.style.userSelect = 'none'
  document.addEventListener('mousemove', onDrag)
  document.addEventListener('mouseup', stopDrag)
  e.preventDefault()
}

/** 车间计划排程页通过 window 事件请求打开「自动计算物料齐套性」 */
const onAutoCalcEvent = () => {
  try { sessionStorage.removeItem('MPS_AUTO_CALC') } catch (e) { /* 忽略 */ }
  openAutoCalculate()
}

// ===== 2026-12-06 物料齐套后台批处理：一键提交 + 进度轮询 + 协作式终止 =====
// 与主计划 MainSchedule 的批处理同款交互；区别是后台按 ent+site 全量重算，
// 不需要左表勾选行，计算结果全部落在 sfakuc_t / sfahuc_t，浏览器关掉也不影响。
const kitBatch = reactive({
  submitting: false, cancelling: false,
  dialog: {
    visible: false, taskId: '', progress: 0, status: '', stage: '', result: '',
    elapsedMs: 0, cancelable: false, percent: 0, progressStatus: undefined
  }
})
let kitBatchPollTimer = null
const kitCurrentUser = () => localStorage.getItem('userAccount') || ''
const kitCurrentName = () => {
  try { return localStorage.getItem('USER_NAME') || JSON.parse(localStorage.getItem('deptInfo') || '{}').userName || kitCurrentUser() }
  catch { return kitCurrentUser() }
}
const formatKitBatchElapsed = (ms) => {
  const sec = Math.max(0, Math.floor((Number(ms) || 0) / 1000))
  return sec < 60 ? `${sec} 秒` : `${Math.floor(sec / 60)} 分 ${sec % 60} 秒`
}
const applyKitBatchData = (d) => {
  const box = kitBatch.dialog
  box.taskId = d.taskId || box.taskId
  box.progress = Number(d.progress ?? 0)
  box.status = d.status || ''
  box.stage = d.stage || ''
  box.result = d.result || ''
  box.elapsedMs = Number(d.elapsedMs ?? 0)
  box.cancelable = !!d.cancelable
  if (box.status === 'cancelled' || box.status === 'failed') {
    box.percent = 100; box.progressStatus = 'exception'
  } else if (box.status === 'done') {
    box.percent = 100; box.progressStatus = 'success'
  } else {
    box.percent = Math.max(0, Math.min(99, box.progress)); box.progressStatus = undefined
  }
}
const stopKitBatchPoll = () => { if (kitBatchPollTimer) { clearInterval(kitBatchPollTimer); kitBatchPollTimer = null } }
const startKitBatchPoll = () => {
  if (kitBatchPollTimer) return
  kitBatchPollTimer = setInterval(async () => {
    try {
      const res = await queryMaterialKitBatchProgress({ taskId: kitBatch.dialog.taskId, userid: kitCurrentUser() })
      const d = res.data || {}
      if (d.success) applyKitBatchData(d)
      if (['done', 'cancelled', 'failed'].includes(d.status || kitBatch.dialog.status)) {
        stopKitBatchPoll()
        if (d.status === 'done') {
          ElMessage.success('物料齐套后台计算已完成' + (d.result ? '：' + d.result : ''))
          queryMaterial()   // 用左表三键重新载入右表，看到后台写入的最新结果
        } else if (d.status === 'failed') {
          ElMessage.error('物料齐套后台计算失败：' + (d.result || '请打开进度窗口查看原因'))
        } else if (d.status === 'cancelled') {
          ElMessage.warning('物料齐套后台计算已终止')
        }
      }
    } catch (e) { /* 网络抖动不停止轮询 */ }
  }, 2000)
}
const onSubmitKitBatch = async () => {
  try {
    await ElMessageBox.confirm(
      '将把当前账套/据点的物料齐套性全量计算提交到后台执行（清空并重建 sfakuc_t，回写齐套数与齐套标志）。提交后无需停留在本页面，可随时打开「后台进度」查看或终止。是否提交？',
      '物料齐套后台提交',
      { confirmButtonText: '提交', cancelButtonText: '取消', type: 'warning' }
    )
  } catch (e) { return }
  kitBatch.submitting = true
  try {
    const res = await submitMaterialKitBatch({
      userid: kitCurrentUser(),
      userName: kitCurrentName(),
      ent: form.enterpriseCode || '60',
      site: form.site || 'NBYL',
      forceUnmatched: !!calc.forceUnmatched
    })
    if (res.data?.success !== true) {
      ElMessage.error(res.data?.message || '后台提交失败')
      return
    }
    applyKitBatchData({ taskId: res.data.taskId, progress: 0, status: 'queued', stage: '任务已提交，等待执行', result: '', cancelable: false })
    kitBatch.dialog.visible = true
    startKitBatchPoll()
    ElMessage.success('后台任务已提交，任务号 ' + res.data.taskId)
  } catch (e) {
    ElMessage.error('后台提交失败：' + (e.response?.data?.message || e.message))
  } finally {
    kitBatch.submitting = false
  }
}
const onCancelKitBatch = async () => {
  if (!kitBatch.dialog.taskId) return
  try {
    await ElMessageBox.confirm('确认终止该后台任务？已完成的阶段不会回滚，剩余阶段将不再执行。', '终止后台任务', { type: 'warning' })
  } catch (e) { return }
  kitBatch.cancelling = true
  try {
    const res = await cancelMaterialKitBatch({ taskId: kitBatch.dialog.taskId })
    if (res.data?.success) {
      ElMessage.success(res.data.message || '已发送终止指令')
      const p = await queryMaterialKitBatchProgress({ taskId: kitBatch.dialog.taskId, userid: kitCurrentUser() })
      if (p.data?.success) applyKitBatchData(p.data)
    } else {
      ElMessage.warning(res.data?.message || '终止失败')
    }
  } catch (e) {
    ElMessage.warning('终止请求失败：' + (e.response?.data?.message || e.message))
  } finally {
    kitBatch.cancelling = false
  }
}
/** 页面重开时按账号恢复正在运行的后台任务，继续轮询 */
const resumeLatestKitBatchTask = async () => {
  try {
    const res = await queryLatestMaterialKitBatch({ userid: kitCurrentUser(), ent: form.enterpriseCode || '60' })
    const d = res.data || {}
    if (!d.success || !d.taskId) return
    applyKitBatchData(d)
    if (d.status === 'running' || d.status === 'queued') {
      kitBatch.dialog.visible = true
      startKitBatchPoll()
    }
  } catch (e) { /* 恢复失败不影响页面正常使用 */ }
}

onMounted(() => {
  fetchAllDepts()
  resumeLatestKitBatchTask()
  nextTick(setupHScroll)
  // 从「车间计划排程」菜单点「自动计算物料齐套性」跳转过来时，自动弹出计算确认窗
  try {
    if (sessionStorage.getItem('MPS_AUTO_CALC') === '1') {
      sessionStorage.removeItem('MPS_AUTO_CALC')
      openAutoCalculate()
    }
  } catch (e) { /* 忽略 sessionStorage 不可用 */ }
  // 本页已打开时再从车间计划排程触发：直接弹窗，不依赖重新挂载
  window.addEventListener('mps-auto-calc', onAutoCalcEvent)
})
onBeforeUnmount(() => {
  window.removeEventListener('mps-auto-calc', onAutoCalcEvent)
  stopKitBatchPoll()
  stopDrag()
  for (const fn of hscrollCleanups) fn()
  hscrollCleanups.length = 0
})
</script>

<style scoped>
.mps-page {
  height: 100%;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  background: #f5f7fa;
  font-size: 10px;
  overflow: hidden;
}

/* 单头紧凑样式：与车间计划排程一致 */
.mps-page :deep(.el-form-item__label),
.mps-page :deep(.el-button) {
  font-size: 10px;
}
.basic-card {
  margin-bottom: 6px;
  flex-shrink: 0;
}
.basic-card :deep(.el-card__body) {
  padding: 10px 16px;
}
.basic-form .el-form-item {
  margin-bottom: 3px;
}
.basic-form :deep(.el-input__wrapper),
.basic-form :deep(.el-select__wrapper),
.basic-form :deep(.el-select-v2__wrapper) {
  min-height: 24px;
  height: 24px;
}
.basic-form :deep(.el-date-editor) {
  --el-date-editor-width: auto;
  height: 24px;
}
.basic-form :deep(.el-button) {
  height: 24px;
}
.range-sep {
  margin: 0 4px;
  color: #909399;
}
.status-select {
  width: auto !important;
  min-width: 96px;
}
.no-gutter-row {
  margin-left: -10px !important;
  margin-right: -10px !important;
}
.no-gutter-row > .tight-col {
  flex: 0 0 auto;
  width: auto;
  max-width: none;
  margin-left: -10px !important;
  margin-right: -10px !important;
}
.no-gutter-row > .tight-col .el-form-item {
  margin-right: 0;
}
.no-gutter-row > .tight-col:not(:last-child) .el-form-item {
  margin-right: -1px;
}
.no-gutter-row > .tight-col .el-form-item__label {
  padding-right: 0;
}
.no-gutter-row > .tight-col .el-input,
.no-gutter-row > .tight-col .el-select {
  width: auto;
}
.dept-select {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  min-width: 0;
}
.dept-select-input {
  width: auto;
  flex: 1 1 auto;
  min-width: 160px;
  max-width: 360px;
}
.dept-name-tag {
  color: #409eff;
  white-space: nowrap;
  font-size: 10px;
}
.form-actions-col {
  flex: 1 1 auto;
}
.form-actions {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 8px;
}

/* 左右双表并排 */
.mps-tables {
  display: flex;
  flex: 1;
  min-height: 0;
  width: 100%;
}
.mps-panel {
  display: flex;
  flex-direction: column;
  min-width: 0;
  overflow: hidden;
  background: #fff;
  border: 1px solid #ebeef5;
}
.mps-left {
  flex: 0 0 auto;
}
.mps-right {
  flex: 1;
}
.mps-panel-title {
  flex: 0 0 28px;
  height: 28px;
  display: flex;
  align-items: center;
  padding: 0 8px;
  background: #ecf5ff;
  color: #409eff;
  font-size: 11px;
  border-bottom: 1px solid #e4e7ed;
}
/* 右表标题行：文字与 查询 / < / 保存 三按钮同行居中 */
.mps-title-center {
  justify-content: center;
  gap: 12px;
}
.mps-title-text {
  white-space: nowrap;
}
.mps-title-actions {
  display: flex;
  align-items: center;
  gap: 6px;
}
/* 查询进度条：查询期间在对应面板标题下方就地显示 */
.mps-query-progress {
  flex: 0 0 26px;
  height: 26px;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 10px;
  background: #f5f7fa;
  border-bottom: 1px solid #e4e7ed;
}
.mps-query-progress-label {
  white-space: nowrap;
  font-size: 11px;
  color: #606266;
}
.mps-query-progress :deep(.el-progress) {
  flex: 1;
  min-width: 0;
}
.mps-panel-body {
  flex: 1;
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}
/* 表格组件撑满面板剩余高度：表格底部（横向滚动条所在处）始终留在可视区底部，
   不需要把右侧竖向滚动条拉到底才看到横向滚动条 */
.mps-panel-body > :first-child {
  flex: 1 1 0%;
  min-height: 0;
  height: auto !important;
}
.mps-page :deep(.mps-panel-body .el-table) {
  max-height: 100% !important;
}
/* 常驻横向滚动条：固定在面板底部（flex 子项，不参与表格高度），始终显示、始终可拖动 */
.mps-hscroll {
  flex: 0 0 14px;
  height: 14px;
  overflow-x: scroll;   /* scroll 而非 auto：横向滚动条轨道常驻，不因内容变窄而消失 */
  overflow-y: hidden;
  background: #f5f7fa;
  border-top: 1px solid #dcdfe6;
  box-sizing: border-box;
}
.mps-hscroll-inner {
  height: 1px;
}
/* Windows/Chrome 下让这条滚动条一直可见且足够醒目 */
.mps-hscroll::-webkit-scrollbar {
  height: 12px;
}
.mps-hscroll::-webkit-scrollbar-track {
  background: #f5f7fa;
}
.mps-hscroll::-webkit-scrollbar-thumb {
  background: #c0c4cc;
  border-radius: 6px;
}
.mps-hscroll::-webkit-scrollbar-thumb:hover {
  background: #909399;
}
/* 表格自带横向条也保持常显作为双保险（Element Plus 默认 hover/滚动时才淡入）。
   它与面板底部常驻条通过捕获式 scroll 事件互相同步，拖任一条都能横向滚动。 */
.mps-page :deep(.mps-panel-body .el-table .el-scrollbar__bar.is-horizontal) {
  opacity: 1 !important;
  bottom: 0;
}
.mps-splitter {
  flex: 0 0 6px;
  cursor: col-resize;
  background: transparent;
  transition: background-color 0.2s;
}
.mps-splitter:hover,
.mps-splitter:active {
  background: #409eff;
}

/* 自动计算进度对话框 */
.calc-intro p {
  margin: 4px 0 10px;
  line-height: 1.6;
  font-size: 12px;
}
.calc-intro .calc-warn {
  color: #e6a23c;
}
.calc-intro .calc-hint {
  margin: 6px 0 0;
  font-size: 11px;
  color: #909399;
  line-height: 1.5;
}
.calc-stage {
  margin: 12px 0 4px;
  font-size: 12px;
  color: #606266;
}
.calc-elapsed {
  margin-left: 10px;
  font-size: 11px;
  font-weight: 400;
  color: #909399;
}
.calc-tasks {
  list-style: none;
  margin: 8px 0 0;
  padding: 0;
  font-size: 12px;
}
.calc-task {
  display: flex;
  flex-wrap: wrap;          /* 子进度条独占一行 */
  align-items: center;
  gap: 8px;
  padding: 3px 0;
  color: #909399;
}
/* 任务子进度条：占满任务行下方一行 */
.calc-task-bar {
  flex: 1 0 100%;
  width: 100%;
}
.calc-task-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #dcdfe6;
  flex: 0 0 8px;
}
.calc-task.active {
  color: #409eff;
  font-weight: 600;
}
.calc-task.active .calc-task-dot {
  background: #409eff;
}
.calc-task.done {
  color: #67c23a;
}
.calc-task.done .calc-task-dot {
  background: #67c23a;
}
.calc-task-detail {
  margin-left: auto;
  color: #909399;
  font-weight: 400;
  max-width: 60%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.calc-task-elapsed {
  color: #909399;
  font-size: 11px;
  font-weight: 400;
  white-space: nowrap;
}
.calc-task-check {
  margin-left: 4px;
  font-weight: 700;
}
.calc-summary {
  margin: 6px 0 0;
  font-size: 12px;
  line-height: 1.7;
  color: #409eff;
}
.calc-skipped {
  margin-top: 12px;
}
.calc-skipped-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  font-size: 12px;
  color: #e6a23c;
}
.calc-skipped-head :deep(.el-button) {
  font-size: 12px;
}
.calc-skipped-body {
  margin-top: 6px;
  max-height: 180px;
  overflow: auto;
  padding: 6px 8px;
  border: 1px solid #ebeef5;
  background: #fafafa;
  font-family: Consolas, 'Courier New', monospace;
  font-size: 11px;
  line-height: 1.8;
  color: #606266;
}
.calc-skipped-tip {
  margin: 6px 0 0;
  font-size: 11px;
  line-height: 1.6;
  color: #909399;
}
</style>
