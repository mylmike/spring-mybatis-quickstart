<template>
  <div class="cld-page">
    <div class="toolbar">
      <el-input
        v-model="keyword"
        size="small"
        clearable
        style="width: 220px"
        placeholder="成本中心编码 / 名称 / 补货策略"
        @keyup.enter="loadRows"
      />
      <el-button size="small" icon="Search" :loading="loading" @click="loadRows">查询</el-button>
      <el-button size="small" type="primary" icon="Plus" @click="openAdd">新增</el-button>
      <el-button
        v-if="cldHdr.filterCount.value"
        size="small"
        type="warning"
        plain
        @click="cldHdr.clearAllFilters(); Object.keys(hdrValueSearch).forEach(k => (hdrValueSearch[k] = ''))"
      >清除表头筛选({{ cldHdr.filterCount.value }})</el-button>
      <span class="hint">账套 {{ ENT }} · 据点 {{ SITE }} · 默认按项次升序 · 成本中心 ooeg001 · 补货策略 imaf013（1 采购件 / 2 自制件 / 3 委外件）</span>
    </div>

    <!-- 明细表表头对齐主计划排程的「主计划表」：蓝底白字 + 右下角三角（排序/筛选）+ 列头拖拽换序 + 右键列设置，设置按用户本地保存 -->
    <el-table
      ref="tableRef"
      v-loading="loading"
      :data="displayRows"
      border
      height="100%"
      :row-key="row => `${row.costCenter}|${row.strategy}`"
      @header-dragend="cldHdr.onResize"
    >
      <el-table-column
        v-for="col in cldHdr.visibleCols.value"
        :key="col.key"
        :prop="col.key"
        :label="col.label"
        :width="col.width"
        :min-width="col.minWidth"
        :align="col.align || 'left'"
        :fixed="col.fixed"
        show-overflow-tooltip
      >
        <template #header>
          <span class="hdr-inner" @contextmenu.prevent="cldHdr.openMenu">
            <span class="hdr-label">
              <span class="hdr-label-text" :data-colkey="col.key">{{ col.label }}</span>
            </span>
            <el-popover placement="bottom" :width="250" trigger="click" popper-class="hdr-auto-pop">
              <template #reference>
                <span
                  class="hdr-auto hdr-auto-plan"
                  :class="{ 'is-active': cldHdr.hasFilterVal(cldHdr.filters[col.key]) || cldHdr.sortState.prop === col.key }"
                  title="排序和筛选"
                >▾</span>
              </template>
              <div class="hdr-auto-body">
                <div class="hdr-auto-actions">
                  <el-button link size="small" @click="cldHdr.setSort(col.key, 'asc')">↑ 升序</el-button>
                  <el-button link size="small" @click="cldHdr.setSort(col.key, 'desc')">↓ 降序</el-button>
                  <el-button link size="small" @click="cldHdr.setSort(col.key, '')">取消排序</el-button>
                </div>
                <div class="hdr-auto-sep"></div>
                <div class="hdr-auto-sub">按此列值筛选（可多选）</div>
                <el-input
                  :model-value="hdrValueSearch[col.key]"
                  size="small"
                  clearable
                  placeholder="搜索值"
                  @input="v => { hdrValueSearch[col.key] = v; cldHdr.setSearchFilter(col.key, v) }"
                />
                <div class="hdr-auto-checks">
                  <el-checkbox
                    :model-value="(cldHdr.distinctValues(col.key).filter(v => v.includes(hdrValueSearch[col.key] || '')).length > 0) && cldHdr.distinctValues(col.key).filter(v => v.includes(hdrValueSearch[col.key] || '')).every(v => (cldHdr.filters[col.key].vals || []).includes(v))"
                    @change="v => cldHdr.setAllValues(col.key, cldHdr.distinctValues(col.key).filter(x => x.includes(hdrValueSearch[col.key] || '')), v)"
                  >全选</el-checkbox>
                  <el-checkbox
                    v-for="v in cldHdr.distinctValues(col.key).filter(v => v.includes(hdrValueSearch[col.key] || ''))"
                    :key="v"
                    :model-value="(cldHdr.filters[col.key].vals || []).includes(v)"
                    @change="c => cldHdr.toggleValue(col.key, v, c)"
                  >{{ v }}</el-checkbox>
                </div>
                <div class="hdr-auto-foot">
                  <el-button size="small" @click="cldHdr.clearFilter(col.key); hdrValueSearch[col.key] = ''">清除筛选</el-button>
                </div>
              </div>
            </el-popover>
          </span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="130" fixed="right" align="center">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" size="small" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <!-- 列头右键菜单：显示/隐藏 + 冻结左右 + 全部显示/隐藏 + 恢复默认（状态自动保存到 localStorage） -->
    <div v-if="cldHdr.menu.show" class="hdr-colmenu" :style="{ left: cldHdr.menu.x + 'px', top: cldHdr.menu.y + 'px' }">
      <div class="hdr-colmenu-head">
        <span>显示列（取消勾选即隐藏）</span>
        <span class="hdr-colmenu-ops">
          <el-button link size="small" type="primary" @click="cldHdr.setAllVisible(true)">全选</el-button>
          <el-button link size="small" type="primary" @click="cldHdr.setAllVisible(false)">全不选</el-button>
        </span>
      </div>
      <div class="hdr-colmenu-body">
        <div v-for="c in cldHdr.cols.value" :key="c.key" class="hdr-colmenu-item">
          <el-checkbox :model-value="c.visible !== false" @change="v => cldHdr.applyVisible(c.key, v)">{{ c.label }}</el-checkbox>
          <span class="hdr-colmenu-fixed">
            <el-checkbox :model-value="!!c.fixed" title="冻结该列（默认左侧，可切换左/右）" @change="v => cldHdr.setFixed(c.key, v ? 'left' : '')">冻结</el-checkbox>
            <el-radio-group v-if="c.fixed" :model-value="c.fixed" size="small" @change="v => cldHdr.setFixed(c.key, v)">
              <el-radio-button label="left">左</el-radio-button>
              <el-radio-button label="right">右</el-radio-button>
            </el-radio-group>
          </span>
        </div>
      </div>
      <div class="hdr-colmenu-foot">
        <el-button size="small" @click="cldHdr.resetToDefault()">恢复默认</el-button>
        <el-button size="small" type="primary" @click="cldHdr.menu.show = false">关闭</el-button>
      </div>
    </div>

    <!-- 新增/编辑共用弹窗：成本中心+补货策略是主键，编辑时带旧键定位 -->
    <el-dialog
      v-model="dialogVisible"
      :title="isEdit ? '编辑成本中心前置日期设置' : '新增成本中心前置日期设置'"
      width="480px"
      append-to-body
      destroy-on-close
    >
      <el-form :model="form" label-width="110px" size="small">
        <el-form-item label="项次">
          <el-input-number
            v-model="form.seq"
            :min="0"
            :max="9999999999"
            :precision="0"
            :controls="false"
            style="width: 100%"
            placeholder="按项次升序显示"
          />
        </el-form-item>
        <el-form-item :label="isEdit ? '成本中心' : '成本中心(可多选)'" required>
          <el-select
            v-if="!isEdit"
            v-model="form.costCenters"
            multiple
            filterable
            clearable
            collapse-tags
            collapse-tags-tooltip
            placeholder="输入编码 / 名称筛选，可多选"
            style="width: 100%"
          >
            <el-option
              v-for="c in costOptions"
              :key="c.code"
              :label="`${c.code} ${c.name}`"
              :value="c.code"
            />
          </el-select>
          <el-select
            v-else
            v-model="form.costCenter"
            filterable
            clearable
            placeholder="输入编码 / 名称筛选"
            style="width: 100%"
          >
            <el-option
              v-for="c in costOptions"
              :key="c.code"
              :label="`${c.code} ${c.name}`"
              :value="c.code"
            />
          </el-select>
        </el-form-item>
        <el-form-item :label="isEdit ? '补货策略' : '补货策略(可多选)'" required>
          <el-select
            v-if="!isEdit"
            v-model="form.strategies"
            multiple
            filterable
            clearable
            collapse-tags
            collapse-tags-tooltip
            placeholder="可多选"
            style="width: 100%"
          >
            <el-option
              v-for="s in strategyOptions"
              :key="s.value"
              :label="s.label"
              :value="s.value"
            />
          </el-select>
          <el-select v-else v-model="form.strategy" filterable clearable placeholder="请选择补货策略" style="width: 100%">
            <el-option
              v-for="s in strategyOptions"
              :key="s.value"
              :label="s.label"
              :value="s.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="前置天数" required>
          <el-input-number
            v-model="form.leadDays"
            :min="0"
            :max="99999"
            :controls="false"
            style="width: 100%"
            placeholder="0 ~ 99999"
          />
        </el-form-item>
        <el-form-item label="预留天数">
          <el-input-number
            v-model="form.reserveDays"
            :min="0"
            :max="99999"
            :controls="false"
            style="width: 100%"
            placeholder="0 ~ 99999"
          />
        </el-form-item>
        <div class="dialog-hint">新增时按「所选成本中心 × 所选补货策略」生成多条配置，天数/项次相同；编辑时一次只改一行。前置天数用于推算工单预计开工/完工日期与请购单需求日期，预留天数在推算时额外预留。</div>
      </el-form>
      <template #footer>
        <el-button size="small" @click="dialogVisible = false">取消</el-button>
        <el-button size="small" type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, nextTick, onMounted, onBeforeUnmount } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useTableHeaderPrefs } from '../composables/useTableHeaderPrefs.js'
