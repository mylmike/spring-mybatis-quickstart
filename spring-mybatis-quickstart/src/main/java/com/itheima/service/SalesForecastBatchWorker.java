package com.itheima.service;

import cn.hutool.json.JSONObject;
import com.itheima.controller.IndexController;
import com.itheima.mapper.second.LogkucMapper;
import com.itheima.service.SalesForecastBatchStore.BatchTask;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 销售预测「后台计算」异步执行器（2026-12-06）。
 *
 * 与主计划批处理 / 物料齐套后台提交同款：提交接口立即返回 taskId，本类在专用线程池里逐行计算。
 * 范围：仅前端左表勾选的预测行（task.orders，预测三键 + 交期 + 主件品号），未勾选的行完全不碰；
 * 每行复用 IndexController.calculateSfaluc 的原有口径（BOM 展开 → 倒推日期/净需求 → sfaluc_t + xmdduc_t），
 * 不复制计算逻辑，避免后台与手工「计算」结果不一致。
 *
 * 注意：
 * 1) calculateSfaluc 内部对每行按 订单号+序号 先删后写，故同 ent/site 必须串行（Store.hasRunning 保证）；
 * 2) 终止是协作式的：只在行与行之间检查 cancelled，不在 SQL/事务中途强杀，避免半批数据；
 * 3) 进度百分比同步写 logkuc_t.logkuc006，阶段文案只在内存台账；
 * 4) 单行失败不中断整批，累计失败数写进 result，便于前端提示用户回头核对。
 */
@Service
public class SalesForecastBatchWorker {

    @Autowired
    private IndexController indexController;

    @Autowired
    private LogkucMapper logkucMapper;

