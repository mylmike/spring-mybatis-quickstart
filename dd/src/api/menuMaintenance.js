import axios from 'axios'

const api = axios.create({
  baseURL: (typeof window !== 'undefined' ? window.location.origin : '') + '/snapshot',
  timeout: 30000
})

const TOKEN = 'e6338a4acxw502kmf5dwr316ss8u0ymb'

/**
 * 菜单维护（gzweuc_t）接口封装。
 * 该表只有账套 ent、没有据点 site，请求体不要传 site。
 * operator/deptNo 用于后端写审计列 gzweuccrtid/gzweuccrtdp/gzweucmodid（可为空，后端会截断到字段长度）。
 */

/** 列表：ent 默认 60，parentCode/keyword 可选 */
export function queryGzweuc(cond = {}) {
  return api.post('/queryGzweuc', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    parentCode: cond.parentCode ?? '',
    keyword: cond.keyword ?? ''
  })
}

/** 新增：parentCode=上阶编号，menuCode=自身编号，seq=显示顺序(数字)，name=菜单名称 */
export function insertGzweuc(row) {
  return api.post('/insertGzweuc', {
    token: TOKEN,
    ent: row.ent ?? '60',
    parentCode: row.parentCode ?? '',
    menuCode: row.menuCode ?? '',
    seq: row.seq ?? 0,
    name: row.name ?? '',
    stus: row.stus ?? 'Y',
    operator: row.operator ?? '',
    deptNo: row.deptNo ?? ''
  })
}

/** 编辑：自身编号不可改，oldParentCode 定位原行，parentCode 为新上阶 */
export function updateGzweuc(row) {
  return api.post('/updateGzweuc', {
    token: TOKEN,
    ent: row.ent ?? '60',
    oldParentCode: row.oldParentCode ?? '',
    parentCode: row.parentCode ?? '',
    menuCode: row.menuCode ?? '',
    seq: row.seq ?? 0,
    name: row.name ?? '',
    stus: row.stus ?? 'Y',
    operator: row.operator ?? '',
    deptNo: row.deptNo ?? ''
  })
}

/** 删除：业务主键 ent + parentCode + menuCode */
export function deleteGzweuc(row) {
  return api.post('/deleteGzweuc', {
    token: TOKEN,
    ent: row.ent ?? '60',
    parentCode: row.parentCode ?? '',
    menuCode: row.menuCode ?? ''
  })
}
