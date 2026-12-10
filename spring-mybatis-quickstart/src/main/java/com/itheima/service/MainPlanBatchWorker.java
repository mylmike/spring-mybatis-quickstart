package com.itheima.service;

import cn.hutool.json.JSON;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import com.itheima.controller.IndexController;
import com.itheima.mapper.second.LogkucMapper;
import com.itheima.mapper.second.OaWorkflowMapper;
import com.itheima.mapper.second.SfaaMapper;
import com.itheima.mapper.second.SfahucMapper;
import com.itheima.pojo.sfahuc;
import com.itheima.service.MainPlanBatchStore.BatchTask;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 电子主计划「批处理」异步执行器（2026-12-02）。
 *
 * 一次任务串行做四件事（全部在后端线程执行，关闭浏览器不受影响）：
 *   ① 批量 BOM 展开：复用 IndexController.batchQueryOrderBom 的批量 SQL 口径
 *   ② 生成排程明细：复用批量工单/候选工单/已排数量接口，移植前端 onMoveToRight 的字段映射、
 *      库存+自由工单自动匹配（sfahuc023='Y'）、需求日期 sfahuc022 的上阶追溯口径
 *   ③ 自动调整适配生产日期：优先按 ooemuc_t（成本中心+补货策略 → A1前置/A2预留）推算，
 *      未配置的行回退前端 adjustScheduleDatesByBomLevel 原规则（A30 对齐、A10/A26 提前 15 天）
 *   ④ 保存 + 推送 OA：保存复用 IndexController.saveSfahuc；OA 复用 OaWorkflowClient.createAndSubmit，
 *      workflowId=10021（与车间计划审核的 94021 分开配置），字段按截图 zt/sy1/nr/ncr/sqbm/sqrq/sqfb/lcbh/jscry/sy/xgjf
 *
 * logkuc_t 五列主键（账套+据点+提交人+提交时间+完成时间），另记耗时(HHMMSS)/展开条数/进度；
 * 进度百分比同步写 logkuc006，阶段文案/任务号只在内存台账 MainPlanBatchStore；
 * 终止是协作式的：在阶段边界和逐行循环检查 BatchTask.cancelled，不在 SQL 中途强杀。
 * 每行改动都在注释里写清来源口径，方便以后与前端手工流程核对。
 */
@Service
public class MainPlanBatchWorker {

    @Autowired
    private IndexController indexController;

    @Autowired
    private LogkucMapper logkucMapper;

    @Autowired
    private SfahucMapper sfahucMapper;

    @Autowired
    private SfaaMapper sfaaMapper;

    @Autowired
    private OaWorkflowMapper oaWorkflowMapper;

    @Autowired
    private OaWorkflowClient oaWorkflowClient;

    /** 电子主计划批处理流程，默认 10021；车间计划审核仍用 oa.workflow.workflowId=94021，互不影响 */
    @Value("${oa.workflow.mainPlanBatchWorkflowId:10021}")
    private String batchWorkflowId;

    /**
     * 2026-12-02：批处理没匹配到任何工单/库存时，工单字段写这个占位值。
     * 原因：/saveSfahuc 把 sfahuc001(工单号) 当主键必填，空值会被整行跳过，
     * 导致该 BOM 节点的排程需求无声丢失。6 个汉字在 AL32UTF8 下 18 字节，
     * 适配 sfahuc001 VARCHAR2(20 BYTE)；占位行 sfahuc023 不打 Y（不是自动匹配成功）。
     */
    private static final String NO_WORK_ORDER = "无法配到工单";

    /**
     * 2026-12-04：可排数量为负（ddkpsj < 0）的节点才强制展开一行占位，排程数量固定 0，供右表核对。
     * 2026-12-09 用户纠正：ddkpsj = 0 表示刚好排完，直接跳过、不要再插占位行；
     * 原来写成 <= 0 会把「已排满但无需再排」的节点也展开，和库里已有的真实工单行并存成两行。
     * 注意：sfahuc001 实际是 VARCHAR2(20 BYTE)，完整文案「上阶领料 不需要排」25 字节会 ORA-12899，
     * 临时改用「上阶已领料」（5 汉字 15 字节）；DBA 扩容到 VARCHAR2(30 BYTE) 后可再改回完整文案。
     */
    private static final String NO_KIT_WORK_ORDER = "上阶已领料";