    /** @Async 必须经 Spring 代理调用（Controller 注入本 Bean 即满足）；线程池复用主计划的专用池 */
    @Async("mainPlanBatchExecutor")
    public void execute(BatchTask task) {
        task.status = SalesForecastBatchStore.ST_RUNNING;
        task.startMs = System.currentTimeMillis();
        int success = 0, failed = 0, total = 0;
        try {
            mark(task, 3, "提交成功，正在整理勾选的预测行");
            checkCancel(task);

            // 只处理前端左表勾选行；提交接口已保证非空，不再回退全量查询
            List<Map<String, Object>> rows = task.orders;
            if (rows == null || rows.isEmpty()) {
                throw new RuntimeException("没有勾选的预测行，未执行计算");
            }
            total = rows.size();
            mark(task, 10, "已勾选 " + total + " 行预测数据，开始后台计算");
            checkCancel(task);

            // 2026-12-08 性能优化 E：合并/非合并都按预测单号分组。
            // 合并模式：整单展开后按出货日+品号合并；非合并模式：按单号每 500 行一批展开、保留每条明细。
            // 目的都是把「3549 行 × 每行固定预查询」压缩成「批数 × 固定预查询」；
            // 非合成分批还能把单批失败的影响限制在 500 行内。
            final int batchRowsPerGroup = 500;
            Map<String, DocGroup> groups = new LinkedHashMap<>();
            for (int i = 0; i < rows.size(); i++) {
                checkCancel(task);
                Map<String, Object> row = rows.get(i);
                String docNo = str(row.get("xmdddocno"));
                String seq = str(row.get("xmddseq"));
                String item = str(row.get("xmdd001"));
                int lineNo = i + 1;
                // 项次是 NUMBER：非纯数字的行视为脏数据跳过，别把 '238.0' 之类传给下游 SQL
                if (docNo.isEmpty() || !seq.matches("\\d+") || item.isEmpty()) {
                    failed++;
                    // 2026-12-06：旧实现这里静默跳过，用户只看到失败数不知道哪几行；补记明细供导出 Excel
                    addError(task, lineNo, docNo, seq, item, "数据校验失败",
                            "预测单号/项次/品号不完整或项次非数字（预测单号=" + docNo + "，项次=" + seq + "，品号=" + item + "）");
                    markNoDb(task, 10 + (int) (88L * lineNo / total),
                            "第 " + lineNo + "/" + total + " 行数据校验失败：" + docNo + " / " + seq);
                    continue;
                }
                // 2026-12-08：非合并按 docNo + 500 行分片；合并模式仍整单一组（跨项次合并口径不变）
                String groupKey = task.mergeSameItemByShipDate
                        ? docNo
                        : docNo + "#" + (i / batchRowsPerGroup);
                groups.computeIfAbsent(groupKey, k -> new DocGroup(row)).indexes.add(i);
            }

            int processed = 0;
            for (DocGroup group : groups.values()) {
                checkCancel(task);
                Map<String, Object> row = group.representative;
                String docNo = str(row.get("xmdddocno"));
                String seq = str(row.get("xmddseq"));
                String item = str(row.get("xmdd001"));
                // 2026-12-08 性能优化 E：主件品号来自 Excel 透传、不落预测表；
                // 整单批量展开时每个根节点可能不同，按 单号|项次|品号|交期 传给 queryOrderBom 逐行取回。
                Map<String, Object> parentItemByKey = new HashMap<>();
                // 2026-12-08：非合并批量展开必须仍只取勾选行，不能借 docNo 把未勾选行带进来
                List<Map<String, Object>> forecastKeys = new ArrayList<>();
                for (int idx : group.indexes) {
                    Map<String, Object> r = rows.get(idx);
                    String ship = firstNonBlank(r.get("deliveryDate"), r.get("xmdd011"));
                    String key = str(r.get("xmdddocno")) + "|" + str(r.get("xmddseq"))
                            + "|" + str(r.get("xmdd001")) + "|" + ship;
                    parentItemByKey.put(key, str(r.get("parentItem")));
                    Map<String, Object> fk = new HashMap<>();
                    fk.put("seq", str(r.get("xmddseq")));
                    fk.put("item", str(r.get("xmdd001")));
                    fk.put("shipDate", ship);
                    forecastKeys.add(fk);
                }
                Map<String, Object> req = new HashMap<>();
                req.put("ent", task.ent);
                req.put("site", task.site);
                req.put("userid", task.userid);
                // 与前端 onCalculate 完全同一组键：xmdd* 复用 + 预测三键 + source='forecast'
                req.put("xmdddocno", docNo);
                req.put("xmddseq", seq);
                req.put("xmdd001", item);
                req.put("x_flag", task.xFlag == null || task.xFlag.isEmpty() ? "Y" : task.xFlag);
                // 前端勾选行传 deliveryDate；兼容直接调接口时用左表键 xmdd011
                req.put("deliveryDate", firstNonBlank(row.get("deliveryDate"), row.get("xmdd011")));
                req.put("source", "forecast");
                // 预测单号：前端已传 xmdcucdocno，兜底用 xmdddocno（两处口径本来就是同一个值）
                req.put("xmdcucdocno", firstNonBlank(row.get("xmdcucdocno"), row.get("xmdddocno")));
                req.put("xmdcucseq", seq);
                req.put("xmdcuc001", item);
                // 主件品号(上阶品号)：采购件成本中心取它的 imae035
                req.put("parentItem", str(row.get("parentItem")));
                req.put("parentItemByKey", parentItemByKey);
                req.put("forecastKeys", forecastKeys);
                // 合并选项透传：整单模式下 calculateSfaluc 会忽略代表行的项次/品号/交期，取单号下全部预测行
                req.put("mergeSameItemByShipDate", task.mergeSameItemByShipDate);
                // 2026-12-08 性能优化 E：非合并且组内多行时，按单号一次展开，但跳过合并步骤、保留每条明细。
                req.put("batchExpandByDocNo", !task.mergeSameItemByShipDate && group.indexes.size() > 1);

                long rowStart = System.currentTimeMillis();
                boolean ok = false;
                String reason = "";
                try {
                    JSONObject res = indexController.calculateSfaluc(req);
                    // 2026-12-07 性能优化 A：逐行落地耗时，下次就能看到 2 秒花在 BOM 展开还是写库。
                    // calculateSfaluc 响应新增 timing（来自 queryOrderBom），这里只打印不进 Excel，避免进度响应过大。
                    System.out.println("[销售预测后台计算][TIMING] 任务=" + task.taskId
                            + " 单号=" + docNo + " 行组=" + group.indexes.size()
                            + " 墙钟=" + (System.currentTimeMillis() - rowStart) + "ms"
                            + " 计算=" + (res == null ? "-" : str(res.get("elapsedMs"))) + "ms"
                            + " BOM=" + (res == null ? "-" : str(res.get("timing"))));
                    if (res != null && Boolean.TRUE.equals(res.getBool("success"))) {
                        ok = true;
                        success += group.indexes.size();
                    } else {
                        reason = res == null ? "计算接口返回空结果" : res.getStr("message");
                        if (reason == null || reason.trim().isEmpty()) reason = "计算返回失败（未给出原因）";
                    }
                } catch (Exception e) {
                    reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                    System.out.println("[销售预测后台计算][TIMING] 任务=" + task.taskId
                            + " 单号=" + docNo + " 行组=" + group.indexes.size()
                            + " 墙钟=" + (System.currentTimeMillis() - rowStart) + "ms 异常=" + reason);
                }
                if (!ok) {
                    failed += group.indexes.size();
                    // 整单失败时给组内每一行都记一条明细，用户导出 Excel 能定位到具体预测行
                    for (int idx : group.indexes) {
                        Map<String, Object> r = rows.get(idx);
                        addError(task, idx + 1, docNo, str(r.get("xmddseq")), str(r.get("xmdd001")),
                                "计算失败", reason);
                    }
                }
                processed += group.indexes.size();
                int firstIdx = group.indexes.get(0) + 1;
                int lastIdx = group.indexes.get(group.indexes.size() - 1) + 1;
                String stage = group.indexes.size() > 1
                        ? "正在计算第 " + firstIdx + "-" + lastIdx + "/" + total + " 行：" + docNo + " / " + seq
                                + (task.mergeSameItemByShipDate ? "（整单合并展开 " : "（批量展开 ")
                                + group.indexes.size() + " 行）"
                        : "正在计算第 " + lastIdx + "/" + total + " 行：" + docNo + " / " + seq;
                // 2026-12-07 性能优化 D：进度只对内存台账逐行更新，logkuc_t 每 20 行才写一次，
                // 避免 3549 行多出 3549 次 UPDATE（前端进度本来就读内存台账）。
                markNoDb(task, 10 + (int) (88L * processed / total), stage,
                        processed % 20 == 0 || processed == total);
            }

            task.totalCount = total;
            task.successCount = success;
            task.failedCount = failed;
            task.result = "预测行 " + total + " 行，成功 " + success + " 行" + (failed > 0 ? "，失败 " + failed + " 行" : "");
            task.status = SalesForecastBatchStore.ST_DONE;
            task.progress = 100;
            task.stage = "计算完成：" + task.result;
        } catch (CancelledException e) {
            task.status = SalesForecastBatchStore.ST_CANCELLED;
            task.result = "任务已终止，已完成 " + success + " 行";
            task.stage = "已终止";
        } catch (Exception e) {
            task.status = SalesForecastBatchStore.ST_FAILED;
            task.result = "后台计算失败：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            task.stage = task.result;
            e.printStackTrace();
        } finally {
            task.endMs = System.currentTimeMillis();
            finishDb(task, success);
        }
    }

