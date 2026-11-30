<template>
  <div class="permission-page">
    <!-- 左：人员清单 -->
    <section class="staff-panel">
      <div class="panel-title">人员清单（ooag_t）</div>
      <div class="staff-search">
        <el-input
          v-model="staffKeyword"
          size="small"
          clearable
          placeholder="账号 / 姓名"
          @keyup.enter="loadStaff"
        />
        <el-button size="small" type="primary" :loading="staffLoading" @click="loadStaff">查询</el-button>
      </div>
      <el-table
        v-loading="staffLoading"
        :data="staffList"
        size="small"
        height="100%"
        highlight-current-row
        :row-class-name="staffRowClass"
        @row-click="selectStaff"
      >
        <el-table-column prop="account" label="账号" width="78" />
        <el-table-column prop="userName" label="姓名" min-width="90" show-overflow-tooltip />
        <el-table-column prop="deptNo" label="部门" width="70" />
        <el-table-column prop="status" label="状态" width="50" align="center">
          <template #default="{ row }">
            <span :class="row.status === 'Y' ? 'status-on' : 'status-off'">{{ row.status || '-' }}</span>
          </template>
        </el-table-column>
      </el-table>
      <div class="staff-foot">共 {{ staffList.length }} 人 · 点击人员加载其菜单权限</div>
    </section>

    <!-- 右：账号的菜单权限明细 -->
    <section class="perm-panel">
      <div class="panel-title">
        菜单权限设置
        <span v-if="currentAccount" class="current-account">
          当前账号：{{ currentAccount }} <b>{{ currentName }}</b>
        </span>
        <span v-else class="current-account empty">未选择人员</span>
      </div>

      <div class="toolbar">
        <el-button size="small" :disabled="!currentAccount" :loading="permLoading" @click="loadPermissions">查询权限</el-button>
        <el-button size="small" type="primary" :disabled="!currentAccount" @click="addRow">新增</el-button>
        <el-button size="small" type="danger" plain :disabled="!selectedRows.length" @click="removeSelected">删除选中</el-button>
        <el-button size="small" type="success" :disabled="!currentAccount || !dirty || saving" :loading="saving" @click="save">保存</el-button>
        <el-button size="small" type="danger" plain :disabled="!currentAccount || !permRows.length" @click="clearAll">清空该账号授权</el-button>
        <span v-if="dirty" class="dirty-flag">有未保存的修改</span>
      </div>

      <el-table
        ref="permTableRef"
        v-loading="permLoading"
        :data="permRows"
        size="small"
        border
        height="100%"
        row-key="_uid"
        @selection-change="onSelectionChange"
      >
        <el-table-column type="selection" width="38" align="center" />
        <el-table-column type="index" label="项次" width="50" align="center" />
        <el-table-column label="菜单编号" width="160">
          <template #default="{ row }">
            <el-select
              v-model="row.gzypuc002"
              size="small"
              filterable
              placeholder="选择菜单"
              @change="dirty = true"
            >
              <el-option
                v-for="opt in menuOptions"
                :key="opt.code + '|' + opt.parent"
                :label="opt.label"
                :value="opt.code"
              />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="菜单名称" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ menuNames(row.gzypuc002) }}</template>
        </el-table-column>
        <el-table-column label="权限" width="110">
          <template #default="{ row }">
            <el-select v-model="row.gzypuc003" size="small" @change="dirty = true">
              <el-option v-for="f in FUNC_OPTIONS" :key="f" :label="f" :value="f" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="功能标记" width="90">
          <template #default="{ row }">
            <el-input v-model="row.gzypuc004" size="small" maxlength="1" @input="dirty = true" />
          </template>
        </el-table-column>
        <el-table-column label="权限部门" min-width="120">
          <template #default="{ row }">
            <el-input v-model="row.gzypuc005" size="small" maxlength="40" @input="dirty = true" />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="70" align="center">
          <template #default="{ row }">
            <el-button link type="danger" size="small" @click="removeRow(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="perm-foot">
        共 {{ permRows.length }} 条授权 · 业务键：据点 + 账号 + 账套 + 菜单编号 + 权限
      </div>
    </section>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  queryPermissionStaff,
  queryUserPermissionManage,
  saveUserPermission,
  deleteUserPermission
} from '../api/permissionSetting.js'
import { fetchMenuTree } from '../api/pendingOrders.js'

