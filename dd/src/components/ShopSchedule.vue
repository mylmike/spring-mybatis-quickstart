<template>
  <div class="schedule-page" :class="{ 'embedded-mode': embedded }">
    <el-card class="basic-card" shadow="never" v-if="!embedded">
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
              <el-input
                v-model="form.customerOrderNo"
                clearable
                placeholder="请输入订单号"
                style="width: 150px"
                @keyup.enter="loadPendingOrders"
              />
            </el-form-item>
          </el-col>
          <el-col class="tight-col">
            <el-form-item label="订单序号">
              <el-input v-model="form.orderSeq" clearable style="width: 48px" />
            </el-form-item>
          </el-col>
          <el-col class="tight-col">
            <el-form-item label="工单号">
              <el-input v-model="form.workOrderNo" clearable style="width: 150px" @keyup.enter="loadPendingOrders" />
            </el-form-item>
          </el-col>
          <el-col class="tight-col">
            <el-form-item label="生产料号">
              <el-input v-model="form.itemNo" clearable style="width: 110px" @keyup.enter="loadPendingOrders" />
            </el-form-item>
          </el-col>
          <el-col class="tight-col">
            <el-form-item label="查询目标">
              <el-select v-model="form.queryTarget" style="width: 132px">
                <el-option label="左右两表" value="both" />
                <el-option label="仅左表" value="left" />
                <el-option label="仅右表" value="right" />
              </el-select>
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
          <el-col class="tight-col form-actions-col">
            <el-form-item label=" ">
              <div class="form-actions">
                <el-button type="primary" size="small" icon="Search" v-if="canFunc(MODULE.SHOP_SCHEDULE, FUNC.QUERY)" @click="loadPendingOrders">查询</el-button>
                <el-button type="warning" size="small" v-if="!embedded && canFunc(MODULE.SHOP_SCHEDULE, FUNC.EDIT)" @click="gotoAutoKitCalc">自动计算物料齐套性</el-button>
                <el-button type="primary" size="small" :disabled="leftSelected.length === 0" v-if="canFunc(MODULE.SHOP_SCHEDULE, FUNC.EDIT)" @click="moveToRight">&gt;</el-button>
                <el-button type="warning" size="small" :disabled="rightSelected.length === 0" v-if="canFunc(MODULE.SHOP_SCHEDULE, FUNC.EDIT)" @click="moveToLeft">&lt;移除</el-button>
                <!-- 「<」登记的是待删除行（此时库里还在），右表清空后仍必须能点保存去真正删库 -->
                <el-button type="success" size="small" :disabled="scheduledList.length === 0 && deletedRows.length === 0" :title="deletedRows.length ? `还有 ${deletedRows.length} 条待删除记录，保存后才会从数据库移除` : ''" v-if="canFunc(MODULE.SHOP_SCHEDULE, FUNC.SAVE)" @click="handleSave">保存</el-button>
                <el-button type="danger" size="small" :loading="oaSubmitting" :disabled="rightSelected.length === 0 || oaSubmitting" v-if="canFunc(MODULE.SHOP_SCHEDULE, FUNC.SAVE)" @click="handleAudit">审核</el-button>
                <el-button type="info" size="small" :loading="oaSubmitting" :disabled="rightSelected.length === 0 || oaSubmitting" v-if="canFunc(MODULE.SHOP_SCHEDULE, FUNC.SAVE)" @click="handleCancelAudit">取消审核</el-button>
                <el-button size="small" icon="Download" :loading="excelBusy" v-if="canFunc(MODULE.SHOP_SCHEDULE, FUNC.QUERY)" @click="handleExportExcel">Excel导出</el-button>
                <el-button size="small" icon="Upload" :loading="excelBusy" v-if="canFunc(MODULE.SHOP_SCHEDULE, FUNC.SAVE)" @click="handleImportExcel">Excel导入</el-button>
                <el-button size="small" @click="toggleLeft">{{ leftVisible ? '隐藏明细' : '显示明细' }}</el-button>
                <el-button size="small" @click="toggleRight">{{ rightVisible ? '隐藏排程' : '显示排程' }}</el-button>
                <input ref="importFileRef" type="file" accept=".xlsx,.xls" style="display:none" @change="handleImportFileChange" />
              </div>
            </el-form-item>
          </el-col>
        </el-row>
        <!-- 保存时展示发送到后端的 JSON（临时缩效隐藏，需要时去掉下方 json-mini 类/样式即可恢复） -->
        <el-row v-if="saveJson">
          <el-col :span="24">
            <el-input
              v-model="saveJson"
              type="textarea"
              readonly
              :rows="1"
              class="json-mini"
              style="width: 10px"
              placeholder="保存后显示发送到后端的 JSON"
            />
          </el-col>
        </el-row>
      </el-form>
    </el-card>

    <div class="table-area" ref="tableArea">
      <!-- 折叠态：左侧未排工单明细表窄条，点击展开 -->
      <div v-if="!embedded && !leftVisible" class="collapsed-strip" @click="showLeft" title="展开未排工单明细表">
        <el-icon><ArrowRight /></el-icon>
        <span class="strip-text">未排工单</span>
      </div>
      <div v-if="!embedded" class="left-panel" :style="{ width: leftPanelWidth }" v-show="leftVisible" @contextmenu="onTableContextMenu('left', $event)">
        <div class="table-flex">
          <el-table
            ref="leftTable"
            :data="pagedPendingList"
            v-loading="loading"
            border
            height="100%"
            scrollbar-always-on
            @sort-change="onLeftSortChange"
            @selection-change="handleLeftSelection"
            @row-contextmenu="(row, col, ev) => onRowContextMenu(row, col, ev, 'left')"
          >
            <el-table-column type="selection" width="26" label="选取" />
            <el-table-column prop="sourceOrderNo" label="来源单号" :width="leftSourceOrderNoWidth" sortable="custom" />
            <el-table-column prop="seq" label="序号" width="42" align="right" sortable="custom" />
            <el-table-column prop="itemNo" label="品号" width="104" sortable="custom" />
            <el-table-column prop="itemName" label="品名" min-width="140" show-overflow-tooltip sortable="custom" />
            <el-table-column prop="itemSpec" label="规格" min-width="110" show-overflow-tooltip sortable="custom" />
            <el-table-column prop="costCenterCode" label="站点" width="65" sortable="custom" />
            <el-table-column prop="costCenter" label="成本中心" min-width="113" sortable="custom" />
            <el-table-column prop="orderNo" label="生产数量" width="65" align="right" sortable="custom" />
            <el-table-column prop="stockInQty" label="入库量" width="70" align="right" sortable="custom" />
            <el-table-column prop="balanceQty" label="余量" width="70" align="right" sortable="custom" />
            <el-table-column prop="upph" label="UPPH值" width="70" align="right" sortable="custom" />
            <el-table-column prop="workOrderNo" label="工单号" :width="leftWorkOrderNoWidth" sortable="custom" />
            <el-table-column prop="workOrderStatus" label="工单结案" width="80" sortable="custom" />
            <el-table-column prop="estimatedStartDate" label="预计开工" min-width="110" :formatter="formatDate" sortable="custom" />
            <el-table-column prop="estimatedEndDate" label="预计完工" min-width="110" :formatter="formatDate" sortable="custom" />
          </el-table>
        </div>
        <div class="table-pager">
          <el-pagination
            v-model:current-page="leftPage"
            v-model:page-size="leftPageSize"
            :total="sortedPendingList.length"
            :page-sizes="[50, 100, 200, 500]"
            layout="total, sizes, prev, pager, next, jumper"
            :pager-count="5"
            size="small"
            background
          />
        </div>
      </div>

      <div v-if="!embedded" class="table-resizer" title="拖拽调整左表宽度" @mousedown="startResize" v-show="leftVisible && rightVisible" />

      <div class="right-panel" v-show="embedded || rightVisible" @contextmenu="onTableContextMenu('right', $event)">
        <div class="table-flex">
          <el-table
            ref="rightTable"
            class="center-body-table"
            :data="pagedScheduledList"
            border
            height="100%"
            scrollbar-always-on
            :row-class-name="rightRowClass"
            @row-click="onPlanRowClick"
            @selection-change="handleRightSelection"
            @row-contextmenu="(row, col, ev) => onRowContextMenu(row, col, ev, 'right')"
            @header-dragend="onRightHeaderResize"
          >
          <el-table-column type="selection" width="26" label="选取" />
          <el-table-column
            v-for="col in visibleRightCols"
            :key="col.key"
            :prop="col.key"
            :label="col.label"
            :width="col.width"
            :min-width="col.minWidth"
            :align="col.align || 'left'"
            :fixed="col.fixed"
            :formatter="col.formatter"
            :show-overflow-tooltip="col.overflow"
            :class-name="col.cellClass"
          >
            <template #header>
              <!-- 2026-12-01 与物料请购追踪主表一致：表头只露出右下角一个白色三角，点开后排序+值勾选 -->
              <span class="hdr-inner" @contextmenu.prevent.stop="openRightColMenu($event)">
                <span class="hdr-label">
                  <!-- 保留 col-th-label 供原有列头拖拽识别，hdr-label-text/data-colkey 避免同名列串列 -->
                  <span class="hdr-label-text col-th-label" :data-colkey="col.key">{{ col.label }}</span>
                </span>
                <el-popover placement="bottom" :width="250" trigger="click" popper-class="hdr-auto-pop">
                  <template #reference>
                    <span
                      class="hdr-auto"
                      :class="{ 'is-active': hasRightFilterVal(rightFilters[col.key]) || rightSortState.prop === col.key }"
                      title="排序和筛选"
                    >▾</span>
                  </template>
                  <div class="hdr-auto-body">
                    <div class="hdr-auto-actions">
                      <el-button link size="small" @click="setRightSort(col.key, 'asc')">↑ 升序</el-button>
                      <el-button link size="small" @click="setRightSort(col.key, 'desc')">↓ 降序</el-button>
                      <el-button link size="small" @click="setRightSort(col.key, '')">取消排序</el-button>
                    </div>
                    <div class="hdr-auto-sep"></div>
                    <div class="hdr-auto-sub">按此列值筛选（可多选）</div>
                    <!-- 与物料请购追踪供应商列一致：多选下拉，选项为该列在当前全量数据中的去重值；filterable 便于值多时搜索 -->
                    <el-select
                      v-model="rightFilters[col.key].vals"
                      multiple
                      filterable
                      clearable
                      collapse-tags
                      collapse-tags-tooltip
                      size="small"
                      style="width:100%"
                      placeholder="选择筛选值(可多选)"
                    >
                      <el-option v-for="v in distinctRightValues(col.key)" :key="v" :label="v" :value="v" />
                    </el-select>
                    <div class="hdr-auto-foot">
                      <el-button size="small" text type="primary" @click="setAllRightValues(col.key, distinctRightValues(col.key), true)">全选</el-button>
                      <el-button size="small" @click="clearRightFilter(col.key)">清除筛选</el-button>
                    </div>
                  </div>
                </el-popover>
              </span>
            </template>
            <template v-if="col.tpl" #default="{ row }">
              <!-- 项次可编辑；审核码 Y 的行只读 -->
              <el-input
                v-if="col.tpl === 'seq'"
                v-model="row.sfahucseq"
                size="small"
                type="number"
                min="1"
                step="1"
                class="plan-input"
                :disabled="isReadonly || row.sfahucstus === 'Y'"
                @change="normalizeSfahucSeq(row)"
              />
              <el-select
                v-else-if="col.tpl === 'line'"
                v-model="row.productionLine"
                filterable
                clearable
                :loading="lineLoading"
                :disabled="isReadonly || row.sfahucstus === 'Y'"
                placeholder="选择产线"
                :class="['line-select', { 'line-required': !row.productionLine }]"
                style="width: 100%"
                @visible-change="handleLineVisible(row, $event)"
              >
                <el-option
                  v-for="opt in lineOptions"
                  :key="opt.value"
                  :label="opt.value"
                  :value="opt.value"
                >
                  <span>{{ opt.label }}</span>
                </el-option>
              </el-select>
              <el-input
                v-else-if="col.tpl === 'upph'"
                v-model="row.upph"
                size="small"
                type="number"
                class="plan-input"
                :disabled="isReadonly || row.sfahucstus === 'Y'"
                @input="recalcDailyOutput(row)"
              />
              <el-input
                v-else-if="col.tpl === 'headcount'"
                v-model="row.headcount"
                size="small"
                type="number"
                class="plan-input"
                :disabled="isReadonly || row.sfahucstus === 'Y'"
                @input="recalcDailyOutput(row)"
              />
              <el-input
                v-else-if="col.tpl === 'workHours'"
                v-model="row.workHours"
                size="small"
                type="number"
                class="plan-input"
                :disabled="isReadonly || row.sfahucstus === 'Y'"
                @input="recalcDailyOutput(row)"
              />
              <el-input
                v-else-if="col.tpl === 'dailyOutput'"
                :model-value="row.dailyOutput"
                size="small"
                type="number"
                class="plan-input"
                readonly
              />
              <el-date-picker
                v-else-if="col.tpl === 'startDate'"
                v-model="row.estimatedStartDate"
                type="date"
                placeholder="选择日期"
                value-format="YYYY-MM-DD"
                :disabled="isReadonly || row.sfahucstus === 'Y'"
                style="width: 140px"
                @change="() => warnDuplicateSfahucSeq()"
              />
              <el-date-picker
                v-else-if="col.tpl === 'endDate'"
                v-model="row.estimatedEndDate"
                type="date"
                placeholder="选择日期"
                value-format="YYYY-MM-DD"
                :disabled="isReadonly || row.sfahucstus === 'Y'"
                style="width: 140px"
              />
            </template>
          </el-table-column>
          <!-- 动态日期列：所有工单的最早预计开工 ~ 最晚预计完工，每天一列（可编辑，默认 0） -->
          <el-table-column
            v-for="date in dateColumns"
            :key="date"
            :label="formatColumnLabel(date)"
            min-width="80"
            align="center"
          >
            <template #header>
              <div class="date-col-header">
                <div class="date-col-date">{{ formatColumnLabel(date) }}</div>
                <div class="date-col-week">{{ weekdayOf(date) }}</div>
              </div>
            </template>
            <template #default="{ row }">
              <el-input-number
                v-if="isInRange(row, date)"
                :model-value="getDailyValue(row, date)"
                :min="0"
                :controls="false"
                size="small"
                :disabled="isReadonly || row.sfahucstus === 'Y'"
                :class="['daily-input', 'center-input', `daily-status-${row.dailyStatus || 'none'}`]"
                @update:model-value="setDailyValue(row, date, $event)"
              />
            </template>
          </el-table-column>
        </el-table>
        </div>
        <div class="table-pager">
          <el-pagination
            v-model:current-page="rightPage"
            v-model:page-size="rightPageSize"
            :total="sortedScheduledList.length"
            :page-sizes="[50, 100, 200, 500]"
            layout="total, sizes, prev, pager, next, jumper"
            :pager-count="5"
            size="small"
            background
          />
        </div>
      </div>
      <!-- 折叠态：右侧排程表窄条，点击展开 -->
      <div v-if="!embedded && !rightVisible" class="collapsed-strip" @click="rightVisible = true" title="展开排程表">
        <el-icon><ArrowLeft /></el-icon>
        <span class="strip-text">排程表</span>
      </div>
    </div>

    <!-- 列头右键菜单：显示/隐藏列、冻结列 -->
    <TableColumnMenu
      :show="rightColMenu.show"
      :x="rightColMenu.x"
      :y="rightColMenu.y"
      :cols="rightCols"
      :visibility="rightColVisibility"
      :fixed="rightColFixed"
      @visible="applyRightColVisible"
      @all="setAllRightColVisible"
      @freeze="toggleRightColFixed"
      @freeze-side="setRightColFixedSide"
      @reset="resetRightColumns"
      @close="closeRightColMenu"
    />

    <!-- 右键菜单：左右两表通用（隐藏/显示 左表 未排工单明细表、右表 排程表） -->
    <div
      v-if="!embedded && ctxMenu.visible"
      class="ctx-menu"
      :style="{ left: ctxMenu.x + 'px', top: ctxMenu.y + 'px' }"
      @contextmenu.prevent
    >
      <div class="ctx-menu-item" v-if="ctxMenu.target !== 'left'" @click="onHideLeft">隐藏左表 未排工单明细表</div>
      <div class="ctx-menu-item" @click="onShowLeft">显示左表 未排工单明细表</div>
      <div class="ctx-menu-item" v-if="ctxMenu.target !== 'right'" @click="onHideRight">隐藏右表 排程表</div>
      <div class="ctx-menu-item" @click="onShowRight">显示右表 排程表</div>
    </div>
  </div>
