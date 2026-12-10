<template>
  <div class="main-layout">
    <!-- 上：标题栏 -->
    <header class="layout-header">
      <button class="sidebar-toggle" type="button" :title="sidebarCollapsed ? '展开菜单' : '隐藏菜单'" @click="toggleSidebar">
        <svg v-if="!sidebarCollapsed" viewBox="0 0 24 24" width="18" height="18" fill="currentColor">
          <path d="M3 6h18v2H3zM3 11h18v2H3zM3 16h18v2H3z" />
        </svg>
        <svg v-else viewBox="0 0 24 24" width="18" height="18" fill="currentColor">
          <path d="M3 6h18v2H3zM3 11h18v2H3zM3 16h18v2H3z" />
          <path d="M15 6l-6 6 6 6z" />
        </svg>
      </button>
      <div class="header-title">亿林信息管理系统</div>
      <div class="header-right">
        <span v-if="deptInfo && (deptInfo.userName || deptInfo.deptName)" class="dept-name">
          <span v-if="deptInfo.userName" class="user-name">{{ deptInfo.userName }}</span>
          <span v-if="deptInfo.userName" class="sep"></span>
          <span v-if="deptInfo.deptName">{{ deptInfo.deptNo }} : {{ deptInfo.deptName }}</span>
        </span>
        <el-button class="logout-btn" size="small" @click="handleLogout">退出登录</el-button>
      </div>
    </header>

    <div class="layout-body">
      <!-- 左下：总菜单 -->
      <aside class="layout-sidebar" :class="{ collapsed: sidebarCollapsed }">
        <el-menu
          ref="menuRef"
          :default-active="activeMenu"
          :default-openeds="defaultOpenedSubMenus"
          class="main-menu"
          @select="handleMenuSelect"
          @open="onMenuOpen"
          @close="onMenuClose"
        >
          <!-- 递归渲染：分类(有 children)为 el-sub-menu，叶子为 el-menu-item，支持任意层级 -->
          <MenuNodes :nodes="visibleMenu" />
        </el-menu>
      </aside>

      <!-- 下右：内容区（多页签：点菜单开新标签，页面显示在标签下方） -->
      <main class="layout-content" :class="{ 'content-fullbleed': activeTab === MODULE.SHOP_SCHEDULE || activeTab === MODULE.MATERIAL_REQUISITION_TRACKING || activeTab === MODULE.MATERIAL_PLAN_SCHEDULE || activeTab === MODULE.DEMAND_REVIEW || activeTab === MODULE.SALES_FORECAST }">
        <el-tabs
          v-if="openTabs.length"
          v-model="activeTab"
          type="card"
          closable
          class="content-tabs"
          @tab-remove="removeTab"
        >
          <el-tab-pane v-for="t in openTabs" :key="t.id" :name="t.id" :label="t.title">
            <!-- 组件解析统一走 resolveTabComponent：模块号未同步时按菜单标题兜底，避免落到占位页 -->
            <component :is="resolveTabComponent(t)" />
          </el-tab-pane>
        </el-tabs>
        <div v-else class="placeholder-page">请从左侧菜单选择功能</div>
      </main>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, watch, nextTick, h, resolveComponent, defineAsyncComponent, onMounted, onBeforeUnmount } from 'vue'
