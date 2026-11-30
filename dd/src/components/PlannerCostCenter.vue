<template>
  <div class="pcc-page">
    <div class="toolbar">
      <el-input
        v-model="keyword"
        size="small"
        clearable
        style="width: 200px"
        placeholder="员工账号 / 姓名"
        @keyup.enter="loadRows"
      />
      <el-button size="small" icon="Search" @click="loadRows">查询</el-button>
      <el-button size="small" type="primary" icon="Plus" @click="openAdd">新增</el-button>
      <span class="hint">账套 {{ ENT }} · 据点 {{ SITE }} · 员工档(ooag011) / 成本中心编码 ooeg001 + 名称 ooefl003</span>
    </div>

    <el-table
      v-loading="loading"
      :data="rows"
      size="small"
      border
      height="100%"
      :row-key="row => row.account + '|' + row.costCenter"
    >
      <el-table-column prop="account" label="员工账号" width="120" />
      <el-table-column prop="staffName" label="员工姓名" width="140" />
      <el-table-column prop="costCenter" label="成本中心编码" width="140" />
      <el-table-column prop="costCenterName" label="成本中心名称" min-width="180" show-overflow-tooltip />
      <el-table-column label="操作" width="130" fixed="right" align="center">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" size="small" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <!-- 新增/编辑共用弹窗：oolfuc_t 的 4 列都是主键，编辑时带旧键定位再改账号/成本中心 -->
    <el-dialog
      v-model="dialogVisible"
      :title="isEdit ? '编辑计划员成本中心' : '新增计划员成本中心'"
      width="480px"
      append-to-body
    >
      <el-form :model="form" label-width="110px" size="small">
        <el-form-item label="员工账号" required>
          <el-select
            v-model="form.account"
            filterable
            clearable
            placeholder="输入账号 / 姓名筛选"
            style="width: 100%"
          >
            <el-option
              v-for="s in staffOptions"
              :key="s.account"
              :label="`${s.account} ${s.userName}`"
              :value="s.account"
            />
          </el-select>
        </el-form-item>
        <!-- 新增时成本中心支持多选，一次保存生成多条对照；编辑因主键定位只能单选 -->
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
import { queryOolfuc, queryPlannerCostCenters, insertOolfuc, updateOolfuc, deleteOolfuc } from '../api/plannerCostCenter.js'
import { queryPermissionStaff } from '../api/permissionSetting.js'

// 与权限维护保持同一账套/据点口径；oolfuc_t 无站点主档，ooag_t/ooefl_t 只按 ent 关联
const ENT = '60'
const SITE = 'NBYL'

const keyword = ref('')
const rows = ref([])
const loading = ref(false)
const saving = ref(false)

const staffOptions = ref([])
const costOptions = ref([])

const dialogVisible = ref(false)
const isEdit = ref(false)
// costCenters 仅新增模式使用（多选生成多条）；costCenter/old* 供编辑模式定位主键
const form = ref({ account: '', costCenter: '', costCenters: [], oldAccount: '', oldCostCenter: '' })

const loadRows = async () => {
  loading.value = true
  try {
    const res = await queryOolfuc({ ent: ENT, site: SITE, keyword: keyword.value })
    if (res.data?.success === false) throw new Error(res.data.message || '查询失败')
    rows.value = (res.data?.list ?? []).map(r => ({
      account: String(r.account ?? ''),
      staffName: String(r.staffName ?? ''),
      costCenter: String(r.costCenter ?? ''),
      costCenterName: String(r.costCenterName ?? '')
    }))
  } catch (err) {
    ElMessage.error('查询失败：' + (err.response?.data?.message || err.message))
  } finally {
    loading.value = false
  }
}

/**
 * 下拉选项：
 *  人员 = 在职清单 ooag_t.ooag001/ooag011；
 *  成本中心 = 组织主档 ooeg_t.ooeg001(编码) + ooefl_t.ooefl003(名称，zh_CN)，限定据点与有效状态。
 * 专用接口返回固定小写键 code/name，不再复用 queryDept 的大写列名。
 */