    /** 关键节点（提交/开始/完成）仍同步写 logkuc_t；逐行进度用 markNoDb 只更新内存台账 */
    private void mark(BatchTask task, int progress, String stage) {
        mark(task, progress, stage, true);
    }

    /** 逐行进度默认只更新内存台账，不写 logkuc_t */
    private void markNoDb(BatchTask task, int progress, String stage) {
        mark(task, progress, stage, false);
    }

    /**
     * 2026-12-07 性能优化 D：writeDb=false 时只改内存进度，减少逐行 UPDATE logkuc_t。
     * 前端 /progress 直接读内存台账，不依赖 logkuc_t.logkuc006，所以抽样写库不会让进度条变慢/卡住。
     */
    private void markNoDb(BatchTask task, int progress, String stage, boolean writeDb) {
        mark(task, progress, stage, writeDb);
    }

    private void mark(BatchTask task, int progress, String stage, boolean writeDb) {
        task.progress = progress;
        task.stage = stage;
        if (!writeDb) return;
        try {
            Map<String, Object> p = new HashMap<>();
            p.put("ent", task.ent); p.put("site", task.site); p.put("userid", task.userid);
            p.put("submitTime", task.submitTime); p.put("placeholderTime", task.placeholderFinishTime);
            p.put("progress", progress);
            logkucMapper.updateProgress(p);
        } catch (Exception ignore) {
            // 进度写库失败不阻断计算（与主计划/物料齐套批处理一致）
        }
    }