import { canViewModule, MODULE, isSuper } from '../permission.js'
// 页面按需加载：打开对应页签时才下载该页面的代码（xlsx 等重库随之拆出主包）
const MainSchedule = defineAsyncComponent(() => import('./MainSchedule.vue'))
const ElectronicMainSchedule = defineAsyncComponent(() => import('./ElectronicMainSchedule.vue')) // 2026-12-02 电子主计划：主计划排程页面原样复制，打开 00201 页签时才加载
const DemandReview = defineAsyncComponent(() => import('./DemandReview.vue'))
const SalesForecast = defineAsyncComponent(() => import('./SalesForecast.vue')) // 2026-12-06 销售预测：需求评审页面原样复制（00102），打开页签时才加载
const MaterialSchedule = defineAsyncComponent(() => import('./MaterialSchedule.vue'))
const ShopSchedule = defineAsyncComponent(() => import('./ShopSchedule.vue'))
const DeliveryStatus = defineAsyncComponent(() => import('./DeliveryStatus.vue'))
const BudgetEntry = defineAsyncComponent(() => import('./BudgetEntry.vue'))
const BudgetReport = defineAsyncComponent(() => import('./BudgetReport.vue'))
const BudgetPurchasePricing = defineAsyncComponent(() => import('./BudgetPurchasePricing.vue'))
const BudgetPurchasePricingReport = defineAsyncComponent(() => import('./BudgetPurchasePricingReport.vue'))
const ProductPricePenetration = defineAsyncComponent(() => import('./ProductPricePenetration.vue'))
const MaterialRequisitionTracking = defineAsyncComponent(() => import('./MaterialRequisitionTracking.vue'))
const MaterialPlanSchedule = defineAsyncComponent(() => import('./MaterialPlanSchedule.vue'))
const PermissionSetting = defineAsyncComponent(() => import('./PermissionSetting.vue'))
const MenuMaintenance = defineAsyncComponent(() => import('./MenuMaintenance.vue'))
const PlannerCostCenter = defineAsyncComponent(() => import('./PlannerCostCenter.vue'))
const CostCenterLeadDateSetting = defineAsyncComponent(() => import('./CostCenterLeadDateSetting.vue')) // 成本中心前置日期设置（00804，ooemuc_t CRUD）
const PlanScheduleLogic = defineAsyncComponent(() => import('./PlanScheduleLogic.vue')) // 计划排程逻辑（ooenuc_t CRUD，系统设置 008 子项）

/** 计划排程逻辑菜单标题：2026-12-10 只读核对 gzweuc_t，菜单已存在且编号确为 00805（父 008）。
 *  按标题兜底识别（菜单可见性 + 组件解析两处都用），防止后续菜单改号后落到占位页。 */
const PLAN_SCHEDULE_TITLE = '计划排程逻辑'
const isPlanScheduleNode = (n) => String(n?.gzweuc004 ?? '').trim() === PLAN_SCHEDULE_TITLE

/** 侧边栏折叠状态 */
const sidebarCollapsed = ref(false)
/** el-menu 实例：菜单树异步到达后用它主动展开第一个分组 */
const menuRef = ref(null)
const toggleSidebar = () => {
  sidebarCollapsed.value = !sidebarCollapsed.value
}

const props = defineProps({
  deptInfo: { type: Object, default: null },
  /** 后端 gzweuc_t 菜单树：[{gzweuc001, gzweuc002, gzweuc003, gzweuc004, children}]
   *  gzweuc001 上级编号，gzweuc002 自身编号（=MODULE.* 值），gzweuc003 顺序，gzweuc004 标题 */
  menuTree: { type: Array, default: () => [] }
})

const emit = defineEmits(['logout'])

const handleLogout = () => {
  emit('logout')
}

/**
 * 菜单状态持久化（2026-12-08 用户要求）：保存最后一次展开的分组、打开的页签与当前页签，
 * 下次登录/刷新直接恢复，不必每次从第一个菜单重新开始。
 * 口径：
 *  1) 按账号隔离：key = dd.menu.state.<username>，换账号互不串台；账号取 deptInfo.username，
 *     回退 localStorage.userAccount（App.vue 登录时已写入），避免首屏还没拿到 deptInfo 时读不到。
 *  2) 只存 id 不存整棵树：菜单编号改版/权限变化后，恢复时会用当前可见菜单校验，失效 id 自动剔除。
 *  3) localStorage 写入失败（隐私模式/配额满）只告警，不影响菜单使用。
 */
const menuStateKey = () => {
  const account = String(props.deptInfo?.username || localStorage.getItem('userAccount') || '').trim()
  return account ? `dd.menu.state.${account}` : ''
}
const loadMenuState = () => {
  try {
    const key = menuStateKey()
    if (!key) return null
    const raw = localStorage.getItem(key)
    if (!raw) return null
    const saved = JSON.parse(raw)
    if (!saved || typeof saved !== 'object') return null
    return {
      tabs: Array.isArray(saved.tabs)
        ? saved.tabs.filter(t => t && t.id).map(t => ({ id: String(t.id), title: String(t.title ?? t.id) }))
        : [],
      active: typeof saved.active === 'string' ? saved.active : '',
      expanded: Array.isArray(saved.expanded) ? saved.expanded.map(String) : []
    }
  } catch (e) {
    console.warn('读取菜单本地状态失败:', e?.message || e)
    return null
  }
}
const savedMenuState = loadMenuState()
/** 当前展开的分类 id：初值来自上次保存，后续由 el-menu 的 open/close 事件维护 */
const expandedIds = ref(savedMenuState ? [...savedMenuState.expanded] : [])
/** 是否确实有历史展开记录：老用户（无记录）仍按原逻辑默认展开第一个菜单 */
const hasSavedExpanded = !!savedMenuState && Array.isArray(savedMenuState.expanded)

