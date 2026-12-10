import axios from 'axios'

const api = axios.create({
  baseURL: (typeof window !== 'undefined' ? window.location.origin : '') + '/snapshot',
  timeout: 30000
})

/**
 * 用户登录
 * @param {Object} params - { username, password }
 */
export function login(params) {
  return api.post('/auth', params)
}

/**
 * 获取待排程工单列表
 * @param {Object} cond - 查询条件
 *   - orderNo     订单号
 *   - orderSeq    订单序号 (sfaa023)，仅传值时才发送
 *   - sfaa068     成本中心编号
 *   - sfaadocno   工单号
 *   - sfaa010     生产料号
 *   - sfaaent     企业代码（默认 60）
 *   - sfaasite    营运据点（默认 NBYL）
 *   - rowMax      上限（默认 200，<=2000；车间排程左表固定传 2000）
 *   - sfaastus    工单状态码（如 'C,F,M,N'），仅传值时才发送
 */
export function fetchPendingOrders(cond = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    sfaaent: cond.sfaaent ?? '60',
    sfaasite: cond.sfaasite ?? 'NBYL',
    orderNo: cond.orderNo ?? '',
    sfaa068: cond.sfaa068 ?? '',
    sfaadocno: cond.sfaadocno ?? '',
    sfaa010: cond.sfaa010 ?? '',
    rowMax: cond.rowMax ?? 200
  }
  if (cond.orderSeq) body.sfaa023 = cond.orderSeq
  if (cond.sfaastus) body.sfaastus = cond.sfaastus
  // 扩展查询条件（开单/预计开工/预计完工 日期范围），仅传值时发送
  const orderDateKeys = ['sfaadocdt_start', 'sfaadocdt_end', 'sfaa019_start', 'sfaa019_end', 'sfaa020_start', 'sfaa020_end']
  orderDateKeys.forEach(k => { if (cond[k]) body[k] = cond[k] })
  return api.post('/queryOrder', body)
}

/**
 * 查询可排程工单（用于右表工单号下拉）
 * @param {Object} cond
 *   - sfaaent   企业代码（默认 60）
 *   - sfaasite  营运据点（默认 NBYL）
 *   - sfaa010   品号（必填，当前行品号）
 *   - sfaastus  状态码（默认 'M,F,N,C'）
 *   - sfaa022   来源单号（订单号，关联用，仅传值时发送）
 *   - sfaa023   来源序号（订单序号，关联用，仅传值时发送）
 *   - includeNoSourceStock 最后一层兜底：true 时后端额外返回「不按来源单号过滤」的计划档库存行
 * 注：sfaadocno(工单号) 不发送；sfaa022/sfaa023 仅调用方（关联）传入时才发送，下拉框不传
 * 返回 master[]：sfaadocno / sfaa010 / sfaa012 / kpsl(可排数量) /
 *                sfaa050 / sfaa019 / sfaa020 / sfaa068
 */
export function fetchSchedulableWorkOrders(cond = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    sfaaent: cond.sfaaent ?? '60',
    sfaasite: cond.sfaasite ?? 'NBYL',
    sfaa010: cond.sfaa010 ?? '',
    sfaastus: cond.sfaastus ?? 'M,F,N,C'
  }
  if (cond.sfaa022) body.sfaa022 = cond.sfaa022
  if (cond.sfaa023) body.sfaa023 = cond.sfaa023
  // 2026-11-27 自动适配最后一层兜底：库存行不再限定「来源单号为空/等于当前订单」才返回
  if (cond.includeNoSourceStock) body.includeNoSourceStock = 'Y'
  return api.post('/querySchedulableWorkOrders', body)
}

/**
 * 查询可排工单（关联订单专用，与绑定工单下拉分开，避免混用导致出错）
 * @param {Object} cond - sfaaent / sfaasite / sfaa010 品号 / sfaastus 状态码 /
 *   sfaa022 来源单号(订单号) / sfaa023 来源序号(订单序号)
 * 返回 master[]：sfaadocno / sfaa010 / sfaa012 / kpsl(可排数量) /
 *                sfaa050 / sfaa019 / sfaa020 / sfaa068
 */
export function queryWorkOrderBySource(cond = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    sfaaent: cond.sfaaent ?? '60',
    sfaasite: cond.sfaasite ?? 'NBYL',
    sfaa010: cond.sfaa010 ?? '',
    sfaastus: cond.sfaastus ?? 'M,F,N,C'
  }
  if (cond.sfaa022) body.sfaa022 = cond.sfaa022
  if (cond.sfaa023) body.sfaa023 = cond.sfaa023
  return api.post('/queryWorkOrderBySource', body)
}

/**
 * 批量关联工单（2026-12-01 P0-2 优化）：一次请求处理多组 (sfaa010, sfaa022, sfaa023)，
 * 每组返回对应的关联工单列表，替代前端逐 key N 次串行调用。
 * keys: [{ sfaa010, sfaa022, sfaa023 }, ...]，单批建议 ≤200。
 * 返回 data: [{ sfaa010, sfaa022, sfaa023, master: [...] }] —— 按 key 分组。
 */
export function batchQueryWorkOrderBySource(cond = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    sfaaent: cond.sfaaent ?? '60',
    sfaasite: cond.sfaasite ?? 'NBYL',
    sfaastus: cond.sfaastus ?? '',
    keys: cond.keys ?? []
  }
  return api.post('/batchQueryWorkOrderBySource', body)
}

/**
 * 批量候选工单（2026-12-01 P0-2 优化）：一次请求按品号列表批量查询 sfaa_t 候选工单，
 * 返回按品号分组的结果。items: 去重后的品号数组，单批建议 ≤200。
 * 返回 data: [{ sfaa010, master: [...] }] —— 按品号分组。
 */
export function batchQuerySchedulableWorkOrders(cond = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    sfaaent: cond.sfaaent ?? '60',
    sfaasite: cond.sfaasite ?? 'NBYL',
    sfaastus: cond.sfaastus ?? '',
    items: cond.items ?? [],
    stockKeys: cond.stockKeys ?? []
  }
  return api.post('/batchQuerySchedulableWorkOrders', body)
}

/**
 * 删除已排程明细（/deleteSfahuc）
 * @param {Object} cond - sfahucent / sfahucsite / sfahuc001 工单号 /
 *   sfahuc002 品号 / sfahuc008 成本中心 / sfahuc004 订单号 / sfahuc005 订单序号
 */
export function deleteSfahucSchedule(cond = {}) {
  return api.post('/deleteSfahuc', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    sfahucent: cond.sfahucent ?? '60',
    sfahucsite: cond.sfahucsite ?? 'NBYL',
    sfahuc001: cond.sfahuc001 ?? '',
    sfahuc002: cond.sfahuc002 ?? '',
    sfahuc008: cond.sfahuc008 ?? '',
    sfahuc004: cond.sfahuc004 ?? '',
    sfahuc005: cond.sfahuc005 ?? ''
  })
}

/**
 * 查询订单项已排数量
 * @param {Object} cond
 *   - sfahucent  企业代码（默认 60）
 *   - sfahucsite 营运据点（默认 NBYL）
 *   - sfahuc004  订单号（必填）
 *   - sfahuc005  订单序号（必填）
 *   - sfahuc002  品号（必填）
 * 返回：{ ypgds 已排数量, sfahuc004, sfahuc005, success }
 */
export function queryOrderScheduledQty(cond = {}) {
  return api.post('/queryOrderScheduledQty', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    sfahucent: cond.sfahucent ?? '60',
    sfahucsite: cond.sfahucsite ?? 'NBYL',
    sfahuc004: cond.sfahuc004 ?? '',
    sfahuc005: cond.sfahuc005 ?? '',
    sfahuc002: cond.sfahuc002 ?? ''
  })
}

/**
 * 批量查询订单行各品号已排工单数量（/batchQueryOrderScheduledQty）：
 * 一次返回多个订单行所有品号的已排数量，替代逐行 queryOrderScheduledQty。
 * @param {Object} cond - { sfahucent, sfahucsite, pairs: [{ no, seq }] }
 */
export function batchQueryOrderScheduledQty(cond = {}) {
  return api.post('/batchQueryOrderScheduledQty', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    sfahucent: cond.sfahucent ?? '60',
    sfahucsite: cond.sfahucsite ?? 'NBYL',
    pairs: Array.isArray(cond.pairs) ? cond.pairs : []
  })
}

/**
 * 批量查询订单未排量：orderUnscheduledQty = orderqty - SUM(sfakuc016)
 * @param {Object} cond
 *   - sfahucent  企业代码（默认 60）
 *   - sfahucsite 营运据点（默认 NBYL）
 *   - items      数组，每项 { sfahuc004 订单号, sfahuc005 订单序号, sfahuc002 品号, orderqty 订单需求量 }
 * 返回：{ list: [{ sfahuc004, sfahuc005, sfahuc002, ypgds, orderUnscheduledQty }] }
 */
