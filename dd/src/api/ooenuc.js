import axios from 'axios'

// 与 ooemuc.js / plannerCostCenter.js 保持同一套 baseURL、TOKEN 口径（后端拦截器统一校验 token）
const api = axios.create({
  baseURL: (typeof window !== 'undefined' ? window.location.origin : '') + '/snapshot',
  timeout: 30000
})

const TOKEN = 'e6338a4acxw502kmf5dwr316ss8u0ymb'

/** 列表：计划排程逻辑（ooenuc_t）
 *  查询条件：ent 账套(默认60) / site 营运据点(默认NBYL) / keyword 逻辑编号|逻辑名|节点排序|节点名称模糊 */
export function queryOoenuc(cond = {}) {
  return api.post('/queryOoenuc', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    keyword: cond.keyword ?? ''
  })
}

/** 新增：001=逻辑编号 002=逻辑名 003=节点排序 004=节点名称 005=生产周期 006=备注 */
export function insertOoenuc(row) {
  return api.post('/insertOoenuc', {
    token: TOKEN,
    ent: row.ent ?? '60',
    site: row.site ?? 'NBYL',
    logicNo: row.logicNo ?? '',
    logicName: row.logicName ?? '',
    nodeOrder: row.nodeOrder ?? 0,
    nodeName: row.nodeName ?? '',
    productionCycle: row.productionCycle ?? 0,
    remark: row.remark ?? ''
  })
}

/** 编辑：三列业务主键可改，用 old* 定位原记录，避免改主键时找不到行 */
export function updateOoenuc(row) {
  return api.post('/updateOoenuc', {
    token: TOKEN,
    ent: row.ent ?? '60',
    site: row.site ?? 'NBYL',
    oldLogicNo: row.oldLogicNo ?? '',
    oldLogicName: row.oldLogicName ?? '',
    oldNodeOrder: row.oldNodeOrder ?? 0,
    logicNo: row.logicNo ?? '',
    logicName: row.logicName ?? '',
    nodeOrder: row.nodeOrder ?? 0,
    nodeName: row.nodeName ?? '',
    productionCycle: row.productionCycle ?? 0,
    remark: row.remark ?? ''
  })
}

/** 删除：按业务主键 ent + site + 逻辑编号 + 逻辑名 + 节点排序 */
export function deleteOoenuc(row) {
  return api.post('/deleteOoenuc', {
    token: TOKEN,
    ent: row.ent ?? '60',
    site: row.site ?? 'NBYL',
    logicNo: row.logicNo ?? '',
    logicName: row.logicName ?? '',
    nodeOrder: row.nodeOrder ?? 0
  })
}