    /** 批处理专用线程池 Bean 名，见 config/MainPlanBatchAsyncConfig */
    @Async("mainPlanBatchExecutor")
    public void execute(BatchTask task) {
        long t0 = System.currentTimeMillis();
        task.startMs = t0;
        int bomNodes = 0, rowsBuilt = 0, dateChanged = 0, skipped = 0, unmatched = 0;
        int insertCount = 0, updateCount = 0;
        // 2026-12-02：logkuc_t.logkuc005 记「展开处理完成记录笔数」= 本次实际落库的排程行数（新增+更新）
        int recordCount = 0;
        String oaText = "OA 未推送";
        try {
            task.status = MainPlanBatchStore.ST_RUNNING;
            mark(task, 3, "提交成功，开始批量 BOM 展开");
            checkCancel(task);

            // ===== ① 批量 BOM 展开：订单行用主计划勾选行的 订单号/序号/品号，口径与前端 batchExpand 完全一致 =====
            Map<String, Object> bomReq = new HashMap<>();
            bomReq.put("ent", task.ent);
            bomReq.put("site", task.site);
            bomReq.put("imaf013", "2");            // 只自制件
            bomReq.put("x_flag", task.xFlag);      // N=隐藏虚拟件，沿用页面勾选
            List<Map<String, Object>> orders = new ArrayList<>();
            for (Map<String, Object> o : task.orders) {
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("xmdddocno", s(o.get("orderNo")));
                one.put("xmddseq", s(o.get("orderSeq")));
                one.put("xmdd001", s(o.get("itemNo")));
                orders.add(one);
            }
            bomReq.put("orders", orders);
            JSONObject bomRes = indexController.batchQueryOrderBom(bomReq);
            if (bomRes == null || !Boolean.TRUE.equals(bomRes.getBool("success"))) {
                throw new RuntimeException("批量 BOM 展开失败：" + (bomRes == null ? "无返回" : bomRes.getStr("message")));
            }
            JSONArray tree = bomRes.getJSONArray("tree");
            JSONArray flat = bomRes.getJSONArray("flat");
            bomNodes = flat == null ? 0 : flat.size();
            mark(task, 20, "BOM 展开完成：" + orders.size() + " 行 → " + bomNodes + " 个节点，准备查询工单");
            checkCancel(task);
            if (bomNodes == 0) {
                throw new RuntimeException("BOM 展开结果为空，未生成排程明细");
            }

            // ===== ② 生成排程明细：三个批量接口一次查完，避免前端原来 N 次 HTTP =====
            List<Map<String, Object>> flatNodes = asMapList(flat);
            Set<String> itemSet = new LinkedHashSet<>();
            List<Map<String, Object>> keys = new ArrayList<>();
            List<Map<String, Object>> pairs = new ArrayList<>();
            for (Map<String, Object> node : flatNodes) {
                String itemNo = itemOf(node);
                String orderNo = s(node.get("订单号"));
                String orderSeq = s(node.get("订单序号"));
                if (!itemNo.isEmpty()) itemSet.add(itemNo);
                Map<String, Object> k = new LinkedHashMap<>();
                k.put("sfaa010", itemNo);
                k.put("sfaa022", orderNo);
                k.put("sfaa023", orderSeq);
                keys.add(k);
                Map<String, Object> p = new LinkedHashMap<>();
                p.put("no", orderNo);
                p.put("seq", orderSeq);
                pairs.add(p);
            }

            Map<String, List<Map<String, Object>>> linkedByKey = new HashMap<>();
            Map<String, List<Map<String, Object>>> candidatesByItem = new HashMap<>();
            Map<String, List<Map<String, Object>>> stockByItem = new HashMap<>();
            Map<String, Double> scheduledQty = new HashMap<>();

            Map<String, Object> sourceReq = new HashMap<>();
            sourceReq.put("sfaaent", task.ent);
            sourceReq.put("sfaasite", task.site);
            sourceReq.put("sfaastus", "M,F,N,C");
            sourceReq.put("keys", keys);
            JSONObject sourceRes = indexController.batchQueryWorkOrderBySource(sourceReq);
            for (Map<String, Object> g : asMapList(sourceRes == null ? null : sourceRes.get("data"))) {
                String key = s(g.get("sfaa010")) + "||" + s(g.get("sfaa022")) + "||" + s(g.get("sfaa023"));
                linkedByKey.put(key, asMapList(g.get("master")));
            }

            // 2026-12-03 重排前清理所有「订单号+序号+品号」下历史自动匹配/占位行，不能只清有原配工单的组；
            // 否则无原配工单时旧「库存/无法配到工单」会占满订单剩余量，可供应库存层被 need-done<=0 跳过。
            // 注意 keys 是 sfaa010=品号、sfaa022=订单号、sfaa023=序号，不能再按 linkedByKey 的「品号||订单||序号」拼错。
            List<Map<String, Object>> cleanOrders = new ArrayList<>();
            Set<String> cleanSeen = new LinkedHashSet<>();
            for (Map<String, Object> k : keys) {
                String no = s(k.get("sfaa022"));
                String seq = s(k.get("sfaa023"));
                String item = s(k.get("sfaa010"));
                if (no.isEmpty() || item.isEmpty()) continue;
                String ck = no + "||" + seq + "||" + item;
                if (!cleanSeen.add(ck)) continue;
                Map<String, Object> co = new LinkedHashMap<>();
                co.put("no", no); co.put("seq", seq); co.put("item", item);
                cleanOrders.add(co);
            }
            if (!cleanOrders.isEmpty()) {
                Map<String, Object> autoQ = new HashMap<>();
                autoQ.put("sfahucent", task.ent);
                autoQ.put("sfahucsite", task.site);
                autoQ.put("orders", cleanOrders);
                List<Map<String, Object>> autoRows = sfahucMapper.listAutoScheduleRowsByOrders(autoQ);
                if (autoRows != null && !autoRows.isEmpty()) {
                    List<Map<String, Object>> delList = new ArrayList<>();
                    for (Map<String, Object> r : autoRows) {
                        Map<String, Object> d = new LinkedHashMap<>();
                        d.put("sfahucent", task.ent);
                        d.put("sfahucsite", task.site);
                        d.put("sfahuc001", s(cv(r, "sfahuc001")));
                        d.put("sfahuc002", s(cv(r, "sfahuc002")));
                        d.put("sfahuc004", s(cv(r, "sfahuc004")));
                        d.put("sfahuc005", s(cv(r, "sfahuc005")));
                        d.put("sfahuc008", s(cv(r, "sfahuc008")));
                        delList.add(d);
                    }
                    Map<String, Object> delReq = new HashMap<>();
                    delReq.put("list", delList);
                    JSONObject delRes = indexController.batchDeleteSfahuc(delReq);
                    if (delRes == null || !Boolean.TRUE.equals(delRes.getBool("success"))
                            || delRes.getInt("failedCount", 0) > 0) {
                        throw new RuntimeException("清理原配工单同组历史自动匹配/占位行失败：" + (delRes == null ? "无返回" : delRes.getStr("message")));
                    }
                    mark(task, 34, "已清理历史自动匹配/占位行 " + autoRows.size() + " 条，重算订单剩余量");
                    checkCancel(task);
                }
            }

            Map<String, Object> schedReq = new HashMap<>();
            schedReq.put("sfaaent", task.ent);
            schedReq.put("sfaasite", task.site);
            schedReq.put("sfaastus", "F,N");
            schedReq.put("items", new ArrayList<>(itemSet));
            // 2026-12-03 让批量接口补「来源单号/序号=当前订单」的计划档库存行
            schedReq.put("stockKeys", keys);
            JSONObject schedRes = indexController.batchQuerySchedulableWorkOrders(schedReq);
            for (Map<String, Object> g : asMapList(schedRes == null ? null : schedRes.get("data"))) {
                String itemNo = s(g.get("sfaa010"));
                List<Map<String, Object>> master = asMapList(g.get("master"));
                candidatesByItem.put(itemNo, master);
                List<Map<String, Object>> stocks = new ArrayList<>();
                for (Map<String, Object> w : master) {
                    // 来源匹配库存(row_flag=1)留在 candidates 里优先消费；这里只收无来源库存作最后兜底
                    if ("库存".equals(s(w.get("sfaadocno"))) && numOrZero(w.get("row_flag")) != 1) stocks.add(w);
                }
                stockByItem.put(itemNo, stocks);
            }

            Map<String, Object> qtyReq = new HashMap<>();
            qtyReq.put("sfahucent", task.ent);
            qtyReq.put("sfahucsite", task.site);
            qtyReq.put("pairs", pairs);
            JSONObject qtyRes = indexController.batchQueryOrderScheduledQty(qtyReq);
            for (Map<String, Object> q : asMapList(qtyRes == null ? null : qtyRes.get("list"))) {
                scheduledQty.put(s(q.get("sfahuc004")) + "||" + s(q.get("sfahuc005")) + "||" + s(q.get("sfahuc002")),
                        n(q.get("ypgds")) == null ? 0d : n(q.get("ypgds")));
            }
            // ===== 2026-12-04 新增：逐阶「可排数量」重算（先只在批处理提交生效） =====
            // 旧口径 ddkpsj=订单需求-已排，只看到本阶；新口径还要扣掉上阶工单物料的未领用量，
            // 否则上阶排完但料已领完时，下阶仍会被排出来。
            Set<String> allWos = new LinkedHashSet<>();
            for (Map<String, Object> node : flatNodes) {
                for (String w : s(node.get("sfaadocno")).split("\\s+")) {
                    if (!w.trim().isEmpty()) allWos.add(w.trim());
                }
            }
            Map<String, Object> unissuedReq = new HashMap<>();
            unissuedReq.put("ent", task.ent);
            unissuedReq.put("site", task.site);
            unissuedReq.put("workOrders", new ArrayList<>(allWos));
            JSONObject unissuedRes = indexController.queryWorkOrderUnissuedBatch(unissuedReq);
            Map<String, double[]> woMat = new HashMap<>();       // key=工单||料号 -> [总应发,已发,生产数量]
            Map<String, double[]> woProdByWo = new HashMap<>();  // key=工单 -> [生产数量,已入库]
            for (Map<String, Object> r : asMapList(unissuedRes == null ? null : unissuedRes.get("list"))) {
                String wo = s(r.get("sfaadocno"));
                String key = wo + "||" + s(r.get("itemno"));
                double[] v = woMat.computeIfAbsent(key, x -> new double[3]);
                v[0] += numOrZero(r.get("sfba013"));   // 总应发
                v[1] += numOrZero(r.get("sfba016"));   // 已发
                v[2] = numOrZero(r.get("sfaa012"));    // 工单生产数量（分母）
                double[] p = woProdByWo.computeIfAbsent(wo, x -> new double[2]);
                p[0] = numOrZero(r.get("sfaa012"));
                p[1] = numOrZero(r.get("sfaa050"));    // 2026-12-04：顶层可排数量要用未生产量 = sfaa012-sfaa050
            }
            applySchedulable(tree, "", 0d, scheduledQty, woMat, woProdByWo);
            // 2026-12-04 关键修复：applySchedulable 改的是 tree 节点，而下面生成排程明细用的是 flat 节点（两套对象）。
            // 必须把算好的 ddkpsj 按 nodeKey 同步回 flat，否则 sfahuc028/排程数量仍用 BOM 原始值，
            // 表现为「未发料量=0，需求数量却还是 10002」。
            Map<String, Object> ddkpsjByKey = new HashMap<>();
            collectDdkpsj(tree, ddkpsjByKey);
            for (Map<String, Object> node : flatNodes) {
                Object v = ddkpsjByKey.get(nodeKey(node));
                if (v != null) node.put("ddkpsj", v);
            }
            mark(task, 35, "工单/库存/已排数量查询完成，可排数量按逐阶口径重算，生成排程明细");
            checkCancel(task);

            // 已排明细：取现有行做「工单号+品号」判重，并取最大项次继续编号（与前端 nextSeq 口径一致）
            // 2026-12-04：额外保留旧行对象，判重跳过时取其主键，用于回填新的 sfahuc025（直接父级工单号）
            Set<String> existingKeys = new HashSet<>();
            Map<String, Map<String, Object>> existingRows = new HashMap<>();
            // 2026-12-09：按「订单号||序号||品号」索引存量行。ddkpsj=0 的节点现在直接跳过、不进判重分支，
            // 但存量行可能还没有新列 sfahuc029，需要在跳过分支也能按这个索引找回旧行回填 025/029。
            Map<String, List<Map<String, Object>>> rowsByOrderItem = new HashMap<>();
            int nextSeq = 0;
            Map<String, Object> existReq = new HashMap<>();
            existReq.put("sfahucent", task.ent);
            existReq.put("sfahucsite", task.site);
            existReq.put("orders", orders);
            JSONObject existRes = indexController.batchQuerySfahuc(existReq);
            for (Map<String, Object> r : asMapList(existRes == null ? null : existRes.get("master"))) {
                String wo = s(r.get("sfahuc001"));
                String item = s(r.get("sfahuc002"));
                String k = wo + "||" + item;
                if (!wo.isEmpty() && !item.isEmpty()) {
                    existingKeys.add(k);
                    existingRows.put(k, r);
                    // 2026-12-09：每条存量行都登记一次订单行索引（序号按数值归一），供跳过分支回填上阶品号。
                    // 坑点：不能放进下面的占位 4 段 key 分支，否则同一行会被登记两次，回填重复 UPDATE。
                    String oiKey = s(cv(r, "sfahuc004")) + "||" + seqKey(cv(r, "sfahuc005")) + "||" + s(cv(r, "sfahuc002"));
                    rowsByOrderItem.computeIfAbsent(oiKey, x -> new ArrayList<>()).add(r);
                    // 2026-12-05：占位行（可供应库存/无法配到工单/上阶已领料）按「工单号||品号||订单号||序号」4 段判重，
                    // 存量占位行也要登记 4 段 key，否则判重命不中，旧行的 sfahuc025（上阶工单号）无法回填修正。
                    if (isPlaceholderWo(wo)) {
                        String k4 = wo + "||" + item + "||" + s(r.get("sfahuc004")) + "||" + seqKey(r.get("sfahuc005"));
                        existingKeys.add(k4);
                        existingRows.put(k4, r);
                    }
                }
                Double sq = n(r.get("sfahucseq"));
                if (sq != null && sq > nextSeq) nextSeq = sq.intValue();
            }
            // 2026-12-04：按「订单+序号+品号+层级」汇总右表已有行的工单号，
            // 供 resolveDemand 按直接父级取工单号，避免用 BOM 合并串误带其它订单的工单。
            // 2026-12-05：同时记录该工单号对应右表第一栏的项次 sfahucseq（key=父级key||工单号），
            // 供占位工单号拼「可供应库存-上级品号-上级项次」时取右表项次（不是 BOM 的 bmba009）。
            Map<String, Set<String>> woByKey = new HashMap<>();
            Map<String, String> woSeqByKey = new HashMap<>();
            for (Map<String, Object> r : existingRows.values()) {
                String k = s(cv(r, "sfahuc004")) + "||" + seqKey(cv(r, "sfahuc005")) + "||"
                        + s(cv(r, "sfahuc002")) + "||" + seqKey(cv(r, "sfahuc026"));
                String wo = s(cv(r, "sfahuc001"));
                if (!wo.isEmpty()) {
                    woByKey.computeIfAbsent(k, x -> new LinkedHashSet<>()).add(wo);
                    woSeqByKey.put(k + "||" + wo, s(cv(r, "sfahucseq")));
                }
            }

            // 主表层级1开工/完工日期映射：键=订单号||品号，与前端 batchExpand 的 topDates 一致
            Map<String, String[]> topDates = new HashMap<>();
            Map<String, String> planDates = new HashMap<>();
            for (Map<String, Object> o : task.orders) {
                String key = s(o.get("orderNo")) + "||" + s(o.get("itemNo"));
                topDates.put(key, new String[]{s(o.get("startDate")), s(o.get("endDate")), s(o.get("deliveryDate"))});
                planDates.put(key, s(o.get("planDate")));
            }

            // 2026-12-03 原配工单排完后，剩余量也继续用可供应库存补：M1(SUM inag008) - M2(sfakuc016 开工更早)，批量一次查完
            Map<String, Double> availableStock = new HashMap<>();
            List<Map<String, Object>> stockPairs = new ArrayList<>();
            Set<String> stockSeen = new HashSet<>();
            for (Map<String, Object> node : flatNodes) {
                String orderNo = s(node.get("订单号"));
                String orderSeq = s(node.get("订单序号"));
                String itemNo = itemOf(node);
                Double need = n(node.get("订单需求用量"));
                Double ddkpsj = n(node.get("ddkpsj"));
                if (ddkpsj != null && ddkpsj <= 0) continue;
                Double done = scheduledQty.getOrDefault(orderNo + "||" + orderSeq + "||" + itemNo, 0d);
                if (need != null && need - done <= 0) continue;
                String planStart = expectedStartOf(node, flatNodes, topDates, resolveDemand(tree, node, woByKey, woSeqByKey).date);
                if (planStart.isEmpty() || itemNo.isEmpty()) continue;
                String pk = itemNo + "||" + planStart;
                if (!stockSeen.add(pk) || stockPairs.size() >= 500) continue;
                Map<String, Object> p = new LinkedHashMap<>();
                p.put("itemno", itemNo);
                p.put("planStart", planStart);
                stockPairs.add(p);
            }
            if (!stockPairs.isEmpty()) {
                Map<String, Object> qp = new HashMap<>();
                qp.put("ent", task.ent);
                qp.put("site", task.site);
                qp.put("pairs", stockPairs);
                for (int k = 0; k < stockPairs.size(); k++) {
                    qp.put("item" + k, stockPairs.get(k).get("itemno"));
                    qp.put("date" + k, stockPairs.get(k).get("planStart"));
                }
                for (Map<String, Object> r : sfaaMapper.queryAvailableStockByItems(qp)) {
                    availableStock.put(s(cv(r, "itemno")) + "||" + s(cv(r, "planStart")), numOrZero(cv(r, "availqty")));
                }
            }

            List<Map<String, Object>> rows = new ArrayList<>();
            // 2026-12-04：判重跳过的存量行不能重新 insert，单独收集 sfahuc025 回填，保存成功后再按主键更新
            List<sfahuc> fixParentWoRows = new ArrayList<>();
            for (int i = 0; i < flatNodes.size(); i++) {
                checkCancel(task);
                Map<String, Object> node = flatNodes.get(i);
                String orderNo = s(node.get("订单号"));
                String orderSeq = s(node.get("订单序号"));
                String itemNo = itemOf(node);
                Double need = n(node.get("订单需求用量"));
                Double ddkpsj = n(node.get("ddkpsj"));
                // 2026-12-09 用户纠正口径：只有 ddkpsj < 0 才强制展开占位行；ddkpsj = 0 表示刚好排完，
                // 走下面的 remain<=0 分支直接跳过，不再插一行「上阶已领料」和已有真实工单行并存。
                boolean zeroDemand = ddkpsj != null && ddkpsj < 0;
                Double done = scheduledQty.getOrDefault(orderNo + "||" + orderSeq + "||" + itemNo, 0d);
                Double remain = need == null ? null : need - done;
                // 2026-12-04 逐阶口径：本行排程数量还要受「可排数量」封顶；
                // ddkpsj<=0 时 remain 被压到 0：=0 直接跳过，<0 由 zeroDemand 分支展开 0 排程占位行。
                if (remain != null && ddkpsj != null) remain = Math.min(remain, ddkpsj);
                // 2026-12-09：上阶品号 025/029 的计算提前到跳过判断之前——ddkpsj=0 的节点虽不再展开新行，
                // 但库里存量行可能还是旧值（029 为新列），要在跳过时也能回填。
                DemandInfo demand = resolveDemand(tree, node, woByKey, woSeqByKey);
                if (remain != null && remain <= 0 && !zeroDemand) {
                    String oiKey = orderNo + "||" + seqKey(orderSeq) + "||" + itemNo;
                    for (Map<String, Object> oldRow : rowsByOrderItem.getOrDefault(oiKey, new ArrayList<>())) {
                        if (s(cv(oldRow, "sfahuc025")).equals(demand.parentWo)
                                && s(cv(oldRow, "sfahuc029")).equals(demand.parentItem)) continue;
                        sfahuc fix = new sfahuc();
                        fix.setSfahuc025(demand.parentWo);
                        fix.setSfahuc029(demand.parentItem);
                        fix.setSfahucent(task.ent);
                        fix.setSfahucsite(task.site);
                        fix.setSfahuc001(s(cv(oldRow, "sfahuc001")));
                        fix.setSfahuc002(s(cv(oldRow, "sfahuc002")));
                        fix.setSfahucdocno(s(cv(oldRow, "sfahucdocno")));
                        fix.setSfahucseq(s(cv(oldRow, "sfahucseq")));
                        fix.setSfahucmodid(task.userid);
                        fixParentWoRows.add(fix);
                    }
                    skipped++; continue;
                }
                String cc = s(node.get("sfaa068"));
                if (cc.isEmpty()) cc = s(node.get("imae035"));
                String level = s(node.get("level"));
                List<Map<String, Object>> infos = new ArrayList<>();
                if (zeroDemand) {
                    // 2026-12-09：仅 ddkpsj < 0 走这里，排程数量 0、工单号按用户指定文案；
                    // 不走工单匹配/库存/自由工单兜底，避免把"不需排"的量又排出去。
                    Map<String, Object> zeroInfo = new LinkedHashMap<>();
                    zeroInfo.put("sfaadocno", NO_KIT_WORK_ORDER);
                    zeroInfo.put("sfaa019", dateOnly(node.get("sfaa019")));
                    zeroInfo.put("sfaa020", dateOnly(node.get("sfaa020")));
                    zeroInfo.put("_forceQty", "0");
                    infos.add(zeroInfo);
                } else {
                // ① 已关联工单先入右表；数量按剩余需求封顶（_forceQty 只改排程数量）
                List<Map<String, Object>> linked = linkedByKey.getOrDefault(itemNo + "||" + orderNo + "||" + orderSeq, new ArrayList<>());
                double linkedLeft = remain == null ? 0d : remain;
                Set<String> usedDocnos = new HashSet<>();
                for (Map<String, Object> info : linked) {
                    double q = numOrZero(info.get("sfaa012")) > 0 ? numOrZero(info.get("sfaa012")) : numOrZero(info.get("kpsl"));
                    double fill = q >= linkedLeft ? linkedLeft : q;
                    String docno = s(info.get("sfaadocno"));
                    if (!docno.isEmpty()) usedDocnos.add(docno);
                    Map<String, Object> copy = new LinkedHashMap<>(info);
                    copy.put("_forceQty", fill);
                    infos.add(copy);
                    linkedLeft -= fill;
                }
                // ② 原配工单排完后，剩余量继续用「可供应库存」排：M1(inag008) - M2(开工更早的 sfakuc016)，
                //    2026-12-03 用户给定口径；排完仍有剩余才继续走自由工单 A/B/C 兜底。
                if (linkedLeft > 0) {
                    String planStart = expectedStartOf(node, flatNodes, topDates, demand.date);
                    double avail = availableStock.getOrDefault(itemNo + "||" + planStart, 0d);
                    if (avail > 0) {
                        double fill = Math.min(avail, linkedLeft);
                        Map<String, Object> stock = new LinkedHashMap<>();
                        stock.put("sfaadocno", "可供应库存");
                        stock.put("sfaa019", planStart);
                        stock.put("sfaa020", dateOnly(node.get("sfaa020")));
                        stock.put("sfaa012", BigDecimal.valueOf(fill).toPlainString());
                        stock.put("kpsl", BigDecimal.valueOf(fill).toPlainString());
                        stock.put("_autoMatch", true);
                        stock.put("_forceQty", fill);
                        infos.add(stock);
                        linkedLeft -= fill;
                    }
                }
                // ③ 关联工单/可供应库存不足：继续匹配计划档库存行（来源一致优先），再自由工单 A/B/C
                if (linkedLeft > 0) {
                    List<Map<String, Object>> candidates = candidatesByItem.getOrDefault(itemNo, new ArrayList<>());
                    List<Map<String, Object>> extraStock = stockByItem.getOrDefault(itemNo, new ArrayList<>());
                    List<Map<String, Object>> adapted = buildAutoMatchInfos(
                            candidates, demand.date, linkedLeft, extraStock, usedDocnos, orderNo, orderSeq);
                    infos.addAll(adapted);
                    // 2026-12-04：自动匹配可能只覆盖部分余量，必须按实际命中量扣减，
                    // 否则后面补占位行会重复计算，导致排程数量超过订单需求。
                    double matchedQty = 0d;
                    for (Map<String, Object> a : adapted) matchedQty += numOrZero(a.get("_forceQty"));
                    linkedLeft -= matchedQty;
                }
                if (linkedLeft > 0) {
                    // 2026-12-04：关联工单容量排完后仍有余量（且库存/自由工单也匹配不足）时，
                    // 必须再生成一行「无法配到工单」占位，把剩余需求完整留在右表；
                    // 原来只在 infos 全空时才生成，导致本例 10052-6711=3341 被静默丢弃，
                    // 界面看到「可排数量」还有 3341 却不再排产。
                    Map<String, Object> placeholder = new LinkedHashMap<>();
                    placeholder.put("_forceQty", linkedLeft);
                    infos.add(placeholder);
                }
                }

                for (Map<String, Object> info : infos) {
                    String wo = s(info.get("sfaadocno"));
                    boolean noWo = wo.isEmpty();
                    if (noWo) {
                        // 自动匹配最后一层留下的空明细同样落占位工单号，保证能保存
                        wo = NO_WORK_ORDER;
                    }
                    if (itemNo.isEmpty()) {
                        skipped++;
                        continue;
                    }
                    // 占位行按「订单号+序号+品号」判重：同品号多个订单都要保留自己的需求行，
                    // 且不与库里已有的占位行撞到（真实工单行仍按「工单号+品号」判重）。
                    // 2026-12-03 可供应库存同品号会被多张订单使用，按订单号+序号判重，避免跨订单误跳过
                    // 2026-12-04：新增「上阶领料 不需要排」占位行同样按订单+序号判重，避免跨订单同品号误跳过
                    boolean stockLike = "可供应库存".equals(wo) || "无法配到工单".equals(wo) || NO_KIT_WORK_ORDER.equals(wo);
                    String dupKey = (noWo || stockLike)
                            ? wo + "||" + itemNo + "||" + orderNo + "||" + orderSeq
                            : wo + "||" + itemNo;
                    Object forceQty = info.get("_forceQty");
                    if (!noWo && existingKeys.contains(dupKey)) {
                        // 2026-12-04 口径补丁：存量行不重复 insert，但要回填本次算出的 sfahuc025（直接父级工单号）；
                        // 另外「可供应库存/无法配到工单」行按订单+序号判重，若旧行排程数量已过时也要同步，
                        // 否则明明查出可供应库存 15678，旧占位行仍是旧数量/0，看起来就像没用库存。
                        // 保存成功后再统一 updateByPk，避免保存失败时只改了一个字段造成半截数据。
                        Map<String, Object> oldRow = existingRows.get(dupKey);
                        if (oldRow != null) {
                            sfahuc fix = null;
                            if (!s(cv(oldRow, "sfahuc025")).equals(demand.parentWo)
                                    || !s(cv(oldRow, "sfahuc029")).equals(demand.parentItem)) {
                                fix = new sfahuc();
                                fix.setSfahuc025(demand.parentWo);
                                fix.setSfahuc029(demand.parentItem);
                            }
                            if (stockLike && forceQty != null) {
                                String newQty = forceQty instanceof Number
                                        ? BigDecimal.valueOf(((Number) forceQty).doubleValue()).toPlainString()
                                        : s(forceQty);
                                if (!newQty.isEmpty() && !s(cv(oldRow, "sfahuc016")).equals(newQty)) {
                                    if (fix == null) fix = new sfahuc();
                                    fix.setSfahuc016(newQty);
                                }
                            }
                            if (fix != null) {
                                fix.setSfahucent(task.ent);
                                fix.setSfahucsite(task.site);
                                fix.setSfahuc001(s(cv(oldRow, "sfahuc001")));
                                fix.setSfahuc002(s(cv(oldRow, "sfahuc002")));
                                fix.setSfahucdocno(s(cv(oldRow, "sfahucdocno")));
                                fix.setSfahucseq(s(cv(oldRow, "sfahucseq")));
                                fix.setSfahucmodid(task.userid);
                                fixParentWoRows.add(fix);
                            }
                        }
                        skipped++; continue;
                    }
                    if (!noWo) existingKeys.add(dupKey);
                    if (noWo) unmatched++;
                    String qty = s(info.get("sfaa012")).isEmpty() ? s(info.get("kpsl")) : s(info.get("sfaa012"));
                    String schedQtyStr = forceQty instanceof Number
                            ? BigDecimal.valueOf(((Number) forceQty).doubleValue()).toPlainString()
                            : (forceQty == null ? BigDecimal.valueOf(Math.min(need == null ? 0d : need, numOrZero(qty))).toPlainString() : s(forceQty));
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("_rowNo", i + 1);
                    row.put("sfahucdocno", "");                       // 保存时后端覆盖为 yyyyMMdd_部门
                    row.put("sfahucseq", String.valueOf(++nextSeq));
                    row.put("sfahuc004", orderNo);                    // 订单号
                    row.put("sfahuc005", orderSeq);                   // 订单序号
                    row.put("sfahuc002", itemNo);                     // 品号
                    row.put("sfahuc011", need == null ? "" : BigDecimal.valueOf(need).toPlainString());
                    row.put("sfahuc001", wo);                         // 工单号（库存行为「库存」）
                    row.put("imaf013", s(node.get("imaf013")));        // 补货策略（1采购/2自制/3委外），日期调整按 ooemuc_t 取前置/预留天数
                    row.put("sfahuc006", dateOnly(info.get("sfaa019")));
                    row.put("sfahuc007", dateOnly(info.get("sfaa020")));
                    row.put("sfahuc022", demand.date);                // 需求日期=直接上阶开工，逐级向上，出货日期兜底
                    row.put("deliveryDate", dateOnly(node.get("xmdd011"))); // 订单交期（保留展示用）
                    row.put("sfahuc025", demand.parentWo);
                    row.put("sfahuc029", demand.parentItem);   // 上阶品号：与上级工单号同时计算
                    row.put("sfahuc026", level);
                    // 2026-12-04 新增：把工单展开逐阶算出的「可排数量」写入需求数量 sfahuc028，
                    // 供右表核对为什么某些下阶可排数量为 0（该列只展示，不参与排程数量计算）。
                    row.put("sfahuc028", ddkpsj == null ? "" : BigDecimal.valueOf(ddkpsj).toPlainString());
                    row.put("sfahuc008", cc);
                    row.put("sfahuc003", qty);                        // 工单数量
                    row.put("sfahuc009", qty);
                    row.put("sfahuc016", schedQtyStr);                // 排程数量
                    row.put("sfahuc023", Boolean.TRUE.equals(info.get("_autoMatch")) ? "Y" : "");
                    row.put("sfahuc010", "");
                    row.put("sfahuc027", planDates.getOrDefault(orderNo + "||" + itemNo, ""));
                    // 层级1行用主表开工/完工覆盖（主表为空不覆盖，避免清掉 BOM 带出的工单日期）
                    // planEndDate 单独留底：日期调整时只允许按主计划完工推算，
                    // 避免主表日期为空时误拿 BOM 带出的工单日期去减预留天数
                    if ("1".equals(level)) {
                        String[] td = topDates.get(orderNo + "||" + itemNo);
                        if (td != null) {
                            if (!td[0].isEmpty()) row.put("sfahuc006", td[0]);
                            if (!td[1].isEmpty()) { row.put("planEndDate", td[1]); row.put("sfahuc007", td[1]); }
                            if (td.length > 2 && !td[2].isEmpty()) row.put("deliveryDate", td[2]);
                        }
                    }
                    // 2026-12-04：本批次新行也登记进父级工单号索引，保证同批次下阶行能按直接父级取到
                    String selfKey = s(row.get("sfahuc004")) + "||" + seqKey(row.get("sfahuc005")) + "||"
                            + s(row.get("sfahuc002")) + "||" + seqKey(row.get("sfahuc026"));
                    if (!wo.isEmpty()) {
                        woByKey.computeIfAbsent(selfKey, x -> new LinkedHashSet<>()).add(wo);
                        woSeqByKey.put(selfKey + "||" + wo, s(row.get("sfahucseq")));
                    }
                    rows.add(row);
                }
                if (i % 10 == 0 || i == flatNodes.size() - 1) {
                    mark(task, (int) (35 + Math.round(35d * (i + 1) / flatNodes.size())),
                            "生成排程明细 " + (i + 1) + "/" + flatNodes.size() + "，已生成 " + rows.size() + " 行");
                }
            }
            rowsBuilt = rows.size();
            mark(task, 72, "排程明细生成完成：" + rowsBuilt + " 行（跳过 " + skipped + " 行），开始调整生产日期");
            checkCancel(task);

            // ===== ③ 自动调整适配生产日期：先按 ooemuc_t 的前置/预留天数，未配置的行回退原 A10/A26/A30 规则 =====
            Map<String, long[]> leadCfg = loadOoemucConfig(task.ent, task.site);
            Map<String, String> strategyByItem = loadItemStrategy(task.ent, task.site, rows);
            dateChanged = adjustDates(rows, leadCfg, strategyByItem);
            mark(task, 80, "日期调整完成：" + dateChanged + " 行（ooemuc_t 配置 " + leadCfg.size() + " 组），开始保存");
            checkCancel(task);

            // ===== ④ 保存：直接复用 /saveSfahuc 的落库+sfaa_t 回写逻辑（含事务） =====
            Map<String, Object> saveReq = new HashMap<>();
            saveReq.put("list", rows);
            saveReq.put("userid", task.userid);
            saveReq.put("deptNo", task.deptNo);
            // saveSfahuc 声明返回 hutool JSON 接口，实际对象是 JSONObject；这里转成具体类型读取便捷方法
            JSON saveJson = indexController.saveSfahuc(saveReq);
            JSONObject saveRes = (JSONObject) saveJson;
            if (saveJson == null || !Boolean.TRUE.equals(saveRes.getBool("success"))) {
                throw new RuntimeException("保存排程失败：" + (saveJson == null ? "无返回" : saveRes.getStr("message")));
            }
            insertCount = saveRes.getInt("insertCount", 0);
            updateCount = saveRes.getInt("updateCount", 0);
            recordCount = insertCount + updateCount;
            // 2026-12-04：保存成功后再回填存量行的 sfahuc025（直接父级工单号），
            // 2026-12-09：同一份计算结果里的 sfahuc029（直接父级品号）必须一起回填，不能只补 025；
            // 只更新主键四列定位 + 025/029 + 修改人/时间，不动数量/日期，避免覆盖用户手填内容。
            for (sfahuc fix : fixParentWoRows) sfahucMapper.updateByPk(fix);
            long elapsedMs = System.currentTimeMillis() - t0;
            String summary = "批量展开 " + orders.size() + " 行 / BOM 节点 " + bomNodes
                    + "，生成排程 " + rowsBuilt + " 行（跳过 " + skipped + " 行）"
                    + "，未匹配工单占位 " + unmatched + " 行"
                    + "，日期调整 " + dateChanged + " 行"
                    + "，保存新增 " + insertCount + " 行、更新 " + updateCount + " 行"
                    // 2026-12-09：回填范围已含 sfahuc029，提示文案同步改，避免排查时只盯工单号漏看品号
                    + (fixParentWoRows.isEmpty() ? "" : "，回填上级工单号/上阶品号 " + fixParentWoRows.size() + " 行")
                    + "，耗时 " + formatDuration(elapsedMs);

            // ===== ⑤ OA 推送：workflowId=10021，创建人/接收人都取当前账号 ooag014 =====
            mark(task, 92, "保存完成，推送 OA 流程 10021");
            checkCancel(task);
            oaText = pushOa(task, summary);
            long totalMs = System.currentTimeMillis() - t0;
            task.result = summary + "；" + oaText + "；总耗时 " + formatDuration(totalMs);
            task.endMs = System.currentTimeMillis();
            task.status = MainPlanBatchStore.ST_DONE;
            mark(task, 100, "处理完成");
            finishDb(task, recordCount);
        } catch (CancelledException e) {
            String reached = task.stage;
            task.stage = "已终止";
            task.status = MainPlanBatchStore.ST_CANCELLED;
            task.result = "任务已终止（终止前阶段：" + reached + "）";
            task.endMs = System.currentTimeMillis();
            finishDb(task, recordCount);
        } catch (Exception e) {
            String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            task.stage = "处理失败：" + msg;
            task.status = MainPlanBatchStore.ST_FAILED;
            task.result = "处理失败：" + msg + "，耗时 " + formatDuration(System.currentTimeMillis() - t0);
            task.endMs = System.currentTimeMillis();
            finishDb(task, recordCount);
            e.printStackTrace();
        }
    }