export function queryOrderUnscheduledQty(cond = {}) {
  return api.post('/queryOrderUnscheduledQty', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    sfahucent: cond.sfahucent ?? '60',
    sfahucsite: cond.sfahucsite ?? 'NBYL',
    items: cond.items ?? []
  })
}

/**
 * 批量查询请购单可排数量：reqSchedulableQty = 请购单数量(pmdb006) - SUM(sfakuc016)
 * @param {Object} cond
 *   - sfakucent   企业代码（默认 60）
 *   - sfakucsite  营运据点（默认 NBYL）
 *   - items       数组，每项 { sfakuc001 请购单号, sfakuc0012 请购序号, sfakuc002 品号 }
 * 返回：{ list: [{ sfakuc001, sfakuc0012, sfakuc002, reqSchedulableQty }] }
 */
export function queryRequisitionSchedulableQty(cond = {}) {
  return api.post('/queryRequisitionSchedulableQty', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    sfakucent: cond.sfakucent ?? '60',
    sfakucsite: cond.sfakucsite ?? 'NBYL',
    items: cond.items ?? []
  })
}

/**
 * 保存排程工单
 * @param {Array} list - 排程列表数据
 */
export function saveSchedule(list, userid = '') {
  return api.post('/saveSfahuc', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    userid,
    list
  })
}

/**
 * 车间计划排程「审核 / 取消审核」-> 推送勾选行到泛微 OA 审核流程(workflowId 94021)
 * 两个动作共用同一条流程，只靠主表 lb(类别) 区分：0=锁定(审核) / 1=解锁(取消审核)
 * @param {Array} list - [{ sourceOrderNo, sourceSeq, workOrderNo, itemNo, itemName, itemSpec,
 *                          startDate, endDate, productionQty, stockInQty, balanceQty }]
 * @param {String} userid - 当前登录账号，用于关联 ooag_t 取 OA 申请人/部门
 * @param {String} lb - '0' 审核 / '1' 取消审核
 */
export function submitScheduleAuditToOa(list, userid = '', lb = '1') {
  return api.post('/submitScheduleAuditToOa', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    userid,
    lb,
    list
  })
}

/** 兼容旧调用名：取消审核（解锁） */
export function submitCancelAuditToOa(list, userid = '') {
  return submitScheduleAuditToOa(list, userid, '1')
}

/**
 * 车间计划排程「审核」联动：把工单状态从 已审核(Y) 更新为 已发放(F)
 * 后端仅在 sfaa_t.sfaastus='Y' 时更新，其余状态保持不变
 * @param {Array} list - [{ workOrderNo, ent?, site? }]
 */
export function releaseSfaaOnAudit(list) {
  return api.post('/releaseSfaaOnAudit', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    list
  })
}

/**
 * 保存每日计划数量（工单号 + 产线 + 日期）
 * @param {Array} list - [{ sfajucent, sfajucsite, sfajuc001, sfajuc004, sfajuc007, sfajuc003 }]
 */
export function saveDailyPlan(list) {
  return api.post('/saveSfajucDailyPlan', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    list
  })
}

/**
 * 查询每日计划数量
 * @param {Object} params - { sfajuc001 工单号, sfajuc004 产线, sfajuc007 日期(可空=查全部) }
 */
export function queryDailyPlan(params = {}) {
  return api.post('/querySfajucDailyPlan', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    sfajuc001: params.sfajuc001 ?? '',
    sfajuc004: params.sfajuc004 ?? '',
    sfajuc007: params.sfajuc007 ?? ''
  })
}

/**
 * 查询已保存的排程明细
 * @param {string} docNo - 单号
 * @param {string} sfahuc008 - 成本中心编号
 */
/**
 * 查询已保存排程明细（querySfahuc）
 * 仅发送单头中已填写的条件，未填写的字段不发送到后端
 * @param {Object} cond
 *   - enterpriseCode 企业代码 (sfahucent)
 *   - site           营运据点 (sfahucsite)
 *   - costCenter     成本中心 (sfahuc008)
 *   - customerOrderNo 订单号 (sfahuc004)
 *   - orderSeq       订单序号 (sfahuc005)
 *   - workOrderNo    工单号 (sfahuc001)
 */
export function fetchSavedSchedule(cond = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb'
  }
  if (cond.enterpriseCode) body.sfahucent = cond.enterpriseCode
  if (cond.site) body.sfahucsite = cond.site
  if (cond.costCenter) body.sfahuc008 = cond.costCenter
  if (cond.customerOrderNo) body.sfahuc004 = cond.customerOrderNo
  if (cond.orderSeq) body.sfahuc005 = cond.orderSeq
  if (cond.workOrderNo) body.sfahuc001 = cond.workOrderNo
  // 扩展查询条件（开单/预计开工/预计完工 日期范围 + 状态码），仅传值时发送
  // 生产日期 prod_start/prod_end 已下线：与预计开工/完工字段重复且默认过滤最近 7 天，界面已移除
  const sfahucDateKeys = ['sfaadocdt_start', 'sfaadocdt_end', 'sfaa019_start', 'sfaa019_end', 'sfaa020_start', 'sfaa020_end', 'sfaastus']
  sfahucDateKeys.forEach(k => { if (cond[k]) body[k] = cond[k] })
  return api.post('/querySfahuc', body)
}

/**
 * 查询已保存排程明细（主计划排程右侧明细表用）
 * 始终发送账套 sfahucent 与营运据点 sfahucsite 作为条件，
 * 并按单头订单号(sfahuc004) + 订单序号(sfahuc005) 过滤。
 * @param {Object} cond
 *   - sfahucent  企业代码（默认 60）
 *   - sfahucsite 营运据点（默认 NBYL）
 *   - sfahuc004  订单号（单头订单号）
 *   - sfahuc005  订单序号（单头订单序号）
 *   - sfahuc008  成本中心（可选）
 *   - sfahuc001  工单号（可选）
 */
export function querySfahucSchedule(cond = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    sfahucent: cond.sfahucent ?? '60',
    sfahucsite: cond.sfahucsite ?? 'NBYL',
    sfahuc004: cond.sfahuc004 ?? '',
    sfahuc005: cond.sfahuc005 ?? ''
  }
  if (cond.sfahuc008) body.sfahuc008 = cond.sfahuc008
  if (cond.sfahuc001) body.sfahuc001 = cond.sfahuc001
  if (cond.sfahuc002) body.sfahuc002 = cond.sfahuc002          // 品号（2026-11-26 右表查询）
  if (cond.costCenterName) body.costCenterName = cond.costCenterName // 成本中心名称模糊（2026-11-26）
  return api.post('/querySfahuc', body)
}

/**
 * 批量 sfahuc 排程明细查询（/batchQuerySfahuc）：按多个订单号 IN 一次查出所有排程明细，
 * 代替前端串行 N 次 querySfahucSchedule。返回结构与 /querySfahuc 完全一致。
 */
export function batchQuerySfahuc(cond = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    sfahucent: cond.sfahucent ?? '60',
    sfahucsite: cond.sfahucsite ?? 'NBYL'
  }
  if (Array.isArray(cond.orders)) body.orders = cond.orders
  if (Array.isArray(cond.orderNos)) body.orderNos = cond.orderNos
  if (Array.isArray(cond.orderSeqs)) body.orderSeqs = cond.orderSeqs
  if (Array.isArray(cond.pairs)) body.pairs = cond.pairs
  return api.post('/batchQuerySfahuc', body)
}

/**
 * 批量删除排程明细（/batchDeleteSfahuc）：一次 HTTP 删除多行（保存前撤销的行）。
 * @param {Array} list - [{ sfahucent, sfahucsite, sfahuc001, sfahuc002, sfahuc008, sfahuc004, sfahuc005 }]
 */
export function batchDeleteSfahuc(list = []) {
  return api.post('/batchDeleteSfahuc', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    list: (Array.isArray(list) ? list : []).map(c => ({
      sfahucent: c.sfahucent ?? '60',
      sfahucsite: c.sfahucsite ?? 'NBYL',
      sfahuc001: c.sfahuc001 ?? '',
      sfahuc002: c.sfahuc002 ?? '',
      sfahuc008: c.sfahuc008 ?? '',
      sfahuc004: c.sfahuc004 ?? '',
      sfahuc005: c.sfahuc005 ?? ''
    }))
  })
}

/**
 * 2026-12-03 重排前清理：查同一「订单号+序号+品号」下的自动匹配行与占位行。
 * 查到后用 batchDeleteSfahuc 删除，再重算订单已排量，避免旧自动行占满额度。
 * @param {Object} cond - { sfahucent, sfahucsite, orders:[{no,seq,item}] }
 */
export function queryAutoScheduleRows(cond = {}) {
  return api.post('/queryAutoScheduleRows', {
    token: TOKEN,
    sfahucent: cond.sfahucent ?? '60',
    sfahucsite: cond.sfahucsite ?? 'NBYL',
    orders: Array.isArray(cond.orders) ? cond.orders : []
  })
}

