<template>
  <div class="ppp-page">
    <!-- 顶部标题栏 -->
    <div class="ppp-header">
      <span class="ppp-title">产成品外购物料价格穿透</span>
      <span class="ppp-sub">BOM 展开 · 采购价格穿透分析</span>
    </div>
    <!-- 单头查询条件 -->
    <el-form :inline="true" size="small" class="ppp-query" @submit.prevent>
      <el-form-item label="主件品号" required>
        <el-input v-model="form.itemNo" placeholder="产品料号" clearable style="width: 160px" />
      </el-form-item>
      <el-form-item label="年月" required>
        <el-input v-model="form.nianyue" placeholder="如 202611" clearable style="width: 75px" />
      </el-form-item>
      <el-form-item label="产品系列">
        <el-input v-model="form.cpSeries" placeholder="产品系列" clearable style="width: 93px" />
      </el-form-item>
      <el-form-item label="生产车间">
        <el-input v-model="form.workshop" placeholder="生产车间" clearable style="width: 93px" />
      </el-form-item>
      <el-form-item label="补货策略">
        <el-select v-model="form.imaf013" clearable placeholder="全部" style="width: 65px">
          <el-option label="全部" value="" />
          <el-option label="采购件" value="1" />
          <el-option label="自制件" value="2" />
          <el-option label="委外件" value="3" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <span style="display: inline-flex; gap: 5px">
          <el-button type="primary" size="small" :loading="loading" @click="onQuery">查询</el-button>
          <el-button size="small" @click="onReset">重置</el-button>
          <el-button type="success" size="small" :disabled="tableData.length === 0" @click="onExport">导出Excel</el-button>
        </span>
      </el-form-item>
      <span class="ppp-count">共 {{ tableData.length }} 行</span>
    </el-form>

    <!-- 单身明细表 -->
    <div class="ppp-table-wrap">
      <el-table
        :data="tableData"
        border
        stripe
        size="small"
        height="100%"
        v-loading="loading"
        :default-expand-all="false"
        scrollbar-always-on
      >
      <el-table-column type="index" label="#" width="48" />
      <el-table-column prop="level" label="层级" width="60" align="center" />
      <el-table-column prop="主件品号" label="主件品号" width="140" sortable show-overflow-tooltip />
      <el-table-column prop="产品分类名" label="产品分类名" width="140" show-overflow-tooltip />
      <el-table-column prop="成本中心名称" label="成本中心名称" width="140" show-overflow-tooltip />
      <el-table-column prop="主件品名" label="主件品名" width="160" show-overflow-tooltip />
      <el-table-column prop="主件规格" label="主件规格" width="120" show-overflow-tooltip />
      <el-table-column prop="项序" label="项序" width="60" align="center" />
      <el-table-column prop="元件品号" label="元件品号" width="140" sortable show-overflow-tooltip />
      <el-table-column prop="元件品名" label="元件品名" width="160" show-overflow-tooltip />
      <el-table-column prop="元件规格" label="元件规格" width="120" show-overflow-tooltip />
      <el-table-column prop="BOM用量" label="BOM用量" width="100" align="right" />
      <el-table-column prop="采购入库数量" label="采购入库数量" width="110" align="right" sortable />
      <el-table-column prop="入库含税金额" label="入库含税金额" width="120" align="right" sortable />
      <el-table-column prop="入库含税单价" label="入库含税单价" width="120" align="right" sortable />
      <el-table-column prop="当期最高入库含税单价" label="最高入库含税单价" width="130" align="right" sortable />
      <el-table-column prop="当期最低入库含税单价" label="最低入库含税单价" width="130" align="right" sortable />
      <el-table-column prop="上年平均采购单价" label="上年平均采购单价(含税)" width="150" align="right" sortable />
      <el-table-column prop="采购价格变动率" label="采购价格变动率" width="130" align="right" sortable />
      </el-table>
    </div>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import * as XLSX from 'xlsx'
import { queryProductBom } from '../api/pendingOrders.js'

function currentMonthStr() {
  const d = new Date()
  return d.getFullYear() + String(d.getMonth() + 1).padStart(2, '0')
}

const form = reactive({
  itemNo: '',
  nianyue: currentMonthStr(),
  cpSeries: '',
  workshop: '',
  imaf013: '1'
})

const loading = ref(false)
const tableData = ref([])