/** 菜单节点唯一键：多数模块直接用 gzweuc002；2026-12-08 改号后「权限设置」已是 008，
 *  不再与「预算录入」(007) 撞码；但 007 仍保留「上级_自身」写法(006_007)，
 *  兼容历史页签/跨组件事件里用 006_007 指向预算录入的调用，避免点击落到占位页。
 *  权限设置(000_008)是带子节点的分类（子：00801 权限维护等），分类不可点击，
 *  权限设置页面由叶子节点 00801「权限维护」承载。 */
const menuKey = (n) => {
  const own = String(n?.gzweuc002 ?? '')
  const parent = String(n?.gzweuc001 ?? '')
  return own === '007' ? `${parent}_${own}` : own
}

/** 模块编号 → Vue 组件映射：key 为 menuKey(node)，通常与 permission.js 的 MODULE 值一致（gzweuc002）；
 *  预算录入因 menuKey 加了父级前缀，需额外注册 006_007。未注册的模块点击后显示占位页。 */
const componentsMap = {
  [MODULE.DEMAND_REVIEW]: DemandReview,
  [MODULE.SALES_FORECAST]: SalesForecast, // 销售预测（00102）：点击「销售预测」菜单打开复制版页面
  [MODULE.MAIN_SCHEDULE]: MainSchedule,
  [MODULE.ELECTRONIC_MAIN_SCHEDULE]: ElectronicMainSchedule, // 电子主计划（00201）：点击「主计划排程-电子」菜单打开复制版页面
  [MODULE.MATERIAL_SCHEDULE]: MaterialSchedule,
  [MODULE.SHOP_SCHEDULE]: ShopSchedule,
  [MODULE.DELIVERY]: DeliveryStatus,
  [MODULE.BUDGET_ENTRY]: BudgetEntry,
  '006_007': BudgetEntry,             // 预算录入（父 006）
  // 权限设置页面由子菜单「权限维护」承载：改号后为 00801（原 00701）；000_008 是有子节点的分类，绑定组件无效
  [MODULE.PERMISSION_MAINTENANCE]: PermissionSetting,
  [MODULE.MENU_MAINTENANCE]: MenuMaintenance, // 菜单维护（gzweuc_t CRUD，库中该菜单已存在，无需再插菜单数据）
  [MODULE.PLANNER_COST_CENTER]: PlannerCostCenter, // 计划员成本中心维护（oolfuc_t CRUD）
  [MODULE.COST_CENTER_LEAD_DATE]: CostCenterLeadDateSetting, // 成本中心前置日期设置（ooemuc_t CRUD）
  [MODULE.PLAN_SCHEDULE_LOGIC]: PlanScheduleLogic, // 计划排程逻辑（ooenuc_t CRUD）
  [MODULE.BUDGET_REPORT]: BudgetReport,
  [MODULE.BUDGET_PURCHASE_PRICING]: BudgetPurchasePricing,
  [MODULE.BUDGET_PURCHASE_PRICING_REPORT]: BudgetPurchasePricingReport,
  [MODULE.PRODUCT_PRICE_PENETRATION]: ProductPricePenetration,
  [MODULE.MATERIAL_REQUISITION_TRACKING]: MaterialRequisitionTracking,
  [MODULE.MATERIAL_PLAN_SCHEDULE]: MaterialPlanSchedule
}
/** 未注册组件的模块打开时显示占位页 */
const placeholderPage = { template: '<div class="placeholder-page">该模块暂未实现</div>' }

/** 页签组件解析：优先按模块编号取；计划排程逻辑菜单编号未同步到前端时按标题兜底 */
const resolveTabComponent = (tab) => {
  if (componentsMap[tab?.id]) return componentsMap[tab.id]
  if (String(tab?.title ?? '').trim() === PLAN_SCHEDULE_TITLE) return PlanScheduleLogic
  return placeholderPage
}