/**
 * 2026-12-03 可供应库存：SUM(inag008) - SUM(sfakuc016 where 开工日期<右表预计开工日)。
 * @param {Object} cond - { ent, site, pairs:[{itemno,planStart}] }
 * @returns {Promise} - { success, list:[{itemno,planStart,availqty}] }
 */
export function queryAvailableStockByItems(cond = {}) {
  return api.post('/queryAvailableStockByItems', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    pairs: Array.isArray(cond.pairs) ? cond.pairs : []
  })
}

/**
 * 批量品号基础信息查询（/queryItemBasicInfoBatch）：按多个品号 IN 一次查出所有标准工时并算 UPPH，
 * 代替前端 fillUpph N 次单请求。
 */
export function queryItemBasicInfoBatch(cond = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    imaeent: cond.imaeent ?? '60',
    imaesite: cond.imaesite ?? 'NBYL',
    items: cond.items ?? []
  }
  return api.post('/queryItemBasicInfoBatch', body)
}

/**
 * 保存主计划排程明细（批量插入/更新 sfahuc 表）
 * @param {Array} list 行数据数组，每行字段见 querySfahucSchedule 返回结构
 *   sfahuc001(工单号) + sfahuc002(品号) 为判重主键
 *   可选：sfahucdocno/sfahucseq/sfahuc003/sfahuc004/sfahuc005/sfahuc006/sfahuc007/sfahuc008/sfahuc009/sfahuc010/sfahuc011
 */
export function saveSfahucSchedule(list = [], confirmOverSchedule = false) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    sfahucent: '60',
    sfahucsite: 'NBYL',
    // 操作人：登录时保存的当前账号ID（ooag001），后端写入 sfahuccrtid/sfahucmodid
    userid: typeof localStorage !== 'undefined'
      ? (localStorage.getItem('userAccount') || (() => {
          try { return JSON.parse(localStorage.getItem('deptInfo') || '{}')?.username || '' } catch (e) { return '' }
        })())
      : '',
    // 当前登录账号所在部门编号（deptInfo.deptNo，如 A30）：后端 insert 时 generation 单号「yyyyMMdd_部门编号」写入 sfahucdocno
    deptNo: typeof localStorage !== 'undefined'
      ? (() => { try { return JSON.parse(localStorage.getItem('deptInfo') || '{}')?.deptNo || '' } catch (e) { return '' } })()
      : '',
    // 排程数量超出订单需求 10 个以内时，用户确认继续保存后带 true 重提交
    confirmOverSchedule,
    list: list.map(r => ({
      // 右表行号：仅用于后端失败提示定位（非 sfahuc_t 字段）
      _rowNo: r._rowNo ?? '',
      sfahucent: r.sfahucent ?? '60',
      sfahucsite: r.sfahucsite ?? 'NBYL',
      sfahuc001: r.sfahuc001 ?? '',
      sfahuc002: r.sfahuc002 ?? '',
      sfahucdocno: r.sfahucdocno ?? '',
      sfahucseq: r.sfahucseq ?? '',
      sfahuc003: r.sfahuc003 ?? '',
      sfahuc004: r.sfahuc004 ?? '',
      sfahuc005: r.sfahuc005 ?? '',
      sfahuc006: r.sfahuc006 ?? '',
      sfahuc007: r.sfahuc007 ?? '',
      sfahuc008: r.sfahuc008 ?? '',
      sfahuc009: r.sfahuc009 ?? '',
      sfahuc010: r.sfahuc010 ?? '',
      sfahuc011: r.sfahuc011 ?? '',
      sfahuc016: r.sfahuc016 ?? '',
      sfahuc022: r.sfahuc022 ?? '',
      sfahuc023: r.sfahuc023 ?? '',  // 是否计划排程自动匹配（Y/N）
      sfahuc025: r.sfahuc025 ?? '',  // 上级工单号（2026-12-04，直接上阶完整工单号串；多张空格分隔）
      sfahuc029: r.sfahuc029 ?? '',  // 上阶品号（2026-12-09 新列，计算时与上级工单号一起带出；漏传会丢列）
      sfahuc026: r.sfahuc026 ?? '',  // BOM层级（2026-11-26）
      sfahuc028: r.sfahuc028 ?? ''   // 需求数量（2026-12-04，批处理逐阶计算结果）
    }))
  }
  return api.post('/saveSfahuc', body)
}

/**
 * 「从订单获取」时批量关联 sfaa_t 工单：工单号空格串/最早开工/最晚完工/生产数量合计
 * @param {Array} items [{docNo, docSeq, itemNo}]
 */
export function linkWorkOrdersForPlan(items = [], ent = '60', site = 'NBYL') {
  return api.post('/linkWorkOrdersForPlan', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: ent || '60',
    site: site || 'NBYL',
    items: items.map(r => ({ docNo: r.docNo, docSeq: r.docSeq, itemNo: r.itemNo }))
  })
}

/**
 * 2026-12-03 主计划 Excel 导入专用：工单号+订单序号都留空时，按 订单号+品号 从 sfaa_t 适配工单。
 * 后端按 sfaa022=docNo and sfaa010=itemNo 查，返回 [{docNo, itemNo, docSeq, workOrder, qty}]；
 * 一张工单一行，前端按 docSeq(sfaa023) 拆行，qty 取 sfaa012（sfaa010 是品号不是数量）。
 * @param {Array} items [{docNo, itemNo}]
 */
export function matchWorkOrdersForPlanImport(items = [], ent = '60', site = 'NBYL') {
  return api.post('/matchPlanWorkOrdersByOrderItem', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: ent || '60',
    site: site || 'NBYL',
    items: items.map(r => ({ docNo: r.docNo, itemNo: r.itemNo }))
  })
}

/**
 * 主计划排程档（sfaguc_t）查询：POST /querySfagucMain
 * 2026-11-25 新增，位于「未交订单」与「BOM 展开表」之间的主计划表数据来源。
 */
export function querySfagucMain(ent = '60', site = 'NBYL', cond = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: ent || '60',
    site: site || 'NBYL'
  }
  // 主计划表上方「查询」按钮的可选条件（空值不传后端）
  if (cond.docNo) body.docNo = cond.docNo
  if (cond.docSeq) body.docSeq = cond.docSeq
  if (cond.itemNo) body.itemNo = cond.itemNo
  if (cond.workOrderNo) body.workOrderNo = cond.workOrderNo
  // 2026-11-27 主计划查询新增条件
  if (cond.planDateStart) body.planDateStart = cond.planDateStart
  if (cond.planDateEnd) body.planDateEnd = cond.planDateEnd
  if (cond.costCenter) body.costCenter = cond.costCenter
  if (cond.prodDept) body.prodDept = cond.prodDept
  return api.post('/querySfagucMain', body)
}

/**
 * 2026-11-27 主计划查询下拉：成本中心(ooeg003='3') / 生产部门(全部)
 * 编号=ooeg001，显示值=ooefl003 部门名称（2026-11-27 修正，原用 ooefl004）
 */
export function queryPlanDeptOptions(params = {}) {
  return api.post('/queryPlanDeptOptions', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: params.ent ?? '60',
    site: params.site ?? 'NBYL',
    ooeg003: params.ooeg003 ?? ''
  })
}

/**
 * 保存主计划排程档（sfamuc_t 全字段，5 列主键：账套+据点+订单号+序号+品号；JSON key 仍用 sfaguc* 兼容）
 * @param {Array} list 每行 sfaguc002(订单号)/sfaguc005(序号)/sfaguc006(品号) 必填，其余数量/日期可空
 */
export function saveSfagucMain(list = [], ent = '60', site = 'NBYL') {
  return api.post('/saveSfagucMain', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: ent || '60',
    site: site || 'NBYL',
    list: list.map(r => ({
      sfagucseq: r.sfagucseq ?? '',  // 2026-11-27 新增序号列（DB sfamucseq）
      sfaguc002: r.sfaguc002 ?? '',
      sfaguc003: r.sfaguc003 ?? '',
      sfaguc004: r.sfaguc004 ?? '',
      sfaguc005: r.sfaguc005 ?? '',
      sfaguc006: r.sfaguc006 ?? '',
      sfaguc007: r.sfaguc007 ?? '',
      sfaguc008: r.sfaguc008 ?? '',
      sfaguc009: r.sfaguc009 ?? '',
      sfaguc010: r.sfaguc010 ?? '',
      sfaguc011: r.sfaguc011 ?? '',
      sfaguc012: r.sfaguc012 ?? '',
      sfaguc013: r.sfaguc013 ?? '',
      sfaguc014: r.sfaguc014 ?? '',
      sfaguc015: r.sfaguc015 ?? '',  // 线体（2026-11-26）
      sfaguc016: r.sfaguc016 ?? '',  // 成本中心编号（2026-11-26）
      sfaguc017: r.sfaguc017 ?? ''   // 人数配置（2026-11-26）
    }))
  })
}