import { queryOoemuc, insertOoemuc, updateOoemuc, deleteOoemuc } from '../api/ooemuc.js'
import { queryPlannerCostCenters } from '../api/plannerCostCenter.js'

// 与其它系统设置页保持同一账套/据点口径
const ENT = '60'
const SITE = 'NBYL'

// imaf013 的既有口径：1 采购件 / 2 自制件 / 3 委外件
const strategyOptions = [
  { value: '1', label: '1 采购件' },
  { value: '2', label: '2 自制件' },
  { value: '3', label: '3 委外件' }
]
const strategyName = (code) => strategyOptions.find(s => s.value === String(code ?? ''))?.label ?? ''

const keyword = ref('')
const rows = ref([])
const loading = ref(false)
const saving = ref(false)
const costOptions = ref([])

const tableRef = ref(null)
const hdrValueSearch = reactive({})

// 表头交互与主计划表一致：右下角三角排序/值筛选、列头拖拽换序、列宽/显隐/冻结，状态按用户保存到 localStorage
const cldHdr = useTableHeaderPrefs({
  prefix: 'cld_table',
  defaults: [
    { key: 'seq', label: '项次', width: 90, align: 'center', numeric: true },
    { key: 'costCenter', label: '成本中心编码', width: 140 },
    { key: 'costCenterName', label: '成本中心名称', width: 180 },
    { key: 'leadDays', label: '前置天数', width: 110, align: 'center', numeric: true },
    { key: 'reserveDays', label: '预留天数', width: 110, align: 'center', numeric: true },
    { key: 'strategy', label: '补货策略', width: 100, align: 'center' },
    { key: 'strategyName', label: '策略说明', width: 130, align: 'center' }
  ],
  tableRef,
  numericKeys: ['seq', 'leadDays', 'reserveDays']
})
const displayRows = computed(() => cldHdr.applyTo(rows.value))

