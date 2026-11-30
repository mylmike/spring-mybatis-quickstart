<template>
  <div class="menu-page">
    <div class="toolbar">
      <el-input
        v-model="keyword"
        size="small"
        clearable
        style="width: 220px"
        placeholder="目录编号 / 菜单名称"
        @keyup.enter="loadRows"
      />
      <el-button size="small" icon="Search" @click="loadRows">查询</el-button>
      <el-button size="small" type="primary" icon="Plus" @click="openAdd">新增</el-button>
      <span class="hint">账套 {{ ENT }} · 主键=上阶目录+目录编号+账套 · 目录编号被权限档引用，编辑时不可改</span>
    </div>

    <!-- 树形展示：row-key 用全局唯一的目录编号（后端已禁止重复编号），避免行复用串位 -->
    <el-table
      v-loading="loading"
      :data="treeRows"
      size="small"
      border
      height="100%"
      row-key="menuCode"
      :tree-props="{ children: 'children' }"
      default-expand-all
    >
      <el-table-column prop="menuCode" label="目录编号" width="140" />
      <el-table-column prop="name" label="菜单名称" min-width="220" show-overflow-tooltip />
      <el-table-column prop="parentCode" label="上阶目录" width="120" />
      <el-table-column prop="seq" label="显示顺序" width="100" align="center" />
      <el-table-column label="状态" width="80" align="center">
        <template #default="{ row }">
          <el-tag v-if="row.stus === 'Y'" type="success" size="small">Y</el-tag>
          <el-tag v-else-if="row.stus === 'N'" type="info" size="small">N</el-tag>
          <span v-else>-</span>
        </template>
      </el-table-column>
      <el-table-column prop="modId" label="更改者" width="110" />
      <el-table-column prop="modDt" label="更改时间" width="160" />
      <el-table-column label="操作" width="130" fixed="right" align="center">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" size="small" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <!-- 新增/编辑共用弹窗：自身编号是权限档与子菜单的引用键，编辑时禁用 -->
    <el-dialog
      v-model="dialogVisible"
      :title="isEdit ? '编辑菜单' : '新增菜单'"
      width="520px"
      append-to-body
    >
      <el-form :model="form" label-width="100px" size="small">
        <el-form-item label="目录编号" required>
          <el-input
            v-model="form.menuCode"
            :disabled="isEdit"
            maxlength="40"
            placeholder="如 00704"
          />
        </el-form-item>
        <el-form-item label="上阶目录" required>
          <el-select
            v-model="form.parentCode"
            filterable
            style="width: 100%"
            placeholder="选择上阶目录"
          >
            <el-option
              v-for="o in availableParents"
              :key="o.code"
              :label="`${o.code} ${o.name}`"
              :value="o.code"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="菜单名称" required>
          <el-input v-model="form.name" maxlength="40" placeholder="显示在左侧菜单" />
        </el-form-item>
        <el-form-item label="显示顺序">
          <el-input-number v-model="form.seq" :min="0" :max="99999" :controls="false" style="width: 100%" />
        </el-form-item>
        <el-form-item label="状态码">
          <el-select v-model="form.stus" style="width: 100%">
            <el-option label="Y 有效" value="Y" />
            <el-option label="N 无效" value="N" />
          </el-select>
        </el-form-item>
        <!-- 状态码目前只落库，不改现有 /queryMenuTree 行为，避免误隐藏在用菜单 -->
        <div class="dialog-hint">状态码仅作数据维护，菜单树暂不按 N 隐藏。</div>
      </el-form>
      <template #footer>
        <el-button size="small" @click="dialogVisible = false">取消</el-button>
        <el-button size="small" type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { queryGzweuc, insertGzweuc, updateGzweuc, deleteGzweuc } from '../api/menuMaintenance.js'

// gzweuc_t 只有账套字段、没有据点；菜单维护沿用其它维护模块的默认账套 60
const ENT = '60'

const keyword = ref('')
const rows = ref([])
const loading = ref(false)
const saving = ref(false)

const dialogVisible = ref(false)
const isEdit = ref(false)
const form = ref({ menuCode: '', parentCode: '000', oldParentCode: '', name: '', seq: 0, stus: 'Y' })

/** 登录信息里的操作人/部门，后端写入 crtid/modid/crtdp 审计列（字段可空） */
const currentUser = () => {
  let dept = {}
  try { dept = JSON.parse(localStorage.getItem('deptInfo') || '{}') } catch { dept = {} }
  return { operator: localStorage.getItem('userAccount') || '', deptNo: dept.deptNo || '' }
}

/** 保存/删除后通知 App 重新拉 /queryMenuTree，左侧菜单立即生效（无需刷新浏览器） */
const notifyMenuChanged = () => window.dispatchEvent(new Event('app-reload-menu'))