/** 递归渲染菜单节点（函数式组件）：
 *  有 children → el-sub-menu（title 为菜单名，default 递归渲染子级）
 *  无 children → el-menu-item
 *  支持任意层级，之前模板只平铺一层导致第三级菜单丢失 */
const MenuNodes = (props) => {
  const render = (nodes) =>
    (nodes || []).map(n =>
      n.children && n.children.length
        ? h(resolveComponent('el-sub-menu'), { key: menuKey(n), index: menuKey(n) }, {
            title: () => n.gzweuc004,
            default: () => render(n.children)
          })
        : h(resolveComponent('el-menu-item'), { key: menuKey(n), index: menuKey(n) }, () => n.gzweuc004)
    )
  return render(props.nodes)
}
MenuNodes.props = ['nodes']

/** 「权限设置」分类下的子菜单：gzypuc_t 只维护 008 授权（2026-12-08 由 007 改号），
 *  00801/00802/00803/00804/00805 叶子统一沿用父级 008 的可见权限；不写死旧码，改号后仍随 MODULE 联动。
 *  计划排程逻辑若库中菜单编号不是 00805，也按标题归入本分类。 */
const PERMISSION_CHILD_CODES = new Set([MODULE.PERMISSION_MAINTENANCE, MODULE.MENU_MAINTENANCE, MODULE.PLANNER_COST_CENTER, MODULE.COST_CENTER_LEAD_DATE, MODULE.PLAN_SCHEDULE_LOGIC])

/** 递归过滤：分类节点本身不查权限；叶子节点必须 canViewModule；空分类自动隐藏 */
const filterByPermission = (nodes) => {
  // 超级账号：直接显示 gzweuc_t 全部菜单，不按白名单/授权过滤
  if (isSuper()) return nodes
  const out = []
  for (const n of nodes || []) {
    if (n.children && n.children.length) {
      const kids = filterByPermission(n.children)
      if (kids.length) out.push({ ...n, children: kids })
    } else {
      // 权限维护(00801)/菜单维护(00802)/计划员成本中心维护(00803)/成本中心前置日期设置(00804)/计划排程逻辑是「权限设置」分类下的子菜单，
      // gzypuc_t 只维护 008 授权（原 007），子菜单沿用父级 008 的可见权限。
      const authCode = PERMISSION_CHILD_CODES.has(n.gzweuc002) || isPlanScheduleNode(n)
        ? MODULE.PERMISSION_SETTING
        : n.gzweuc002
      if (canViewModule(authCode)) out.push(n)
    }
  }
  // 兜底按显示顺序排
  return out.sort((a, b) => Number(a.gzweuc003 || 0) - Number(b.gzweuc003 || 0))
}
const visibleMenu = computed(() => filterByPermission(props.menuTree))

/** 递归收集所有分类节点编号（含嵌套层级） */
const collectCategoryIds = (nodes, acc = []) => {
  for (const n of nodes || []) {
    if (n.children && n.children.length) {
      acc.push(menuKey(n))
      collectCategoryIds(n.children, acc)
    }
  }
  return acc
}
/** 递归查找指定节点，返回其所有上级分组编号（自顶向下）；顶层叶子返回 []，找不到返回 null */
const findCategoryPath = (nodes, id, acc = []) => {
  for (const n of nodes || []) {
    if (menuKey(n) === id) return acc
    if (n.children && n.children.length) {
      const hit = findCategoryPath(n.children, id, [...acc, menuKey(n)])
      if (hit) return hit
    }
  }
  return null
}
/** 无历史记录时默认展开第一个菜单（叶子）所在的全部上级分组，其余收起 */
const firstLeafCategoryPath = computed(() => {
  const leaf = firstLeaf(visibleMenu.value)
  return leaf ? (findCategoryPath(visibleMenu.value, menuKey(leaf)) || []) : []
})
/** el-menu 的 default-openeds 只在首次渲染生效；有历史记录时优先用恢复的展开分组，避免首屏闪回第一个菜单 */
const defaultOpenedSubMenus = computed(() => expandedIds.value.length ? [...expandedIds.value] : [...firstLeafCategoryPath.value])

/** 取第一个可见叶子节点：用于默认激活项与权限变化时的回退 */
const firstLeaf = (nodes) => {
  for (const n of nodes || []) {
    if (!n.children || !n.children.length) return n
    const inner = firstLeaf(n.children)
    if (inner) return inner
  }
  return null
}
/** 多页签：已打开页签与当前激活页签（点菜单开新标签，页面显示在标签下方）；
 *  初值取上次保存的页签/激活页签，随后由 watch(visibleMenu) 按当前权限校验清理。 */