const dialogVisible = ref(false)
const isEdit = ref(false)
// costCenters/strategies 仅新增模式使用（多选生成组合）；costCenter/strategy/old* 供编辑模式定位主键
const form = ref({
  costCenter: '', costCenters: [], strategy: '', strategies: [],
  leadDays: 0, reserveDays: 0, seq: 0, oldCostCenter: '', oldStrategy: ''
})

const loadRows = async () => {
  loading.value = true
  try {
    const res = await queryOoemuc({ ent: ENT, site: SITE, keyword: keyword.value })
    if (res.data?.success === false) throw new Error(res.data.message || '查询失败')
    rows.value = (res.data?.list ?? []).map(r => ({
      costCenter: String(r.costCenter ?? ''),
      costCenterName: String(r.costCenterName ?? ''),
      leadDays: Number(r.leadDays ?? 0),
      reserveDays: Number(r.reserveDays ?? 0),
      seq: Number(r.seq ?? 0),
      strategy: String(r.strategy ?? ''),
      strategyName: strategyName(r.strategy)
    }))
  } catch (err) {
    ElMessage.error('查询失败：' + (err.response?.data?.message || err.message))
  } finally {
    loading.value = false
  }
}

const loadCostOptions = async () => {
  try {
    const res = await queryPlannerCostCenters({ ent: ENT, site: SITE })
    if (res.data?.success === false) throw new Error(res.data.message || '加载失败')
    costOptions.value = (res.data?.list ?? []).map(c => ({
      code: String(c.code ?? ''),
      name: String(c.name ?? '')
    }))
  } catch (err) {
    ElMessage.warning('成本中心下拉加载失败：' + (err.response?.data?.message || err.message))
  }
}

