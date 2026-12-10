import { reactive } from 'vue'
import { queryUserPermission } from './api/pendingOrders.js'

/**
 * 模块编号（对应后端菜单字段 gzweuc002 / 权限返回 gzypuc002）
 * 需与后端权限配置保持一致。
 *
 * 2026-12-08 菜单改号（gzweuc_t 已由用户调整，前端必须同步，否则点菜单会落到占位页「该模块暂未实现」）：
 *   权限设置       007  → 008          （父级 000，原与预算录入同码的冲突解除）
 *   权限维护       00701 → 00801       （父 008，页面仍是 PermissionSetting.vue）
 *   菜单维护       00702 → 00802       （父 008）
 *   计划员成本中心 00703 → 00803       （父 008）
 *   预算录入       007  不变           （父 006）
 *   预算报表       008  → 007008       （父 007，避免与权限设置新号 008 撞码）
 *   预算采购核价录入 009 → 007009      （父 007）
 *   预算采购核价分析报表 010 → 007010  （父 007）
 * 坑点：gzypuc_t 授权表只存 gzypuc002，不带父级；旧的 007 授权要拆成 007(预算录入)+008(权限设置)，
 *      008/009/010 授权要改成 007008/007009/007010，否则非超级账号看不到菜单/按钮。
 */
export const MODULE = {
  DEMAND_REVIEW: '00101',               // 需求评审（gzweuc002=00101）
  SALES_FORECAST: '00102',              // 销售预测（gzweuc002=00102，父分类 001 计划编程）：2026-12-06 页面从需求评审原样复制，左表来源改预测表 xmdcuc_t
  MAIN_SCHEDULE: '002',                 // 主计划排程（gzweuc002=002，父分类 001 计划编程）
  ELECTRONIC_MAIN_SCHEDULE: '00201',    // 电子主计划（菜单「主计划排程-电子」，gzweuc002=00201，父 001）：2026-12-02 页面从主计划排程原样复制
  SHOP_SCHEDULE: '003',                 // 车间计划排程（gzweuc002=003）
  MATERIAL_SCHEDULE: '00103',           // 物料齐套性检查（原物料计划排程，菜单已改名，gzweuc002=00103）
  MATERIAL_PLAN_SCHEDULE: '00104',      // 物料计划排程（新增模块，gzweuc002=00104）
  ATTENDANCE: '004',                    // 人事考勤（gzweuc002=004）
  DELIVERY: '005',                      // 供应商送货待收货（gzweuc002=005）
  BUDGET_ENTRY: '007',                  // 预算录入（gzweuc002=007，父分类 006 财务核算；本次未改号）
  BUDGET_REPORT: '007008',              // 预算报表（原 008 → 007008，父 007 预算录入）
  BUDGET_PURCHASE_PRICING: '007009',    // 预算采购核价录入（原 009 → 007009，父 007）
  BUDGET_PURCHASE_PRICING_REPORT: '007010', // 预算采购核价分析报表（原 010 → 007010，父 007）
  PRODUCT_PRICE_PENETRATION: '011',        // 产成品外购物料价格穿透（gzweuc002=011）
  MATERIAL_REQUISITION_TRACKING: '0030101',// 物料请购追踪（gzweuc002=0030101，父分类 00301 供应链）
  PERMISSION_SETTING: '008',               // 权限设置（原 007 → 008，父级 000；不再与预算录入同码）
  PERMISSION_MAINTENANCE: '00801',         // 权限维护（原 00701 → 00801，父 008）：页面仍是权限设置页；授权沿用 008
  MENU_MAINTENANCE: '00802',               // 菜单维护（原 00702 → 00802，父 008，gzweuc_t CRUD）：授权沿用 008
  PLANNER_COST_CENTER: '00803',            // 计划员成本中心维护（原 00703 → 00803，父 008）：授权沿用 008
  COST_CENTER_LEAD_DATE: '00804',          // 成本中心前置日期设置（父 008）：授权沿用 008
  PLAN_SCHEDULE_LOGIC: '00805'             // 计划排程逻辑（父 008，ooenuc_t CRUD）：2026-12-10 只读核对 gzweuc_t 确认编号 00805，授权沿用 008
}

/** 功能按钮类型（对应权限返回 gzypuc003） */
export const FUNC = {
  QUERY: '查询',
  SAVE: '保存',
  EDIT: '编辑',
  DELETE: '删除'
}

/**
 * 「编辑」权限涵盖的写功能集合。
 * 口径（2026-12-03 用户确认）：菜单权限配置为「编辑」，即代表该用户对该模块拥有
 * 编辑 / 修改 / 保存 / 删除 全部写权限，不必再单独配置「保存」「删除」。
 * 注意：编辑不涵盖「查询」，查询仍需单独授权（或配置 all）。
 */