/** 删除主计划排程档一行：按 5 列主键定位 */
export function deleteSfagucMain({ ent, site, docNo, docSeq, itemNo }) {
  return api.post('/deleteSfagucMain', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: ent || '60',
    site: site || 'NBYL',
    docNo: docNo || '',
    docSeq: docSeq || '',
    itemNo: itemNo || ''
  })
}

/**
 * 按 订单号 + 订单序号 + 工单号 查数据库是否已存在该排程记录
 * 返回 master 数组，若非空则说明数据库已有该记录
 */
export function querySfahucExists({ orderNo, orderSeq, workOrderNo }) {
  return api.post('/querySfahuc', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    sfahucdocno: '',
    sfahuc008: '',
    sfahuc004: orderNo || '',
    sfahuc005: orderSeq || '',
    sfahuc001: workOrderNo || ''
  })
}

/**
 * 删除排程明细
 * @param {Object} data - 删除条件
 */
export function deleteSchedule(data) {
  return api.post('/deleteSfahuc', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ...data
  })
}

/**
 * 查询 BOM 结构树（/queryOrderBom）
 * @param {Object} params
 *   - xmdddocno 订单号
 *   - xmdd001   品号
 *   - xmddseq   订单序号
 *   - imaf013   补货策略：'2'=只返回自制件；不传该字段(或 '') 则由后端返回全部下阶（含采购件/委外件）
 *               注意：此处不再默认带 '2'，调用方需显式传入以表达过滤意图
 *   - x_flag    'N' = 不展示虚拟件，且虚拟件的下阶上移到其父级；默认传 'N'
 *   - ent / site 默认 60 / NBYL
 * @returns {Promise} - { tree: [...], flat: [...], total, success }
 */
export function fetchBomTree(params = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: params.ent ?? '60',
    site: params.site ?? 'NBYL',
    xmdddocno: params.xmdddocno ?? '',
    xmddseq: params.xmddseq ?? '',
    xmdd001: params.xmdd001 ?? '',
    x_flag: params.x_flag ?? 'N'
  }
  // 备单来源：传入 psabdocno 时后端走 psab_t 取根节点（按备单中的品号展开 BOM），
  // 工单关联 sfaa022=备单号、已排数量 sfahuc004=备单号，与订单来源逻辑一致
  if (params.psabdocno) body.psabdocno = params.psabdocno
  if (params.psabseq) body.psabseq = params.psabseq
  if (params.psab001) body.psab001 = params.psab001
  // 销售预测来源（2026-12-06）：根节点从 xmdcuc_t 取，单号='YL'+开单日(YYYY/MM/DD)、序号=xmdcucseq(项次)
  if (params.xmdcucdocno) body.xmdcucdocno = params.xmdcucdocno
  if (params.xmdcucseq) body.xmdcucseq = params.xmdcucseq
  if (params.xmdcuc001) body.xmdcuc001 = params.xmdcuc001
  // 2026-12-07 预测表主键第 4 列：预计交货日，同项次不同交货日必须分开定位
  if (params.xmdcuc002) body.xmdcuc002 = params.xmdcuc002
  // 期初数据（表 K：A=订单号 B=订单序号 C=品号）：根节点按 C 品号展开
  if (params.kdocno) body.kdocno = params.kdocno
  if (params.kseq) body.kseq = params.kseq
  if (params.kitem) body.kitem = params.kitem
  // imaf013 仅当显式传入非空值时才发送：
  // 主计划排程传 '2'（只返回自制件）；物料计划排程不传（返回全部下阶，含采购件）
  if (params.imaf013) body.imaf013 = params.imaf013
  return api.post('/queryOrderBom', body)
}

/**
 * 批量 BOM 展开（/batchQueryOrderBom）：一次请求处理多条订单，所有订单共享 BOM 子件缓存，
 * 预查询（sfaa_t/sfahuc_t/qgd/ypgds/根节点字典）都用 IN 条件批量一次查完，
 * 相比前端串行调 N 次 fetchBomTree，后端 SQL 次数从 O(N×K) 降到 O(N+K)。
 * @param {Object} params
 *   - orders: [{ xmdddocno, xmddseq, xmdd001 }, ...]  批量订单行（建议 ≤50）
 *   - imaf013 / x_flag / ent / site / lang  同 fetchBomTree
 * @returns {Promise} - { tree, flat, total, timing, success }
 */
export function fetchBatchBomTree(params = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: params.ent ?? '60',
    site: params.site ?? 'NBYL',
    imaf013: params.imaf013 ?? '2',
    x_flag: params.x_flag ?? 'N',
    lang: params.lang ?? 'zh_CN',
    orders: params.orders ?? []
  }
  return api.post('/batchQueryOrderBom', body)
}

/**
 * 电子主计划批处理（2026-12-02）：提交后由后端异步执行
 *   批量展开 → 生成排程明细 → 自动调整适配生产日期 → 保存 → 推送 OA(10021)。
 * 只传主计划勾选行的业务键和主表日期，后端自己查 BOM/工单，关闭页面不影响执行。
 * @param {Object} params - { userid, userName, deptNo, ent, site, x_flag,
 *                            orders:[{orderNo, orderSeq, itemNo, startDate, endDate, planDate}] }
 * @returns {Promise} - { success, taskId }
 */
export function submitMainPlanBatch(params = {}) {
  return api.post('/submitMainPlanBatch', { token: TOKEN, ...params })
}

/** 批处理进度轮询：{ taskId, userid } → { progress, status, stage, result, cancelable } */
export function queryMainPlanBatchProgress(params = {}) {
  return api.post('/queryMainPlanBatchProgress', { token: TOKEN, ...params })
}

/** 重新打开页面时恢复最近任务进度：{ userid, ent } */
export function queryLatestMainPlanBatch(params = {}) {
  return api.post('/queryLatestMainPlanBatch', { token: TOKEN, ...params })
}

/** 随时终止批处理（协作式，后端在阶段边界退出）：{ taskId } */
export function cancelMainPlanBatch(params = {}) {
  return api.post('/cancelMainPlanBatch', { token: TOKEN, ...params })
}

/**
 * 销售预测「后台计算」（2026-12-06）：与主计划/物料齐套批处理同款提交/进度/终止。
 * 只算前端左表勾选的 orders，逐行复用 calculateSfaluc，浏览器关掉也能跑完。
 * @param {Object} params - { userid, userName, ent, site, x_flag, orders:[{xmdddocno,xmddseq,xmdd001,xmdcucdocno,deliveryDate,parentItem}] }
 */
export function submitSalesForecastBatch(params = {}) {
  return api.post('/submitSalesForecastBatch', { token: TOKEN, ...params })
}
/** 后台计算进度轮询：{ taskId, userid } → { progress, status, stage, result, cancelable, elapsedMs } */
export function querySalesForecastBatchProgress(params = {}) {
  return api.post('/querySalesForecastBatchProgress', { token: TOKEN, ...params })
}
/** 页面重开恢复最近任务：{ userid } */
export function queryLatestSalesForecastBatch(params = {}) {
  return api.post('/queryLatestSalesForecastBatch', { token: TOKEN, ...params })
}
/** 协作式终止：{ taskId } */
export function cancelSalesForecastBatch(params = {}) {
  return api.post('/cancelSalesForecastBatch', { token: TOKEN, ...params })
}
/**
 * 2026-12-06 失败明细：{ taskId, userid } → { totalCount, successCount, failedCount, errors:[{lineNo,docNo,seq,item,type,reason,time}] }
 * 进度窗「导出错误明细」按此结果在前端生成 xlsx，后端不依赖 Excel 库。
 */
export function querySalesForecastBatchErrors(params = {}) {
  return api.post('/querySalesForecastBatchErrors', { token: TOKEN, ...params })
}

/** 2026-12-07 右表后台任务：查询勾选明细 / 导出数据整理，提交后返回 taskId */
export function submitSalesForecastAsyncTask(params = {}) {
  return api.post('/salesForecastAsync/submit', { token: TOKEN, ...params })
}

/** 2026-12-07 右表后台任务进度：done 时带 payload（query=tree/calcList，export=aoa） */
export function querySalesForecastAsyncTaskProgress(params = {}) {
  return api.post('/salesForecastAsync/progress', { token: TOKEN, ...params })
}

/** 2026-12-07 页面重开后按账号恢复最近一次后台查询/导出任务 */
export function queryLatestSalesForecastAsyncTask(params = {}) {
  return api.post('/salesForecastAsync/latest', { token: TOKEN, ...params })
}

/**
 * 物料齐套性计算「一键后台提交」（2026-12-06）：与主计划批处理同款提交/进度/终止。
 * 提交后由后端异步执行全量重算：清空 sfakuc_t → 展开工单 → 算齐套 → 批量保存/回写，
 * 不需要浏览器停留；同一账套据点同时只允许一个任务。
 * @param {Object} params - { userid, userName, ent, site, forceUnmatched }
 */
