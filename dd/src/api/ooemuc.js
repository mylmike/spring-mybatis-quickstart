import axios from 'axios'

const api = axios.create({
  baseURL: (typeof window !== 'undefined' ? window.location.origin : '') + '/snapshot',
  timeout: 30000
})

const TOKEN = 'e6338a4acxw502kmf5dwr316ss8u0ymb'

/** 列表：成本中心前置日期设置（ooemuc_t） */
export function queryOoemuc(cond = {}) {
  return api.post('/queryOoemuc', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    keyword: cond.keyword ?? '',
    costCenter: cond.costCenter ?? '',
    strategy: cond.strategy ?? ''
  })
}

/** 新增：costCenter=ooeg001，leadDays=ooemuc002，strategy=imaf013，reserveDays=ooemuc004，seq=ooemuc005 */
export function insertOoemuc(row) {
  return api.post('/insertOoemuc', {
    token: TOKEN,
    ent: row.ent ?? '60',
    site: row.site ?? 'NBYL',
    costCenter: row.costCenter ?? '',
    leadDays: row.leadDays ?? 0,
    strategy: row.strategy ?? '',
    reserveDays: row.reserveDays ?? 0,
    seq: row.seq ?? 0
  })
}

/** 编辑：oldCostCenter/oldStrategy 定位原记录（成本中心+补货策略是主键） */
export function updateOoemuc(row) {
  return api.post('/updateOoemuc', {
    token: TOKEN,
    ent: row.ent ?? '60',
    site: row.site ?? 'NBYL',
    oldCostCenter: row.oldCostCenter ?? '',
    oldStrategy: row.oldStrategy ?? '',
    costCenter: row.costCenter ?? '',
    leadDays: row.leadDays ?? 0,
    strategy: row.strategy ?? '',
    reserveDays: row.reserveDays ?? 0,
    seq: row.seq ?? 0
  })
}

/** 删除：按业务主键 ent+site+成本中心+补货策略 */
export function deleteOoemuc(row) {
  return api.post('/deleteOoemuc', {
    token: TOKEN,
    ent: row.ent ?? '60',
    site: row.site ?? 'NBYL',
    costCenter: row.costCenter ?? '',
    strategy: row.strategy ?? ''
  })
}