const openTabs = ref(savedMenuState ? savedMenuState.tabs.map(t => ({ ...t })) : [])
const activeTab = ref(savedMenuState?.active || '')
/** 菜单高亮：优先当前页签，其次第一个可见叶子（登录后默认落在第一个菜单上） */
const activeMenu = computed(() => {
  if (activeTab.value) return activeTab.value
  const leaf = firstLeaf(visibleMenu.value)
  return leaf ? menuKey(leaf) : ''
})

/** 递归查找菜单节点 */
const findNode = (nodes, id) => {
  for (const n of nodes || []) {
    if (menuKey(n) === id) return n
    if (n.children && n.children.length) {
      const hit = findNode(n.children, id)
      if (hit) return hit
    }
  }
  return null
}

/** 点击菜单：已打开→激活；未打开→新建页签 */
const handleMenuSelect = (index) => {
  if (!openTabs.value.some(t => t.id === index)) {
    const node = findNode(props.menuTree, index)
    openTabs.value.push({ id: index, title: node?.gzweuc004 || index })
  }
  activeTab.value = index
}

/** 手动展开/收起分类时同步 expandedIds，写盘由下方 watch 统一负责 */
const onMenuOpen = (index) => {
  const id = String(index ?? '')
  if (id && !expandedIds.value.includes(id)) expandedIds.value = [...expandedIds.value, id]
}
const onMenuClose = (index) => {
  const id = String(index ?? '')
  expandedIds.value = expandedIds.value.filter(x => x !== id)
}

/** 跨组件切换模块（如车间计划排程「自动计算物料齐套性」跳到物料计划排程） */
const onAppOpenModule = (e) => {
  const id = e?.detail
  if (id) handleMenuSelect(id)
}
onMounted(() => window.addEventListener('app-open-module', onAppOpenModule))
onBeforeUnmount(() => window.removeEventListener('app-open-module', onAppOpenModule))

/** 关闭页签：关闭当前页签时激活相邻页签 */
const removeTab = (id) => {
  const idx = openTabs.value.findIndex(t => t.id === id)
  if (idx === -1) return
  openTabs.value.splice(idx, 1)
  if (activeTab.value === id) {
    const next = openTabs.value[idx] || openTabs.value[idx - 1]
    activeTab.value = next ? next.id : ''
  }
}

/** 菜单/权限变化：清理已无权限的页签；无页签时默认打开第一个可见叶子；
 *  展开分组优先恢复上次保存的状态（失效 id 剔除），无历史记录时才回退到第一个菜单分组。
 *  菜单树异步到达、菜单维护后重新拉树都会走这里。 */
watch(visibleMenu, async (list) => {
  // 恢复的页签按当前菜单校验，并用最新菜单名刷新标题（菜单改名后页签不会留旧名字）
  openTabs.value = openTabs.value
    .map(t => ({ ...t, title: findNode(list, t.id)?.gzweuc004 || t.title }))
    .filter(t => findNode(list, t.id))
  if (!openTabs.value.length) {
    const leaf = firstLeaf(list)
    if (leaf) openTabs.value.push({ id: menuKey(leaf), title: leaf.gzweuc004 })
  }
  if (openTabs.value.length && !openTabs.value.some(t => t.id === activeTab.value)) {
    activeTab.value = openTabs.value[openTabs.value.length - 1].id
  }
  // 展开状态按当前可见树校验：菜单改号/权限收紧后不会出现点不开的空分组
  await nextTick()
  const categoryIds = collectCategoryIds(list)
  let keep = expandedIds.value.filter(id => categoryIds.includes(id))
  if (!hasSavedExpanded && !keep.length) keep = [...firstLeafCategoryPath.value]
  expandedIds.value = keep
  if (menuRef.value) {
    categoryIds.forEach(id => {
      if (!keep.includes(id)) menuRef.value.close(id)
    })
    keep.forEach(id => menuRef.value.open(id))
  }
}, { immediate: true })

/** 页签/激活页签/展开分组任一变化即落盘；deep 是为了捕获 openTabs.push/splice 这类原地修改。
 *  菜单树为空时不写，避免初始化竞态用空状态覆盖上次保存的记录。 */