const loadOptions = async () => {
  try {
    const [staffRes, costRes] = await Promise.all([
      queryPermissionStaff({ ent: ENT }),
      queryPlannerCostCenters({ ent: ENT, site: SITE })
    ])
    staffOptions.value = (staffRes.data?.list ?? []).map(s => ({
      account: String(s.account ?? ''),
      userName: String(s.userName ?? '')
    }))
    costOptions.value = (costRes.data?.list ?? []).map(c => ({
      code: String(c.code ?? ''),
      name: String(c.name ?? '')
    }))
  } catch (err) {
    ElMessage.warning('下拉选项加载失败：' + (err.response?.data?.message || err.message))
  }
}

const openAdd = () => {
  isEdit.value = false
  // 新增多选：costCenters 初始化为空数组
  form.value = { account: '', costCenter: '', costCenters: [], oldAccount: '', oldCostCenter: '' }
  dialogVisible.value = true
}

const openEdit = (row) => {
  isEdit.value = true
  // 历史行可能引用已离职人员/失效组织，选项里没有时补一条，避免编辑时显示不出原值
  if (row.account && !staffOptions.value.some(s => s.account === row.account)) {
    staffOptions.value.push({ account: row.account, userName: row.staffName })
  }
  if (row.costCenter && !costOptions.value.some(c => c.code === row.costCenter)) {
    costOptions.value.push({ code: row.costCenter, name: row.costCenterName })
  }
  form.value = {
    account: row.account,
    costCenter: row.costCenter,
    oldAccount: row.account,
    oldCostCenter: row.costCenter
  }
  dialogVisible.value = true
}

const save = async () => {
  const account = String(form.value.account ?? '').trim()
  // 新增模式取多选数组并去重（el-select multiple 本身不会重复，防御一下）；
  // 编辑模式仍取单选值
  const costCenters = isEdit.value
    ? [String(form.value.costCenter ?? '').trim()]
    : [...new Set((form.value.costCenters ?? []).map(c => String(c ?? '').trim()).filter(Boolean))]
  if (!account || costCenters.length === 0 || costCenters.some(c => !c)) {
    ElMessage.warning('员工账号与成本中心都必须选择')
    return
  }
  saving.value = true
  try {
    if (isEdit.value) {
      // 编辑：主键定位改单行，沿用原逻辑
      const payload = { ent: ENT, site: SITE, account, costCenter: costCenters[0] }
      const res = await updateOolfuc({ ...payload, oldAccount: form.value.oldAccount, oldCostCenter: form.value.oldCostCenter })
      if (res.data?.success === false) throw new Error(res.data.message || '保存失败')
      ElMessage.success('修改成功')
    } else {
      // 新增多选：逐条调用单条插入接口（oolfuc_t 四列联合主键，无批量接口）；
      // 顺序执行便于在第 N 条失败时明确提示是哪个成本中心，已成功的保留不回滚
      const failed = []
      for (const costCenter of costCenters) {
        try {
          const res = await insertOolfuc({ ent: ENT, site: SITE, account, costCenter })
          if (res.data?.success === false) throw new Error(res.data.message || '保存失败')
        } catch (err) {
          failed.push(`${costCenter}：${err.response?.data?.message || err.message}`)
        }
      }
      if (failed.length > 0) {
        // 部分失败也要刷新列表，让用户看到已成功的行
        await loadRows()
        throw new Error(`以下成本中心保存失败：\n${failed.join('\n')}`)
      }
      ElMessage.success(`新增成功（${costCenters.length} 条）`)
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
      `确认删除 ${row.account}（${row.staffName}）与成本中心 ${row.costCenter}（${row.costCenterName}）的对照？`,
      '删除确认',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch { return }
  try {
    const res = await deleteOolfuc({ ent: ENT, site: SITE, account: row.account, costCenter: row.costCenter })
    if (res.data?.success === false) throw new Error(res.data.message || '删除失败')
    ElMessage.success('删除成功')
    await loadRows()
  } catch (err) {
    ElMessage.error('删除失败：' + (err.response?.data?.message || err.message))
  }
}

onMounted(() => {
  loadOptions()
  loadRows()
})
</script>

<style scoped>
.pcc-page {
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
:deep(.el-table__cell) { padding: 3px 0; }
</style>