const loadRows = async () => {
  loading.value = true
  try {
    const res = await queryGzweuc({ ent: ENT, keyword: keyword.value })
    if (res.data?.success === false) throw new Error(res.data.message || '查询失败')
    rows.value = (res.data?.list ?? []).map(r => ({
      menuCode: String(r.menuCode ?? ''),
      parentCode: String(r.parentCode ?? ''),
      name: String(r.name ?? ''),
      seq: Number(r.seq ?? 0),
      stus: String(r.stus ?? ''),
      modId: String(r.modId ?? ''),
      modDt: String(r.modDt ?? '')
    }))
  } catch (err) {
    ElMessage.error('查询失败：' + (err.response?.data?.message || err.message))
  } finally {
    loading.value = false
  }
}

/** 平铺结果转树：与后端 /queryMenuTree 同口径
 *  上阶为空 / 上阶不存在 / 上阶=自身（根 000）都视为根节点；仅用于展示层级。 */
const treeRows = computed(() => {
  const idSet = new Set(rows.value.map(r => r.menuCode))
  const nodeMap = new Map()
  for (const r of rows.value) nodeMap.set(r.menuCode, { ...r, children: [] })
  const roots = []
  for (const r of rows.value) {
    const node = nodeMap.get(r.menuCode)
    const p = r.parentCode
    if (!p || !idSet.has(p) || p === r.menuCode) roots.push(node)
    else if (nodeMap.has(p)) nodeMap.get(p).children.push(node)
  }
  return roots
})

/** 上阶下拉：排除自身及自身下级，防止把菜单挂到自己的子树里形成环（后端也会再校验一次） */
const availableParents = computed(() => {
  const code = isEdit.value ? form.value.menuCode : ''
  const parentOf = new Map(rows.value.map(r => [r.menuCode, r.parentCode]))
  return [...rows.value]
    .sort((a, b) => a.menuCode.localeCompare(b.menuCode))
    .filter(o => {
      if (!code) return true
      if (o.code === code) return code === '000' // 根节点 000 的自引用是历史口径，保留
      let cur = o.code
      const seen = new Set()
      while (cur && !seen.has(cur)) {
        if (cur === code) return false
        seen.add(cur)
        cur = parentOf.get(cur)
      }
      return true
    })
    .map(o => ({ code: o.menuCode, name: o.name }))
})

const openAdd = () => {
  isEdit.value = false
  form.value = { menuCode: '', parentCode: '000', oldParentCode: '', name: '', seq: 0, stus: 'Y' }
  dialogVisible.value = true
}

const openEdit = (row) => {
  isEdit.value = true
  form.value = {
    menuCode: row.menuCode,
    parentCode: row.parentCode,
    oldParentCode: row.parentCode,
    name: row.name,
    seq: Number(row.seq) || 0,
    stus: row.stus || 'Y'
  }
  dialogVisible.value = true
}

const save = async () => {
  const menuCode = String(form.value.menuCode ?? '').trim()
  const name = String(form.value.name ?? '').trim()
  if (!menuCode || !name) {
    ElMessage.warning('目录编号与菜单名称不能为空')
    return
  }
  saving.value = true
  try {
    const payload = { ent: ENT, ...form.value, menuCode, name, ...currentUser() }
    const res = isEdit.value ? await updateGzweuc(payload) : await insertGzweuc(payload)
    if (res.data?.success === false) throw new Error(res.data.message || '保存失败')
    ElMessage.success(isEdit.value ? '修改成功' : '新增成功')
    dialogVisible.value = false
    await loadRows()
    notifyMenuChanged()
  } catch (err) {
    ElMessage.error('保存失败：' + (err.response?.data?.message || err.message))
  } finally {
    saving.value = false
  }
}

const remove = async (row) => {
  try {
    await ElMessageBox.confirm(
      `确认删除菜单 ${row.menuCode}（${row.name}）？存在子菜单或权限引用时将拒绝删除。`,
      '删除确认',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch { return }
  try {
    const res = await deleteGzweuc({ ent: ENT, parentCode: row.parentCode, menuCode: row.menuCode })
    if (res.data?.success === false) throw new Error(res.data.message || '删除失败')
    ElMessage.success('删除成功')
    await loadRows()
    notifyMenuChanged()
  } catch (err) {
    ElMessage.error('删除失败：' + (err.response?.data?.message || err.message))
  }
}

onMounted(loadRows)
</script>

<style scoped>
.menu-page {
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
  font-size: 11px;
  color: #909399;
  padding-left: 100px;
  margin-top: -8px;
}
:deep(.el-table__cell) { padding: 3px 0; }
</style>
