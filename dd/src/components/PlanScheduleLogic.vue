<template>
  <div class="psl-page">
    <!-- 查询工具条：与其它系统设置页（成本中心前置日期设置）保持单行紧凑风格 -->
    <div class="toolbar">
      <el-input
        v-model="keyword"
        size="small"
        clearable
        style="width: 260px"
        placeholder="逻辑编号 / 逻辑名 / 节点排序 / 节点名称"
        @keyup.enter="loadRows"
      />
      <el-button size="small" icon="Search" :loading="loading" @click="loadRows">查询</el-button>
      <el-button size="small" type="primary" icon="Plus" @click="openAdd">新增</el-button>
      <span class="hint">账套 {{ ENT }} · 据点 {{ SITE }} · 主键 逻辑编号+逻辑名+节点排序 · 按主键升序</span>
    </div>

    <!-- 明细表：表头蓝底白字对齐主计划排程风格；三列业务主键不可重复（后端查重 + 唯一键提示） -->
    <el-table
      v-loading="loading"
      :data="rows"
      border
      height="100%"
      :row-key="row => `${row.logicNo}|${row.logicName}|${row.nodeOrder}`"
    >
      <el-table-column prop="logicNo" label="逻辑编号" width="130" align="center" show-overflow-tooltip />
      <el-table-column prop="logicName" label="逻辑名" width="150" show-overflow-tooltip />
      <el-table-column prop="nodeOrder" label="节点排序" width="110" align="center" />
      <el-table-column prop="nodeName" label="节点名称" min-width="180" show-overflow-tooltip />
      <el-table-column prop="productionCycle" label="生产周期" width="110" align="center" />
      <el-table-column prop="remark" label="备注" min-width="180" show-overflow-tooltip />
      <el-table-column label="操作" width="140" fixed="right" align="center">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" size="small" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <!-- 新增/编辑共用弹窗：三列主键在编辑时也可改，靠 old* 定位原记录 -->
    <el-dialog
      v-model="dialogVisible"
      :title="isEdit ? '编辑计划排程逻辑' : '新增计划排程逻辑'"
      width="520px"
      append-to-body
      destroy-on-close
    >
      <el-form :model="form" label-width="100px" size="small">
        <el-form-item label="逻辑编号" required>
          <el-input v-model="form.logicNo" maxlength="10" placeholder="ooenuc001，最多 10 个字符" />
        </el-form-item>
        <el-form-item label="逻辑名" required>
          <el-input v-model="form.logicName" maxlength="80" placeholder="ooenuc002，最多 80 个字符" />
        </el-form-item>
        <el-form-item label="节点排序" required>
          <el-input-number
            v-model="form.nodeOrder"
            :min="0"
            :max="99999"
            :precision="0"
            :controls="false"
            style="width: 100%"
            placeholder="ooenuc003，0 ~ 99999"
          />
        </el-form-item>
        <el-form-item label="节点名称">
          <el-input v-model="form.nodeName" maxlength="80" placeholder="ooenuc004，最多 80 个字符" />
        </el-form-item>
        <el-form-item label="生产周期">
          <el-input-number
            v-model="form.productionCycle"
            :min="0"
            :max="99999"
            :precision="0"
            :controls="false"
            style="width: 100%"
            placeholder="ooenuc005，0 ~ 99999"
          />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="80" placeholder="ooenuc006，最多 80 个字符" />
        </el-form-item>
        <div class="dialog-hint">逻辑编号 + 逻辑名 + 节点排序构成业务主键（三列均为主键），同一账套/据点下不可重复；编辑时改动主键会先查重再保存。</div>
      </el-form>
      <template #footer>
        <el-button size="small" @click="dialogVisible = false">取消</el-button>
        <el-button size="small" type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { queryOoenuc, insertOoenuc, updateOoenuc, deleteOoenuc } from '../api/ooenuc.js'

// 与其它系统设置页保持同一账套/据点口径（oolfuc_t / ooemuc_t 前端均固定 60 / NBYL）
const ENT = '60'
const SITE = 'NBYL'

const keyword = ref('')
const rows = ref([])
const loading = ref(false)
const saving = ref(false)
const dialogVisible = ref(false)
const isEdit = ref(false)
// old* 三列用于编辑时定位原主键，新增时留空
const emptyForm = () => ({
  logicNo: '', logicName: '', nodeOrder: 0,
  nodeName: '', productionCycle: 0, remark: '',
  oldLogicNo: '', oldLogicName: '', oldNodeOrder: 0
})
const form = ref(emptyForm())