const openAdd = () => {
  isEdit.value = false
  form.value = {
    costCenter: '', costCenters: [], strategy: '', strategies: [],
    leadDays: 0, reserveDays: 0, seq: 0, oldCostCenter: '', oldStrategy: ''
  }
  dialogVisible.value = true
}

const openEdit = (row) => {
  isEdit.value = true
  // 历史行引用的成本中心可能已失效，补一条选项避免编辑时显示不出原值
  if (row.costCenter && !costOptions.value.some(c => c.code === row.costCenter)) {
    costOptions.value.push({ code: row.costCenter, name: row.costCenterName })
  }
  form.value = {
    costCenter: row.costCenter,
    costCenters: [],
    strategy: row.strategy,
    strategies: [],
    leadDays: row.leadDays,
    reserveDays: row.reserveDays,
    seq: row.seq,
    oldCostCenter: row.costCenter,
    oldStrategy: row.strategy
  }
  dialogVisible.value = true
}

const save = async () => {
  const editing = isEdit.value
  // 新增：两个多选数组各自去重；编辑：仍按单选值 + 旧键定位一行
  const costCenters = editing
    ? [String(form.value.costCenter ?? '').trim()]
    : [...new Set((form.value.costCenters ?? []).map(c => String(c ?? '').trim()).filter(Boolean))]
  const strategies = editing
    ? [String(form.value.strategy ?? '').trim()]
    : [...new Set((form.value.strategies ?? []).map(s => String(s ?? '').trim()).filter(Boolean))]
  const leadDays = Number(form.value.leadDays)
  const reserveDays = Number(form.value.reserveDays ?? 0)
  const seq = Number(form.value.seq ?? 0)
  if (costCenters.length === 0 || strategies.length === 0 || costCenters.some(c => !c) || strategies.some(s => !s)) {
    ElMessage.warning('成本中心与补货策略都必须选择')
    return
  }
  if (!Number.isInteger(leadDays) || leadDays < 0 || leadDays > 99999) {
    ElMessage.warning('前置天数必须是 0 ~ 99999 的整数')
    return
  }
  if (!Number.isInteger(reserveDays) || reserveDays < 0 || reserveDays > 99999) {
    ElMessage.warning('预留天数必须是 0 ~ 99999 的整数')
    return
  }
  if (!Number.isInteger(seq) || seq < 0 || seq > 9999999999) {
    ElMessage.warning('项次必须是 0 ~ 9999999999 的整数')
    return
  }
  // 笛卡尔积：每个「成本中心 × 补货策略」组合生成一行，天数/项次相同
  const combos = costCenters.flatMap(c => strategies.map(s => ({ costCenter: c, strategy: s })))
  if (!editing && combos.length > 300) {
    ElMessage.warning('一次最多生成 300 条配置，请减少成本中心或补货策略')
    return
  }
  saving.value = true
  try {
    if (editing) {
      const res = await updateOoemuc({
        ent: ENT, site: SITE, costCenter: costCenters[0], strategy: strategies[0], leadDays, reserveDays, seq,
        oldCostCenter: form.value.oldCostCenter, oldStrategy: form.value.oldStrategy
      })
      if (res.data?.success === false) throw new Error(res.data.message || '保存失败')
      ElMessage.success('修改成功')
    } else {
      // 逐条调用单条插入接口（与计划员成本中心维护同口径），失败的组合集中提示，已成功的保留
      const failed = []
      for (const combo of combos) {
        try {
          const res = await insertOoemuc({ ent: ENT, site: SITE, ...combo, leadDays, reserveDays, seq })
          if (res.data?.success === false) throw new Error(res.data.message || '保存失败')
        } catch (err) {
          failed.push(`${combo.costCenter}/${combo.strategy}：${err.response?.data?.message || err.message}`)
        }
      }
      if (failed.length > 0) {
        await loadRows()
        throw new Error(`以下组合保存失败：\n${failed.join('\n')}`)
      }
      ElMessage.success(`新增成功（${combos.length} 条）`)
    }
    dialogVisible.value = false
    await loadRows()
  } catch (err) {
    ElMessage.error('保存失败：' + (err.response?.data?.message || err.message))
  } finally {
    saving.value = false
  }
}