const ENT = '60'
const LD = 'NBYL'
const FUNC_OPTIONS = ['all', '查询', '保存', '编辑']

const staffKeyword = ref('')
const staffList = ref([])
const staffLoading = ref(false)
const selectedStaff = ref(null)

const permRows = ref([])
const selectedRows = ref([])
const permLoading = ref(false)
const saving = ref(false)
const dirty = ref(false)
let uidSeed = 0
const nextUid = () => `p${++uidSeed}`

const currentAccount = computed(() => selectedStaff.value?.account || '')
const currentName = computed(() => selectedStaff.value?.userName || '')

const menuOptions = ref([])
const nameMap = ref(new Map())

const loadStaff = async () => {
  staffLoading.value = true
  try {
    const res = await queryPermissionStaff({ ent: ENT, keyword: staffKeyword.value })
    if (res.data?.success === false) throw new Error(res.data.message || '查询失败')
    staffList.value = res.data?.list ?? []
  } catch (err) {
    ElMessage.error('人员查询失败：' + (err.response?.data?.message || err.message))
  } finally {
    staffLoading.value = false
  }
}

const loadMenus = async () => {
  try {
    const res = await fetchMenuTree({ ent: ENT })
    const flat = []
    const walk = (nodes) => {
      for (const n of nodes || []) {
        flat.push({
          code: String(n.gzweuc002 ?? '').trim(),
          parent: String(n.gzweuc001 ?? '').trim(),
          name: String(n.gzweuc004 ?? '').trim()
        })
        walk(n.children)
      }
    }
    walk(res.data?.tree ?? [])
    const grouped = new Map()
    for (const m of flat) {
      if (!grouped.has(m.code)) grouped.set(m.code, [])
      grouped.get(m.code).push(m)
    }
    nameMap.value = grouped
    menuOptions.value = flat.map(m => ({
      ...m,
      label: `${m.code} ${m.name}${grouped.get(m.code).length > 1 ? `（上级 ${m.parent}）` : ''}`
    }))
  } catch (err) {
    ElMessage.warning('菜单目录加载失败，菜单下拉可能为空：' + err.message)
  }
}

const menuNames = (code) => (nameMap.value.get(String(code ?? '').trim()) || []).map(m => m.name).join(' / ')

const staffRowClass = ({ row }) => (selectedStaff.value?.account === row.account ? 'staff-selected' : '')

const selectStaff = async (row) => {
  if (dirty.value) {
    try {
      await ElMessageBox.confirm('当前修改尚未保存，确认放弃并切换人员？', '提示', {
        type: 'warning', confirmButtonText: '放弃并切换', cancelButtonText: '取消'
      })
    } catch {
      return
    }
  }
  selectedStaff.value = row
  dirty.value = false
  await loadPermissions()
}

const loadPermissions = async () => {
  if (!currentAccount.value) {
    permRows.value = []
    return
  }
  permLoading.value = true
  permRows.value = []
  selectedRows.value = []
  try {
    const res = await queryUserPermissionManage({
      gzypucent: ENT, gzypucld: LD, gzypuc001: currentAccount.value
    })
    if (res.data?.success === false) throw new Error(res.data.message || '查询失败')
    permRows.value = (res.data?.list ?? []).map(item => ({
      _uid: nextUid(),
      gzypuc002: String(item.gzypuc002 ?? ''),
      gzypuc003: String(item.gzypuc003 ?? 'all'),
      gzypuc004: String(item.gzypuc004 ?? ''),
      gzypuc005: String(item.gzypuc005 ?? '')
    }))
    dirty.value = false
  } catch (err) {
    ElMessage.error('权限查询失败：' + (err.response?.data?.message || err.message))
  } finally {
    permLoading.value = false
  }
}

const addRow = () => {
  permRows.value.push({
    _uid: nextUid(),
    gzypuc002: menuOptions.value[0]?.code ?? '',
    gzypuc003: 'all',
    gzypuc004: '',
    gzypuc005: ''
  })
  dirty.value = true
}

const onSelectionChange = (rows) => { selectedRows.value = rows }

const removeRow = (row) => {
  permRows.value = permRows.value.filter(r => r._uid !== row._uid)
  selectedRows.value = selectedRows.value.filter(r => r._uid !== row._uid)
  dirty.value = true
}