const onQuery = async () => {
  if (!form.itemNo) {
    ElMessage.warning('请先输入主件品号')
    return
  }
  if (!form.nianyue) {
    ElMessage.warning('请先输入年月')
    return
  }
  loading.value = true
  try {
    const res = await queryProductBom({
      itemNo: form.itemNo,
      nianyue: form.nianyue,
      cpSeries: form.cpSeries,
      workshop: form.workshop,
      imaf013: form.imaf013
    })
    if (res.data?.success === false) {
      ElMessage.error('查询失败: ' + (res.data?.message || '未知错误'))
      tableData.value = []
      return
    }
    tableData.value = res.data?.flat ?? res.data?.list ?? []
  } catch (err) {
    ElMessage.error('查询失败: ' + (err.response?.data?.message || err.message))
    tableData.value = []
  } finally {
    loading.value = false
  }
}

const onReset = () => {
  form.itemNo = ''
  form.nianyue = currentMonthStr()
  form.cpSeries = ''
  form.workshop = ''
  form.imaf013 = '1'
  tableData.value = []
}

// 导出当前明细(flat)为 Excel：列顺序与页面表格一致，包含层级(根节点标识成品本身)
const exportColumns = [
  { header: '层级', key: 'level' },
  { header: '主件品号', key: '主件品号' },
  { header: '产品分类名', key: '产品分类名' },
  { header: '成本中心名称', key: '成本中心名称' },
  { header: '主件品名', key: '主件品名' },
  { header: '主件规格', key: '主件规格' },
  { header: '项序', key: '项序' },
  { header: '元件品号', key: '元件品号' },
  { header: '元件品名', key: '元件品名' },
  { header: '元件规格', key: '元件规格' },
  { header: 'BOM用量', key: 'BOM用量' },
  { header: '采购入库数量', key: '采购入库数量' },
  { header: '入库含税金额', key: '入库含税金额' },
  { header: '入库含税单价', key: '入库含税单价' },
  { header: '最高入库含税单价', key: '当期最高入库含税单价' },
  { header: '最低入库含税单价', key: '当期最低入库含税单价' },
  { header: '上年平均采购单价(含税)', key: '上年平均采购单价' },
  { header: '采购价格变动率', key: '采购价格变动率' }
]

const onExport = () => {
  if (!tableData.value.length) {
    ElMessage.warning('暂无数据，无法导出')
    return
  }
  const rows = tableData.value.map((row, idx) => {
    const o = { '序号': idx + 1 }
    exportColumns.forEach(c => {
      const v = row[c.key]
      o[c.header] = v === null || v === undefined ? '' : v
    })
    return o
  })
  const ws = XLSX.utils.json_to_sheet(rows)
  const wb = XLSX.utils.book_new()
  XLSX.utils.book_append_sheet(wb, ws, '价格穿透')
  const name = `产成品价格穿透_${form.itemNo || 'all'}_${form.nianyue || ''}.xlsx`
  XLSX.writeFile(wb, name)
}
</script>

<style scoped>
.ppp-page {
  padding: 10px 12px;
  height: 100%;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  background: #f0f2f5;
}
/* 顶部标题栏 */
.ppp-header {
  display: flex;
  justify-content: center;
  align-items: baseline;
  gap: 10px;
  margin-bottom: 8px;
  padding-left: 2px;
}
.ppp-title {
  font-size: 16px;
  font-weight: 600;
  color: #1f2d3d;
  letter-spacing: 0.5px;
}
.ppp-sub {
  font-size: 12px;
  color: #909399;
}
/* 查询区做成卡片，视觉更专业 */
.ppp-query {
  margin-bottom: 10px;
  padding: 8px 12px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 4px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
}
.ppp-query :deep(.el-form-item) {
  margin-bottom: 0;
  margin-right: 14px;
}
.ppp-query :deep(.el-form-item__label) {
  font-size: 13px;
  padding-right: 6px;
}
.ppp-count {
  margin-left: 8px;
  color: #909399;
  font-size: 12px;
  align-self: center;
}
/* 表格容器：占满剩余高度，配合 height="100%" 自适应滚动 */
.ppp-table-wrap {
  flex: 1;
  min-height: 0;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 4px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
  overflow: hidden;
}
/* 表格更紧凑、专业：小字号 + 收拢单元格内边距 */
.ppp-page :deep(.el-table) {
  font-size: 12px;
  border-radius: 4px;
}
.ppp-page :deep(.el-table th.el-table__cell) {
  background: #f5f7fa;
  color: #303133;
  font-weight: 600;
  padding: 4px 0;
}
.ppp-page :deep(.el-table td.el-table__cell) {
  padding: 3px 0;
}
.ppp-page :deep(.el-table .cell) {
  padding: 0 8px;
  line-height: 20px;
}
.ppp-page :deep(.el-button) {
  margin-left: 0;
}
/* 选中/悬停行更柔和 */
.ppp-page :deep(.el-table--striped .el-table__body tr.el-table__row--striped td.el-table__cell) {
  background: #fafafa;
}
</style>