</template>

<script setup>
import { reactive, ref, computed, watch, onMounted, onUnmounted, nextTick, shallowRef } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft, ArrowRight } from '@element-plus/icons-vue'
import { fetchPendingOrders, saveSchedule, fetchSavedSchedule, deleteSchedule, queryLine, saveDailyPlan, queryItemBasicInfo, querySfahucExists, queryWorkOrder, searchItemDesc, submitScheduleAuditToOa, releaseSfaaOnAudit, WORK_ORDER_STATUS_MAP } from '../api/pendingOrders.js'
import { queryDept } from '../api/budget.js'
import { canFunc, MODULE, FUNC } from '../permission.js'
import TableColumnMenu from './TableColumnMenu.vue'
import { useTableColumns } from '../composables/useTableColumns.js'
import { useColumnFilters } from '../composables/useColumnFilters.js'

/** 嵌入模式：供「物料计划排程」页面复用本组件的右表（隐藏单头、左表） */
const props = defineProps({
  embedded: { type: Boolean, default: false },
  /** 只读模式：所有可编辑单元格禁用（物料计划排程中左表整体只读） */
  readonly: { type: Boolean, default: false }
})
const isReadonly = computed(() => props.readonly)
const emit = defineEmits(['row-click'])
/** 左表当前点选的行（浅蓝背景）；再点同一行取消选中 */
const selectedPlanRow = shallowRef(null)
/**
 * 单击排程行：切换选中行，并把「选中的行 / null」交给宿主。
 * 宿主据此决定右表是只展示该工单物料行，还是恢复全量，保证两侧状态一致。
 */
const onPlanRowClick = (row) => {
  selectedPlanRow.value = selectedPlanRow.value === row ? null : row
  emit('row-click', selectedPlanRow.value)
}
/** 宿主清除过滤 / 重载数据时同步清掉左表选中高亮 */
const clearRowSelection = () => { selectedPlanRow.value = null }

/** 生成默认单号：年月日 + 001 */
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
 * 2026-12-05 需求：车间计划排程单头「预计开工」默认 起=当天、止=当天+7天（与物料计划排程一致）。
 * 口径：页面初始化时按浏览器当天动态算一次（不写死日期），仅作为查询默认值，用户仍可手动改/清空；
 * 起止用同一个基准日期计算，避免跨零点两次取 Date 导致范围错位。
 * 注：嵌入模式下宿主页面调用 queryRight(cond) 时会整体覆盖此默认值，不会冲突。
 */
const defaultPlanStartRange = (() => {
  const start = new Date()
  const end = new Date(start)
  end.setDate(end.getDate() + 7)   // 自然日加 7 天，setDate 会自动处理跨月/跨年
  return { start: formatLocalDate(start), end: formatLocalDate(end) }
})()

const form = reactive({
  orderNo: genDocNo(),
  costCenter: [],
  customerOrderNo: '',
  orderSeq: '',
  site: 'NBYL',
  enterpriseCode: '60',
  workOrderNo: '',
  itemNo: '',
  // 查询目标：both=左右两表都发；left=只发左表 queryOrder；right=只发右表 querySfahuc
  queryTarget: 'right',
  // 开单日期（起/止 可单独填，空则不发）
  docDateStart: '',
  docDateEnd: '',
  // 预计开工日期（起/止）：默认今天 ~ 今天+7天，仍可手动改/清空
  planStartStart: defaultPlanStartRange.start,
  planStartEnd: defaultPlanStartRange.end,
  // 预计完工日期（起/止）
  planEndStart: '',
  planEndEnd: '',
  // 工单状态码多选（M/C/F/N/X/Y，空数组=全部），发给后端以逗号分隔（如 F,N）
  // 默认选中：已发放(F) + 未审核(N)
  workOrderStatus: ['F', 'N']
})

/** 状态码下拉选项（来自权威映射 WORK_ORDER_STATUS_MAP） */
const statusOptions = Object.keys(WORK_ORDER_STATUS_MAP).map(k => ({ value: k, label: WORK_ORDER_STATUS_MAP[k] }))

/** 成本中心下拉选项 */
const deptOptions = ref([])
/** 成本中心下拉加载状态 */
const deptLoading = ref(false)
/** 选中成本中心的名称 */
const deptName = ref('')

/** 产线下拉选项（value=OOELUC003，label 显示 OOELUC003 - OOELUC004） */
const lineOptions = ref([])
/** 产线下拉加载状态 */
const lineLoading = ref(false)

/** 产线选项缓存：key = 成本中心编号（空串表示不筛选） */
const lineOptionCache = {}

/** 请求产线列表并缓存（内部调用，不做 loading 去重） */
const loadLines = async (ooeluc004 = '') => {
  const res = await queryLine({ ooeluc003: '', ooeluc004 })
  const list = res.data?.master ?? res.data?.data ?? []
  const get = (obj, ...keys) => {
    for (const k of keys) {
      const hit = Object.keys(obj).find(x => x.toLowerCase() === k.toLowerCase())
      if (hit && obj[hit] != null && obj[hit] !== '') return obj[hit]
    }
    return ''
  }
  const options = list.map(item => {
    const code = get(item, 'OOELUC003')
    const name = get(item, 'OOELUC004')
    return { value: code, label: `${code} - ${name}` }
  })
  lineOptionCache[ooeluc004 || ''] = options
  lineOptions.value = options
  return options
}

/** 加载产线列表（ooeluc004 精确匹配站点） */
const fetchLines = async (ooeluc004 = '') => {
  if (lineLoading.value) return
  lineLoading.value = true
  try {
    await loadLines(ooeluc004)
  } catch (err) {
    console.warn('加载产线失败:', err?.message || err)
  } finally {
    lineLoading.value = false
  }
}

/** 取某成本中心对应的默认产线（该成本中心产线列表的第一条） */
const getDefaultLine = async (costCenterCode) => {
  const key = costCenterCode || ''
  let options = lineOptionCache[key]
  if (!options || options.length === 0) {
    try {
      options = await loadLines(key)
    } catch (err) {
      console.warn('获取默认产线失败:', err?.message || err)
      return ''
    }
  }
  return options && options.length > 0 ? options[0].value : ''
}

const pendingList = ref([])
const loading = ref(false)

const scheduledList = ref([])
/** 保存时提交给后端的请求 JSON（展示在单头文本框，便于核对） */
const saveJson = ref('')
/** 加载时保存的精简签名，用于判断是否有修改（只比较落库字段） */
const originalSignature = ref('')
const leftSelected = ref([])
const rightSelected = ref([])
/** 点击「<」时登记的待删除行（保存时才真正调用删除接口） */
const deletedRows = ref([])
const leftTable = ref(null)
const rightTable = ref(null)
/** 左明细表宽度（初始 5px，拖拽后变为像素值） */
const leftPanelWidth = ref('5px')
const tableArea = ref(null)
const resizing = ref(false)

/** 左/右表显隐：默认只显示右表(排程表)，左表(未排工单明细表)折叠为窄条，需要时再展开 */
const leftVisible = ref(false)
const rightVisible = ref(true)

/** 左表初始宽度为 5px，直接展开会看不见，故展开时若尚未调整过宽度就给一个可用默认值 */
const ensureLeftWidth = () => {
  const cur = parseInt(leftPanelWidth.value, 10) || 0
  if (cur >= 200) return // 用户已拖过，保留其宽度
  const area = tableArea.value
  if (!area) return
  const max = Math.max(5, area.clientWidth - 420) // 为右表保留 420px
  leftPanelWidth.value = `${Math.max(5, Math.min(420, max))}px`
}
const showLeft = () => { ensureLeftWidth(); leftVisible.value = true }
const hideLeft = () => { leftVisible.value = false }
const toggleLeft = () => { leftVisible.value = !leftVisible.value; if (leftVisible.value) ensureLeftWidth() }
const toggleRight = () => { rightVisible.value = !rightVisible.value }

/** 右键菜单（左右两表通用，不依赖具体行数据） */
const ctxMenu = reactive({ visible: false, x: 0, y: 0, target: null })
const onRowContextMenu = (row, column, event, target) => {
  event.preventDefault()
  ctxMenu.target = target || null
  ctxMenu.x = event.clientX
  ctxMenu.y = event.clientY
  ctxMenu.visible = true
}
/** 面板级右键：空白区域（非数据行）也弹菜单；数据行由 @row-contextmenu 负责，此处跳过 */
const onTableContextMenu = (target, event) => {
  if (event.target?.closest?.('.el-table__row')) return
  event.preventDefault()
  ctxMenu.target = target || null
  ctxMenu.x = event.clientX
  ctxMenu.y = event.clientY
  ctxMenu.visible = true
}
const closeCtxMenu = () => { ctxMenu.visible = false }
const onEscClose = (e) => { if (e.key === 'Escape') closeCtxMenu() }
const onHideLeft = () => { hideLeft(); closeCtxMenu() }
const onShowLeft = () => { showLeft(); closeCtxMenu() }
const onHideRight = () => { rightVisible.value = false; closeCtxMenu() }
const onShowRight = () => { rightVisible.value = true; closeCtxMenu() }

/** 拖拽调整左表宽度 */
const startResize = (e) => {
  if (e.button !== 0) return
  resizing.value = true
  document.body.style.cursor = 'col-resize'
  document.body.style.userSelect = 'none'
  document.addEventListener('mousemove', onResizeMove)
  document.addEventListener('mouseup', stopResize)
  e.preventDefault()
}

const onResizeMove = (e) => {
  if (!resizing.value) return
  const area = tableArea.value
  if (!area) return
  const rect = area.getBoundingClientRect()
  // 无任何宽度限制：左表可一直拖到最右（右表随之收窄），也可一直拖到最左
  const w = Math.min(Math.max(e.clientX - rect.left, 0), rect.width)
  leftPanelWidth.value = `${w}px`
}

const stopResize = () => {
  resizing.value = false
  document.body.style.cursor = ''
  document.body.style.userSelect = ''
  document.removeEventListener('mousemove', onResizeMove)
  document.removeEventListener('mouseup', stopResize)
}

onUnmounted(() => {
  document.removeEventListener('mousemove', onResizeMove)
  document.removeEventListener('mouseup', stopResize)
})

/** 日期格式化，去掉时间部分，只保留 YYYY-MM-DD */
const formatDate = (row, column, cellValue) => {
  if (!cellValue) return ''
  return String(cellValue).substring(0, 10)
}

/**
 * 生成数值排序比较器（el-table 的 sort-method 入参是行对象，需自行取字段）。
 * 用 Number 转换，避免字符串比较出现 "10" < "9"。
 */
const sortByNumber = (prop) => (a, b) =>
  (Number(a?.[prop]) || 0) - (Number(b?.[prop]) || 0)

/**
 * 生成文本排序比较器：空值恒排末尾，其余按中文 + 数字混合规则排序
 * （numeric: true 使 A2 排在 A10 前面）。
 */
const sortByText = (prop) => (a, b) => {
  const sa = String(a?.[prop] ?? '').trim()
  const sb = String(b?.[prop] ?? '').trim()
  if (sa === '' && sb === '') return 0
  if (sa === '') return 1
  if (sb === '') return -1
  return sa.localeCompare(sb, 'zh-Hans-CN', { numeric: true })
}

/* ---------------------------------------------------------------------------
 * 左右两表分页（2026-11-24 用户要求：默认每页 50 行，可切 50/100/200/500）
 *   左表排序改为 sortable="custom"：先对全量数据排序，再切当前页，保证跨页排序一致
 *   右表已有全量排序/筛选链路（filteredScheduledList -> sortedScheduledList），直接在最后切片。
 *   嵌入「物料计划排程」时只显示右表（车间计划排程），用的就是 rightPageSize —— 同样默认 50。
 * ------------------------------------------------------------------------- */
const leftPage = ref(1)
const leftPageSize = ref(50)
const rightPage = ref(1)
const rightPageSize = ref(50)

/** 左表数值列（按数字比较），其余列按文本比较 */
const LEFT_NUM_PROPS = new Set(['orderNo', 'stockInQty', 'balanceQty', 'upph'])

/** 左表排序状态（el-table sort-change 上报） */
const leftSortState = ref({ prop: '', order: '' })
const onLeftSortChange = ({ prop, order }) => { leftSortState.value = { prop, order } }

/** 左表全量排序后的列表（不分页） */
const sortedPendingList = computed(() => {
  const { prop, order } = leftSortState.value
  if (!prop || !order) return pendingList.value
  const cmp = LEFT_NUM_PROPS.has(prop) ? sortByNumber(prop) : sortByText(prop)
  const arr = [...pendingList.value].sort(cmp)
  if (order === 'descending') arr.reverse()
  return arr
})

/** 左表当前页数据 */
const pagedPendingList = computed(() => {
  const start = (leftPage.value - 1) * leftPageSize.value
  return sortedPendingList.value.slice(start, start + leftPageSize.value)
})

/** 右表当前页数据（排序/筛选后的全量结果切片） */
const pagedScheduledList = computed(() => {
  const start = (rightPage.value - 1) * rightPageSize.value
  return sortedScheduledList.value.slice(start, start + rightPageSize.value)
})

// 查询刷新/导入覆盖会整体替换数组引用，此时回到第 1 页，避免停留在超出范围的页码
watch(pendingList, () => { leftPage.value = 1 })
watch(scheduledList, () => { rightPage.value = 1 })