export function submitMaterialKitBatch(params = {}) {
  return api.post('/submitMaterialKitBatch', { token: TOKEN, ...params })
}
/** 后台齐套进度轮询：{ taskId, userid } → { progress, status, stage, result, cancelable, elapsedMs } */
export function queryMaterialKitBatchProgress(params = {}) {
  return api.post('/queryMaterialKitBatchProgress', { token: TOKEN, ...params })
}
/** 页面重开恢复最近任务：{ userid, ent } */
export function queryLatestMaterialKitBatch(params = {}) {
  return api.post('/queryLatestMaterialKitBatch', { token: TOKEN, ...params })
}
/** 终止后台齐套任务：{ taskId }（协作式，阶段边界退出） */
export function cancelMaterialKitBatch(params = {}) {
  return api.post('/cancelMaterialKitBatch', { token: TOKEN, ...params })
}

/**
 * 需求评审：按订单物料展开 BOM 后自上而下计算，并把结果写入 sfaluc_t
 * @param {Object} params - 与 fetchBomTree 同口径：xmdddocno/xmddseq/xmdd001，备单传 psab* 与 source='backup'；
 *                          deliveryDate 为订单交期（根节点无父级时倒推用）
 */
export function calculateSfaluc(params = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: params.ent ?? '60',
    site: params.site ?? 'NBYL',
    xmdddocno: params.xmdddocno ?? '',
    xmddseq: params.xmddseq ?? '',
    xmdd001: params.xmdd001 ?? '',
    x_flag: params.x_flag ?? 'N',
    deliveryDate: params.deliveryDate ?? ''
  }
  if (params.source) body.source = params.source
  if (params.psabdocno) body.psabdocno = params.psabdocno
  if (params.psabseq) body.psabseq = params.psabseq
  if (params.psab001) body.psab001 = params.psab001
  // 销售预测：source='forecast' 时后端用这三键从 xmdcuc_t 取根节点（数量 xmdcuc004）
  if (params.xmdcucdocno) body.xmdcucdocno = params.xmdcucdocno
  if (params.xmdcucseq) body.xmdcucseq = params.xmdcucseq
  if (params.xmdcuc001) body.xmdcuc001 = params.xmdcuc001
  // 主件品号(上阶品号)：采购件成本中心取它的 imae035
  if (params.parentItem) body.parentItem = params.parentItem
  return api.post('/calculateSfaluc', body)
}

/** 需求评审右表：按 订单号+订单序号 读取已保存的 sfaluc_t 计算结果 */
export function querySfaluc(params = {}) {
  return api.post('/querySfaluc', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: params.ent ?? '60',
    site: params.site ?? 'NBYL',
    xmdddocno: params.xmdddocno ?? '',
    xmddseq: params.xmddseq ?? '',
    ...(params.source ? { source: params.source } : {}),
    // 2026-12-07：合并模式明细只存一份，后端按预测单号读取整单合并结果
    ...(params.mergeSameItemByShipDate !== undefined
      ? { mergeSameItemByShipDate: params.mergeSameItemByShipDate } : {})
  })
}

/** 需求评审：查询已计算过的订单号+序号，用于左表行标浅蓝底 */
export function queryCalculatedOrders(params = {}) {
  return api.post('/queryCalculatedOrders', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: params.ent ?? '60',
    site: params.site ?? 'NBYL',
    ...(params.source ? { source: params.source } : {})
  })
}

/**
 * 产成品外购物料价格穿透：按产品料号(主件品号)展开 BOM（不关联工单/请购单）
 * @param {Object} params
 *   - itemNo    主件品号（必填）
 *   - nianyue   年月（如 202611；录入后按元件料号+该月汇总采购入库数量/含税金额/单价，附加到明细行）
 *   - cpSeries  产品系列（按 产品分类名 包含匹配过滤）
 *   - workshop  生产车间（按 成本中心名称 包含匹配过滤）
 *   - imaf013   补货策略（1=采购件 / 2=自制件 / 3=委外件，空=全部）
 *   - ent / site / lang 默认 60 / NBYL / zh_CN
 * @returns {Promise} - { tree: [...], flat: [...], total, success }
 */
export function queryProductBom(params = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: params.ent ?? '60',
    site: params.site ?? 'NBYL',
    lang: params.lang ?? 'zh_CN',
    itemNo: params.itemNo ?? '',
    nianyue: params.nianyue ?? '',
    cpSeries: params.cpSeries ?? '',
    workshop: params.workshop ?? '',
    imaf013: params.imaf013 ?? ''
  }
  return api.post('/queryProductBom', body)
}

/**
 * 查询物料计划档（sfakuc_t）：按 账套 + 营运据点 + 订单号 + 订单序号，
 * 返回前期已排好的物料计划，供「物料计划排程」右表展示。
 * @param {Object} cond
 *   - ent       账套（默认 60）
 *   - site      营运据点（默认 NBYL）
 *   - orderno   订单号
 *   - orderseq  订单序号
 */
export function queryMaterialPlan(cond = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    orderno: cond.orderno ?? '',
    orderseq: cond.orderseq ?? '',
    lang: cond.lang ?? 'zh_CN'
  }
  if (cond.workorders) body.workorders = Array.isArray(cond.workorders) ? cond.workorders.join(',') : cond.workorders
  // 右表「查询」默认来源：左表记录的（工单号|订单号|订单序号）三键，多组逗号分隔
  if (cond.leftkeys) body.leftkeys = Array.isArray(cond.leftkeys) ? cond.leftkeys.join(',') : cond.leftkeys
  // 右表独立查询的高级过滤条件（空值不发，避免后端拼多余条件）
  const extraKeys = ['itemno', 'workorder', 'sfaa068', 'sfaastus',
    'sfaadocdt_start', 'sfaadocdt_end', 'sfaa019_start', 'sfaa019_end', 'sfaa020_start', 'sfaa020_end']
  for (const k of extraKeys) { if (cond[k]) body[k] = cond[k] }
  // 分批加载：每页行数 + 已加载行数（offset 翻页）
  if (cond.limit) body.limit = cond.limit
  if (cond.offset) body.offset = cond.offset
  return api.post('/queryMaterialPlan', body)
}

/** 物料计划「>」：按 订单号+订单序号+品号 从请购单身(pmdb_t) 带出默认请购数据 */
export function queryRequisitionByOrder(cond = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    orderno: cond.orderno ?? '',
    orderseq: cond.orderseq ?? '',
    itemno: cond.itemno ?? ''
  }
  return api.post('/queryRequisitionByOrder', body)
}

/**
 * 采购件：批量按 (订单号,订单序号) 查该订单项次下全部品号的请购单。
 * 自动计算展开阶段替代逐个订单项次请求。keys=[{orderno,orderseq}]，单批建议 ≤100。
 * 返回 data：[{ orderno, orderseq, itemno, pmdocno, pmseq, reqdate, reqqty, recvqty }]
 */
export function queryRequisitionByOrderBatch(cond = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    keys: cond.keys ?? []
  }
  return api.post('/queryRequisitionByOrderBatch', body)
}

/**
 * 按品号查系统对应料号的请购单候选列表（采购件未关联请购单时，用于自动匹配）：
 * @param {Object} cond { ent, site, itemno }
 * 返回 data：auditstatus/pmdocno/pmseq/sourceno/itemno/sourceseq/reqdate/reqqty/transferqty/recvqty/instockqty/remark
 */
export function queryRequisitionByItem(cond = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    itemno: cond.itemno ?? ''
  }
  return api.post('/queryRequisitionByItem', body)
}

/**
 * 批量版：按品号列表一次查出所有候选请购单（自动计算「未关联请购单」用）。
 * 返回 data 每行含 pmdb004(品号，用于前端分组)，其余字段与 queryRequisitionByItem 一致。
 */
export function queryRequisitionByItems(cond = {}) {
  return api.post('/queryRequisitionByItems', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    items: Array.isArray(cond.items) ? cond.items : []
  })
}

/** 右表「库存总数量」：按品号批量查 inag_t 账面库存（仅纳入 MRP 且状态有效的库位） */
export function queryStockByItems(cond = {}) {
  return api.post('/queryStockByItems', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    items: Array.isArray(cond.items) ? cond.items.join(',') : (cond.items ?? '')
  })
}

/**
 * 自动计算物料齐套性：取「按订单批次管控」物料的品名关键字（imaduc_t.imaduc001）。
 * 品名命中这些关键字的包装物料是专单专用库存，查库存时必须匹配右表该行的订单号。
 * 返回 data.keywords: ['不干胶', '外箱', '外盖', '彩盒', ...]（按账套+据点维护）
 */
export function queryLotControlKeywords(cond = {}) {
  return api.post('/queryLotControlKeywords', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL'
  })
}