const saveMenuState = () => {
  const key = menuStateKey()
  if (!key || !props.menuTree?.length) return
  try {
    localStorage.setItem(key, JSON.stringify({
      tabs: openTabs.value.map(t => ({ id: String(t.id), title: String(t.title ?? t.id) })),
      active: String(activeTab.value || ''),
      expanded: [...expandedIds.value]
    }))
  } catch (e) {
    console.warn('保存菜单本地状态失败:', e?.message || e)
  }
}
watch([openTabs, activeTab, expandedIds], saveMenuState, { deep: true })
</script>

<style scoped>
.main-layout {
  display: flex;
  flex-direction: column;
  height: 100vh;
  overflow: hidden;
}

.layout-header {
  height: 37px;
  background: #1890ff;
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0 24px;
  box-shadow: 0 2px 4px rgba(0, 0, 0, 0.1);
  flex-shrink: 0;
  position: relative;
}

.header-title {
  font-size: 20px;
  font-weight: bold;
}

.sidebar-toggle {
  position: absolute;
  left: 16px;
  top: 50%;
  transform: translateY(-50%);
  display: flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border: none;
  border-radius: 4px;
  background: transparent;
  color: #fff;
  cursor: pointer;
  transition: background-color 0.2s;
}
.sidebar-toggle:hover {
  background: rgba(255, 255, 255, 0.2);
}

.header-right {
  position: absolute;
  right: 24px;
  display: flex;
  align-items: center;
  font-size: 14px;
}

.dept-name {
  background: rgba(255, 255, 255, 0.18);
  padding: 4px 14px;
  border-radius: 14px;
  letter-spacing: 1px;
  margin-right: 12px;
  display: flex;
  align-items: center;
  gap: 10px;
}

.user-name {
  font-weight: bold;
}

.sep {
  width: 1px;
  height: 14px;
  background: rgba(255, 255, 255, 0.45);
}

.logout-btn {
  color: #fff;
  background: transparent;
  border-color: rgba(255, 255, 255, 0.6);
}
.logout-btn:hover {
  color: #1890ff;
  background: #fff;
  border-color: #fff;
}

.layout-body {
  display: flex;
  flex: 1;
  overflow: hidden;
}

.layout-sidebar {
  width: 200px;
  background: #f5f7fa;
  border-right: 1px solid #e4e7ed;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  transition: width 0.25s ease;
}

.layout-sidebar.collapsed {
  width: 0;
  border-right: none;
}

.menu-title {
  padding: 16px;
  font-size: 14px;
  font-weight: bold;
  color: #606266;
  border-bottom: 1px solid #e4e7ed;
}

.main-menu {
  border-right: none;
  background: transparent;
  /* 覆盖 Element Plus 菜单字体（内部 .el-menu-item/.el-sub-menu__title 使用该变量） */
  --el-menu-font-size: 11px;
  font-size: 11px;
}
.main-menu :deep(.el-menu-item),
.main-menu :deep(.el-sub-menu__title) {
  font-size: 11px;
}
/* 鼠标悬停 / 已选中菜单行：背景改为蓝色 */
.main-menu :deep(.el-menu-item:hover),
.main-menu :deep(.el-menu-item.is-active) {
  background-color: #409eff;
  color: #fff;
}

.layout-content {
  flex: 1;
  padding: 0 12px 12px;
  background: #fff;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

/* 车间计划排程：内容区无内边距，页面自行控制（右侧紧贴浏览器边框） */
.layout-content.content-fullbleed {
  padding: 0;
  overflow: hidden;
}

/* 多页签：页签栏 + 内容区（切换页签不销毁组件，各自状态保留） */
.content-tabs {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.content-tabs :deep(.el-tabs__header) {
  margin-bottom: 6px;
  --el-tabs-header-height: 20px;
}
.content-tabs :deep(.el-tabs__item) {
  height: 20px;
  line-height: 20px;
  font-size: 12px;
  padding: 0 12px;
}
.content-tabs :deep(.el-tabs__content) {
  flex: 1;
  min-height: 0;
  overflow: auto;
}
.content-tabs :deep(.el-tab-pane) {
  height: 100%;
}
.content-fullbleed .content-tabs :deep(.el-tabs__content) {
  overflow: hidden;
}

.placeholder-page {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 100%;
  font-size: 18px;
  color: #909399;
}
</style>