    private void finishDb(BatchTask task, int recordCount) {
        try {
            long sec = Math.max(0, (task.endMs - task.startMs) / 1000);
            String hhmmss = String.format("%02d%02d%02d", sec / 3600, (sec % 3600) / 60, sec % 60);
            Map<String, Object> p = new HashMap<>();
            p.put("ent", task.ent); p.put("site", task.site); p.put("userid", task.userid);
            p.put("submitTime", task.submitTime); p.put("placeholderTime", task.placeholderFinishTime);
            p.put("hhmmss", hhmmss); p.put("recordCount", recordCount);
            p.put("progress", (SalesForecastBatchStore.ST_DONE.equals(task.status)
                    || SalesForecastBatchStore.ST_CANCELLED.equals(task.status)
                    || SalesForecastBatchStore.ST_FAILED.equals(task.status)) ? 100 : task.progress);
            logkucMapper.finish(p);
        } catch (Exception ignore) {
            // 完成写库失败只影响 logkuc_t 展示，不影响内存进度和已落库的计算结果
        }
    }

    private static void checkCancel(BatchTask task) {
        if (task.cancelled) throw new CancelledException();
    }

    /** 一次 calculateSfaluc 对应的预测行集合：合并=整单；非合并=同单号每 500 行一片，不合并结果明细 */
    private static class DocGroup {
        final Map<String, Object> representative;
        final List<Integer> indexes = new ArrayList<>();
        DocGroup(Map<String, Object> representative) { this.representative = representative; }
    }

    private static class CancelledException extends RuntimeException { }

    /**
     * 2026-12-06 失败明细：按「行号 + 预测三键 + 失败类型 + 原始原因 + 发生时间」记一条。
     * 原因截断到 1000 字，避免 ORA 堆栈把进度响应撑爆；原始完整堆栈仍打印到服务端日志。
     */
    private static void addError(BatchTask task, int lineNo, String docNo, String seq, String item,
                                 String type, String reason) {
        Map<String, Object> e = new HashMap<>();
        e.put("lineNo", lineNo);
        e.put("docNo", docNo);
        e.put("seq", seq);
        e.put("item", item);
        e.put("type", type);
        String r = reason == null ? "" : reason;
        e.put("reason", r.length() > 1000 ? r.substring(0, 1000) : r);
        e.put("time", new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new java.util.Date()));
        task.errors.add(e);
    }

    private static String str(Object v) { return v == null ? "" : String.valueOf(v).trim(); }

    /** 多个来源依次兜底：取第一个非空文本，兼容前端勾选行键名与左表 xmdd* 键名 */
    private static String firstNonBlank(Object a, Object b) {
        String s = str(a);
        return s.isEmpty() ? str(b) : s;
    }
}