/** 加载成本中心列表（与预算录入部门一致），已加载过则直接使用缓存 */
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
      // 大小写不敏感取值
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
      if (options.length > 0) {
        deptOptions.value = options
        // 站点（成本中心编码）-> 成本中心名称，供明细行按站点显示成本中心
        const map = {}
        for (const o of options) {
          map[o.value] = o.label.split(' - ').slice(1).join(' - ')
        }
        deptNameMap.value = map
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

/** 成本中心编码（站点）-> 成本中心名称 映射 */
const deptNameMap = ref({})

/** 根据站点（成本中心编码）取成本中心名称 */
const getCostCenterName = (code) => {
  if (!code) return ''
  return deptNameMap.value[code] || ''
}

/** 同步某行的成本中心名称：始终以站点（costCenterCode）为准 */
const syncCostCenterName = (row) => {
  if (!row) return
  const name = getCostCenterName(row.costCenterCode)
  if (name && row.costCenter !== name) {
    row.costCenter = name
  }
}

/** 确保成本中心映射已加载 */
const ensureDeptMap = async () => {
  if (Object.keys(deptNameMap.value).length > 0) return
  await fetchAllDepts()
}

/**
 * 只要站点（costCenterCode）变动，成本中心名称就跟着变。
 * 覆盖查询回载、插入新行、保存等所有场景。
 */
watch(
  [scheduledList, pendingList],
  () => {
    for (const row of scheduledList.value) syncCostCenterName(row)
    for (const row of pendingList.value) syncCostCenterName(row)
  },
  { deep: true }
)

/** 下拉展开时按当前行站点过滤产线 */
const handleLineVisible = (row, visible) => {
  if (visible) {
    fetchLines(row.costCenterCode || '')
  }
}

/** 组件挂载时只预加载成本中心和产线（都很小、快）；
 *  订单下拉数据量大，改为用户首次点开时才加载，避免首屏三个请求并发挤占 */
onMounted(() => {
  // 防御：进入页面时把左表宽度复位为默认固定像素值，
  // 避免残留的拖拽状态（如松手在窗口外导致 mouseup 漏捕获）把宽度压到极小
  leftPanelWidth.value = '5px'
  fetchAllDepts()
  fetchLines()
  // 右键菜单：点击别处 / 滚动 / Esc 均关闭
  document.addEventListener('click', closeCtxMenu)
  window.addEventListener('scroll', closeCtxMenu, true)
  document.addEventListener('keydown', onEscClose)
})

/** 重新计算两张 el-table 的布局：首屏/数据就绪后调用，避免表格宽度为 0 或错乱 */
const relayoutTables = () => {
  nextTick(() => {
    leftTable.value?.doLayout?.()
    rightTable.value?.doLayout?.()
  })
}

onUnmounted(() => {
  // 清理拖拽残留的全局监听，防止跨实例/卸载后误触发改写宽度
  resizing.value = false
  document.removeEventListener('mousemove', onResizeMove)
  document.removeEventListener('mouseup', stopResize)
  // 清理右键菜单监听
  document.removeEventListener('click', closeCtxMenu)
  window.removeEventListener('scroll', closeCtxMenu, true)
  document.removeEventListener('keydown', onEscClose)
})

/** 成本中心值改变时回填名称（多选时拼接多个名称） */
const handleCostCenterChange = (val) => {
  const vals = Array.isArray(val) ? val : (val ? [val] : [])
  const names = vals.map(v => {
    const found = deptOptions.value.find(o => o.value === v)
    return found ? found.label.split(' - ').slice(1).join(' - ') : v
  }).filter(Boolean)
  deptName.value = names.join(' / ')
}

/** 下拉框展开时确保列表已加载（复用首次请求的 Promise，避免重复建连） */
const handleCostCenterVisible = (visible) => {
  if (visible) {
    fetchAllDepts()
  }
}

/**
 * 生成「是否修改」判定用的精简签名：覆盖全部会落库的字段（含账套/据点/单号、
 * 人数/工时/UPPH/排程数量与审核码），忽略 stockInQty / balanceQty /
 * workOrderStatus / dailyStatus 等纯展示字段，并把 dailyPlan 中数值为 0 的项
 * （渲染期自动补的空值）剔除，避免「没有任何实际改动」却误判为已修改而重复请求后端。
 */
const toChangeSignature = (list) => JSON.stringify((list || []).map(r => ({
  // 单头主键类字段：Excel 导入会带账套/据点/单号，必须计入签名
  sfahucent: r.sfahucent || form.enterpriseCode || '60',
  sfahucsite: r.sfahucsite || form.site || '',
  sfahucdocno: r.sfahucdocno || form.orderNo || '',
  sfahucseq: r.sfahucseq || '',
  workOrderNo: r.workOrderNo || '',
  itemNo: r.itemNo || '',
  orderNo: r.orderNo || '',
  sourceOrderNo: r.sourceOrderNo || '',
  seq: r.seq || '',
  estimatedStartDate: toDate(r.estimatedStartDate),
  estimatedEndDate: toDate(r.estimatedEndDate),
  costCenterCode: r.costCenterCode || '',
  costCenter: r.costCenter || '',
  productionLine: r.productionLine || '',
  // 这些数值列同样落库（sfahuc012~016），只改它们时也必须能触发保存
  scheduleQty: Number(r.scheduleQty) || 0,
  headcount: Number(r.headcount) || 0,
  workHours: Number(r.workHours) || 0,
  upph: Number(r.upph) || 0,
  sfahucstus: r.sfahucstus || '',
  dailyPlan: Object.fromEntries(
    Object.entries(r.dailyPlan || {}).filter(([, v]) => Number(v) > 0)
  )
})))

/** 从后端加载待排程工单和已保存的排程明细 */
let loadRunSeq = 0
/**
 * 跳到「物料计划排程」并自动弹出「自动计算物料齐套性」确认窗。
 * 该计算依赖右表的物料齐套性检查表，独立菜单下没有该表，因此用标记 + 事件切换模块。
 */
const gotoAutoKitCalc = () => {
  try { sessionStorage.setItem('MPS_AUTO_CALC', '1') } catch (e) { /* 忽略 */ }
  window.dispatchEvent(new CustomEvent('app-open-module', { detail: MODULE.MATERIAL_PLAN_SCHEDULE }))
  // 物料计划排程已打开时不会重新挂载，用事件直接唤醒弹窗（未挂载时由 sessionStorage 标记兜底）
  setTimeout(() => window.dispatchEvent(new CustomEvent('mps-auto-calc')), 0)
}

const loadPendingOrders = async () => {
  const runId = ++loadRunSeq
  loading.value = true
  const t0 = performance.now()
  const t = () => performance.now() - t0
  const L = (msg) => console.log(`[R${runId}] ${msg} (+${t().toFixed(0)}ms)`)
  const dur = (msg, ta) => console.log(`[R${runId}] ${msg}: ${(performance.now() - ta).toFixed(0)}ms`)
  try {
    // 0. 组装日期范围 / 状态码 扩展查询条件（起/止 可单独填，只发填了的）
    const target = form.queryTarget || 'both'
    const dateCond = {}
    if (form.docDateStart) dateCond.sfaadocdt_start = form.docDateStart
    if (form.docDateEnd) dateCond.sfaadocdt_end = form.docDateEnd
    if (form.planStartStart) dateCond.sfaa019_start = form.planStartStart
    if (form.planStartEnd) dateCond.sfaa019_end = form.planStartEnd
    if (form.planEndStart) dateCond.sfaa020_start = form.planEndStart
    if (form.planEndEnd) dateCond.sfaa020_end = form.planEndEnd
    if (form.workOrderStatus.length) dateCond.sfaastus = form.workOrderStatus.join(',')
    // 按「查询目标」决定这些扩展条件发给哪一侧（生产日期已下线，只保留开单/预计开工/预计完工/状态）
    const leftCond = (target === 'left' || target === 'both') ? dateCond : {}
    const rightCond = (target === 'right' || target === 'both') ? dateCond : {}

    // 1. 左表 queryOrder：仅「仅左表 / 左右两表」时调用并刷新左表
    if (target === 'left' || target === 'both') {
      const reqBody = {
        token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
        sfaaent: form.enterpriseCode || '60',
        sfaasite: form.site || 'NBYL',
        orderNo: form.customerOrderNo || '',
        sfaa068: (form.costCenter || []).join(','),
        sfaadocno: form.workOrderNo || '',
        sfaa010: form.itemNo || '',
        rowMax: 2000,
        ...leftCond
      }
      const [res] = await Promise.all([
        (async () => { const ta = performance.now(); const r = await fetchPendingOrders(reqBody); dur('queryOrder', ta); return r })()
      ])
      const rawList = res.data?.master ?? res.data?.data ?? []
      pendingList.value = rawList.map(item => ({
        orderNo: item.sfaa012 || '',
        seq: item.sfaa023 || '',
        itemNo: item.sfaa010 || '',
        costCenterCode: item.sfaa068 || '',
        costCenter: item.ooefl003 || '',
        sourceOrderNo: item.sfaa022 || '',
        workOrderNo: item.sfaadocno || '',
        estimatedStartDate: item.sfaa019 || '',
        estimatedEndDate: item.sfaa020 || '',
        issuedQty: item.sfaa049 ?? '',         // 已发料套数（随左表工单信息带入）
        stockInQty: item.sfaa050 ?? '',
        balanceQty: item['余量'] ?? '',
        upph: item.UPPH ?? item.upph ?? '',
        workOrderStatus: mapWorkOrderStatus(item.sfaastus),
        sfaastus: (item.sfaastus ?? '').toString().trim(),   // 工单状态原始码（审核联动判断 Y→F 用）
        // 客户简称/业务员/出货日期（queryOrder 关联返回）；点 > 移入右表时经 ...item 带到对应列
        customerShortName: item['客户简称'] || item.pmaal004 || '',
        salesPerson: item['业务员'] || item.ooag011 || '',
        shipDate: item['出货日期'] || item.xmdc012 || ''
      }))
      L(`左表就绪（queryOrder），共 ${pendingList.value.length} 行`)
      ensureItemNames(pendingList.value)
    } else {
      L('查询目标=仅右表，跳过左表 queryOrder，左表不刷新')
    }

    // 2. 右表 querySfahuc：仅「仅右表 / 左右两表」时调用并刷新右表
    if (target === 'right' || target === 'both') {
      try {
        const ta = performance.now()
        const savedRes = await fetchSavedSchedule({
          enterpriseCode: form.enterpriseCode,
          site: form.site,
          costCenter: (form.costCenter || []).join(','),
          customerOrderNo: form.customerOrderNo,
          orderSeq: form.orderSeq,
          ...rightCond
        })
        dur('fetchSavedSchedule', ta)
        const rawSaved = savedRes.data?.master ?? savedRes.data?.data ?? []
        scheduledList.value = rawSaved.map(item => ({
          sfahucseq: item.sfahucseq || '',     // 项次（querySfahuc 回写，右表「项次」列直接显示它）
          _isSaved: true,                     // 来自库中已存在的行（用于「<」移回时判断是否登记删除）
          sfahucstus: item.sfahucstus || '',   // 审核码（查询回写）
          // 2026-11-28 左表行背景状态（后端按 sfahuc024 / sfahucmoddt 计算）：
          //   'new'=从未计算的新增记录；'modified'=计算后又被修改；''=正常。
          // 两个日期字符串只用于排查（如控制台核对），颜色判定统一用 calcStatus。
          calcStatus: item.calcStatus || '',
          sfahuc024: item.sfahuc024 || '',
          sfahucmoddt: item.sfahucmoddt || '',
          workOrderNo: item.sfahuc001 || '',
          itemNo: item.sfahuc002 || '',
          orderNo: item.sfahuc003 || '',
          sourceOrderNo: item.sfahuc004 || '',
          seq: item.sfahuc005 || '',
          estimatedStartDate: item.sfahuc006 || '',
          estimatedEndDate: item.sfahuc007 || '',
          costCenterCode: item.sfahuc008 || '',
          costCenter: item.costCenter || '',
          productionLine: item.sfahuc010 || item.productionLine || '',
          scheduleQty: item.sfahuc016 != null && item.sfahuc016 !== '' ? Number(item.sfahuc016) : (Number(item.sfahuc003) || 0), // 排程数量（查询回写，缺省取生产数量）
          sfahuc017: item.sfahuc017 ?? '',            // 齐套数（自动计算物料齐套性回写，只读展示）
          sfahuc019: item.sfahuc019 ?? '',            // 是否齐套 Y/N（自动计算回写，只读展示）
          sfahuc020: item.sfahuc020 ?? '',            // 采购件齐套数（所有采购件最小成套数）
          sfahuc021: item.sfahuc021 ?? '',            // 采购件是否齐套 Y/N
          sfahuc022: item.sfahuc022 ?? '',            // 需求日期（直接上阶工单开工日期，兜底出货日期；只读展示，保存不写）
          // UPPH / 工单状态 / 入库量 / 余量 已由后端随 querySfahuc 一并返回
          // UPPH 值：优先取 querySfahuc 的 sfahuc014；左表(添加)拖入时沿用 queryOrder 的 upph（item.upph）
          upph: item.sfahuc014 ?? item.upph ?? '',
          headcount: item.sfahuc012 || '',
          workHours: item.sfahuc013 || '',
          dailyOutput: (Number(item.sfahuc012) || 0) * (Number(item.sfahuc013) || 0) * (Number(item.sfahuc014) || 0),
          workOrderStatus: mapWorkOrderStatus(item.sfaastus),
          sfaastus: (item.sfaastus ?? '').toString().trim(),  // 工单状态原始码（审核联动判断 Y→F 用）
          issuedQty: item.sfaa049 ?? '',       // 已发料套数（querySfahuc 返回）
          stockInQty: item.sfaa050 ?? '',
          balanceQty: item['余量'] ?? '',
          customerShortName: item['客户简称'] || item.pmaal004 || '',   // 客户简称（querySfahuc 关联返回）
          salesPerson: item['业务员'] || item.ooag011 || '',            // 业务员（querySfahuc 关联返回）
          shipDate: item['出货日期'] || item.xmdc012 || '',            // 出货日期（querySfahuc 关联返回）
          // 日计划已随 querySfahuc 以「排产子表」返回，这里行转列成 {日期:数量}
          dailyPlan: subToDailyPlan(item['排产子表'])
        }))
        // 重新查右表即以数据库现状为准：清掉尚未提交的「<」删除登记，
        // 否则保存时会把刚查出来、仍显示在右表的行删掉，造成界面与库不一致
        if (deletedRows.value.length) {
          deletedRows.value = []
          ElMessage.info('已按数据库最新状态刷新，未保存的删除登记已清除')
        }
        // 「左右两表」时才用右表已排程项过滤左表（仅右表时左表不刷新，不过滤）
        if (target === 'both') {
          const scheduledKeys = new Set(scheduledList.value.map(r => `${r.sourceOrderNo}||${r.workOrderNo}`))
          pendingList.value = pendingList.value.filter(r => !scheduledKeys.has(`${r.sourceOrderNo}||${r.workOrderNo}`))
        }
        // 每日计划已由后端随 querySfahuc 一并返回（排产子表 -> dailyPlan），无需逐行调用 loadDailyPlans
        // 计算每行日计划合计 vs 生产数量的对比状态
        scheduledList.value.forEach(refreshDailyStatus)
        ensureItemNames(scheduledList.value)
        relayoutTables()
        L(`右表就绪，共 ${scheduledList.value.length} 行`)
      } catch (e) {
        console.error('[querySfahuc] 查询异常', e)
      }
    } else {
      L('查询目标=仅左表，跳过右表 querySfahuc，右表不刷新')
    }

    loading.value = false
  } catch (err) {
    loading.value = false
    ElMessage.error('获取待排程工单失败: ' + (err.response?.data?.message || err.message))
  }
}

/** 把后端随 querySfahuc 返回的「排产子表」([{排产日期,排产数量}]) 行转列成 {日期:数量}
 *  原 loadDailyPlans 逐行请求后端的方式已废弃：日计划现在由后端一次性随主表返回。 */
const subToDailyPlan = (sub) => {
  const plan = {}
  if (Array.isArray(sub)) {
    sub.forEach(s => {
      const date = String(s['排产日期'] ?? s.sfajuc007 ?? '').substring(0, 10)
      const qty = s['排产数量'] ?? s.sfajuc003
      if (date && qty !== undefined && qty !== null && qty !== '') {
        plan[date] = Number(qty)
      }
    })
  }
  return plan
}

/** 并发受限的 map：每次最多 limit 个 fn 在途，避免一次性涌出大量请求拖慢后端/网关 */
const mapWithConcurrency = async (items, fn, limit = 8) => {
  const ret = []
  let i = 0
  const workers = Array.from({ length: Math.max(1, Math.min(limit, items.length)) }, async () => {
    while (i < items.length) {
      const idx = i++
      ret[idx] = await fn(items[idx], idx)
    }
  })
  await Promise.all(workers)
  return ret
}

/** 工单状态码 sfaastus → 中文；未匹配时原样返回 */
const mapWorkOrderStatus = (sfaastus) => {
  const code = (sfaastus ?? '').toString().trim()
  if (!code) return ''
  return WORK_ORDER_STATUS_MAP[code] ?? code
}



const handleLeftSelection = (rows) => {
  leftSelected.value = rows
}

const handleRightSelection = (rows) => {
  rightSelected.value = rows
}

/** 品号 -> { name: 品名, spec: 规格 } 缓存（/searchItemDesc 结果，同品号只查一次） */
const itemNameCache = {}
/**
 * 按品号批量补 品名(imaal003)/规格(imaal004)：查询载入与左表移入后统一调用。
 * 已有值的行不覆盖；失败留空不影响主流程。
 */
const ensureItemNames = async (rows) => {
  const targets = rows.filter(r => r.itemNo && (!r.itemName || !r.itemSpec))
  if (!targets.length) return
  // 导入可能带进上千个不同品号：并发受限 + 上限保护，避免一次性涌出大量请求拖慢页面
  const itemNos = [...new Set(targets.map(r => r.itemNo))].slice(0, 200)
  await mapWithConcurrency(itemNos, async (no) => {
    if (itemNameCache[no] !== undefined) return
    try {
      const res = await searchItemDesc({ imaal001: no })
      const list = res.data?.list ?? res.data?.data?.list ?? []
      const rec = Array.isArray(list) && list.length ? list[0] : null
      itemNameCache[no] = { name: rec?.imaal003 ?? '', spec: rec?.imaal004 ?? '' }
    } catch (e) {
      itemNameCache[no] = { name: '', spec: '' }
    }
  }, 8)
  targets.forEach(r => {
    const c = itemNameCache[r.itemNo]
    if (!c) return
    if (!r.itemName) r.itemName = c.name
    if (!r.itemSpec) r.itemSpec = c.spec
  })
}

/** 行级 class：已审核（sfahucstus=Y）置灰只读；嵌入物料计划排程时，点选行浅蓝高亮。
 *  2026-11-28 新增两种行背景（用户口径，字段来自 querySfahuc 的 calcStatus）：
 *    - sfahuc024 为空 → 浅蓝绿 #CCE8CF：新增/从未计算记录；
 *    - sfahuc024 < sfahucmoddt → 浅黄 #F5E0BD：自动计算过后又被修改的记录。
 *  两类互斥（SQL 用 CASE 先判空），点选高亮的 CSS 带 !important 仍优先。
 *  本地新增/导入的行没有 calcStatus，不染色——状态以数据库查询时的值为准，重查左表即刷新。 */
const rightRowClass = ({ row }) => {
  const cls = []
  if (row.sfahucstus === 'Y') cls.push('locked-row')
  if (row.calcStatus === 'new') cls.push('shop-row-new')
  else if (row.calcStatus === 'modified') cls.push('shop-row-modified')
  if (props.embedded && selectedPlanRow.value && row === selectedPlanRow.value) cls.push('shop-selected-row')
  return cls.join(' ')
}

/** 重算某行 日产量 = 人数 × 工作时长 × UPPH值 */
const recalcDailyOutput = (row) => {
  const h = Number(row.headcount) || 0
  const w = Number(row.workHours) || 0
  const u = Number(row.upph) || 0
  row.dailyOutput = h * w * u
}

const moveToRight = async () => {
  if (leftSelected.value.length === 0) {
    ElMessage.warning('请选择待排程工单')
    return
  }
  const selected = [...leftSelected.value]

  const selectedKeys = new Set(selected.map(item => `${item.sourceOrderNo}||${item.workOrderNo}`))
  await ensureDeptMap()
  // 新插入记录：按本行成本中心取第一条产线作为默认
  const newRows = await Promise.all(selected.map(async (item) => ({
    ...item,
    productionLine: item.productionLine || await getDefaultLine(item.costCenterCode),
    // 排程数量默认 = 生产数量（工单数量）；车间计划排程无独立订单需求量，按工单数量取
    scheduleQty: Number(item.orderNo) || 0,
    headcount: '',
    workHours: '',
    dailyOutput: 0,
    dailyPlan: {}
    // 品名/规格由上方 ...item 一并带入（左表已按品号查 searchItemDesc 填好）；
    // 若点击瞬间左表尚未查完（值为 undefined），下方 ensureItemNames(scheduledList) 会兜底补查
  })))
  scheduledList.value.push(...newRows)
  // 刚「<」移回又被「>」加回来的行：撤销其待删除登记。
  // 否则保存会先删库（连带删掉 sfajuc_t 日计划）再插回主档，造成日计划丢失
  if (deletedRows.value.length) {
    const     readdedKeys = new Set(selected.map(item =>
      `${form.enterpriseCode || '60'}|${form.site || 'NBYL'}|${item.workOrderNo || ''}|${item.itemNo || ''}`))
    deletedRows.value = deletedRows.value.filter(d =>
      !readdedKeys.has(`${d.sfahucent}|${d.sfahucsite}|${d.sfahuc001}|${d.sfahuc002}`))
  }
  assignMissingSfahucSeq(newRows)   // 新增行按库中最大项次续号，右表「项次」列立即显示
  ensureItemNames(scheduledList.value)
  pendingList.value = pendingList.value.filter(item => !selectedKeys.has(`${item.sourceOrderNo}||${item.workOrderNo}`))
  leftSelected.value = []
  leftTable.value?.clearSelection()
  scheduledList.value.forEach(refreshDailyStatus)
  ElMessage.success('已加入排程')
}

const moveToLeft = () => {
  if (rightSelected.value.length === 0) {
    ElMessage.warning('请选择排程工单')
    return
  }
  // 已审核（Y）的行只读，禁止移回/删除
  const selectedAll = [...rightSelected.value]
  const selected = selectedAll.filter(item => item.sfahucstus !== 'Y')
  const lockedCount = selectedAll.length - selected.length
  if (selected.length === 0) {
    ElMessage.warning('所选行均为已审核状态，不能移回待排程')
    return
  }
  if (lockedCount > 0) {
    ElMessage.warning(`已跳过 ${lockedCount} 条已审核行（只读，不可移回）`)
  }
  // 先确认：选「确认删除」才继续，点「取消」或直接关闭对话框都不进行任何操作
  ElMessageBox.confirm(
    '确定将所选排程工单移回待排程吗？保存时会一并删除这些已保存的记录。',
    '确认移回',
    { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' }
  ).then(() => {
    // 用行对象本身做集合：同一工单可能存在多个品号行，
    // 旧写法按「来源单号||工单号」过滤会把未勾选的兄弟行也从右表抹掉，却没登记删除，导致库里还留着记录
    const selectedSet = new Set(selected)

    // 点击「<」时不立即删除：把所选行移回左侧（待排程）展示，
    // 并登记为「待删除」，待点「保存」时才调用删除接口。
    // 仅对曾经保存过的行（_isSaved）登记删除，新加且未保存的行无需删除。
    // 注意：新增行现在也带 sfahucseq，不能再用它判断是否已入库。
    for (const item of selected) {
      if (item._isSaved) {
        deletedRows.value.push({
          // 与保存口径一致：账套/据点固定取页面单头值（保存也用单头值，两边必须一致才能删到）
          sfahucent: form.enterpriseCode || '60',
          sfahucsite: form.site || 'NBYL',
          sfahuc001: item.workOrderNo || '',
          sfahuc002: item.itemNo || ''
          // 不再附加 sfahuc008：删除只按表主键（账套+据点+工单号+品号），
          // 多加成本中心条件可能因 CHAR 空格/口径不一致匹配不到行，导致删除失败
        })
      }
    }

    pendingList.value = [...selected, ...pendingList.value]
    scheduledList.value = scheduledList.value.filter(item => !selectedSet.has(item))
    rightSelected.value = []
    rightTable.value?.clearSelection()
    ElMessage.success(
      deletedRows.value.length
        ? `已移回待排程；当前有 ${deletedRows.value.length} 条待删除记录，需点「保存」才会从数据库移除`
        : '已移回待排程（这些行尚未入库，无需删库）'
    )
  }).catch(() => {
    // 取消或关闭对话框：不执行任何操作
  })
}

/** 只取日期部分 YYYY-MM-DD */
const toDate = (value) => {
  if (!value) return ''
  return String(value).substring(0, 10)
}

/** 解析 YYYY-MM-DD 为本地日期对象 */
const parseYMD = (s) => {
  const [y, m, d] = String(s).split('-').map(Number)
  return new Date(y, (m || 1) - 1, d || 1)
}

/** 生成 YYYY-MM-DD 字符串 */
const formatYMD = (d) => {
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}

/** 列名显示为 YYYY/M/D（与示例一致，无前导零） */
const formatColumnLabel = (date) => {
  const [y, m, d] = String(date).split('-')
  return `${parseInt(y, 10)}/${parseInt(m, 10)}/${parseInt(d, 10)}`
}

/** 周几中文（一/二/.../日） */
const weekdayOf = (date) => {
  if (!date) return ''
  const d = new Date(String(date))
  if (isNaN(d.getTime())) return ''
  return ['日', '一', '二', '三', '四', '五', '六'][d.getDay()]
}

/** 动态日期列：根据右侧所有工单的最早预计开工 ~ 最晚预计完工 生成每一天的列 */
const dateColumns = computed(() => {
  if (scheduledList.value.length === 0) return []
  let minDate = ''
  let maxDate = ''
  for (const row of scheduledList.value) {
    const start = toDate(row.estimatedStartDate)
    const end = toDate(row.estimatedEndDate)
    if (start && (!minDate || start < minDate)) minDate = start
    if (end && (!maxDate || end > maxDate)) maxDate = end
  }
  if (!minDate || !maxDate) return []
  const columns = []
  const cur = parseYMD(minDate)
  const last = parseYMD(maxDate)
  while (cur.getTime() <= last.getTime()) {
    columns.push(formatYMD(cur))
    cur.setDate(cur.getDate() + 1)
  }
  return columns
})

/** 固定 10 字符宽的列宽 */
const charWidth10 = () => 10 * 13

/** 左右表「来源单号」「工单号」固定 10 字符宽 */
const leftSourceOrderNoWidth = computed(charWidth10)
const leftWorkOrderNoWidth = computed(charWidth10)

/** 判断某工单在某日期是否处于生产区间内 */
const isInRange = (row, date) => {
  const start = toDate(row.estimatedStartDate)
  const end = toDate(row.estimatedEndDate)
  return !!(start && end && date >= start && date <= end)
}

/** 获取某天计划数量，未填写时默认 0 */
const getDailyValue = (row, date) => {
  if (!row.dailyPlan) row.dailyPlan = {}
  if (row.dailyPlan[date] === undefined || row.dailyPlan[date] === null || row.dailyPlan[date] === '') {
    row.dailyPlan[date] = 0
  }
  return Number(row.dailyPlan[date])
}

/** 计算某行日期数量合计 */
const getDailyTotal = (row) => {
  if (!row.dailyPlan) return 0
  return Object.values(row.dailyPlan).reduce((s, v) => {
    const n = Number(v)
    return s + (isNaN(n) ? 0 : n)
  }, 0)
}

/** 把某行日期数量合计与生产数量对比状态写入 row.dailyStatus */
const refreshDailyStatus = (row) => {
  const total = getDailyTotal(row)
  const orderQty = Number(row.orderNo) || 0
  if (total > orderQty) row.dailyStatus = 'over'
  else if (orderQty > 0 && total === orderQty) row.dailyStatus = 'equal'
  else if (orderQty === 0 || total < orderQty) row.dailyStatus = 'less'
  else row.dailyStatus = 'none'
}

/** 设置某天计划数量：超量则拒绝更新、报警 */
const setDailyValue = (row, date, val) => {
  if (!row.dailyPlan) row.dailyPlan = {}
  const oldVal = Number(row.dailyPlan[date] || 0)
  const newVal = Number(val) || 0
  // 计算替换后的新合计
  const total = getDailyTotal(row) - oldVal + newVal
  const orderQty = Number(row.orderNo) || 0
  if (total > orderQty) {
    // 拒绝更新，保持原值；报警；焦点停留（el-input-number 通过不响应@update 实现）
    ElMessage.warning(`日期 ${date} 录入 ${newVal} 后合计 ${total} 超过生产数量 ${orderQty}，请重新输入`)
    refreshDailyStatus(row)
    return false
  }
  row.dailyPlan[date] = val
  refreshDailyStatus(row)
  return true
}

/** 取当前登录账号（登录时写入 localStorage 的 userAccount） */
const currentUserAccount = () => localStorage.getItem('userAccount') || ''

/**
 * 项次唯一性的判定范围（与 buildSavePayload 落库取值口径一致）：
 *   1) ENT 账套 sfahucent   2) SITE 据点 sfahucsite   3) 成本中心 sfahuc008(costCenterCode)
 *   4) 开工日期 sfahuc006   5) 项次 sfahucseq
 * 只有这五项完全相同才算冲突：不同账套/据点/成本中心之间不存在物料抢占，项次可以重复。
 * 行对象本身未回写 ent/site（保存时由单头统一给），故回退到 form 的账套/据点。
 */
const seqScopeOf = (r) => ({
  // 与 buildSavePayload 一致：sfahucent 落库固定 '60'，sfahucsite = form.site，sfahuc008 = costCenterCode
  ent: String(r.sfahucent ?? '60').trim() || '60',
  site: String(r.sfahucsite ?? form.site ?? '').trim(),
  costCenter: String(r.costCenterCode ?? r.sfahuc008 ?? '').trim(),
  day: toDate(r.estimatedStartDate),
  seq: String(r.sfahucseq ?? '').trim()
})

/**
 * 同一账套 + 据点 + 成本中心 + 开工日期内项次必须唯一：
 * 项次用于确定物料冲突时的用料优先级，靠前的先用料，相同则无法分出先后。
 * 按上述五维分组，返回第一处冲突的行列表。
 */
const findDuplicateSfahucSeq = (rows = scheduledList.value) => {
  const groups = new Map()
  rows.forEach((r, i) => {
    const sc = seqScopeOf(r)
    if (!sc.day || !sc.seq) return   // 无开工日期 / 项次待分配的行不参与判定
    const key = `${sc.ent}||${sc.site}||${sc.costCenter}||${sc.day}||${sc.seq}`
    if (!groups.has(key)) groups.set(key, [])
    groups.get(key).push({ ...sc, index: i + 1, workOrderNo: r.workOrderNo || '', readOnly: r.sfahucstus === 'Y' })
  })
  for (const list of groups.values()) {
    if (list.length > 1) return list
  }
  return null
}

/** 警示重复的项次；返回是否存在冲突 */
const warnDuplicateSfahucSeq = (rows = scheduledList.value) => {
  const dup = findDuplicateSfahucSeq(rows)
  if (!dup) return false
  const { ent, site, costCenter, day, seq } = dup[0]
  const detail = dup.map(r => `第${r.index}行${r.workOrderNo ? `(${r.workOrderNo})` : ''}${r.readOnly ? '[已审核]' : ''}`).join('、')
  const locked = dup.some(r => r.readOnly) ? '（含已审核行，如需调整请先取消审核）' : ''
  ElMessage.warning(
    `账套 ${ent} / 据点 ${site} / 成本中心 ${costCenter || '(空)'} / 开工日期 ${day} 的项次 ${seq} 重复：${detail}。` +
    `项次决定物料冲突时的用料优先级，同一账套、据点、成本中心且同一天开工的项次不能相同，请调整${locked}`
  )
  return true
}

/**
 * 项次手工编辑后归一化：只保留正整数（sfahucseq 是 NUMBER 列，后端会拒绝小数/文本）。
 * 清空等非法输入置空，保存前由 assignMissingSfahucSeq 按最大项次续号兜底。
 */
const normalizeSfahucSeq = (row) => {
  const raw = String(row.sfahucseq ?? '').trim()
  if (!raw) return
  const n = Number(raw)
  row.sfahucseq = Number.isInteger(n) && n > 0 ? String(n) : ''
  warnDuplicateSfahucSeq()
}

/**
 * 给缺少项次的行按「当前右表最大 sfahucseq + 1」续号，并回填到行对象。
 * 右表「项次」列直接显示 sfahucseq，保存时又原样提交，二者因此始终一致；
 * 不再用 el-table 的自动行号或数组下标 index+1（审核/保存会过滤行，下标会与界面项次错位）。
 */
const assignMissingSfahucSeq = (rows) => {
  let max = 0
  for (const r of scheduledList.value) {
    const n = Number(r.sfahucseq)
    if (Number.isFinite(n) && n > max) max = n
  }
  let next = max + 1
  for (const r of rows) {
    if (!r.sfahucseq) r.sfahucseq = String(next++)
  }
}

/** 构造 /saveSfhac 的 list 项；forceStatus 非空时强制覆盖每行的 sfahucstus（用于审核置 'Y'） */
const buildSavePayload = (rows, forceStatus) => {
  assignMissingSfahucSeq(rows)   // 兜底：任何入口提交前都保证每行有项次，且与界面显示一致
  return rows.map((item) => ({
    // 账套/据点一律取页面单头值，不信任行上自带值（Excel 导入填错的账套会导致
    // 行落库后永远查不到——查询固定按单头 sfahucent/sfahucsite 过滤）
    sfahucent: form.enterpriseCode || '60',                     // 企业代码
    sfahucsite: form.site || 'NBYL',                            // 营运据点
    sfahucdocno: item.sfahucdocno || form.orderNo || '',        // 单号
    sfahucseq: item.sfahucseq || '',              // 项次（库里回写值 / 新增行按最大项次续号）
    sfahuc001: item.workOrderNo || '',            // 工单单号
    sfahuc008: item.costCenterCode || '',         // 成本中心编码
    sfahuc002: item.itemNo || '',                 // 品号
    sfahuc003: item.orderNo || '',                // 数量（生产数量）
    sfahuc004: item.sourceOrderNo || '',          // 订单号
    sfahuc005: item.seq || '',                    // 订单序号
    sfahuc006: toDate(item.estimatedStartDate),   // 开工日期
    sfahuc007: toDate(item.estimatedEndDate),     // 完工日期
    sfahuc009: '',                                // 已入库数量（暂无）
    sfahuc010: item.productionLine || '',         // 产线（OOELUC003）
    sfahuc012: item.headcount != null && item.headcount !== '' ? String(item.headcount) : '0',
    sfahuc013: item.workHours != null && item.workHours !== '' ? String(item.workHours) : '0',
    sfahuc014: item.upph != null && item.upph !== '' ? String(item.upph) : '0',
    sfahuc015: item.dailyOutput != null && item.dailyOutput !== '' ? String(item.dailyOutput) : '0',
    sfahuc016: item.scheduleQty != null && item.scheduleQty !== '' ? String(item.scheduleQty) : '', // 排程数量
    sfahucstus: forceStatus || item.sfahucstus || '',
    userid: currentUserAccount()
  }))
}

/** 保存右侧排程明细 */
const handleSave = async () => {
  // 既无排程行也无待删除记录 → 无需保存
  if (scheduledList.value.length === 0 && deletedRows.value.length === 0) {
    ElMessage.warning('没有需要保存的排程数据')
    return
  }
  // 有排程行但全部已审核只读 → 无需保存
  if (scheduledList.value.length > 0 && scheduledList.value.every(r => r.sfahucstus === 'Y') && deletedRows.value.length === 0) {
    ElMessage.warning('所有排程行均已审核为只读，无需保存')
    return
  }
  // 校验预计开工、预计完工必填
  const invalid = scheduledList.value.find((item, i) => !item.estimatedStartDate || !item.estimatedEndDate)
  if (invalid) {
    const idx = scheduledList.value.indexOf(invalid) + 1
    ElMessage.warning(`第${idx}项 预计开工和预计完工不能为空`)
    return
  }
  // 同一开工日期内项次不重复（项次决定物料冲突时的用料优先级，相同则无法分先后）：
  // 保存时再警示一次。不强制阻断——已审核行的项次不可编辑，且库中历史数据可能已有重复
  assignMissingSfahucSeq(scheduledList.value)
  warnDuplicateSfahucSeq()
  // 校验日计划数量合计 <= 生产数量（超量则阻止保存）
  const overRow = scheduledList.value.find(item => (item.dailyStatus === 'over'))
  if (overRow) {
    const idx = scheduledList.value.indexOf(overRow) + 1
    ElMessage.warning(`第${idx}项日计划数量合计超过生产数量，请调整后再保存`)
    return
  }
  // 有待删除记录未提交到后端 → 先让操作员确认（取消/关闭则中止本次保存）
  if (deletedRows.value.length > 0) {
    try {
      await ElMessageBox.confirm(
        `本次保存将同时删除 ${deletedRows.value.length} 条已保存的排程记录，是否继续？`,
        '确认删除',
        { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' }
      )
    } catch (e) {
      ElMessage.info('已取消保存')
      return
    }
  }
  // 保存前按站点刷新成本中心名称，保证落库的是站点对应的名称
  await ensureDeptMap()
  for (const row of scheduledList.value) syncCostCenterName(row)
  // 项次先分配完再算变更签名，避免保存成功后的 originalSignature 与界面值不一致
  assignMissingSfahucSeq(scheduledList.value)
  // 与加载时的原始签名对比（只比较落库字段，忽略运行期填充的 0 与展示字段）；
  // 无任何改动且无待删除行时，不发送任何请求到后端
  const currentSig = toChangeSignature(scheduledList.value)
  if (deletedRows.value.length === 0 && currentSig === originalSignature.value) {
    ElMessage.info('排程数据无修改，无需保存')
    return
  }
  try {
    // 0) 处理点「<」时登记的待删除行：此时才真正调用删除接口
    const deletePayloads = deletedRows.value.slice()
    if (deletePayloads.length > 0) {
      const deleteResults = await Promise.allSettled(
        deletePayloads.map(payload => deleteSchedule(payload))
      )
      const failed = deleteResults
        .map((r, i) => ({ r, payload: deletePayloads[i] }))
        .filter(({ r }) =>
          r.status !== 'fulfilled' ||
          !(r.value?.data?.success === true && r.value?.data?.deleted === true)
        )
      if (failed.length > 0) {
        // 保留 deletedRows，便于修好条件后重试；同时给出具体工单号，避免「删了却不知道哪条没删掉」
        const detail = failed.slice(0, 3).map(({ r, payload }) => {
          const why = r.reason?.message || r.value?.data?.message ||
            (r.value?.data?.deleted === false ? '库中未匹配到该记录' : '未知原因')
          return `${payload.sfahuc001}/${payload.sfahuc002}（${why}）`
        }).join('；')
        ElMessage.error(`有 ${failed.length} 条排程删除失败，已取消保存：${detail}`)
        return
      }
      deletedRows.value = []
    }

    // 已审核（Y）的行只读，保存时排除，不发送给后端
    const payload = buildSavePayload(scheduledList.value.filter(r => r.sfahucstus !== 'Y'))
    if (payload.length > 0) {
      // 实际提交给后端的完整请求体（/saveSfahuc）
      const requestBody = {
        token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
        userid: currentUserAccount(),
        list: payload
      }
      saveJson.value = JSON.stringify(requestBody, null, 2)
      await saveSchedule(payload, currentUserAccount())
    } else if (deletePayloads.length > 0) {
      // 右表已清空、本次只做删除：无需再发空的 /saveSfahuc，避免删除成功后又因空请求报错
      saveJson.value = JSON.stringify({ deleted: deletePayloads }, null, 2)
    }

    // 保存每日计划数量：只送数量大于 0 的日期，每个日期一条
    const dailyList = []
    for (const item of scheduledList.value) {
      const plan = item.dailyPlan || {}
      for (const date of Object.keys(plan)) {
        const qty = Number(plan[date])
        if (!date || !Number.isFinite(qty) || qty <= 0) continue
        dailyList.push({
          sfajucent: form.enterpriseCode || '60',                    // 企业代码（与排程主档保存口径一致，取单头值）
          sfajucsite: item.sfahucsite || form.site || 'NBYL',        // 营运据点（导入行自带）
          sfajuc001: item.workOrderNo || '',       // 工单号
          sfajuc004: item.productionLine || '',    // 产线
          sfajuc007: date,                         // 日期
          sfajuc003: qty.toFixed(2)                // 数量
        })
      }
    }
    if (dailyList.length > 0) {
      await saveDailyPlan(dailyList)
    }

    // 本次提交的行均已入库，后续点「<」移回时需按已保存行登记删除
    payload.forEach(p => {
      const r = scheduledList.value.find(x => x.workOrderNo === p.sfahuc001 && x.itemNo === p.sfahuc002)
      if (r) r._isSaved = true
    })
    originalSignature.value = currentSig
    ElMessage.success(deletePayloads.length
      ? `保存成功，已从数据库删除 ${deletePayloads.length} 条排程记录`
      : '保存成功')
  } catch (err) {
    ElMessage.error('保存失败: ' + (err.response?.data?.message || err.message))
  }
}

/**
 * 审核 / 取消审核：先把所选右表行的 sfahucstus 置为 'Y'/'N' 保存，
 * 再把勾选行推送到同一个泛微 OA 审核流程(workflowId 94021)。
 * 两个动作只靠 OA 主表 lb(类别) 区分：'0'=锁定(审核) / '1'=解锁(取消审核)，其余字段完全相同。
 * 主表(申请人/申请部门/申请日期/类别)由后端按 ooag_t.ooag014、ooefl_t.ooefl005、
 * 当前日期与 lb 补齐。OA 推送失败不回滚本地审核状态，但会明确提示，避免静默失败。
 */
const oaSubmitting = ref(false)

/** 组装推送 OA 的明细行（审核与取消审核完全一致） */
const buildOaRows = (rows) => rows.map(r => {
  const cached = itemNameCache[r.itemNo]  // 品名/规格不落库，兜底取 /searchItemDesc 的缓存
  return {
    sourceOrderNo: r.sourceOrderNo || '',   // lydh 来源单号
    sourceSeq: r.seq || '',                 // lyxh 来源序号
    workOrderNo: r.workOrderNo || '',       // gdh 工单号
    itemNo: r.itemNo || '',                 // ph 品号
    itemName: r.itemName || cached?.name || '',  // pm 品名
    itemSpec: r.itemSpec || cached?.spec || '',  // gg 规格
    startDate: toDate(r.estimatedStartDate),// kgrq 开工日期
    endDate: toDate(r.estimatedEndDate),    // wgrq 完工日期
    productionQty: r.orderNo ?? '',         // scsl 生产数量（右表列 prop=orderNo）
    stockInQty: r.stockInQty ?? '',         // yrksl 已入库数量
    balanceQty: r.balanceQty ?? ''          // yl 余量
    }
    })

/** 保存成功后推送 OA；本地状态与 OA 结果分别提示 */
const pushAuditToOa = async (rows, lb, savedCount, actionLabel) => {
  try {
    const res = await submitScheduleAuditToOa(buildOaRows(rows), currentUserAccount(), lb)
    const d = res.data || {}
    if (d.success) {
      ElMessage.success(`${actionLabel} ${savedCount} 行，OA 审批流程已发起（类别=${lb}，requestid=${d.requestid || '-'}）`)
    } else if (d.requestid) {
      // 后端 message 已含 requestid 与原因，这里不再重复拼接
      ElMessage.warning(`${actionLabel} ${savedCount} 行；${d.message || 'OA 流程已创建但未完成'}`)
    } else {
      ElMessage.warning(`${actionLabel} ${savedCount} 行，但 OA 流程未创建：${d.message || '未知原因'}`)
    }
  } catch (err) {
    ElMessage.warning(`${actionLabel} ${savedCount} 行，但 OA 推送失败：${err.response?.data?.message || err.message}`)
  } finally {
    oaSubmitting.value = false
  }
}

/** 审核 / 取消审核的公共流程：保存状态 -> 推送 OA */
const changeAuditStatus = async (status, lb, actionLabel, emptyMsg, failMsg) => {
  if (rightSelected.value.length === 0) {
    ElMessage.warning(emptyMsg)
    return
  }
  if (oaSubmitting.value) return            // 防重复提交，避免 OA 侧产生重复流程
  oaSubmitting.value = true
  const rows = [...rightSelected.value]     // 取快照：异步期间勾选集合可能变化
  let savedCount = 0
  try {
    for (const row of rows) row.sfahucstus = status
    const payload = buildSavePayload(rows, status)
    savedCount = payload.length
    const requestBody = {
      token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
      userid: currentUserAccount(),
      list: payload
    }
    saveJson.value = JSON.stringify(requestBody, null, 2)
    await saveSchedule(payload, currentUserAccount())
    rows.forEach(r => { r._isSaved = true })
    // 审核联动（仅审核动作）：工单状态为已审核(Y)的，把 sfaa_t.sfaastus 更新为已发放(F)
    // 按 workOrderNo 去重后逐工单交给后端处理；失败不阻断审核流程，仅提示
    if (status === 'Y') {
      const woSet = new Set(
        rows.filter(r => (r.sfaastus ?? '').trim() === 'Y')
            .map(r => String(r.workOrderNo || '').trim())
            .filter(Boolean)
      )
      if (woSet.size > 0) {
        try {
          const res = await releaseSfaaOnAudit([...woSet].map(workOrderNo => ({ workOrderNo })))
          const d = res.data || {}
          if (d.releasedCount > 0) {
            rows.forEach(r => {
              if (woSet.has(String(r.workOrderNo || '').trim()) && (r.sfaastus ?? '').trim() === 'Y') {
                r.sfaastus = 'F'
                r.workOrderStatus = WORK_ORDER_STATUS_MAP['F'] || '已发放'
              }
            })
          }
          if (d.message) ElMessage.warning(`工单发放状态更新部分失败：${d.message}`)
        } catch (err) {
          ElMessage.warning(`工单发放状态更新失败：${err.response?.data?.message || err.message}（不影响排程审核结果）`)
        }
      }
    }
  } catch (err) {
    oaSubmitting.value = false
    ElMessage.error(failMsg + ': ' + (err.response?.data?.message || err.message))
    return
  }
  await pushAuditToOa(rows, lb, savedCount, actionLabel)
}

/** 审核 -> lb=0 锁定 */
const handleAudit = () => changeAuditStatus('Y', '0', '已审核', '请先勾选要审核的排程行', '审核失败')

/** 取消审核 -> lb=1 解锁 */
const handleCancelAudit = () => changeAuditStatus('N', '1', '已取消审核', '请先勾选要取消审核的排程行', '取消审核失败')

/* ---------------------------------------------------------------------------
 * Excel 导出 / 导入（沿用项目既有做法：浏览器端 SheetJS 生成/解析，落库仍走
 * 原有 /saveSfahuc + /saveSfajucDailyPlan，无需新增后端接口）
 *   导出 = 当前排程表数据 + 模板（表头带 * 的列即「要落库且必填」）+ 填写说明
 *   导入 = 校验模板 → 覆盖右表 → 立即保存或点「保存」落库
 * ------------------------------------------------------------------------- */
const EXCEL_SHEET = '车间计划排程'
const EXCEL_GUIDE_SHEET = '填写说明'
const EXCEL_PENDING_SHEET = '待排工单参考'
const DAILY_PREFIX = '日计划:'
const EXCEL_MAX_ROWS = 1000
const EXCEL_MAX_SIZE = 10 * 1024 * 1024

/**
 * 模板列定义：
 *   name  = 用于导入匹配的列名（不含 * 与括注）
 *   label = 导出的表头文字（* = 落库必填）
 *   key   = 右表行对象属性；db = 对应数据库字段（空表示仅参考、不落库）
 *   importable:false = 导入时不作为落库值（自动算 / 只读 / 仅参考）
 */
const EXCEL_COLUMNS = [
  { name: '账套', label: '*账套', key: 'sfahucent', db: 'SFAHUCENT', required: true, kind: 'int', min: 1, note: '企业代码，数值型，默认 60；落库 sfahucent', value: r => r.sfahucent ?? form.enterpriseCode ?? '60' },
  { name: '营运据点', label: '*营运据点', key: 'sfahucsite', db: 'SFAHUCSITE', required: true, kind: 'text', note: '营运据点，默认 NBYL；落库 sfahucsite', value: r => r.sfahucsite ?? form.site ?? 'NBYL' },
  { name: '单号', label: '*单号', key: 'sfahucdocno', db: 'SFAHUCDOCNO', required: true, kind: 'text', note: '排程单号，默认当天 yyyyMMdd001；落库 sfahucdocno', value: r => r.sfahucdocno ?? form.orderNo ?? '' },
  { name: '项次', label: '*项次', key: 'sfahucseq', db: 'SFAHUCSEQ', required: true, kind: 'int', min: 1, note: '数值型项次，正整数；同一账套+据点+成本中心+开工日内不可重复', value: r => r.sfahucseq ?? '' },
  { name: '工单号', label: '*工单号', key: 'workOrderNo', db: 'SFAHUC001', required: true, kind: 'text', note: '工单号（表主键之一），须为 ERP 已存在的工单', value: r => r.workOrderNo ?? '' },
  { name: '品号', label: '*品号', key: 'itemNo', db: 'SFAHUC002', required: true, kind: 'text', note: '生产料号（表主键之一）', value: r => r.itemNo ?? '' },
  { name: '生产数量', label: '*生产数量', key: 'orderNo', db: 'SFAHUC003', required: true, kind: 'number', note: '工单生产数量，数字', value: r => r.orderNo ?? '' },
  { name: '来源单号', label: '*来源单号', key: 'sourceOrderNo', db: 'SFAHUC004', required: true, kind: 'text', note: '订单号（工单来源单号）', value: r => r.sourceOrderNo ?? '' },
  { name: '订单序号', label: '*订单序号', key: 'seq', db: 'SFAHUC005', required: true, kind: 'int', min: 0, note: '数值型序号（以 seq 结尾的列按数字处理）', value: r => r.seq ?? '' },
  { name: '预计开工', label: '*预计开工', key: 'estimatedStartDate', db: 'SFAHUC006', required: true, kind: 'date', note: '日期 YYYY-MM-DD，例如 2026-11-13', value: r => toDate(r.estimatedStartDate) },
  { name: '预计完工', label: '*预计完工', key: 'estimatedEndDate', db: 'SFAHUC007', required: true, kind: 'date', note: '日期 YYYY-MM-DD，不得早于预计开工', value: r => toDate(r.estimatedEndDate) },
  { name: '站点/成本中心编码', label: '*站点/成本中心编码', key: 'costCenterCode', db: 'SFAHUC008', required: true, kind: 'text', note: '成本中心（站点）编码', value: r => r.costCenterCode ?? '' },
  { name: '产线', label: '*产线', key: 'productionLine', db: 'SFAHUC010', required: true, kind: 'text', note: '产线编号（OOELUC003）', value: r => r.productionLine ?? '' },
  { name: '人数', label: '*人数', key: 'headcount', db: 'SFAHUC012', required: true, kind: 'number', note: '数字，无则填 0', value: r => Number(r.headcount) || 0 },
  { name: '工作时长', label: '*工作时长', key: 'workHours', db: 'SFAHUC013', required: true, kind: 'number', note: '数字，无则填 0', value: r => Number(r.workHours) || 0 },
  { name: 'UPPH值', label: '*UPPH值', key: 'upph', db: 'SFAHUC014', required: true, kind: 'number', note: '数字，无则填 0', value: r => Number(r.upph) || 0 },
  { name: '排程数量', label: '*排程数量', key: 'scheduleQty', db: 'SFAHUC016', required: true, kind: 'number', note: '数字；保存时会汇总回写订单供给数量', value: r => (r.scheduleQty === '' || r.scheduleQty == null ? (Number(r.orderNo) || 0) : r.scheduleQty) },
  { name: '日产量', label: '日产量(自动算)', key: 'dailyOutput', db: 'SFAHUC015', required: false, kind: 'ref', importable: false, note: '落库但由后端按 人数×工作时长×UPPH 重算，导入时忽略本列', value: r => Number(r.dailyOutput) || 0 },
  { name: '审核码', label: '审核码(选填)', key: 'sfahucstus', db: 'SFAHUCSTUS', required: false, kind: 'status', note: 'Y=已审核只读（保存时跳过）；N 或空=未审核', value: r => r.sfahucstus ?? '' },
  // 以下为导出可见、导入不落库的参考列
  { name: '品名', label: '品名(仅参考)', key: 'itemName', db: '', required: false, kind: 'ref', importable: false, note: '仅便于核对，留空时系统按品号自动补查', value: r => r.itemName ?? '' },
  { name: '规格', label: '规格(仅参考)', key: 'itemSpec', db: '', required: false, kind: 'ref', importable: false, note: '仅便于核对，留空时系统按品号自动补查', value: r => r.itemSpec ?? '' },
  { name: '成本中心名称', label: '成本中心名称(仅参考)', key: 'costCenter', db: '', required: false, kind: 'ref', importable: false, note: '按站点自动带出，不落库', value: r => r.costCenter ?? '' },
  { name: '客户简称', label: '客户简称(仅参考)', key: 'customerShortName', db: '', required: false, kind: 'ref', importable: false, note: '仅展示，不落库', value: r => r.customerShortName ?? '' },
  { name: '业务员', label: '业务员(仅参考)', key: 'salesPerson', db: '', required: false, kind: 'ref', importable: false, note: '仅展示，不落库', value: r => r.salesPerson ?? '' },
  { name: '出货日期', label: '出货日期(仅参考)', key: 'shipDate', db: '', required: false, kind: 'ref', importable: false, note: '仅展示，不落库', value: r => toDate(r.shipDate) },
  { name: '工单结案', label: '工单结案(仅参考)', key: 'workOrderStatus', db: '', required: false, kind: 'ref', importable: false, note: '仅展示，不落库', value: r => r.workOrderStatus ?? '' },
  { name: '齐套数', label: '齐套数(只读)', key: 'sfahuc017', db: 'SFAHUC017', required: false, kind: 'ref', importable: false, note: '系统按物料齐套自动回写，导入不写入（sfahuc018 预留，勿使用）', value: r => r.sfahuc017 ?? '' },
  { name: '是否齐套', label: '是否齐套(只读)', key: 'sfahuc019', db: 'SFAHUC019', required: false, kind: 'ref', importable: false, note: '系统自动回写 Y/N，导入不写入', value: r => r.sfahuc019 ?? '' },
  { name: '已发料套数', label: '已发料套数(仅参考)', key: 'issuedQty', db: '', required: false, kind: 'ref', importable: false, note: '仅展示，不落库', value: r => r.issuedQty ?? '' },
  { name: '入库量', label: '入库量(仅参考)', key: 'stockInQty', db: '', required: false, kind: 'ref', importable: false, note: '仅展示，不落库', value: r => r.stockInQty ?? '' },
  { name: '余量', label: '余量(仅参考)', key: 'balanceQty', db: '', required: false, kind: 'ref', importable: false, note: '仅展示，不落库', value: r => r.balanceQty ?? '' }
]

/** 归一化表头：去掉 * 与「(必填)/(选填)/(自动算)/(仅参考)/(只读)」等括注及空白 */
const normalizeExcelHeader = (v) => String(v ?? '')
  .replace(/[【\[（(]\s*(必填|选填|自动算|仅参考|只读)\s*[】\]）)]/g, '')
  .replace(/[＊*]/g, '')
  .replace(/[\s\u3000]/g, '')
  .trim()

/** 列名 / 表头 / DB 字段名 -> 列定义，便于导入时容忍列顺序调整 */
const EXCEL_COL_BY_NAME = new Map()
for (const c of EXCEL_COLUMNS) {
  EXCEL_COL_BY_NAME.set(normalizeExcelHeader(c.name), c)
  EXCEL_COL_BY_NAME.set(normalizeExcelHeader(c.label), c)
  if (c.db) EXCEL_COL_BY_NAME.set(c.db.toLowerCase(), c)
}

/** 解析日计划列表头：支持「日计划:YYYY-MM-DD」以及右表原样的「YYYY/M/D」 */
const parseDailyHeader = (h) => {
  const s = normalizeExcelHeader(h)
  const m = s.match(/^(?:日计划[:：])?(\d{4})[-/](\d{1,2})[-/](\d{1,2})$/)
  if (!m) return ''
  const y = Number(m[1]), mo = Number(m[2]), d = Number(m[3])
  const dt = new Date(y, mo - 1, d)
  if (dt.getFullYear() !== y || dt.getMonth() !== mo - 1 || dt.getDate() !== d) return ''
  return formatYMD(dt)
}

/** 单元格 -> 文本（Date 对象先转 YYYY-MM-DD） */
const excelCellText = (v) => {
  if (v === null || v === undefined) return ''
  if (v instanceof Date) return formatYMD(v)
  return String(v).trim()
}

/** 数值列解析：去掉千分位；整数列（项次/序号）按数值型校验 */
const parseExcelNumber = (v, label, { integer = false, min = 0 } = {}) => {
  const s = excelCellText(v).replace(/[,，\s]/g, '')
  if (s === '') return { ok: false, error: `${label}不能为空` }
  const n = Number(s)
  if (!Number.isFinite(n)) return { ok: false, error: `${label}必须是数字，收到「${s}」` }
  if (integer && !Number.isInteger(n)) return { ok: false, error: `${label}必须是整数（数值型项次/序号），收到「${s}」` }
  if (n < min) return { ok: false, error: `${label}不能小于 ${min}` }
  return { ok: true, value: n }
}

/** 日期列解析：兼容 Excel 日期序列号、YYYY-MM-DD、YYYY/M/D、YYYYMMDD、带时间 */
const parseExcelDate = (v) => {
  const text = excelCellText(v)
  if (!text) return { ok: true, value: '' }
  if (v instanceof Date) return { ok: true, value: formatYMD(v) }
  let y, mo, d
  // Excel 1900 日期系统：序列号 1 = 1900-01-01（含 1900 闰年 bug），
  // 现代日期可用 1899-12-30 + N 天换算。只接受常见日期区间，避免把普通数字误判成日期。
  // 不用 XLSX.SSF：ESM 打包下该命名空间未必暴露 SSF，自己换算更稳。
  const numeric = typeof v === 'number' ? v : (/^\d{5}(\.\d+)?$/.test(text) ? Number(text) : NaN)
  if (Number.isFinite(numeric) && numeric >= 20000 && numeric <= 80000) {
    const serialDate = new Date(Date.UTC(1899, 11, 30) + Math.floor(numeric) * 86400000)
    y = serialDate.getUTCFullYear()
    mo = serialDate.getUTCMonth() + 1
    d = serialDate.getUTCDate()
  }
  if (!y) {
    const s = text.replace(/[年月.\/]/g, '-').replace(/日/g, '').replace(/\s+.*$/, '')
    let m = s.match(/^(\d{4})-(\d{1,2})-(\d{1,2})$/)
    if (!m) {
      const compact = s.replace(/-/g, '')
      if (/^\d{8}$/.test(compact)) m = [null, compact.slice(0, 4), compact.slice(4, 6), compact.slice(6, 8)]
    }
    if (m) { y = Number(m[1]); mo = Number(m[2]); d = Number(m[3]) }
  }
  if (!y) return { ok: false, value: '' }
  const dt = new Date(y, mo - 1, d)
  if (!Number.isFinite(mo) || !Number.isFinite(d) ||
      dt.getFullYear() !== y || dt.getMonth() !== mo - 1 || dt.getDate() !== d) {
    return { ok: false, value: '' }
  }
  return { ok: true, value: formatYMD(dt) }
}

const escapeHtml = (s) => String(s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c])

/** 导入校验错误：弹框一次列全，避免逐条 ElMessage 刷屏 */
const showImportErrors = (errors) => {
  const html = errors.slice(0, 20).map(escapeHtml).join('<br/>') +
    (errors.length > 20 ? `<br/>……共 ${errors.length} 项` : '')
  ElMessageBox.alert(html, `导入校验未通过（${errors.length} 项）`, {
    dangerouslyUseHTMLString: true, confirmButtonText: '知道了', type: 'warning'
  }).catch(() => {})
}

/** 导出用的日计划日期列（并集：界面日期列 + 行上已有日计划） */
const collectExcelDailyDates = () => {
  const set = new Set(dateColumns.value)
  for (const r of scheduledList.value) {
    for (const d of Object.keys(r.dailyPlan || {})) {
      if (/^\d{4}-\d{2}-\d{2}$/.test(d) && Number(r.dailyPlan[d]) > 0) set.add(d)
    }
  }
  return [...set].sort()
}

/** 组装导出工作簿：数据模板页 + 填写说明页 + 待排工单参考页 */
const buildExcelWorkbook = () => {
  const dates = collectExcelDailyDates()
  const headers = [...EXCEL_COLUMNS.map(c => c.label), ...dates.map(d => `${DAILY_PREFIX}${d}(选填)`)]
  const aoa = [headers]
  for (const r of scheduledList.value) {
    const line = EXCEL_COLUMNS.map(c => c.value(r))
    for (const d of dates) {
      const q = Number(r.dailyPlan?.[d])
      line.push(Number.isFinite(q) && q > 0 ? q : 0)
    }
    aoa.push(line)
  }
  const ws = XLSX.utils.aoa_to_sheet(aoa)
  ws['!cols'] = headers.map(h => ({ wch: Math.max(10, Math.min(28, String(h).length * 2 + 2)) }))

  const guideRows = [
    ['列名', '是否落库', '是否必填', '数据库字段', '填写说明'],
    ...EXCEL_COLUMNS.map(c => [c.label, c.db ? '是' : '否', c.required ? '必填' : '否', c.db || '-', c.note]),
    [`${DAILY_PREFIX}YYYY-MM-DD(选填)`, '是（排产子表）', '否', 'SFAJUC003 / SFAJUC007', '每天一列填当天排产数量；各日合计不得超过该行生产数量；可按此格式自行新增日期列'],
    [],
    ['填写规则', ''],
    ['1', '表头带 * 的列为「落库必填」，不能留空；请勿修改列名，列顺序可调整，可选列可删除。'],
    ['2', `从第 2 行开始填写数据；请在「${EXCEL_SHEET}」页填写，其它页导入时不会读取。`],
    ['3', '日期统一 YYYY-MM-DD（如 2026-11-13）；数值列只能是数字，项次/订单序号等 seq 列必须填整数。'],
    ['4', '同一账套 + 据点 + 成本中心 + 开工日期内，项次不能重复；账套/据点/工单号/品号四列组合不能重复。'],
    ['5', '工单号、品号须为 ERP 已存在工单；保存按 账套+据点+工单号+品号 做新增或更新。'],
    ['6', '审核码 Y 的行为只读，保存时会跳过；新增行留空默认未审核 N。'],
    ['7', '齐套数 / 是否齐套 / 品名等参考列只读，导入不会覆盖系统计算值。'],
    ['8', '导入只覆盖当前页面的排程表，不会删除数据库中未出现在模板里的行；如需删除请用「<」移回后保存。'],
    ['9', '导入完成后可点「立即保存」落库，也可核对后点页面「保存」按钮；日计划数量随保存写入 sfajuc_t。']
  ]
  const gws = XLSX.utils.aoa_to_sheet(guideRows)
  gws['!cols'] = [{ wch: 26 }, { wch: 16 }, { wch: 12 }, { wch: 24 }, { wch: 90 }]

  const pendingAoa = [
    [`本页仅为「未排工单」参考数据，导入时不会读取；如需排程请复制到「${EXCEL_SHEET}」页填写`],
    ['工单号', '品号', '生产数量', '来源单号', '订单序号', '预计开工', '预计完工', '站点/成本中心编码', 'UPPH值'],
    ...pendingList.value.map(r => [
      r.workOrderNo ?? '', r.itemNo ?? '', r.orderNo ?? '', r.sourceOrderNo ?? '', r.seq ?? '',
      toDate(r.estimatedStartDate), toDate(r.estimatedEndDate), r.costCenterCode ?? '', r.upph ?? ''
    ])
  ]
  const pws = XLSX.utils.aoa_to_sheet(pendingAoa)
  pws['!cols'] = [{ wch: 18 }, { wch: 16 }, { wch: 12 }, { wch: 18 }, { wch: 12 }, { wch: 14 }, { wch: 14 }, { wch: 20 }, { wch: 12 }]

  const wb = XLSX.utils.book_new()
  XLSX.utils.book_append_sheet(wb, ws, EXCEL_SHEET)
  XLSX.utils.book_append_sheet(wb, gws, EXCEL_GUIDE_SHEET)
  XLSX.utils.book_append_sheet(wb, pws, EXCEL_PENDING_SHEET)
  return wb
}

/** 解析并校验导入工作表：返回 { ok, rows } 或 { ok:false, errors } */
const parseExcelSheet = (XLSX, ws) => {
  if (!ws) return { ok: false, errors: [`未找到「${EXCEL_SHEET}」工作表，请使用「Excel导出」生成的模板`] }
  const aoa = XLSX.utils.sheet_to_json(ws, { header: 1, defval: '', raw: true })
  if (!aoa.length) return { ok: false, errors: ['模板为空，请先导出模板并填写数据'] }

  // 表头 -> 列定义 / 日计划日期；支持列顺序调整与按 DB 字段名命名
  const headers = aoa[0].map(v => String(v ?? '').trim())
  const cellTargets = []
  for (let i = 0; i < headers.length; i++) {
    if (!headers[i]) continue
    const daily = parseDailyHeader(headers[i])
    if (daily) { cellTargets[i] = { daily }; continue }
    const norm = normalizeExcelHeader(headers[i])
    const col = EXCEL_COL_BY_NAME.get(norm) || EXCEL_COL_BY_NAME.get(norm.toLowerCase())
    if (col) cellTargets[i] = { col }
  }
  const found = new Set(cellTargets.filter(Boolean).map(t => t.col?.key).filter(Boolean))
  const missing = EXCEL_COLUMNS.filter(c => c.required && !found.has(c.key)).map(c => c.label)
  if (missing.length) {
    return { ok: false, errors: [`缺少必填列：${missing.join('、')}。请使用「Excel导出」生成的模板，且不要修改或删除必填列名`] }
  }

  const dataRows = []
  for (let i = 1; i < aoa.length; i++) {
    if (aoa[i].some(c => c !== '' && c !== null && c !== undefined)) dataRows.push({ cells: aoa[i], no: i + 1 })
    if (dataRows.length > EXCEL_MAX_ROWS) break
  }
  if (!dataRows.length) return { ok: false, errors: ['模板只有表头，没有数据行；请从第 2 行开始填写'] }
  if (dataRows.length > EXCEL_MAX_ROWS) {
    return { ok: false, errors: [`单次最多导入 ${EXCEL_MAX_ROWS} 行，请拆分后分批导入`] }
  }

  const errors = []
  const rows = []
  const seenKeys = new Set()
  for (const { cells, no } of dataRows) {
    const raw = {}
    const dailyPlan = {}
    for (let i = 0; i < cells.length; i++) {
      const t = cellTargets[i]
      if (!t) continue
      if (t.daily) {
        if (excelCellText(cells[i]) === '') continue
        const q = parseExcelNumber(cells[i], `日计划 ${t.daily}`, { min: 0 })
        if (!q.ok) { errors.push(`第${no}行：${q.error}`); continue }
        if (q.value > 0) dailyPlan[t.daily] = q.value
      } else {
        raw[t.col.key] = cells[i]
      }
    }
    const row = buildImportedRow(raw, dailyPlan, no, errors)
    if (!row) { if (errors.length >= 20) break; continue }
    // 账套/据点必须与页面单头一致：查询、删除都固定按单头 sfahucent/sfahucsite 过滤，
    // 模板里填错（常见：Excel 拖拽下拉把 60 递增成 61/62/...）会导致行落库后永远查不到
    const entOk = String(row.sfahucent ?? '').trim() === String(form.enterpriseCode || '60').trim()
    const siteOk = String(row.sfahucsite ?? '').trim() === String(form.site || 'NBYL').trim()
    if (!entOk || !siteOk) {
      errors.push(`第${no}行：账套/营运据点（${row.sfahucent ?? '空'}/${row.sfahucsite ?? '空'}）必须与页面的 ${form.enterpriseCode || '60'}/${form.site || 'NBYL'} 一致，请修正模板后重新导入`)
      if (errors.length >= 20) break
      continue
    }
    const key = `${row.sfahucent}|${row.sfahucsite}|${row.workOrderNo}|${row.itemNo}`
    if (seenKeys.has(key)) {
      errors.push(`第${no}行：账套/据点/工单号/品号与前面重复（${row.workOrderNo} / ${row.itemNo}），保存按主键 upsert 会相互覆盖`)
    } else {
      seenKeys.add(key)
      rows.push(row)
    }
    if (errors.length >= 20) break
  }
  return errors.length ? { ok: false, errors } : { ok: true, rows }
}

/** 单行校验 + 转成右表行对象；错误追加到 errors，失败返回 null */
const buildImportedRow = (raw, dailyPlan, no, errors) => {
  const before = errors.length
  const row = {}
  for (const c of EXCEL_COLUMNS) {
    if (c.importable === false) continue
    const v = raw[c.key]
    const text = excelCellText(v)
    if (c.required && text === '') {
      errors.push(`第${no}行：必填列「${c.label}」为空`)
      continue
    }
    if (c.kind === 'date') {
      const dt = parseExcelDate(v)
      if (text !== '' && !dt.ok) {
        errors.push(`第${no}行：${c.name} 日期格式应为 YYYY-MM-DD，收到「${text}」`)
        continue
      }
      row[c.key] = dt.value
    } else if (c.kind === 'int' || c.kind === 'number') {
      if (text === '') { row[c.key] = 0; continue }
      const n = parseExcelNumber(v, c.name, { integer: c.kind === 'int', min: c.min ?? 0 })
      if (!n.ok) { errors.push(`第${no}行：${n.error}`); continue }
      row[c.key] = c.kind === 'int' ? String(n.value) : n.value
    } else if (c.kind === 'status') {
      const s = text.toUpperCase()
      if (s && s !== 'Y' && s !== 'N') {
        errors.push(`第${no}行：审核码只能是 Y / N / 空，收到「${text}」`)
        continue
      }
      row[c.key] = s
    } else {
      row[c.key] = text
    }
  }
  if (errors.length > before) return null

  // 参考列仅回填界面展示，绝不参与落库；齐套数/是否齐套跳过（系统自动回写，sfahuc018 预留不使用）
  for (const c of EXCEL_COLUMNS) {
    if (c.importable !== false || c.key === 'sfahuc017' || c.key === 'sfahuc019' || c.key === 'dailyOutput') continue
    const v = raw[c.key]
    if (v === undefined || excelCellText(v) === '') continue
    row[c.key] = c.name === '出货日期' ? (parseExcelDate(v).value || '') : excelCellText(v)
  }

  row.dailyOutput = (Number(row.headcount) || 0) * (Number(row.workHours) || 0) * (Number(row.upph) || 0)
  row.costCenter = getCostCenterName(row.costCenterCode) || row.costCenter || ''
  row.dailyPlan = dailyPlan
  row._isSaved = false
  refreshDailyStatus(row)

  if (row.estimatedStartDate > row.estimatedEndDate) {
    errors.push(`第${no}行：预计开工 ${row.estimatedStartDate} 晚于预计完工 ${row.estimatedEndDate}`)
  }
  const total = getDailyTotal(row)
  if (total > (Number(row.orderNo) || 0)) {
    errors.push(`第${no}行：日计划合计 ${total} 超过生产数量 ${row.orderNo}`)
  }
  return errors.length > before ? null : row
}

/** 用导入结果覆盖右表（不删除数据库中未出现在模板里的行） */
const applyImportedRows = async (rows) => {
  const savedKeys = new Set(scheduledList.value.filter(r => r._isSaved).map(r =>
    `${r.sfahucent || form.enterpriseCode || '60'}|${r.sfahucsite || form.site || ''}|${r.workOrderNo}|${r.itemNo}`))
  for (const r of rows) {
    const key = `${r.sfahucent}|${r.sfahucsite}|${r.workOrderNo}|${r.itemNo}`
    r._isSaved = savedKeys.has(key) || r.sfahucstus === 'Y'
  }
  scheduledList.value = rows
  // 成本中心名称按站点补齐后再算签名，避免导入后保存出现「无修改」误判
  await ensureDeptMap()
  for (const r of rows) syncCostCenterName(r)
  assignMissingSfahucSeq(rows)
  warnDuplicateSfahucSeq()
  // 清空变更签名：保证导入后点「保存」一定会把数据提交到后端
  originalSignature.value = ''
  rightVisible.value = true
  rightSelected.value = []
  rightTable.value?.clearSelection()
  relayoutTables()
  ensureItemNames(scheduledList.value).catch(e => console.warn('补查品名规格失败:', e?.message || e))
  if (deletedRows.value.length) {
    ElMessage.info(`尚有 ${deletedRows.value.length} 条待删除登记，保存时会一并提交`)
  }
}

/** 导入完成后询问是否立即落库 */
const confirmImportSave = async (count) => {
  ElMessage.success(`导入成功，共 ${count} 条，已覆盖当前排程表`)
  if (!canFunc(MODULE.SHOP_SCHEDULE, FUNC.SAVE)) return
  let immediate = false
  try {
    await ElMessageBox.confirm(
      `已导入 ${count} 条排程数据，是否立即保存到数据库？也可以核对后再点页面「保存」按钮。`,
      '导入完成',
      { confirmButtonText: '立即保存', cancelButtonText: '稍后保存', type: 'success', closeOnClickModal: false }
    )
    immediate = true
  } catch (e) {
    ElMessage.info('已导入到排程表，请核对后点击「保存」落库')
  }
  if (immediate) await handleSave()
}

/** 按需加载 SheetJS：不导出/导入时不会打包进首屏 */
let xlsxMod = null
const loadXLSX = async () => {
  if (!xlsxMod) xlsxMod = await import('xlsx')
  return xlsxMod
}

const excelBusy = ref(false)
const importFileRef = ref(null)
let importReader = null
let XLSX = null

const handleExportExcel = async () => {
  if (excelBusy.value) return
  excelBusy.value = true
  try {
    XLSX = await loadXLSX()
    XLSX.writeFile(buildExcelWorkbook(), `车间计划排程_导出模板_${formatYMD(new Date()).replace(/-/g, '')}.xlsx`)
    ElMessage.success(scheduledList.value.length
      ? `已导出 ${scheduledList.value.length} 条排程数据（可直接在此模板上修改后导入）`
      : '已导出空白模板（含填写说明，填好后用「Excel导入」载入）')
  } catch (e) {
    console.error('[Excel导出]', e)
    ElMessage.error('导出失败：' + (e?.message || e))
  } finally {
    excelBusy.value = false
  }
}

const handleImportExcel = () => {
  if (excelBusy.value) return
  if (!canFunc(MODULE.SHOP_SCHEDULE, FUNC.SAVE)) {
    ElMessage.warning('当前账号无「保存」权限，不能导入落库数据')
    return
  }
  importFileRef.value?.click()
}

const handleImportFileChange = (e) => {
  const file = e.target.files?.[0]
  e.target.value = ''   // 立即复位，允许重复选择同一个文件
  if (!file || excelBusy.value) return
  if (file.size > EXCEL_MAX_SIZE) {
    ElMessage.error('Excel 文件超过 10MB，请拆分后分批导入')
    return
  }
  excelBusy.value = true
  const reader = new FileReader()
  importReader = reader
  reader.onerror = () => {
    excelBusy.value = false
    importReader = null
    ElMessage.error('读取 Excel 文件失败')
  }
  reader.onload = async (evt) => {
    try {
      XLSX = await loadXLSX()
      const wb = XLSX.read(new Uint8Array(evt.target.result), { type: 'array' })
      const parsed = parseExcelSheet(XLSX, wb.Sheets[EXCEL_SHEET] || wb.Sheets[wb.SheetNames[0]])
      if (!parsed.ok) { showImportErrors(parsed.errors); return }
      await applyImportedRows(parsed.rows)
      await confirmImportSave(parsed.rows.length)
    } catch (err) {
      console.error('[Excel导入]', err)
      ElMessage.error('解析 Excel 失败：' + (err?.message || err))
    } finally {
      excelBusy.value = false
      importReader = null
    }
  }
  reader.readAsArrayBuffer(file)
}

onUnmounted(() => {
  if (importReader) {
    try { importReader.abort() } catch (e) { /* 已结束 */ }
    importReader = null
  }
  excelBusy.value = false
})

/** 排程表列定义（数据驱动，支持拖动排序 / 排序 / 显隐 / 冻结 / 列宽，按用户持久化） */
const rightColumnDefs = () => [
  { key: 'sfahucstus', label: '审核', width: 55, align: 'center' },
  { key: 'sfahucseq', label: '项次', width: 58, cellClass: 'plan-cell', numeric: true, tpl: 'seq' },
  { key: 'sourceOrderNo', label: '来源单号', width: 130 },
  { key: 'seq', label: '序号', width: 42 },
  { key: 'customerShortName', label: '客户简称', width: 75, overflow: true },
  { key: 'salesPerson', label: '业务员', width: 80 },
  { key: 'shipDate', label: '出货日期', width: 110, formatter: formatDate },
  { key: 'workOrderNo', label: '工单号', width: 130 },
  { key: 'workOrderStatus', label: '工单结案', width: 80 },
  { key: 'itemNo', label: '品号', width: 104 },
  { key: 'itemName', label: '品名', minWidth: 140, overflow: true },
  { key: 'itemSpec', label: '规格', minWidth: 110, overflow: true },
  { key: 'costCenterCode', label: '站点', width: 65 },
  { key: 'costCenter', label: '成本中心', minWidth: 113 },
  { key: 'productionLine', label: '产线', width: 156, tpl: 'line' },
  { key: 'orderNo', label: '生产数量', width: 65, align: 'right', numeric: true },
  { key: 'sfahuc017', label: '齐套数', width: 80, align: 'right', numeric: true, overflow: true },
  { key: 'sfahuc019', label: '是否齐套', width: 70, align: 'center' },
  { key: 'sfahuc020', label: '采购件齐套数', width: 100, align: 'right', numeric: true, overflow: true },
  { key: 'sfahuc021', label: '采购件是否齐套', width: 110, align: 'center' },
  { key: 'issuedQty', label: '已发料套数', width: 70, align: 'right', numeric: true },
  { key: 'stockInQty', label: '入库量', width: 70, align: 'right', numeric: true },
  { key: 'balanceQty', label: '余量', width: 70, align: 'right', numeric: true },
  { key: 'upph', label: 'UPPH值', width: 70, cellClass: 'plan-cell', numeric: true, tpl: 'upph' },
  { key: 'headcount', label: '人数', width: 64, cellClass: 'plan-cell', numeric: true, tpl: 'headcount' },
  { key: 'workHours', label: '工作时长', width: 80, cellClass: 'plan-cell', numeric: true, tpl: 'workHours' },
  { key: 'dailyOutput', label: '日产量', width: 80, cellClass: 'plan-cell', numeric: true, tpl: 'dailyOutput' },
  { key: 'scheduleQty', label: '排程数量', width: 50, align: 'right', numeric: true },
  { key: 'estimatedStartDate', label: '预计开工', minWidth: 160, tpl: 'startDate' },
  { key: 'estimatedEndDate', label: '预计完工', minWidth: 160, tpl: 'endDate' },
  { key: 'sfahuc022', label: '需求日期', minWidth: 110, formatter: formatDate }
]

const {
  cols: rightCols,
  visibleCols: visibleRightCols,
  sortState: rightSortState,
  menu: rightColMenu,
  colVisibility: rightColVisibility,
  colFixed: rightColFixed,
  openMenu: openRightColMenu,
  closeMenu: closeRightColMenu,
  applyVisible: applyRightColVisible,
  setAllVisible: setAllRightColVisible,
  toggleFixed: toggleRightColFixed,
  setFixedSide: setRightColFixedSide,
  onHeaderResize: onRightHeaderResize,
  setSort: setRightSort,
  applySort: applyRightSort,
  resetColumns: resetRightColumns
} = useTableColumns({
  tableRef: rightTable,
  prefix: 'mps_shop_right',
  defaultCols: rightColumnDefs
})

/** 排程表列头筛选（客户端）：三角菜单内用多选下拉选择该列值，兼容单选/多选 */
const {
  filters: rightFilters,
  hasFilterVal: hasRightFilterVal,
  filteredRows: filteredScheduledList,
  filterCount: rightFilterCount,
  distinctValues: distinctRightValues,
  setAllValues: setAllRightValues,
  clearFilter: clearRightFilter,
  clearAllFilters: clearAllRightFilters
} = useColumnFilters(scheduledList, rightCols)

/** 排程表按列头排序状态展示（不改动原数组顺序） */
const sortedScheduledList = computed(() => applyRightSort(filteredScheduledList.value))

/** 嵌入模式对外接口：单头条件由宿主页面统一传入，只刷新右表 */
defineExpose({
  queryRight: async (cond = {}) => {
    Object.assign(form, cond)
    form.queryTarget = 'right'   // 嵌入后没有左表，只查已排程右表
    await loadPendingOrders()
  },
  save: () => handleSave(),
  audit: () => handleAudit(),
  cancelAudit: () => handleCancelAudit(),
  /** 当前排程表的全部工单号（去重去空），供宿主页面带出右表物料 */
  getWorkOrderNos: () => [...new Set(scheduledList.value.map(r => String(r.workOrderNo || '').trim()).filter(Boolean))],
  /** 当前排程表的三键（工单号+订单号+订单序号，去重去空）：
   *  宿主页面点右表「查询」时默认以此范围为来源，键值与 sfakuc_t 的 sfakuc010/004/005 对应。 */
  getLeftKeys: () => {
    const seen = new Set()
    const out = []
    for (const r of scheduledList.value) {
      const wo = String(r.workOrderNo ?? '').trim()
      const ord = String(r.sourceOrderNo ?? '').trim()
      const seq = String(r.seq ?? '').trim()
      if (!wo || !ord || !seq) continue
      const k = `${wo}||${ord}||${seq}`
      if (seen.has(k)) continue
      seen.add(k)
      out.push({ workOrderNo: wo, orderNo: ord, orderSeq: seq })
    }
    return out
  },
  /** 勾选的排程行（供宿主页面「>」按工单展开 sfba_t 下阶物料） */
  getSelectedRows: () => rightSelected.value.slice(),
  /** 清除点选行浅蓝高亮（宿主恢复右表全量展示时调用） */
  clearRowSelection: () => clearRowSelection()
})
</script>

<style scoped>
.schedule-page {
  height: 100%;
  padding: 16px 0 16px 16px;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  background: #f5f7fa;
  font-size: 10px;
}

/* 嵌入到「物料计划排程」：只保留右表，去掉页面内边距 */
.schedule-page.embedded-mode {
  padding: 0;
  background: #fff;
}

/* 全局字号 10 号：表格、表头、输入框、按钮、表单标签 */
.schedule-page,
.schedule-page :deep(.el-table),
.schedule-page :deep(.el-table .el-table__cell),
.schedule-page :deep(.el-table th.el-table__cell),
.schedule-page :deep(.el-form-item__label),
.schedule-page :deep(.el-input__inner),
.schedule-page :deep(.el-input__wrapper),
.schedule-page :deep(.el-textarea__inner),
.schedule-page :deep(.el-select__selected-item),
.schedule-page :deep(.el-select .el-input__inner),
.schedule-page :deep(.el-date-editor),
.schedule-page :deep(.el-button) {
  font-size: 10px;
}

/* 表头居中 */
.schedule-page :deep(.el-table) {
  border-color: #ebeef5;
}
.schedule-page :deep(.el-table th.el-table__cell),
.schedule-page :deep(.el-table td.el-table__cell) {
  border-color: #ebeef5;
}

.schedule-page :deep(.el-table th.el-table__cell) {
  text-align: center;
  background: #1e90ff !important;
  color: #fff;
}

/* 表头与勾选框居中 */
.schedule-page :deep(.el-table th.el-table__cell .cell) {
  display: flex;
  align-items: center;
  justify-content: center;
}
.schedule-page :deep(.el-table .el-table-column--selection .cell) {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0;
}
.schedule-page :deep(.el-table .el-table__header-wrapper .el-table-column--selection .cell) {
  padding: 0;
}
.schedule-page :deep(.el-table .el-checkbox) {
  margin-right: 0;
}
.schedule-page :deep(.el-table .el-table-column--selection .el-checkbox__input) {
  display: flex;
  align-items: center;
  justify-content: center;
}

/* 表头 hover 也保持蓝色 */
.schedule-page :deep(.el-table th.el-table__cell:hover) {
  background: #1e90ff !important;
}

.basic-card {
  margin-bottom: 8px;
  flex-shrink: 0;
  height: 130px;
}



/* 去掉 header 后，压缩卡片内边距让表单整体上移 */
.basic-card :deep(.el-card__body) {
  padding: 12px 16px;
}

.basic-form {
  margin-right:-10px ;
}

/* 单头各字段行间距 3px */
.basic-form .el-form-item {
  margin-bottom: 3px;
}

/* 状态码多选：宽度随已选文字自动调整，不固定 */
.status-select {
  width: auto !important;
  min-width: 96px;
}

/* 表头所有输入控件统一高度 24px */
.basic-form .el-input__wrapper,
.basic-form .el-select__wrapper,
.basic-form .el-select-v2__wrapper {
  min-height: 24px;
  height: 24px;
}
.basic-form .el-date-editor {
  --el-date-editor-width: auto;
  height: 24px;
}
.basic-form .el-button {
  height: 24px;
}

/* 日期范围起止之间的分隔符 */
.range-sep {
  margin: 0 4px;
  color: #909399;
}

/* 第一行字段之间不留空隙 */
.no-gutter-row {
  margin-left: -10 !important;
  margin-right: -10 !important;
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
  padding-right: 0px;
}
.no-gutter-row > .tight-col .el-input,
.no-gutter-row > .tight-col .el-select {
  width: auto;
}

/* 成本中心下拉：选项 + 名称标签 */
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

/* 成本中心下拉弹层字体 11px（el-select-v2 虚拟列表 + el-select 兼容） */
:deep(.el-select-v2__list),
:deep(.el-select-v2__item),
:deep(.el-select-v2__item-text),
:deep(.el-select-v2__list .el-virtual-list-item),
:deep(.el-select-dropdown__item) {
  font-size: 11px !important;
  line-height: 22px !important;
}
:deep(.el-select-v2__item) {
  height: 22px !important;
  line-height: 22px !important;
  padding: 0 8px !important;
}

/* 右侧动态日期列表头：日期 + 周几 两行 */
.date-col-header {
  display: flex;
  flex-direction: column;
  align-items: center;
  line-height: 1.3;
  padding: 2px 0;
}
.date-col-header .date-col-date {
  font-size: 10px;
}
.date-col-header .date-col-week {
  font-size: 9px;
  color: #909399;
  margin-top: 1px;
}
.schedule-page :deep(.el-table .el-table__cell .cell) {
  padding: 0 4px;
}

.dept-name-tag {
  flex: 0 1 auto;
  min-width: 0;
  max-width: 100%;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 13px;
  color: #409eff;
  background: #ecf5ff;
  padding: 2px 8px;
  border-radius: 3px;
  box-sizing: border-box;
}

.table-area {
  flex: 1;
  display: flex;
  overflow: hidden;
}

/* 折叠态侧栏窄条：26px 竖条，竖排文字 + 箭头，点击展开 */
.table-area .collapsed-strip {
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
  border-radius: 4px;
  color: #909399;
  transition: background-color 0.2s, color 0.2s;
}
.table-area .collapsed-strip:hover {
  background: #ecf5ff;
  color: #409eff;
}
.table-area .collapsed-strip .strip-text {
  writing-mode: vertical-rl;
  font-size: 12px;
  letter-spacing: 2px;
}

.left-panel {
  flex: 0 0 auto;
  min-width: 0;
  background: #fff;
  border: 1px solid #ebeef5;
  border-right: none;
  border-radius: 4px 0 0 4px;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

/* 表格容器：占满分页条以外的全部高度（height="100%" 依赖此定高父级） */
.left-panel .table-flex,
.right-panel .table-flex {
  flex: 1;
  min-height: 0;
}

/* 分页条：固定在面板底部 */
.table-pager {
  flex: 0 0 auto;
  padding: 4px 8px;
  border-top: 1px solid #ebeef5;
  background: #fff;
  display: flex;
  justify-content: flex-end;
}

.table-resizer {
  flex: 0 0 6px;
  cursor: col-resize;
  background: transparent;
  transition: background-color 0.2s;
}
.table-resizer:hover,
.table-resizer:active {
  background: #409eff;
}

/* 已审核（只读）行置灰标识 */
.schedule-page :deep(.el-table .locked-row) {
  background-color: #f5f7fa;
}
.schedule-page :deep(.el-table .locked-row:hover > td.el-table__cell) {
  background-color: #ebeef5;
}

/* 嵌入「物料计划排程」的左表：点选行浅蓝背景（与右表工单高亮同色，覆盖置灰/hover） */
.schedule-page :deep(.el-table .shop-selected-row > td.el-table__cell),
.schedule-page :deep(.el-table .shop-selected-row:hover > td.el-table__cell) {
  background-color: #cfe3ff !important;
}

/* 2026-11-28 左表行状态背景（用户给的色卡实测值）：
   - 浅蓝绿 #CCE8CF：sfahuc024 为空，新增/从未计算记录；
   - 浅黄   #F5E0BD：sfahuc024 < sfahucmoddt，自动计算过后又被修改。
   同时写 hover 同色：Element Plus 默认 hover 会改 td 背景，不覆盖会一悬停就「掉色」。
   点选行的规则带 !important，点选高亮仍优先于这两种状态色。 */
.schedule-page :deep(.el-table .shop-row-new > td.el-table__cell),
.schedule-page :deep(.el-table .shop-row-new:hover > td.el-table__cell) {
  background-color: #cce8cf;
}
.schedule-page :deep(.el-table .shop-row-modified > td.el-table__cell),
.schedule-page :deep(.el-table .shop-row-modified:hover > td.el-table__cell) {
  background-color: #f5e0bd;
}

.right-panel {
  flex: 1;
  min-width: 0;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 0 4px 4px 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

/* 表单操作按钮：与营运据点同一行并居中 */
.form-actions-col {
  flex: 1 1 auto;
}

.form-actions-col .el-form-item__content {
  display: flex;
  justify-content: center;
}

.form-actions {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  flex-wrap: wrap;
  row-gap: 4px;
}

.form-actions .el-button {
  min-width: 64px;
}

/* 必填项粉色背景 */
.required-field :deep(.el-input__wrapper) {
  background-color: #ffc0cb;
  box-shadow: 0 0 0 1px #ff69b4 inset;
}

/* 日期列可编辑输入框：铺满单元格，四周无空隙 */
/* 1) 整个外层 cell 与 .cell 容器内边距归零，避免上下左右留白；
      .cell 用纵向 flex，让输入框 flex:1 撑满整格高度 */
.schedule-page :deep(.el-table td.el-table__cell .cell:has(.daily-input.center-input)) {
  padding: 0 !important;
  display: flex;
  flex-direction: column;
}
.schedule-page :deep(.el-table td.el-table__cell:has(.daily-input.center-input)) {
  padding: 0 !important;
}

/* 2) el-input-number 自身撑满 cell（宽度 + 高度） */
.daily-input {
  width: 100% !important;
  flex: 1;
  display: block;
  background-color: #a8d8ff !important;
}
/* 3) input-number 内嵌的 el-input / wrapper 全部去掉内边距、阴影、圆角，并纵向撑满 */
.daily-input :deep(.el-input-number),
.daily-input :deep(.el-input),
.daily-input :deep(.el-input__wrapper) {
  width: 100%;
  height: 100%;
  padding: 0;
  border-radius: 0;
  box-shadow: none !important;
  background-color: #a8d8ff !important;
}
/* 4) 日期列输入框背景设为浅蓝色（铺满根 + 内部各层） */
.daily-input :deep(.el-input__inner) {
  height: 100%;
  background-color: #a8d8ff !important;
}
.daily-input :deep(.el-input__wrapper.is-focus),
.daily-input :deep(.el-input__wrapper:hover) {
  box-shadow: none !important;
}
.daily-input :deep(.el-input-number__decrease),
.daily-input :deep(.el-input-number__increase) {
  display: none;
}
.daily-input :deep(.el-input__inner) {
  text-align: center;
  padding: 0 !important;
  border: 0 !important;
  background-color: #a8d8ff !important;
}

/* 人数 / 工作时长 / UPPH值 / 日产量：铺满单元格、四周无空隙（处理方式同日期列） */
.schedule-page :deep(.el-table td.el-table__cell.plan-cell),
.schedule-page :deep(.el-table td.el-table__cell.plan-cell .cell) {
  padding: 0 !important;
}
.plan-input {
  width: 100% !important;
  display: block;
}
.plan-input :deep(.el-input__wrapper) {
  padding: 0;
  border-radius: 0;
  box-shadow: none !important;
}
.plan-input :deep(.el-input__inner) {
  text-align: center;
}

/* 保存 JSON 文本框：临时缩效隐藏（需要时删除 json-mini 类及相关样式即可恢复） */
.json-mini :deep(.el-textarea__inner) {
  height: 5px !important;
  min-height: 5px !important;
  resize: none;
}

/* 日计划数量校验：合计 vs 生产数量 — 颜色提示 */
/* 红色：超量；绿色：等于；黑色：不足 */
.daily-status-over :deep(.el-input__inner) { color: #f56c6c !important; font-weight: 600; }
.daily-status-equal :deep(.el-input__inner) { color: #67c23a !important; font-weight: 600; }
.daily-status-less :deep(.el-input__inner) { color: #303133 !important; }
.daily-status-none :deep(.el-input__inner) { color: #303133 !important; }

/* 产线选择框：去掉 .el-input__wrapper 左右内边距，使选中文本撑满 */
.schedule-page :deep(.el-table td.el-table__cell .line-select .el-input__wrapper) {
  padding: 0 2px;
}
.schedule-page :deep(.el-table td.el-table__cell .line-select .el-input__inner) {
  padding: 0;
  text-align: center;
}
.schedule-page :deep(.el-table td.el-table__cell .line-select .el-select__suffix) {
  right: 0;
}
/* 产线为必填项：未选值时背景浅红标识（EP 2.5+ el-select 背景在 .el-select__wrapper） */
.schedule-page :deep(.el-table td.el-table__cell .line-select.line-required .el-select__wrapper) {
  background-color: #fde2e2;
}
.schedule-page :deep(.el-table td.el-table__cell .line-select.line-required .el-select__wrapper.is-focused),
.schedule-page :deep(.el-table td.el-table__cell .line-select.line-required .el-select__wrapper:hover) {
  background-color: #f9c6c6;
}
.daily-input :deep(.el-input__inner) {
  text-align: center;
  padding: 0;
}

/* 动态日期列内容整体居中 */
.schedule-page :deep(.el-table .daily-input.center-input) {
  width: 100%;
  display: block;
}
.schedule-page :deep(.el-table .daily-input.center-input .el-input__wrapper) {
  justify-content: center;
}

/* 左右两表行高一致：固定行高 + 文本单行省略 */
.schedule-page :deep(.el-table td.el-table__cell) {
  height: 40px;
  padding: 0 8px;
}
.schedule-page :deep(.el-table td.el-table__cell .cell) {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* 右键菜单（左右两表通用） */
.ctx-menu {
  position: fixed;
  z-index: 3000;
  min-width: 170px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 4px;
  box-shadow: 0 2px 12px 0 rgba(0, 0, 0, 0.12);
  padding: 5px 0;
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
/* 列头：列名 + 排序箭头（右键弹出列显隐/冻结菜单） */
.col-th {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  line-height: 1;
  max-width: 100%;
}
.col-th-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
/* 2026-12-01 与物料请购追踪主表一致的单三角表头：三角右下角、白色、点开排序+值勾选 */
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
  color: #fff;
  font-size: 10px;
  line-height: 1;
  text-shadow: 0 0 1px rgba(0, 0, 0, 0.35);
}
.hdr-auto:hover,
.hdr-auto.is-active { color: #fff; font-weight: 700; }
.hdr-auto-body { display: flex; flex-direction: column; gap: 6px; }
.hdr-auto-actions { display: flex; align-items: center; justify-content: space-between; }
.hdr-auto-sep { height: 1px; background: #ebeef5; margin: 2px 0; }
.hdr-auto-sub { font-size: 12px; color: #606266; }
.hdr-auto-checks { display: flex; flex-direction: column; gap: 2px; max-height: 220px; overflow-y: auto; padding: 4px 2px; }
.hdr-auto-checks .el-checkbox { height: 22px; margin-right: 0; }
.hdr-auto-foot { display: flex; justify-content: flex-end; border-top: 1px solid #ebeef5; padding-top: 6px; }
.col-filter {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
  cursor: pointer;
  color: rgba(255, 255, 255, 0.65);
}
.col-filter:hover,
.col-filter.is-active {
  color: #ffd04b;
}
.col-sort {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
  cursor: pointer;
  color: rgba(255, 255, 255, 0.7);
  font-size: 12px;
  line-height: 1;
  user-select: none;
  transition: color 0.15s;
}
.col-sort:hover {
  color: #fff;
}
.col-sort.is-active {
  color: #fff;
}
.col-sort.is-asc,
.col-sort.is-desc {
  color: #fff;
  font-weight: 700;
}
/* 单身：所有列数据居中 */
.schedule-page :deep(.center-body-table td.el-table__cell .cell) {
  text-align: center;
}
.schedule-page :deep(.center-body-table td.el-table__cell .el-input__inner),
.schedule-page :deep(.center-body-table td.el-table__cell .el-select__selected-item),
.schedule-page :deep(.center-body-table td.el-table__cell .el-select__placeholder) {
  text-align: center;
}
</style>