const loadRows = async () => {
  loading.value = true
  try {
    const res = await queryOoenuc({ ent: ENT, site: SITE, keyword: keyword.value })
    if (res.data?.success === false) throw new Error(res.data.message || '查询失败')
    rows.value = (res.data?.list ?? []).map(r => ({
      logicNo: String(r.logicNo ?? ''),
      logicName: String(r.logicName ?? ''),
      nodeOrder: Number(r.nodeOrder ?? 0),
      nodeName: String(r.nodeName ?? ''),
      productionCycle: Number(r.productionCycle ?? 0),
      remark: String(r.remark ?? '')
    }))
  } catch (err) {
    ElMessage.error('查询失败：' + (err.response?.data?.message || err.message))
  } finally {
    loading.value = false
  }
}

const openAdd = () => {
  isEdit.value = false
  form.value = emptyForm()
  dialogVisible.value = true
}

const openEdit = (row) => {
  isEdit.value = true
  // 旧主键三列单独保留，后端据此 UPDATE/DELETE ... WHERE 旧三列（主键改值时不会丢行）
  form.value = {
    ...row,
    oldLogicNo: row.logicNo,
    oldLogicName: row.logicName,
    oldNodeOrder: row.nodeOrder
  }
  dialogVisible.value = true
}

const save = async () => {
  const f = form.value
  const logicNo = String(f.logicNo ?? '').trim()
  const logicName = String(f.logicName ?? '').trim()
  const nodeOrder = Number(f.nodeOrder ?? 0)
  const productionCycle = Number(f.productionCycle ?? 0)
  // 前端先做基础校验，避免无谓往返；长度/数值范围与后端 buildOoenucParams 一致
  if (!logicNo || !logicName) {
    ElMessage.warning('逻辑编号与逻辑名都必须填写')
    return
  }
  if (logicNo.length > 10 || logicName.length > 80) {
    ElMessage.warning('逻辑编号最多 10 个字符，逻辑名最多 80 个字符')
    return
  }
  if (!Number.isInteger(nodeOrder) || nodeOrder < 0 || nodeOrder > 99999
      || !Number.isInteger(productionCycle) || productionCycle < 0 || productionCycle > 99999) {
    ElMessage.warning('节点排序与生产周期必须是 0 ~ 99999 的整数')
    return
  }
  saving.value = true
  try {
    const payload = {
      ent: ENT, site: SITE, logicNo, logicName, nodeOrder,
      nodeName: String(f.nodeName ?? '').trim(), productionCycle,
      remark: String(f.remark ?? '').trim()
    }
    const res = isEdit.value
      ? await updateOoenuc({
          ...payload,
          oldLogicNo: f.oldLogicNo, oldLogicName: f.oldLogicName, oldNodeOrder: f.oldNodeOrder
        })
      : await insertOoenuc(payload)
    if (res.data?.success === false) throw new Error(res.data.message || '保存失败')
    ElMessage.success(isEdit.value ? '修改成功' : '新增成功')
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
      `确认删除计划排程逻辑：逻辑编号 ${row.logicNo} / 逻辑名 ${row.logicName} / 节点排序 ${row.nodeOrder}？`,
      '删除确认',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch { return }
  try {
    const res = await deleteOoenuc({
      ent: ENT, site: SITE,
      logicNo: row.logicNo, logicName: row.logicName, nodeOrder: row.nodeOrder
    })
    if (res.data?.success === false) throw new Error(res.data.message || '删除失败')
    ElMessage.success('删除成功')
    await loadRows()
  } catch (err) {
    ElMessage.error('删除失败：' + (err.response?.data?.message || err.message))
  }
}

onMounted(loadRows)
</script>

<style scoped>
.psl-page {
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
/* 表头风格对齐主计划排程的「主计划表」：蓝底白字、40px 行高 */
.psl-page :deep(.el-table th.el-table__cell) {
  padding: 0;
  background-color: #1e90ff !important;
  color: #fff;
  height: 40px;
}
.psl-page :deep(.el-table th.el-table__cell > .cell) {
  height: 40px;
  line-height: 40px;
  text-align: center;
}
.psl-page :deep(.el-table td.el-table__cell) { padding: 3px 0; }
</style>
