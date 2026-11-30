import axios from 'axios'

const api = axios.create({
  baseURL: (typeof window !== 'undefined' ? window.location.origin : '') + '/snapshot',
  timeout: 30000
})

const TOKEN = 'e6338a4acxw502kmf5dwr316ss8u0ymb'

/** 成本中心下拉：编码 ooeg001 + 名称 ooefl003(zh_CN)，返回 [{code, name}] */
export function queryPlannerCostCenters(cond = {}) {
  return api.post('/queryPlannerCostCenters', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL'
  })
}

/** 列表：oolfuc_t 员工-成本中心对照，带员工姓名与成本中心名称 */
export function queryOolfuc(cond = {}) {
  return api.post('/queryOolfuc', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    keyword: cond.keyword ?? '',
    costCenter: cond.costCenter ?? '',
    account: cond.account ?? ''   // 2026-11-28 支持按员工账号精确过滤（主计划页限定生产部门下拉用）
  })
}

/** 新增：account=员工账号，costCenter=成本中心编码 */
export function insertOolfuc(row) {
  return api.post('/insertOolfuc', {
    token: TOKEN,
    ent: row.ent ?? '60',
    site: row.site ?? 'NBYL',
    account: row.account ?? '',
    costCenter: row.costCenter ?? ''
  })
}

/** 编辑：oldAccount/oldCostCenter 定位原记录，account/costCenter 为新值（4 列都是主键） */
export function updateOolfuc(row) {
  return api.post('/updateOolfuc', {
    token: TOKEN,
    ent: row.ent ?? '60',
    site: row.site ?? 'NBYL',
    oldAccount: row.oldAccount ?? '',
    oldCostCenter: row.oldCostCenter ?? '',
    account: row.account ?? '',
    costCenter: row.costCenter ?? ''
  })
}

/** 删除：按业务主键 ent+site+account+costCenter */
export function deleteOolfuc(row) {
  return api.post('/deleteOolfuc', {
    token: TOKEN,
    ent: row.ent ?? '60',
    site: row.site ?? 'NBYL',
    account: row.account ?? '',
    costCenter: row.costCenter ?? ''
  })
}