const removeSelected = () => {
  const uids = new Set(selectedRows.value.map(r => r._uid))
  permRows.value = permRows.value.filter(r => !uids.has(r._uid))
  selectedRows.value = []
  dirty.value = true
}

const save = async () => {
  const seen = new Set()
  for (const r of permRows.value) {
    const menu = String(r.gzypuc002 ?? '').trim()
    if (!menu) { ElMessage.warning('存在未选择菜单的授权行'); return }
    const key = menu + '|' + String(r.gzypuc003 ?? '').trim()
    if (seen.has(key)) { ElMessage.warning(`菜单 ${menu} 的权限重复，请合并为一条`); return }
    seen.add(key)
  }
  saving.value = true
  try {
    const res = await saveUserPermission({
      gzypucent: ENT,
      gzypucld: LD,
      gzypuc001: currentAccount.value,
      list: permRows.value.map(r => ({
        gzypuc002: String(r.gzypuc002 ?? '').trim(),
        gzypuc003: String(r.gzypuc003 ?? 'all').trim() || 'all',
        gzypuc004: String(r.gzypuc004 ?? '').trim(),
        gzypuc005: String(r.gzypuc005 ?? '').trim()
      }))
    })
    const data = res.data ?? {}
    if (data.success === false) {
      ElMessage.error('保存失败：' + (data.message || '未知错误'))
      return
    }
    ElMessage.success(`保存成功：新增 ${data.insertCount ?? 0}、更新 ${data.updateCount ?? 0}、删除 ${data.deleteCount ?? 0}`)
    await loadPermissions()
  } catch (err) {
    ElMessage.error('保存失败：' + (err.response?.data?.message || err.message))
  } finally {
    saving.value = false
  }
}

const clearAll = async () => {
  try {
    await ElMessageBox.confirm(
      `确认清空账号 ${currentAccount.value}（${currentName.value}）在账套 ${ENT}、据点 ${LD} 下的全部菜单授权？`,
      '清空确认',
      { type: 'warning', confirmButtonText: '确认清空', cancelButtonText: '取消' }
    )
  } catch { return }
  permLoading.value = true
  try {
    const res = await deleteUserPermission({ gzypucent: ENT, gzypucld: LD, gzypuc001: currentAccount.value })
    if (res.data?.success === false) throw new Error(res.data.message || '清空失败')
    ElMessage.success(`已清空 ${res.data?.deleteCount ?? 0} 条授权`)
    await loadPermissions()
  } catch (err) {
    ElMessage.error('清空失败：' + (err.response?.data?.message || err.message))
  } finally {
    permLoading.value = false
  }
}

onMounted(() => {
  loadMenus()
  loadStaff()
})
</script>

<style scoped>
.permission-page {
  display: flex;
  gap: 10px;
  height: 100%;
  min-height: 0;
  box-sizing: border-box;
}
.staff-panel,
.perm-panel {
  display: flex;
  flex-direction: column;
  min-height: 0;
  background: #fff;
  border: 1px solid #e4e7ed;
  border-radius: 4px;
}
.staff-panel { width: 330px; flex-shrink: 0; }
.perm-panel { flex: 1; min-width: 0; }
.panel-title {
  padding: 6px 10px;
  font-size: 13px;
  font-weight: bold;
  color: #303133;
  border-bottom: 1px solid #e4e7ed;
  background: #f5f7fa;
  flex-shrink: 0;
}
.current-account { float: right; font-size: 12px; font-weight: normal; color: #409eff; }
.current-account.empty { color: #909399; }
.staff-search { display: flex; gap: 6px; padding: 6px 8px; flex-shrink: 0; }
.staff-foot,
.perm-foot {
  padding: 4px 8px;
  font-size: 11px;
  color: #909399;
  border-top: 1px solid #ebeef5;
  flex-shrink: 0;
}
.toolbar { display: flex; align-items: center; gap: 6px; padding: 6px 8px; flex-shrink: 0; }
.dirty-flag { font-size: 11px; color: #e6a23c; margin-left: 4px; }
.status-on { color: #67c23a; }
.status-off { color: #c0c4cc; }
:deep(.staff-selected) { --el-table-tr-bg-color: #ecf5ff; }
:deep(.el-table__cell) { padding: 3px 0; }
:deep(.el-select) { width: 100%; }
</style>