/**
 * 自动计算物料齐套性：按「品号 + 订单号」批量查专用批次库存。
 * 后端 SQL 条件 inag006 = 订单号 OR inag006 LIKE 订单号 || '-%'（订单号段必须完全一致，
 * 批次号后面的 '-订单项次' 不同没关系）；其余过滤与 queryStockByItems 一致。
 * @param {Object} cond - ent / site / pairs: [{ itemno, orderno }, ...]（去重后，单批 <= 200 对）
 * 返回 data.data: [{ itemno, orderno, stockqty }]；无匹配的组合不返回行，前端按 0 处理。
 */
export function queryStockByItemOrders(cond = {}) {
  return api.post('/queryStockByItemOrders', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    pairs: cond.pairs ?? []
  })
}

/**
 * 物料计划排程右表「请购单号」下拉：供需平衡默认请购单/库存（ERP 推荐，按 Part3 规则置顶）。
 * @param {Object} cond
 *   - ent              账套（默认 60）
 *   - site             营运据点（默认 NBYL）
 *   - itemno           需求品号（必填，右表行品号）
 *   - sourceorderno    来源单号（右表行订单号）
 *   - sourceorderseq   来源序号（右表行订单序号）
 * 返回 data[]：pmdbdocno/pmdbseq/来源单号/来源序号/pmdb030/pmdb006/pmdb046/pmdp025/pmdp026/pmdb050/
 *              supplytype(请购单/库存)/isdefault(1=默认)/availqty/supplydate
 */
export function queryScheduleRequisition(cond = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    itemno: cond.itemno ?? '',
    sourceorderno: cond.sourceorderno ?? '',
    sourceorderseq: cond.sourceorderseq ?? ''
  }
  return api.post('/queryScheduleRequisition', body)
}

/**
 * 保存物料计划档（sfakuc_t）：新增/编辑的行 + 移除的行。
 * 后端已实现：POST /saveMaterialPlan（先删 deleted 再 upsert added）。
 * @param {Object} payload
 *   - ent / site / orderno / orderseq
 *   - added    sfakuc 列名对象数组（见 toSfakucSaveRow）
 *   - deleted  [{ sfakucent, sfakucsite, sfakuc004, sfakuc005, sfakuc002 }]
 */
export function saveMaterialPlan(payload = {}) {
  const body = {
    token: TOKEN,
    ent: payload.ent ?? '60',
    site: payload.site ?? 'NBYL',
    orderno: payload.orderno ?? '',
    orderseq: payload.orderseq ?? '',
    added: payload.added ?? [],
    deleted: payload.deleted ?? [],
    // 自动计算全量保存：跳过逐行判重，走后端 INSERT-SELECT + APPEND 批量直路径
    // （表已 clear 清空，无主键冲突；逐行判重用 TRIM 导致索引失效，是保存 40s+ 的主因）
    skipExistCheck: payload.skipExistCheck === true,
    // 操作人账号：新增 sfakuc_t 行时后端写入 sfakuccrtid / sfakuccrtdt
    userid: typeof localStorage !== 'undefined'
      ? (localStorage.getItem('userAccount') || (() => {
          try { return JSON.parse(localStorage.getItem('deptInfo') || '{}')?.username || '' } catch (e) { return '' }
        })())
      : ''
  }
  return api.post('/saveMaterialPlan', body)
}

/** 自动计算物料齐套性：计算前清空当前账套 + 营运据点的 sfakuc_t */
export function clearMaterialPlan(cond = {}) {
  return api.post('/clearMaterialPlan', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL'
  })
}

/** 自动计算：计算前检查 sfakuc_t / sfahuc_t 的新增列是否齐备 */
export function querySfakucColumns() {
  return api.post('/querySfakucColumns', { token: TOKEN })
}

/** 物料主档补货策略：按 账套+据点+品号 查 imaf_t.imaf013（1采购件/2自制件/3委外件） */
export function queryItemIm(cond = {}) {
  return api.post('/queryItemIm', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    item: cond.item ?? ''
  })
}

/** 批量补齐品名/规格/补货策略：自动计算上千行时一次取回，替代逐品号请求 */
export function batchQueryItemInfo(cond = {}) {
  return api.post('/batchQueryItemInfo', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    lang: cond.lang ?? 'zh_CN',
    items: cond.items ?? []
  })
}

/** 增量计算：查询工单计算时间/修改时间/开工日期/订单项次 */
export function queryCalcScope(cond = {}) {
  return api.post('/queryCalcScope', {
    token: TOKEN, ent: cond.ent ?? '60', site: cond.site ?? 'NBYL'
  })
}

/** 增量计算：按订单号+订单序号整组删除旧的 sfakuc_t 展开记录 */
export function deleteSfakucByGroups(cond = {}) {
  return api.post('/deleteSfakucByGroups', {
    token: TOKEN, ent: cond.ent ?? '60', site: cond.site ?? 'NBYL', groups: cond.groups ?? []
  })
}

/** 库存行（工单号='库存' / '可供应库存'）齐套结果回写 sfahuc_t：按 订单号+序号+品号 定位 */
export function updateStockRowKits(cond = {}) {
  return api.post('/updateStockRowKits', {
    token: TOKEN, ent: cond.ent ?? '60', site: cond.site ?? 'NBYL', rows: cond.rows ?? []
  })
}

/** 清理：按工单号精确删除 sfakuc_t 行（已结案 / 已入完库工单） */
export function deleteSfakucByWorkOrders(cond = {}) {
  return api.post('/deleteSfakucByWorkOrders', {
    token: TOKEN, ent: cond.ent ?? '60', site: cond.site ?? 'NBYL', workOrders: cond.workOrders ?? []
  })
}

/** 增量计算：回写本批工单的 sfahuc024 计算日期 */
export function updateSfahucCalcDate(cond = {}) {
  return api.post('/updateSfahucCalcDate', {
    token: TOKEN, ent: cond.ent ?? '60', site: cond.site ?? 'NBYL', workOrders: cond.workOrders ?? []
  })
}

/** 自制件 / 委外件：按 订单号+订单序号+品号 查对应生产工单，用于代替请购单 */
export function querySubWorkOrder(cond = {}) {
  return api.post('/querySubWorkOrder', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    orderno: cond.orderno ?? '',
    orderseq: cond.orderseq ?? '',
    itemno: cond.itemno ?? ''
  })
}

/**
 * 自制件 / 委外件：批量按 (订单号,订单序号,品号) 查对应生产工单（ROW_NUMBER 一次算完）。
 * 自动计算展开阶段替代上千次逐 key 请求。keys=[{orderno,orderseq,itemno}]，单批建议 ≤300。
 * 返回 data：[{ sfaadocno, sfaa012, sfaa050, sfaa020, orderno, orderseq, itemno }]
 */
export function querySubWorkOrderBatch(cond = {}) {
  return api.post('/querySubWorkOrderBatch', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    keys: cond.keys ?? []
  })
}

/** 自动计算：把每个工单的最小成套数回写 sfahuc_t.sfahuc017 */
export function saveWorkOrderKits(cond = {}) {
  return api.post('/saveWorkOrderKits', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    list: cond.list ?? []
  })
}

/** 自动计算：回写 sfakuc_t / sfahuc_t 的「是否齐套」标志 */
export function calculateKitFlags(cond = {}) {
  return api.post('/calculateKitFlags', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    // 本次计算涉及的工单集合：只回写这些工单的标志，避免整据点全表更新
    workOrders: cond.workOrders ?? []
  })
}

/** 已入库完成（余量=0）的工单：不再计算物料，直接把 sfahuc019/sfahuc020 置为 Y */
export function markKitFlagsY(cond = {}) {
  return api.post('/markKitFlagsY', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    workOrders: cond.workOrders ?? []
  })
}

/**
 * 查询未出货订单明细（主计划排程最左侧明细表）
 * 仅发送单头中已填写的条件，未填写的字段不发送到后端
 * @param {Object} cond
 *   - xmddent        企业代码（默认 60）
 *   - xmddsite       营运据点（默认 NBYL）
 *   - xmdddocno      订单号（单头，可选）
 *   - xmddseq        订单序号（单头，可选）
 *   - xmdd001        品号（单头，可选）
 *   - xmdd011_start  交货日期下限（可选）
 *   - xmdd011_end    交货日期上限（可选）
 *   - xmdadocdt_start 订单日期下限（可选）
 *   - xmdadocdt_end   订单日期上限（可选）
 *   - imaal003       品名（可选）
 *   - ooag011        业务员（可选）
 *   - imaf013        补货策略编码（可选：1=采购件 / 2=自制件 / 3=委外件）
 * 返回：{ list: [{ xmdddocno, xmddseq, xmdd001, imaal003 品名,
 *                  gzcbl004 补货策略名称, xmdd006, xmdd014,
 *                  undqty, xmdd011, pmaal004, ooag011, salesempno }], total, success }
 */