const EDIT_IMPLIED_FUNCS = new Set([FUNC.EDIT, FUNC.SAVE, FUNC.DELETE])

/** 超级账号：拥有全部模块、全部功能的顶级权限（不依赖后端权限配置） */
export const SUPER_ACCOUNT = 'tiptop'

/**
 * 权限状态：
 *  modules      - 允许访问的模块编号集合（Set<string>）
 *  funcs        - 每个模块允许的功能：'all' 表示全部开放，否则为 Set<功能名>
 *  deptByModule - 每个模块的权限部门(gzypuc005)，'all' 表示该模块不限部门/业务员数据范围
 *  isSuper      - 是否为超级账号（tiptop）
 */
const state = reactive({
  loaded: false,
  userAccount: '',
  isSuper: false,
  modules: new Set(),
  funcs: new Map(),
  deptByModule: new Map()
})

/**
 * 登录后调用：向后端 /queryUserPermission 拉取权限明细并写入 state。
 * @param {Object} opts
 *  - gzypuc001 用户账号（必填）
 *  - gzypucent 企业代码，默认 '60'
 *  - gzypucld  营运据点，默认 'NBYL'
 */
export async function fetchUserPermission({ gzypuc001, gzypucent = '60', gzypucld = 'NBYL' } = {}) {
  state.modules.clear()
  state.funcs.clear()
  state.deptByModule.clear()
  state.userAccount = gzypuc001 || ''
  // 超级账号：跳过后端权限查询，直接开放所有模块与全部功能
  if (state.userAccount.trim().toLowerCase() === SUPER_ACCOUNT) {
    state.isSuper = true
    for (const mod of Object.values(MODULE)) {
      state.modules.add(mod)
      state.funcs.set(mod, 'all')
    }
    state.loaded = true
    return
  }
  state.isSuper = false
  try {
    const res = await queryUserPermission({ gzypuc001: gzypuc001 || '', gzypucent, gzypucld })
    const list = res.data?.list ?? []
    for (const item of list) {
      const mod = String(item.gzypuc002 ?? '').trim()
      const func = String(item.gzypuc003 ?? '').trim()
      const dept = String(item.gzypuc005 ?? '').trim()
      if (!mod) continue
      state.modules.add(mod)
      // 同一模块多行授权时，只要有一行配了 all，就按不限部门处理
      const oldDept = state.deptByModule.get(mod)
      if (dept.toLowerCase() === 'all' || !oldDept) {
        state.deptByModule.set(mod, dept)
      }
      if (!state.funcs.has(mod)) state.funcs.set(mod, new Set())
      if (func === 'all') {
        state.funcs.set(mod, 'all')        // 该模块全部功能开放
      } else if (func && state.funcs.get(mod) !== 'all') {
        state.funcs.get(mod).add(func)     // 仅开放指定功能
      }
    }
  } catch (e) {
    // 拉取失败：保守处理，不开放任何模块
    console.warn('获取用户权限失败:', e?.message || e)
  } finally {
    state.loaded = true
  }
}

/** 模块是否在权限范围内（菜单是否显示） */
export function canViewModule(moduleNo) {
  return state.modules.has(String(moduleNo))
}

/** 是否为超级账号（前端直接显示全部菜单，绕过白名单与 gzypuc_t 授权） */
export function isSuper() {
  return state.isSuper
}

/** 模块是否开放某功能按钮（查询/保存/编辑/删除） */
export function canFunc(moduleNo, func) {
  if (!canViewModule(moduleNo)) return false
  const f = state.funcs.get(String(moduleNo))
  if (f === 'all') return true
  if (f instanceof Set) {
    // 编辑权限涵盖编辑/修改/保存/删除：配了「编辑」即等于同时开放这些写功能
    if (f.has(FUNC.EDIT) && EDIT_IMPLIED_FUNCS.has(func)) return true
    return f.has(func)
  }
  return false
}

/**
 * 模块的数据范围是否为「全部」（gzypuc005 权限部门 = all）。
 * 口径（2026-12-09 用户确认）：主计划排程(002)/主计划排程-电子(00201)配 all 时，
 * 用户可查看、编辑、修改、保存全部业务员的主计划，不再受当前账号计划员/生产部门范围限制。
 */
export function hasAllDeptPermission(moduleNo) {
  if (state.isSuper) return true
  return String(state.deptByModule.get(String(moduleNo)) ?? '').trim().toLowerCase() === 'all'
}
