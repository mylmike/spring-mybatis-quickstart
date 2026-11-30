import axios from 'axios'

const api = axios.create({
  baseURL: (typeof window !== 'undefined' ? window.location.origin : '') + '/snapshot',
  timeout: 30000
})

const TOKEN = 'e6338a4acxw502kmf5dwr316ss8u0ymb'

/** 查询人员清单（ooag_t） */
export function queryPermissionStaff(cond = {}) {
  return api.post('/queryPermissionStaff', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    keyword: cond.keyword ?? ''
  })
}

/** 查询账号的菜单授权明细（管理用，含完整业务键） */
export function queryUserPermissionManage(cond = {}) {
  return api.post('/queryUserPermissionManage', {
    token: TOKEN,
    gzypucent: cond.gzypucent ?? '60',
    gzypucld: cond.gzypucld ?? 'NBYL',
    gzypuc001: cond.gzypuc001 ?? ''
  })
}

/**
 * 保存账号菜单授权（后端按业务键差异同步：新增/更新/删除）
 * @param {Object} cond { gzypucent, gzypucld, gzypuc001, list:[{gzypuc002,gzypuc003,gzypuc004,gzypuc005}] }
 */
export function saveUserPermission(cond = {}) {
  return api.post('/saveUserPermission', {
    token: TOKEN,
    gzypucent: cond.gzypucent ?? '60',
    gzypucld: cond.gzypucld ?? 'NBYL',
    gzypuc001: cond.gzypuc001 ?? '',
    list: cond.list ?? []
  })
}

/**
 * 删除授权：传 gzypuc002+gzypuc003 删单条；只传 gzypuc001 则清空该账号全部授权
 */
export function deleteUserPermission(cond = {}) {
  return api.post('/deleteUserPermission', {
    token: TOKEN,
    gzypucent: cond.gzypucent ?? '60',
    gzypucld: cond.gzypucld ?? 'NBYL',
    gzypuc001: cond.gzypuc001 ?? '',
    gzypuc002: cond.gzypuc002 ?? '',
    gzypuc003: cond.gzypuc003 ?? ''
  })
}