export function queryUnfinishedOrders(cond = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    xmddent: cond.xmddent ?? '60',
    xmddsite: cond.xmddsite ?? 'NBYL'
  }
  if (cond.xmdddocno) body.xmdddocno = cond.xmdddocno
  if (cond.xmddseq) body.xmddseq = cond.xmddseq
  if (cond.xmdd001) body.xmdd001 = cond.xmdd001
  if (cond.xmdd011_start) body.xmdd011_start = cond.xmdd011_start
  if (cond.xmdd011_end) body.xmdd011_end = cond.xmdd011_end
  if (cond.xmdadocdt_start) body.xmdadocdt_start = cond.xmdadocdt_start
  if (cond.xmdadocdt_end) body.xmdadocdt_end = cond.xmdadocdt_end
  if (cond.imaal003) body.imaal003 = cond.imaal003
  if (cond.ooag011) body.ooag011 = cond.ooag011
  if (cond.imaf013) body.imaf013 = cond.imaf013
  if (cond.prodDept) body.prodDept = cond.prodDept
  // 订单状态码：不传默认 'Y' 已审核；需求评审传 'W' 已送签
  if (cond.xmdastus) body.xmdastus = cond.xmdastus
  return api.post('/queryUnfinishedOrders', body)
}

/**
 * 查询未结案备单（主计划排程页左表「备单」来源）：psab_t（备单单身）+ psaa_t（备单主表）
 * 固定条件：psab008='N'（未结案）+ psaastus='Y'（主表有效）+ psab005-psab006>0（有未交量）
 * 返回键名与 queryUnfinishedOrders 对齐（后端已做映射）：
 *   xmdddocno←psabdocno(备单号)、xmddseq←psabseq、xmdd001←psab001(品号)、
 *   xmdd006←psab005(订单量)、xmdd014←psab006(已出货量)、undqty(未交量)、
 *   xmdd011←psab003(订单交期)、imaal003(品名)
 */
export function queryBackupOrders(cond = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    psabent: cond.psabent ?? '60',
    psabsite: cond.psabsite ?? 'NBYL'
  }
  if (cond.psabdocno) body.psabdocno = cond.psabdocno
  if (cond.psabseq) body.psabseq = cond.psabseq
  if (cond.psab001) body.psab001 = cond.psab001
  if (cond.psab003_start) body.psab003_start = cond.psab003_start
  if (cond.psab003_end) body.psab003_end = cond.psab003_end
  if (cond.imaal003) body.imaal003 = cond.imaal003
  if (cond.prodDept) body.prodDept = cond.prodDept
  return api.post('/queryBackupOrders', body)
}

/**
 * 销售预测模块左表（2026-12-06 新增）：预测数据表 xmdcuc_t
 * 入参键名与 queryUnfinishedOrders 保持一致（订单号/序号/品号/交期/开单日/品名/补货策略/生产部门）；
 * 后端返回 xmdd* 键名，左表列定义与点击联动可直接复用。
 * 数量取 xmdcuc004（需 DBA 加列），单号由后端按 'YL'+开单日(YYYY/MM/DD) 派生。
 */
export function queryForecastOrders(cond = {}) {
  const body = {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    xmddent: cond.xmddent ?? '60',
    xmddsite: cond.xmddsite ?? 'NBYL'
  }
  if (cond.xmdddocno) body.xmdddocno = cond.xmdddocno
  if (cond.xmddseq) body.xmddseq = cond.xmddseq
  if (cond.xmdd001) body.xmdd001 = cond.xmdd001
  if (cond.xmdd011_start) body.xmdd011_start = cond.xmdd011_start
  if (cond.xmdd011_end) body.xmdd011_end = cond.xmdd011_end
  if (cond.xmdadocdt_start) body.xmdadocdt_start = cond.xmdadocdt_start
  if (cond.xmdadocdt_end) body.xmdadocdt_end = cond.xmdadocdt_end
  if (cond.imaal003) body.imaal003 = cond.imaal003
  if (cond.imaf013) body.imaf013 = cond.imaf013
  if (cond.prodDept) body.prodDept = cond.prodDept
  // 2026-12-07 左表查询上限（后端默认5000，最大50000）；导入几百行时不再被旧上限300截断
  if (cond.limit) body.limit = cond.limit
  return api.post('/queryForecastOrders', body)
}

/**
 * 销售预测 Excel 导入：前端解析后批量提交 rows（seq/itemNo/qty/deliveryDate/orderDate/site/parentItem主件品号）
 * 后端按 (账套, 项次, 单号) 同键覆盖；单号由开单日按 'YL'+YYYY/MM/DD 生成。
 */
export function importForecastExcel(ent, site, rows = []) {
  return api.post('/importForecastExcel', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: ent ?? '60',
    site: site ?? 'NBYL',
    rows
  })
}

/**
 * 2026-12-07 左表勾选删除：点「删除」只标记待删，点「保存」才物理删除。
 * rows: [{ site, seq, deliveryDate, docno }]（预测表主键四列）
 */
export function deleteForecastRows(ent, rows = []) {
  return api.post('/deleteForecastRows', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: ent ?? '60',
    rows
  })
}

/** 查询期初数据（表 K：A=订单号 B=订单序号 C=品号 D=数量） */
export function queryOpeningData(cond = {}) {
  const body = { token: 'e6338a4acxw502kmf5dwr316ss8u0ymb' }
  if (cond.kdocno) body.kdocno = cond.kdocno
  if (cond.kseq) body.kseq = cond.kseq
  if (cond.kitem) body.kitem = cond.kitem
  if (cond.prodDept) body.prodDept = cond.prodDept
  return api.post('/queryOpeningData', body)
}

/** Excel 导入期初数据：前端解析后批量提交 rows（orderNo/orderSeq/itemNo/qty） */
export function importOpeningData(rows = []) {
  return api.post('/importOpeningData', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    rows
  })
}

/**
 * 查询供应商送货待收货情况
 * @param {Object} params - { czf, receiptQty, status, deliveryDateStart, deliveryDateEnd }
 */
export function queryDeliveryMatch(params = {}) {
  return api.post('/queryDeliveryMatch', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: '60',
    site: 'NBYL',
    czf: params.czf ?? '',
    receiptQty: params.receiptQty ?? '',
    status: params.status ?? '',
    deliveryDateStart: params.deliveryDateStart ?? '',
    deliveryDateEnd: params.deliveryDateEnd ?? ''
  })
}

/**
 * 更新送货异常数据
 * @param {Array} list - 选中的明细列表
 */
export function updateDeliveryMatch(list) {
  return api.post('/syncReceiptManual', list)
}

/**
 * 删除送货记录
 * @param {Array} list - 选中的明细列表
 */
export function deleteDeliveryMatch(list) {
  return api.post('/deleteDelivery?token=e6338a4acxw502kmf5dwr316ss8u0ymb', list)
}

/**
 * 清除 SRM 在线用户记录（MySQL srm_login_number 表）
 * 请求体：{ token, name }，name 默认 'ALL' 表示清除全部
 * 后端返回字符串 '成功' / '失败'
 */
export function clearSrmLoginNumber(params = {}) {
  return api.post('/clearSrmLoginNumber', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    name: params.name ?? 'ALL'
  })
}

/**
 * 查询自动清除在线用户的定时配置
 * 返回：{ enabled(布尔), clearTime("HH:mm"), success(布尔) }
 */
export function getClearSrmLoginConfig() {
  return api.post('/getClearSrmLoginConfig', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb'
  })
}

/**
 * 保存自动清除在线用户的定时配置（启用/停用 + 时间）
 * @param {Object} params - { enabled(布尔), time("HH:mm") }
 */
export function setClearSrmLoginTime(params = {}) {
  return api.post('/setClearSrmLoginTime', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    enabled: params.enabled ?? false,
    time: params.time ?? ''
  })
}

/**
 * 查询产线列表
 * @param {Object} params - { ooeluc003: 模糊匹配(可选), ooeluc004: 精确匹配(可选) }
 * @returns {Promise} - { data: [{ OOELUCSITE, OOELUCENT, OOELUC003, OOELUC004 }], total, success }
 */
export function queryLine(params = {}) {
  return api.post('/queryOoeluc', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ooelucent: params.ooelucent ?? '60',
    ooelucsite: params.ooelucsite ?? 'NBYL',
    ooeluc003: params.ooeluc003 ?? '',
    ooeluc004: params.ooeluc004 ?? ''
  })
}

/**
 * 2026-11-26 主计划线体下拉：按成本中心编号联动查询线体列表
 * @param {Object} params - { ent, site, costCenter }
 * @returns {Promise} - { data: { list: [{ lineName, costCenterDept, costCenterNo }] }, success }
 */
export function queryLinesByCostCenter(params = {}) {
  return api.post('/queryLinesByCostCenter', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: params.ent ?? '60',
    site: params.site ?? 'NBYL',
    costCenter: params.costCenter ?? ''
  })
}

/**
 * 查询未交订单列表（车间计划排程订单下拉）
 * @param {Object} params - { ent: 企业代码 }
 * @returns {Promise} - { list: [{ item, docDate, label, docno, undeliveredQty, value, seq, customer }] }
 */