const remove = async (row) => {
  try {
    await ElMessageBox.confirm(
      `确认删除成本中心 ${row.costCenter}（${row.costCenterName}）${strategyName(row.strategy)} 的前置/预留天数配置？`,
      '删除确认',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch { return }
  try {
    const res = await deleteOoemuc({ ent: ENT, site: SITE, costCenter: row.costCenter, strategy: row.strategy })
    if (res.data?.success === false) throw new Error(res.data.message || '删除失败')
    ElMessage.success('删除成功')
    await loadRows()
  } catch (err) {
    ElMessage.error('删除失败：' + (err.response?.data?.message || err.message))
  }
}

/** 列头设置菜单：点击别处自动关闭 */
const onHdrMenuDocClick = (e) => {
  if (e.target?.closest?.('.hdr-colmenu')) return
  cldHdr.menu.show = false
}
onMounted(async () => {
  await nextTick()
  cldHdr.bindDrag()
  document.addEventListener('click', onHdrMenuDocClick)
  loadCostOptions()
  loadRows()
})
onBeforeUnmount(() => {
  document.removeEventListener('click', onHdrMenuDocClick)
})
</script>

<style scoped>
.cld-page {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  box-sizing: border-box;
}
.toolbar {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px 8px;
  flex-shrink: 0;
}
.hint {
  font-size: 11px;
  color: #909399;
  margin-left: 6px;
}
.dialog-hint {
  font-size: 12px;
  color: #909399;
  line-height: 1.5;
}
/* 2026-12-08 明细表标题（表头行）风格逐条对齐主计划排程的「主计划表」：
   主计划表规则在 MainSchedule.vue：.tables-wrap th 蓝底白字(#1e90ff)、.tree-card th padding:0、
   .cell 高 40px / line-height:40px / 居中；这里没有 wrapping 面板，直接写在本组件根类下。 */
.cld-page :deep(.el-table th.el-table__cell) {
  padding: 0;
  background-color: #1e90ff !important;
  color: #fff;
  height: 40px;
}
.cld-page :deep(.el-table th.el-table__cell > .cell) {
  height: 40px;
  min-height: 40px;
  line-height: 40px;
  text-align: center;
  /* 长标题按右表排程明细表口径换行，不截断 */
  white-space: normal;
  word-break: break-all;
}
.cld-page :deep(.el-table td.el-table__cell) { padding: 3px 0; }

/* 列头交互（与主计划表一致）：整块可拖拽换序，右下角小三角点开排序+值筛选 */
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
  font-size: 10px;
  line-height: 1;
}
.hdr-auto:hover { font-weight: 700; }
/* 蓝底表头上的三角保持白色；筛选/排序生效时变 Excel 同款沙漏 */
.hdr-auto-plan, .hdr-auto-plan:hover, .hdr-auto-plan.is-active {
  color: #fff;
  text-shadow: 0 0 1px rgba(0, 0, 0, .35);
}
.hdr-auto.is-active { font-size: 0; }
.hdr-auto.is-active::before { content: '⧖'; font-size: 14px; line-height: 1; }
.hdr-auto-body { display: flex; flex-direction: column; gap: 6px; }
.hdr-auto-actions { display: flex; align-items: center; justify-content: space-between; }
.hdr-auto-sep { height: 1px; background: #ebeef5; margin: 2px 0; }
.hdr-auto-sub { font-size: 12px; color: #606266; }
.hdr-auto-checks { display: flex; flex-direction: column; gap: 2px; max-height: 220px; overflow-y: auto; padding: 4px 2px; }
.hdr-auto-checks .el-checkbox { height: 22px; margin-right: 0; }
.hdr-auto-foot { display: flex; justify-content: flex-end; border-top: 1px solid #ebeef5; padding-top: 6px; }

/* 列头右键菜单：显示/隐藏 + 冻结左右 + 恢复默认 */
.hdr-colmenu {
  position: fixed;
  z-index: 4000;
  width: 320px;
  background: #fff;
  border: 1px solid #dcdfe6;
  border-radius: 4px;
  box-shadow: 0 2px 12px rgba(0, 0, 0, .15);
}
.hdr-colmenu-head, .hdr-colmenu-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 10px;
  border-bottom: 1px solid #ebeef5;
  font-size: 12px;
  font-weight: 600;
}
.hdr-colmenu-foot { border-bottom: none; border-top: 1px solid #ebeef5; justify-content: flex-end; gap: 8px; }
.hdr-colmenu-ops { display: flex; gap: 6px; }
.hdr-colmenu-body { max-height: 360px; overflow-y: auto; padding: 6px 10px; }
.hdr-colmenu-item { display: flex; align-items: center; justify-content: space-between; gap: 6px; min-height: 24px; font-size: 12px; }
.hdr-colmenu-fixed { display: flex; align-items: center; gap: 4px; }
</style>