    /**
     * 写进度：内存台账更新阶段文案+百分比，同时实时写 logkuc_t.logkuc006，
     * 外部系统查表也能看到当前进度；前端仍走内存台账轮询（无库表延迟）。
     */
    private void mark(BatchTask task, int progress, String stage) {
        task.stage = stage;
        task.progress = progress;
        try {
            Map<String, Object> p = new HashMap<>();
            p.put("ent", task.ent);
            p.put("site", task.site);
            p.put("userid", task.userid);
            p.put("submitTime", task.submitTime);
            p.put("placeholderTime", task.placeholderFinishTime);
            p.put("progress", progress);
            logkucMapper.updateProgress(p);
        } catch (Exception e) {
            // 进度写失败不能中断主流程（用户业务数据更重要），只打日志
            System.err.println("[电子主计划批处理] 写 logkuc_t 进度失败 taskId=" + task.taskId + "：" + e.getMessage());
        }
    }

    /**
     * 任务结束写 logkuc_t：003 完成时间由数据库 SYSTIMESTAMP 覆盖，
     * 004 耗时按 HHMMSS 数字（1小时2分30秒→10230），005 落库笔数，006 最终进度。
     */
    private void finishDb(BatchTask task, int recordCount) {
        try {
            Map<String, Object> p = new HashMap<>();
            p.put("ent", task.ent);
            p.put("site", task.site);
            p.put("userid", task.userid);
            p.put("submitTime", task.submitTime);
            p.put("placeholderTime", task.placeholderFinishTime);
            long ms = task.endMs > 0 ? task.endMs - task.startMs : 0;
            long totalSec = ms / 1000;
            long hours = totalSec / 3600;
            long minutes = (totalSec % 3600) / 60;
            long seconds = totalSec % 60;
            p.put("hhmmss", hours * 10000 + minutes * 100 + seconds);
            p.put("recordCount", recordCount);
            p.put("progress", task.progress);
            logkucMapper.finish(p);
        } catch (Exception e) {
            // 记录完成信息失败不能影响主流程（排程数据已落库），只打日志
            System.err.println("[电子主计划批处理] 写 logkuc_t 完成信息失败 taskId=" + task.taskId + "：" + e.getMessage());
        }
    }