export function queryUndeliveredOrders(params = {}) {
  return api.post('/queryUndeliveredOrders', {
    ent: params.ent ?? '60',
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb'
  })
}

/**
 * 查询品号描述（品名 / 规格）
 * @param {Object} cond - imaalent(默认60) / imaal002(默认zh_CN) / imaal001 品号
 * 返回：{ list: [{ imaal001 品号, imaal003 品名, imaal004 规格 }], total, success }
 */
export function searchItemDesc(cond = {}) {
  return api.post('/searchItemDesc', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    imaalent: cond.imaalent ?? '60',
    imaal002: cond.imaal002 ?? 'zh_CN',
    imaal001: cond.imaal001 ?? ''
  })
}

/**
 * 批量按品号查品名/规格（/batchSearchItemDesc）：一次补齐多个品号的品名。
 * @param {Object} cond - { imaalent, imaal002, items: [...] }
 */
export function batchSearchItemDesc(cond = {}) {
  return api.post('/batchSearchItemDesc', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    imaalent: cond.imaalent ?? '60',
    imaal002: cond.imaal002 ?? 'zh_CN',
    items: Array.isArray(cond.items) ? cond.items : []
  })
}

/**
 * 查询品号基本信息（标准工时 / UPPH）
 * @param {string} imae001 - 品号
 * @returns {Promise} - { data: [{ imae051, 标准工时, UPPH, upph }], total, success }
 */
export function queryItemBasicInfo(imae001) {
  return api.post('/queryItemBasicInfo', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    imae001: imae001 ?? ''
  })
}

/**
 * 查询工单状态（结案状态）
 * @param {string} sfaadocno - 工单号
 * @returns {Promise} - { head: [{ sfaastus, ... }], total, success }
 */
export function queryWorkOrder(sfaadocno) {
  return api.post('/queryWorkOrder', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    sfaadocno: sfaadocno ?? ''
  })
}

/**
 * 批量查询工单未领量（自动计算齐套性「增量模式」用）。
 * 增量模式下不变工单不重新展开 BOM（行结构从 sfakuc_t 复用），但 sfba016(已发料量) 不落库、
 * 且车间实时变动，必须对所有工单全量刷新最新未领量，否则 woUnissued 回退到 sfakuc014 旧快照，
 * 导致成套计算 / 齐套标志算错；sfaa012(主件生产数量) 同步刷新保证成套数公式分母正确。
 * @param {Object} cond
 *   - ent 企业代码，默认 '60'
 *   - site 营运据点，默认 'NBYL'
 *   - workOrders 工单号数组
 * 返回：{ success, list: [{ sfaadocno, itemno, sfbaseq, sfba013, sfba016, sfaa012, imaf013 }], total }
 */
export function queryWorkOrderUnissuedBatch(cond = {}) {
  return api.post('/queryWorkOrderUnissuedBatch', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    workOrders: cond.workOrders ?? []
  })
}

/**
 * 批量查询多张工单的单头+单身（自动计算齐套性「展开工单单身」阶段用）。
 * 一次 HTTP 按工单号 IN 查回全部，替代逐工单 N 次请求（浏览器同域并发仅 6，逐条会大量串行往返）。
 * @param {Object} cond
 *   - ent 企业代码，默认 '60'
 *   - site 营运据点，默认 'NBYL'
 *   - workOrders 工单号数组
 * 返回：{ success, head: [{ sfaadocno, sfaa012, sfaa019, sfaa020, sfaa022, sfaa023, detail: [...] }], total }
 */
export function queryWorkOrdersBatch(cond = {}) {
  return api.post('/queryWorkOrdersBatch', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    workOrders: cond.workOrders ?? []
  })
}

/**
 * 查询用户权限明细（菜单 + 功能按钮）
 * @param {Object} cond
 *   - gzypuc001 用户账号（必填）
 *   - gzypucent 企业代码，默认 '60'
 *   - gzypucld  营运据点，默认 'NBYL'
 * 返回：{ list: [{ gzypuc002 模块编号, gzypuc003 功能名(all/查询/保存/编辑) }], total, success }
 */
export function queryUserPermission(cond = {}) {
  return api.post('/queryUserPermission', {
    token: 'e6338a4acxw502kmf5dwr316ss8u0ymb',
    gzypucent: cond.gzypucent ?? '60',
    gzypucld: cond.gzypucld ?? 'NBYL',
    gzypuc001: cond.gzypuc001 ?? ''
  })
}

/**
 * 物料请购追踪：查询请购单身及采购/收货明细，并附到货延期状态/延误天数
 * @param {Object} cond
 *   reqNo/itemNo/poNo/buyerName/supplierCode/supplierName/itemName/spec/purchaseDateStart/purchaseDateEnd 可选过滤(采购日期区间)
 *   warningDays 预警天数，默认 7
 * 返回 { success, data:[...], total }
 */
export function queryMaterialRequisitionTracking(cond = {}) {
  return api.post('/queryMaterialRequisitionTracking', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    lang: cond.lang ?? 'zh_CN',
    reqNo: cond.reqNo ?? '',
    itemNo: cond.itemNo ?? '',
    poNo: cond.poNo ?? '',
    buyerName: cond.buyerName ?? '',
    supplierCode: cond.supplierCode ?? '',
    supplierName: cond.supplierName ?? '',
    itemName: cond.itemName ?? '',
    spec: cond.spec ?? '',
    purchaseDateStart: cond.purchaseDateStart ?? '',
    purchaseDateEnd: cond.purchaseDateEnd ?? '',
    reqDateStart: cond.reqDateStart ?? '',
    reqDateEnd: cond.reqDateEnd ?? '',
    needDateStart: cond.needDateStart ?? '',
    needDateEnd: cond.needDateEnd ?? '',
    sourceNo: cond.sourceNo ?? '',
    warningDays: cond.warningDays ?? 7,
    rowLimit: cond.rowLimit ?? 5000,
    onlyOpenQty: cond.onlyOpenQty ?? true,
    excludeClosed: cond.excludeClosed ?? true,
    excludeNotTransferred: cond.excludeNotTransferred ?? true,
    // 性能 A/B 开关（默认空=后端单条 OR；URL ?openSplit=on 时启用 req/po 拆分）
    openSplit: cond.openSplit ?? ''
  })
}

/**
 * 物料请购追踪 - 收货/检验子表：按 采购单号(poNo)+采购序号(poSeq) 查询收货(pmdt_t)与检验(qcba_t)明细
 * @param {Object} cond { poNo, poSeq }
 */
export function queryRequisitionReceiveDetail(cond = {}) {
  return api.post('/queryRequisitionReceiveDetail', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    site: cond.site ?? 'NBYL',
    lang: cond.lang ?? 'zh_CN',
    poNo: cond.poNo ?? '',
    poSeq: cond.poSeq ?? ''
  })
}

/**
 * 保存采购回复备注（更新采购单 pmdn_t.pmdnud002，按 ent+采购单号+采购序号 定位）
 * @param {Object} cond { poNo 采购单号, poSeq 采购序号, reply 备注内容(可为空串) }
 * 返回 { success, updated }
 */
export function updateRequisitionReply(cond = {}) {
  return api.post('/updateRequisitionReply', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    poNo: cond.poNo ?? '',
    poSeq: cond.poSeq ?? '',
    reply: cond.reply ?? '',
    operatorName: cond.operatorName ?? ''
  })
}

/**
 * 批量导入 Excel 更新采购回复备注（更新 pmdn_t.pmdnud002）
 * @param {Object} cond { rows: [{poNo,poSeq,reply}], operatorName: 当前账号中文名 }
 * 返回 { success, updated, skipped:[{poNo,poSeq,reason}] }
 */
export function importRequisitionReply(cond = {}) {
  return api.post('/importRequisitionReply', {
    token: TOKEN,
    ent: cond.ent ?? '60',
    operatorName: cond.operatorName ?? '',
    rows: cond.rows ?? []
  })
}

/**
 * 查询管理系统菜单目录树（gzweuc_t）
 * @param {Object} cond
 *   - ent 企业代码，默认 '60'
 * 返回: { success, tree: [{gzweuc001, gzweuc002, gzweuc003, gzweuc004, children}], total }
 */
export function fetchMenuTree(cond = {}) {
  return api.post('/queryMenuTree', {
    token: TOKEN,
    ent: cond.ent ?? '60'
  })
}

/** 固定 token（各接口请求体均带此值） */
export const TOKEN = 'e6338a4acxw502kmf5dwr316ss8u0ymb'

/**
 * 工单状态码 sfaastus 中文映射（权威定义，全项目统一使用）
 * M 成本结案 / C 生管结案 / F 已发放 / N 未审核 / X 已作废 / Y 已审核
 */
export const WORK_ORDER_STATUS_MAP = {
  M: '成本结案',
  C: '生管结案',
  F: '已发放',
  N: '未审核',
  X: '已作废',
  Y: '已审核'
}