    /** 终止标记：只在阶段边界/逐行循环检查，避免 IN 子句执行到一半留下半批数据 */
    private void checkCancel(BatchTask task) throws CancelledException {
        if (task.cancelled) throw new CancelledException();
    }

    private static class CancelledException extends Exception {
        private static final long serialVersionUID = 1L;
    }

    /**
     * OA 推送：复用车间计划审核同一个 OaWorkflowClient（创建即自动流转，不再二次 submit）。
     * 字段按 OA WebService getCreateWorkflowRequestInfo(10021, ooag014) 实测的表单字段：
     *   zt 主题 / sy1 事由 / nr 内容(必填) / sqr 发起人 / sqbm 发起人部门 / sqrq 申请日期 /
     *   sqfb 申请分部 / lcbh 流程编号 / sptzry 接收人员(必填) / sy 事由12 / xgjf 相关附件
     * 2026-12-02 修正：截图小字曾误读成 ncr/jscry、nqr/jsbtry，导致必填的 sptzry 没值，
     * OA 创建流程返回 -7（下一节点出错）；接收人员按用户口径取提交人自己的 ooag014。
     * OA 失败不再吞掉，抛异常 → 任务标记失败并明确提示；已保存的排程数据不回滚，同时打日志便于排查。
     */
    private String pushOa(BatchTask task, String summary) {
        try {
            Map<String, Object> params = new HashMap<>();
            params.put("username", task.userid);
            params.put("ent", task.ent);
            Map<String, Object> user = oaWorkflowMapper.queryOaUserDept(params);
            if (user == null) throw new RuntimeException("账号 " + task.userid + " 在 ooag_t 未找到");
            String oaUserId = any(user, "oaUserId");
            String oaDeptId = any(user, "oaDeptId");
            String userName = any(user, "userName");
            if (!oaUserId.matches("\\d+")) throw new RuntimeException("ooag014 未维护或不是数字：" + oaUserId);
            String today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE);
            String zt = "主计划批处理通知" + today + (userName.isEmpty() ? task.userName : userName);

            List<OaWorkflowClient.Field> mainFields = new ArrayList<>();
            mainFields.add(new OaWorkflowClient.Field("zt", zt));                     // 主题
            mainFields.add(new OaWorkflowClient.Field("sy1", "电子主计划批处理"));     // 事由
            mainFields.add(new OaWorkflowClient.Field("nr", summary));                // 内容：处理结果+耗时
            mainFields.add(new OaWorkflowClient.Field("sqr", oaUserId));              // 发起人=当前账号 ooag014（OA 实测字段名 sqr）
            mainFields.add(new OaWorkflowClient.Field("sqbm", oaDeptId));             // 发起人所在部门
            mainFields.add(new OaWorkflowClient.Field("sqrq", today));                // 申请日期
            mainFields.add(new OaWorkflowClient.Field("sqfb", oaDeptId));             // 申请分部
            mainFields.add(new OaWorkflowClient.Field("lcbh", batchWorkflowId));      // 流程编号
            mainFields.add(new OaWorkflowClient.Field("sptzry", oaUserId));           // 接收人员(必填)=提交人自己 ooag014，OA 实测字段名 sptzry
            mainFields.add(new OaWorkflowClient.Field("sy", summary));                // 事由12
            mainFields.add(new OaWorkflowClient.Field("xgjf", ""));                   // 相关附件（无附件）

            OaWorkflowClient.Result oa = oaWorkflowClient.createAndSubmit(
                    oaUserId, zt, batchWorkflowId, mainFields, new ArrayList<>());
            task.oaRequestId = oa.requestid;
            System.out.println("[电子主计划批处理] OA推送 taskId=" + task.taskId
                    + " workflowId=" + batchWorkflowId + " success=" + oa.success
                    + " requestid=" + oa.requestid + " message=" + oa.message);
            if (!oa.success) {
                throw new RuntimeException("OA 推送失败（workflowId=" + batchWorkflowId + "）：" + oa.message);
            }
            return "OA 已推送（requestid=" + oa.requestid + "）";
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            System.err.println("[电子主计划批处理] OA推送异常 taskId=" + task.taskId + "：" + msg);
            throw new RuntimeException("OA 推送异常：" + msg);
        }
    }

    // ---------------------------------------------------------------- 小工具

    /** 需求日期结果：date=逐级向上找到的开工日期（出货日期兜底），parentWo=直接上阶的完整工单号串，parentItem=直接上阶品号 */
    private static class DemandInfo {
        final String date;
        final String parentWo;
        final String parentItem;
        DemandInfo(String date, String parentWo, String parentItem) {
            this.date = date;
            this.parentWo = parentWo;
            this.parentItem = parentItem;
        }
    }

    /**
     * 需求日期 + 上级工单号（2026-12-04 口径调整，与前端 resolveDemandInfo 一致）：
     *  - 需求日期口径不变：从直接上阶向上找首个有开工日期的祖先，整条链都没有用出货日期兜底；
     *  - 上级工单号按「订单+序号+品号+层级」从右表已有行取直接父级的工单号串，多张空格分隔；
     *    批量 BOM 节点的 sfaadocno 会混入同品号其它订单工单，仅当右表还没父级行时回退到它。
     */
    private static DemandInfo resolveDemand(JSONArray tree, Map<String, Object> node,
                                            Map<String, Set<String>> woByKey,
                                            Map<String, String> woSeqByKey) {
        String key = nodeKey(node);
        List<Map<String, Object>> chain = new ArrayList<>();
        findPath(tree, key, chain);
        String date = "";
        for (int i = chain.size() - 1; i >= 0; i--) {
            String d = dateOnly(chain.get(i).get("sfaa019"));
            if (!d.isEmpty()) { date = d; break; }
        }
        if (date.isEmpty()) date = dateOnly(node.get("xmdd011"));
        String parentWo = "";
        String parentItem = "";
        // 坑点：后端 findPath 会把目标节点自己也放进 chain（与前端 ancestors 不同），
        // 所以直接父级是倒数第二个；之前误取最后一个，导致 sfahuc025 写成了本行自己的工单号。
        int parentIdx = chain.size() - 2;
        // 2026-12-05：口径回退——只取直接父级的工单号（不向上找真实工单）。
        // 直接父级若是占位行（可供应库存/无法配到工单/上阶已领料），则追加「上级品号-上级项次」后缀，
        // 显示成「可供应库存-品号-项次」，用来区分是哪个父级行产生的占位工单号。
        if (parentIdx >= 0) {
            Map<String, Object> parent = chain.get(parentIdx);
            parentItem = itemOf(parent);   // 上阶品号：直接上阶 BOM 节点的品号
            Set<String> wos = woByKey == null ? null : woByKey.get(parentWoKey(parent));
            if (wos != null && !wos.isEmpty()) {
                List<String> sorted = new ArrayList<>(wos);
                Collections.sort(sorted);
                parentWo = String.join(" ", sorted);
                if (parentWo.length() > 200) parentWo = parentWo.substring(0, 200);
            } else {
                parentWo = joinWos(parent.get("sfaadocno"));
            }
            // 占位工单号追加「上级品号-上级项次」：项次取右表第一栏 sfahucseq（不是 BOM 的 bmba009），
            // 按「父级key||父级工单号」从 woSeqByKey 取；sfahuc025 是 VARCHAR2(200)，按 200 截断兜底
            if (!parentWo.isEmpty() && isPlaceholderWo(parentWo)) {
                String parentKey = parentWoKey(parent);
                String parentSeq = woSeqByKey == null ? "" : s(woSeqByKey.get(parentKey + "||" + parentWo));
                parentWo = parentWo + "-" + itemOf(parent) + "-" + parentSeq;
                if (parentWo.length() > 200) parentWo = parentWo.substring(0, 200);
            }
        }
        return new DemandInfo(date, parentWo, parentItem);
    }

    private static boolean findPath(JSONArray nodes, String targetKey, List<Map<String, Object>> chain) {
        if (nodes == null) return false;
        for (int i = 0; i < nodes.size(); i++) {
            Map<String, Object> n = asMap(nodes.get(i));
            List<Map<String, Object>> next = new ArrayList<>(chain);
            next.add(n);
            if (nodeKey(n).equals(targetKey)) {
                chain.clear();
                chain.addAll(next);
                return true;
            }
            if (findPath(n.get("children") instanceof JSONArray ? (JSONArray) n.get("children") : null, targetKey, next)) {
                chain.clear();
                chain.addAll(next);
                return true;
            }
        }
        return false;
    }

    /** BOM 节点定位键：订单号+序号+品号+项序+层级；flat 与 tree 节点字段同源 */
    private static String nodeKey(Map<String, Object> n) {
        return s(n.get("订单号")) + "||" + s(n.get("订单序号")) + "||" + itemOf(n)
                + "||" + s(n.get("bmba009")) + "||" + s(n.get("level"));
    }

    /** 收集 tree 节点上算好的 ddkpsj，供同步回 flat 节点（两套 JSONObject 实例） */
    private static void collectDdkpsj(JSONArray nodes, Map<String, Object> out) {
        if (nodes == null) return;
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject node = nodes.getJSONObject(i);
            Map<String, Object> m = node;
            out.put(nodeKey(m), m.get("ddkpsj"));
            collectDdkpsj(node.getJSONArray("children"), out);
        }
    }

    private static String itemOf(Map<String, Object> n) {
        String item = s(n.get("itemNo"));
        if (!item.isEmpty()) return item;
        return "1".equals(s(n.get("level"))) ? s(n.get("bmba001")) : s(n.get("bmba003"));
    }

    /** 右表父级行定位键：订单号+序号+品号+层级（序号按数值归一，兼容 NUMBER 列回传 2.0）。 */
    private static String parentWoKey(Map<String, Object> n) {
        return s(n.get("订单号")) + "||" + seqKey(n.get("订单序号")) + "||" + itemOf(n)
                + "||" + seqKey(n.get("level"));
    }

    private static String seqKey(Object v) {
        Double d = n(v);
        return d == null ? s(v) : BigDecimal.valueOf(d).stripTrailingZeros().toPlainString();
    }

    /**
     * 逐阶「可排数量」重算（2026-12-04 用户新口径，先只在批处理提交生效）：
     * 层级1 = MIN(订单需求用量, Σ工单未生产量 sfaa012-sfaa050)；层级N = Σ(每个上阶工单) min(上阶可排量×K, MC)。
     *   K  = sfba013(总应发) / sfaa012(工单生产数量)；
     *   MA = sfba013 - sfba016(已发) 为工单未领量；
     *   MB = 该物料在当前订单行已排 SUM(sfahuc016)；
     *   MC = max(0, MA - MB)，MC=0 则本工单对该下阶无需求，可排数量为 0。
     * 坑点：不能再用 BOM 节点自身的 sfaadocno 算自己，必须拿「直接父级的工单号串」逐张抵扣。
     */
    private static void applySchedulable(JSONArray nodes, String parentWos, double parentQty,
                                         Map<String, Double> scheduledQty, Map<String, double[]> woMat,
                                         Map<String, double[]> woProdByWo) {
        if (nodes == null) return;
        for (int idx = 0; idx < nodes.size(); idx++) {
            JSONObject node = nodes.getJSONObject(idx);
            Map<String, Object> m = node;
            double qty;
            if ("1".equals(s(m.get("level")))) {
                // 2026-12-04 用户举例：订单需求1000、工单未生产1200 → 顶层可排数量=1000。
                // 顶层不能用「订单需求-已排」(已排满就变0，会把下阶全掐掉)，改为 MIN(订单需求, 工单未生产量合计)。
                double need = numOrZero(m.get("订单需求用量"));
                double unproduced = 0d;
                boolean hasProd = false;
                for (String wo : s(m.get("sfaadocno")).split("\\s+")) {
                    if (wo.trim().isEmpty()) continue;
                    double[] p = woProdByWo.get(wo.trim());
                    if (p == null) continue;
                    hasProd = true;
                    unproduced += Math.max(0d, p[0] - p[1]);        // sfaa012 - sfaa050 未生产量
                }
                qty = hasProd ? Math.min(need, unproduced) : need;
            } else {
                String childItem = itemOf(m);
                String key = s(m.get("订单号")) + "||" + seqKey(m.get("订单序号")) + "||" + childItem;
                double mb = scheduledQty.getOrDefault(key, 0d);
                qty = 0d;
                for (String wo : parentWos.split("\\s+")) {
                    if (wo.trim().isEmpty()) continue;
                    double[] mat = woMat.get(wo.trim() + "||" + childItem);
                    if (mat == null || mat[2] <= 0) continue;
                    double ma = Math.max(0d, mat[0] - mat[1]);       // MA 工单未领量
                    double mc = Math.max(0d, ma - mb);               // MC 扣掉已排后的未排量
                    double k = mat[0] / mat[2];                      // 生产一套需要的数量
                    double k1 = parentQty * k;                       // 按上阶可排量折算的本阶需求
                    qty += Math.min(k1, mc);
                }
            }
            node.set("ddkpsj", BigDecimal.valueOf(qty).setScale(0, RoundingMode.HALF_UP).longValue());
            applySchedulable(node.getJSONArray("children"), s(m.get("sfaadocno")), qty,
                    scheduledQty, woMat, woProdByWo);
        }
    }

    /** 2026-12-03 可供应库存比较基准：右表预计开工日期。优先主表层级1开工日，其次 BOM 工单开工日，最后需求日期兜底。 */
    private static String planStartOf(Map<String, Object> node, Map<String, String[]> topDates, String demandDate) {
        String[] td = topDates.get(s(node.get("订单号")) + "||" + itemOf(node));
        if (td != null && !td[0].isEmpty()) return dateOnly(td[0]);
        String woStart = dateOnly(node.get("sfaa019"));
        return woStart.isEmpty() ? dateOnly(demandDate) : woStart;
    }

    /** 2026-12-03 库存匹配前预推算右表最终预计开工日：A10/A26 下阶=层级1开工-15天，A30→A30 对齐，其余回退。 */
    private static String expectedStartOf(Map<String, Object> node, List<Map<String, Object>> flatNodes,
                                          Map<String, String[]> topDates, String demandDate) {
        String fallback = planStartOf(node, topDates, demandDate);
        String orderNo = s(node.get("订单号"));
        String orderSeq = s(node.get("订单序号"));
        Map<String, Object> top = null;
        for (Map<String, Object> n : flatNodes) {
            if (orderNo.equals(s(n.get("订单号"))) && orderSeq.equals(s(n.get("订单序号")))
                    && "1".equals(s(n.get("level")))) { top = n; break; }
        }
        if (top == null) return fallback;
        String[] td = topDates.get(orderNo + "||" + itemOf(top));
        String topStart = (td != null ? td[0] : dateOnly(top.get("sfaa019")));
        if (topStart.isEmpty()) return fallback;
        String topCc = costCenterOf(top);
        String cc = costCenterOf(node);
        if ("A10".equals(cc) || "A26".equals(cc)) {
            try {
                return LocalDate.parse(topStart, DateTimeFormatter.ISO_LOCAL_DATE).minusDays(15)
                        .format(DateTimeFormatter.ISO_LOCAL_DATE);
            } catch (Exception ignore) {
                return fallback;
            }
        }
        if ("A30".equals(topCc) && "A30".equals(cc)) return topStart;
        return fallback;
    }

    private static String costCenterOf(Map<String, Object> node) {
        String cc = s(node.get("sfaa068"));
        return cc.isEmpty() ? s(node.get("imae035")) : cc;
    }

    /** 2026-12-03 库存来源优先级：来源单号/序号与当前订单一致(row_flag=1)排最前，其次其它来源库存，最后无来源。 */
    private static int stockSourceScore(Map<String, Object> o, String orderNo, String orderSeq) {
        int flag = (int) numOrZero(o.get("row_flag"));
        if (flag == 1 && !orderNo.isEmpty()
                && orderNo.equals(s(o.get("sfaa022"))) && orderSeq.equals(s(o.get("sfaa023")))) return 0;
        return flag == 1 ? 1 : 2;
    }

    /**
     * 自动匹配工单（移植前端 pickAutoWorkOrder）：
     * ① kpsl>=剩余 ② 无来源单号 ③ 完工<=需求日期 ④ sfaastus=F ⑤ 未入库>0 ⑥ 未入库>=剩余，
     * 兜底层可依次放宽 ③②⑥；多张小工单按完工日期由早到晚逐张累加，用 excludeDocnos 防重复。
     */
    private static Map<String, Object> pickAutoWorkOrder(List<Map<String, Object>> woRows, double remain,
                                                          String demandDate, boolean requireKpslGte,
                                                          boolean requireNoSource, Set<String> exclude,
                                                          boolean ignoreFinishDate, boolean ignoreUnrecvGte,
                                                          String sourceOrderNo, String sourceOrderSeq) {
        List<Map<String, Object>> pool = new ArrayList<>();
        for (Map<String, Object> o : woRows) {
            String docno = s(o.get("sfaadocno"));
            if (exclude != null && exclude.contains(docno)) continue;
            if (requireKpslGte && numOrZero(o.get("kpsl")) < remain) continue;
            // 2026-12-03 原配工单：sfaa022/sfaa023 与当前订单号/序号一致时，即使 A 层要求无来源也放行
            String woSrc = s(o.get("sfaa022"));
            String woSeq = s(o.get("sfaa023"));
            boolean sourceMatch = !sourceOrderNo.isEmpty() && sourceOrderNo.equals(woSrc) && sourceOrderSeq.equals(woSeq);
            if (requireNoSource && !woSrc.isEmpty() && !sourceMatch) continue;
            if (!"F".equals(s(o.get("sfaastus")).toUpperCase())) continue;
            double unrecv = numOrZero(o.get("sfaa012")) - numOrZero(o.get("sfaa050"));
            if (!(unrecv > 0)) continue;
            if (!ignoreUnrecvGte && unrecv < remain) continue;
            if (!ignoreFinishDate) {
                String finish = dateOnly(o.get("sfaa020"));
                if (finish.isEmpty() || demandDate.isEmpty() || finish.compareTo(demandDate) > 0) continue;
            }
            pool.add(o);
        }
        if (pool.isEmpty()) return null;
        // 2026-12-03 原配工单最高优先级：来源一致排最前，其次才按完工日期最早
        pool.sort((a, b) -> {
            boolean ma = !sourceOrderNo.isEmpty() && sourceOrderNo.equals(s(a.get("sfaa022"))) && sourceOrderSeq.equals(s(a.get("sfaa023")));
            boolean mb = !sourceOrderNo.isEmpty() && sourceOrderNo.equals(s(b.get("sfaa022"))) && sourceOrderSeq.equals(s(b.get("sfaa023")));
            if (ma != mb) return ma ? -1 : 1;
            return dateOnly(a.get("sfaa020")).compareTo(dateOnly(b.get("sfaa020")));
        });
        return pool.get(0);
    }

    /** 移植前端 buildAutoMatchInfos：库存优先，再按 A→B→C 五层兜底，命中行打 _autoMatch */
    private static List<Map<String, Object>> buildAutoMatchInfos(List<Map<String, Object>> candidates,
                                                                 String demandDate, double remainQty,
                                                                 List<Map<String, Object>> extraStockRows,
                                                                 Set<String> usedArg,
                                                                 String sourceOrderNo, String sourceOrderSeq) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (remainQty <= 0) return result;
        // 2026-12-03 库存优先：来源单号=订单号 && 来源序号=序号(row_flag=1) 的库存排最前，
        // 其次其它来源库存，最后无来源库存；逐行按 kpsl 消耗，不同来源不合并成一笔。
        List<Map<String, Object>> stockRows = new ArrayList<>();
        List<Map<String, Object>> woRows = new ArrayList<>();
        for (Map<String, Object> o : candidates) {
            if ("库存".equals(s(o.get("sfaadocno")))) stockRows.add(o); else woRows.add(o);
        }
        stockRows.sort((a, b) -> {
            int sa = stockSourceScore(a, sourceOrderNo, sourceOrderSeq);
            int sb = stockSourceScore(b, sourceOrderNo, sourceOrderSeq);
            if (sa != sb) return sa - sb;
            return Double.compare(numOrZero(b.get("kpsl")), numOrZero(a.get("kpsl")));
        });
        double left = remainQty;
        for (Map<String, Object> o : stockRows) {
            if (left <= 0) break;
            double avail = numOrZero(o.get("kpsl"));
            if (avail <= 0) continue;
            double fill = Math.min(avail, left);
            Map<String, Object> info = new LinkedHashMap<>(o);
            info.put("sfaadocno", "库存");
            info.put("_forceQty", fill);
            info.put("_autoMatch", true);
            result.add(info);
            left -= fill;
        }
        if (left <= 0) return result;
        Set<String> used = new HashSet<>();
        if (usedArg != null) used.addAll(usedArg);
        // fillWithWorkOrders 的五层兜底：每层都用同一份 used，避免重复选同一张工单
        for (int layer = 0; layer < 5 && left > 0; layer++) {
            boolean ignoreFinish = layer >= 1;
            boolean ignoreSource = layer >= 2;
            boolean ignoreUnrecv = layer == 4;
            int guard = 0;
            while (left > 0 && guard++ < 10000) {
                // 2026-12-03：A 层源单号为空限制对「原配工单」放行；来源一致的工单在所有层都排最前
                Map<String, Object> wo = pickAutoWorkOrder(woRows, left, demandDate, true, !ignoreSource, used, ignoreFinish, ignoreUnrecv, sourceOrderNo, sourceOrderSeq);
                if (wo == null) wo = pickAutoWorkOrder(woRows, left, demandDate, true, false, used, ignoreFinish, ignoreUnrecv, sourceOrderNo, sourceOrderSeq);
                if (wo == null) wo = pickAutoWorkOrder(woRows, left, demandDate, false, false, used, ignoreFinish, ignoreUnrecv, sourceOrderNo, sourceOrderSeq);
                if (wo == null) break;
                String docno = s(wo.get("sfaadocno"));
                used.add(docno);
                double avail = numOrZero(wo.get("kpsl"));
                if (avail <= 0) avail = numOrZero(wo.get("sfaa012"));
                if (avail <= 0) break;
                double fill = avail >= left ? left : avail;
                Map<String, Object> info = new LinkedHashMap<>(wo);
                info.put("_forceQty", fill);
                info.put("_autoMatch", true);
                result.add(info);
                left -= fill;
            }
            // 第4层：不限来源单号的库存兜底（与前端 extraStockRows 同口径）
            if (layer == 3 && left > 0 && extraStockRows != null) {
                Set<String> usedStock = new HashSet<>();
                for (Map<String, Object> o : stockRows) usedStock.add(s(o.get("sfaa010")) + "||" + numOrZero(o.get("kpsl")));
                double extraQty = 0;
                Map<String, Object> firstExtra = null;
                for (Map<String, Object> o : extraStockRows) {
                    if (!"库存".equals(s(o.get("sfaadocno")))) continue;
                    if (usedStock.contains(s(o.get("sfaa010")) + "||" + numOrZero(o.get("kpsl")))) continue;
                    double q = numOrZero(o.get("kpsl"));
                    if (q <= 0) continue;
                    extraQty += q;
                    if (firstExtra == null) firstExtra = o;
                }
                if (extraQty > 0 && firstExtra != null) {
                    double fill = extraQty >= left ? left : extraQty;
                    Map<String, Object> info = new LinkedHashMap<>(firstExtra);
                    info.put("sfaadocno", "库存");
                    info.put("_forceQty", fill);
                    info.put("_autoMatch", true);
                    result.add(info);
                    left -= fill;
                }
            }
        }
        // 2026-12-02：剩余量仍无工单可配时留一行「占位工单」，把剩余数量带下去，
        // 调用方将该行工单号写成 无法配到工单，保证 /saveSfahuc 不会因工单号为空跳过
        if (left > 0) {
            Map<String, Object> placeholder = new LinkedHashMap<>();
            placeholder.put("_forceQty", left);
            result.add(placeholder);
        }
        return result;
    }

    /**
     * 自动调整适配生产日期（与前端 adjustScheduleDatesByBomLevel 同口径）：
     * 按订单号+序号分组，层级1非库存行为基准，库存行跳过。
     * 优先查 ooemuc_t（成本中心+补货策略 → A1前置天数/A2预留天数）：采购件用上阶成本中心；
     * 命中时 sfahuc022/sfahuc007 = 上阶开工 - A2，sfahuc006 = 上阶开工 - A2 - A1。
     * 层级1（无上级工单号）按主计划完工：sfahuc006 = 主计划完工 - A2 - A1，
     * sfahuc007/sfahuc022 = 主计划完工 - A2；
     * 调整后的层级1日期作为下阶推算基准。
     * 未配置才回退原规则：A10/A26 减 15 天，A30→A30 对齐。
     */
    private static int adjustDates(List<Map<String, Object>> rows,
                                   Map<String, long[]> leadCfg,
                                   Map<String, String> strategyByItem) {
        Map<String, List<Map<String, Object>>> groups = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            groups.computeIfAbsent(s(r.get("sfahuc004")) + "||" + s(r.get("sfahuc005")), k -> new ArrayList<>()).add(r);
        }
        int changed = 0;
        for (List<Map<String, Object>> group : groups.values()) {
            // 2026-12-09：阶层1且无上级工单号的行，按主计划完工减 A2 预留天数、A1 前置天数调整
            // 预计开工 = 主计划完工(sfaguc010) - A2 - A1；预计完工 = 主计划完工 - A2
            for (Map<String, Object> r : group) {
                if (!"1".equals(s(r.get("sfahuc026"))) || "库存".equals(s(r.get("sfahuc001")))) continue;
                if (!s(r.get("sfahuc025")).trim().isEmpty()) continue;
                String rCc = s(r.get("sfahuc008")).toUpperCase();
                String rStrategy = s(r.get("imaf013")).trim();
                if (rStrategy.isEmpty()) rStrategy = s(strategyByItem.get(s(r.get("sfahuc002")).trim()));
                long[] rDays = leadCfg.get(rCc + "||" + rStrategy);
                LocalDate planEnd = parseYmd(s(r.get("planEndDate")));
                if (rDays == null || planEnd == null) continue;
                LocalDate end = planEnd.minusDays(rDays[1]);
                r.put("sfahuc006", end.minusDays(rDays[0]).format(DateTimeFormatter.ISO_LOCAL_DATE));
                r.put("sfahuc007", end.format(DateTimeFormatter.ISO_LOCAL_DATE));
                r.put("sfahuc022", end.format(DateTimeFormatter.ISO_LOCAL_DATE));
                changed++;
            }
            // 基准行：取第一条层级1非库存、且已有开工日的行（用调整后的日期）
            Map<String, Object> top = null;
            for (Map<String, Object> r : group) {
                if ("1".equals(s(r.get("sfahuc026"))) && !"库存".equals(s(r.get("sfahuc001")))
                        && !s(r.get("sfahuc006")).isEmpty()) { top = r; break; }
            }
            if (top == null) continue;
            String topStart = s(top.get("sfahuc006"));
            String topEnd = s(top.get("sfahuc007"));
            String topCc = s(top.get("sfahuc008")).toUpperCase();
            LocalDate startDate = parseYmd(topStart);
            for (Map<String, Object> r : group) {
                if (r == top || "库存".equals(s(r.get("sfahuc001")))) continue;
                Double lv = n(r.get("sfahuc026"));
                if (lv == null || lv <= 1) continue;
                String cc = s(r.get("sfahuc008")).toUpperCase();
                String strategy = s(r.get("imaf013")).trim();
                if (strategy.isEmpty()) strategy = s(strategyByItem.get(s(r.get("sfahuc002")).trim()));
                // 采购件的成本中心取上阶，其余取本行；配置键=成本中心||补货策略
                String lookupCc = "1".equals(strategy) ? topCc : cc;
                long[] days = leadCfg.get(lookupCc + "||" + strategy);
                String start = null, end = null, demand = null;
                if (days != null && startDate != null) {
                    LocalDate demandDate = startDate.minusDays(days[1]);   // A2 预留天数
                    demand = demandDate.format(DateTimeFormatter.ISO_LOCAL_DATE);
                    end = demand;
                    start = demandDate.minusDays(days[0]).format(DateTimeFormatter.ISO_LOCAL_DATE); // 再减 A1 前置天数
                } else if (("A10".equals(cc) || "A26".equals(cc)) && startDate != null) {
                    demand = topStart;
                    end = topStart;
                    start = startDate.minusDays(15).format(DateTimeFormatter.ISO_LOCAL_DATE);
                } else if ("A30".equals(topCc) && "A30".equals(cc)) {
                    start = topStart;
                    end = topEnd;
                }
                if (start == null && end == null && demand == null) continue;
                if (start != null) r.put("sfahuc006", start);
                if (end != null) r.put("sfahuc007", end);
                if (demand != null) r.put("sfahuc022", demand);
                changed++;
            }
        }
        return changed;
    }

    /**
     * 读取「成本中心对应的前置日期设置」ooemuc_t：key=成本中心||补货策略，value={A1前置天数, A2预留天数}。
     * 查询失败/无配置时返回空表，adjustDates 自动回退原 15 天/A30 对齐规则。
     */
    private Map<String, long[]> loadOoemucConfig(String ent, String site) {
        Map<String, long[]> cfg = new HashMap<>();
        try {
            Map<String, Object> req = new HashMap<>();
            req.put("ent", ent);
            req.put("site", site);
            JSONObject res = indexController.queryOoemuc(req);
            if (res == null || !Boolean.TRUE.equals(res.getBool("success"))) return cfg;
            JSONArray list = res.getJSONArray("list");
            if (list == null) return cfg;
            for (int i = 0; i < list.size(); i++) {
                JSONObject one = list.getJSONObject(i);
                String cc = s(one.get("costCenter")).trim().toUpperCase();
                String strategy = s(one.get("strategy")).trim();
                if (cc.isEmpty() || strategy.isEmpty()) continue;
                cfg.put(cc + "||" + strategy, new long[]{
                        (long) numOrZero(one.get("leadDays")),      // A1 前置天数 ooemuc002
                        (long) numOrZero(one.get("reserveDays"))    // A2 预留天数 ooemuc004
                });
            }
        } catch (Exception e) {
            // 配置查询异常不影响批处理主流程，按原规则推算
        }
        return cfg;
    }

    /** 行上没带补货策略时，按品号批量补 imaf_t.imaf013（一次接口，避免逐行查库） */
    private Map<String, String> loadItemStrategy(String ent, String site, List<Map<String, Object>> rows) {
        Map<String, String> map = new HashMap<>();
        Set<String> items = new LinkedHashSet<>();
        for (Map<String, Object> r : rows) {
            if (!s(r.get("imaf013")).trim().isEmpty()) continue;
            String item = s(r.get("sfahuc002")).trim();
            if (!item.isEmpty()) items.add(item);
        }
        if (items.isEmpty()) return map;
        try {
            Map<String, Object> req = new HashMap<>();
            req.put("ent", ent);
            req.put("site", site);
            req.put("items", new ArrayList<>(items));
            JSONObject res = indexController.batchQueryItemInfo(req);
            if (res == null || !Boolean.TRUE.equals(res.getBool("success"))) return map;
            JSONArray list = res.getJSONArray("list");
            if (list == null) return map;
            for (int i = 0; i < list.size(); i++) {
                JSONObject one = list.getJSONObject(i);
                String item = s(one.get("itemno")).trim();
                if (!item.isEmpty()) map.put(item, s(one.get("imaf013")).trim());
            }
        } catch (Exception e) {
            // 补货策略缺失时不阻断，adjustDates 会按本行成本中心继续尝试匹配配置
        }
        return map;
    }

    private static LocalDate parseYmd(String v) {
        String x = dateOnly(v);
        if (x.isEmpty()) return null;
        try {
            return LocalDate.parse(x.length() >= 10 ? x.substring(0, 10) : x, DateTimeFormatter.ISO_LOCAL_DATE);
        } catch (Exception e) {
            return null;
        }
    }

    /** 耗时展示：毫秒 → 「1小时2分30秒」，与 logkuc004 的 HHMMSS 数字口径一一对应 */
    private static String formatDuration(long ms) {
        long totalSec = Math.max(0, ms) / 1000;
        long hours = totalSec / 3600;
        long minutes = (totalSec % 3600) / 60;
        long seconds = totalSec % 60;
        StringBuilder sb = new StringBuilder();
        if (hours > 0) sb.append(hours).append("小时");
        if (minutes > 0) sb.append(minutes).append("分");
        if (seconds > 0 || sb.length() == 0) sb.append(seconds).append("秒");
        return sb.toString();
    }

    private static String s(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    /** 2026-12-03 Oracle/MyBatis 直查 Mapper 返回的列键是大写，统一大小写读取，避免取到空值。 */
    private static Object cv(Map<String, Object> m, String key) {
        if (m == null) return null;
        Object v = m.get(key);
        if (v != null) return v;
        for (Map.Entry<String, Object> e : m.entrySet()) {
            if (key.equalsIgnoreCase(e.getKey())) return e.getValue();
        }
        return null;
    }

    private static Double n(Object v) {
        String x = s(v);
        if (x.isEmpty()) return null;
        try {
            return new BigDecimal(x).doubleValue();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static double numOrZero(Object v) {
        Double d = n(v);
        return d == null ? 0d : d;
    }

    /** 日期列只取 YYYY-MM-DD，避免 OA/落库带时间部分 */
    private static String dateOnly(Object v) {
        String x = s(v).replace('/', '-');
        if (x.length() >= 10) {
            String d = x.substring(0, 10);
            return d.matches("\\d{4}-\\d{2}-\\d{2}") ? d : "";
        }
        return "";
    }

    /** 2026-12-05：占位工单号判断——可供应库存/无法配到工单/上阶已领料。
     *  用途：① resolveDemand 取直接父级为占位行时追加上级品号+项次；② 存量占位行登记 4 段判重 key。 */
    private static boolean isPlaceholderWo(String wo) {
        String w = s(wo).trim();
        return w.isEmpty() || "可供应库存".equals(w) || NO_WORK_ORDER.equals(w) || NO_KIT_WORK_ORDER.equals(w);
    }

    /** 上级工单号回退源：BOM 节点 sfaadocno 可能重复同一张工单（排程档+直接关联各一次），
     *  这里按空格拆分后去重再拼接，避免落库成「A A」；SFAHUC025 已扩容到 200，按 200 兜底截断。 */
    private static String joinWos(Object v) {
        String x = s(v).trim();
        if (x.isEmpty()) return "";
        Set<String> uniq = new LinkedHashSet<>();
        for (String part : x.split("\\s+")) {
            if (!part.trim().isEmpty()) uniq.add(part.trim());
        }
        String joined = String.join(" ", uniq);
        return joined.length() > 200 ? joined.substring(0, 200) : joined;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object o) {
        if (o instanceof Map) return (Map<String, Object>) o;
        return new HashMap<>();
    }

    private static List<Map<String, Object>> asMapList(Object o) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (o instanceof JSONArray) {
            JSONArray arr = (JSONArray) o;
            for (int i = 0; i < arr.size(); i++) out.add(asMap(arr.get(i)));
        } else if (o instanceof List) {
            for (Object item : (List<?>) o) out.add(asMap(item));
        }
        return out;
    }

    /** Oracle 返回的别名大小写不统一，按忽略大小写取 ooag_t 查询别名 */
    private static String any(Map<String, Object> map, String key) {
        for (Map.Entry<String, Object> e : map.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(key)) return s(e.getValue());
        }
        return "";
    }
}
