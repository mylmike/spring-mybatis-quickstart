package com.itheima.controller;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import com.itheima.service.SalesForecastAsyncStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.web.bind.annotation.*;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 销售预测右表后台任务（2026-12-07）：查询勾选明细 / 导出 EXCEL 的数据准备。
 *
 * 原实现都在前端并发跑：勾几百行会占浏览器主线程，用户也无法看进度。这里把耗时循环放到后端线程池，
 * 前端只提交条件 + 轮询进度；查询完成后前端把 tree/calcList 填回右表，导出完成后前端用 xlsx 生成文件。
 * 后端不引入 Excel 依赖，导出只负责把行/列整理成 aoa，文件落盘仍在浏览器（口径与右表现有导出一致）。
 */
@RestController
@RequestMapping("/salesForecastAsync")
public class SalesForecastAsyncController {

    private final SalesForecastAsyncStore store;
    private final Object indexController;
    private static final ExecutorService POOL = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "sf-async-task");
        t.setDaemon(true);
        return t;
    });

    @Autowired
    public SalesForecastAsyncController(SalesForecastAsyncStore store, ApplicationContext context) {
        this.store = store;
        // 按 bean 名取，避免 IDE 对超大 IndexController 文件的类型解析误报；运行时 Spring 类型安全
        this.indexController = context.getBean("indexController");
    }

    /** 反射调用 IndexController 的 @PostMapping 方法（入参都是 Map<String,Object>） */
    private JSONObject callIndex(String methodName, Map<String, Object> req) {
        try {
            Method m = indexController.getClass().getMethod(methodName, Map.class);
            Object r = m.invoke(indexController, req);
            return r instanceof JSONObject ? (JSONObject) r : new JSONObject();
        } catch (Exception e) {
            throw new RuntimeException("调用 " + methodName + " 失败：" + (e.getCause() == null ? e.getMessage() : e.getCause().getMessage()));
        }
    }

    /** 提交后台任务：action=query|export */
    @PostMapping("/submit")
    public JSONObject submit(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        String action = str(request.get("action"));
        if (!SalesForecastAsyncStore.ACTION_QUERY.equals(action) && !SalesForecastAsyncStore.ACTION_EXPORT.equals(action)) {
            result.set("success", false);
            result.set("message", "action 只允许 query 或 export");
            return result;
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = request.get("rows") instanceof List
                ? (List<Map<String, Object>>) request.get("rows") : Collections.emptyList();
        if (rows.isEmpty()) {
            result.set("success", false);
            result.set("message", action.equals(SalesForecastAsyncStore.ACTION_QUERY) ? "请先勾选左表预测行" : "右表没有可导出的行");
            return result;
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> columns = request.get("columns") instanceof List
                ? (List<Map<String, Object>>) request.get("columns") : Collections.emptyList();

        SalesForecastAsyncStore.AsyncTask task = new SalesForecastAsyncStore.AsyncTask();
        task.taskId = "F" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS"))
                + String.format("%03d", new Random().nextInt(1000));
        task.action = action;
        task.userid = str(request.get("userid"));
        task.ent = strDefault(request.get("ent"), "60");
        task.site = strDefault(request.get("site"), "NBYL");
        task.rows = rows;
        task.columns = columns;
        task.startMs = System.currentTimeMillis();
        store.put(task);
        POOL.submit(() -> run(task));

        result.set("success", true);
        result.set("taskId", task.taskId);
        result.set("message", "任务已提交");
        return result;
    }

    private void run(SalesForecastAsyncStore.AsyncTask task) {
        task.status = SalesForecastAsyncStore.ST_RUNNING;
        task.stage = "后台任务已启动";
        task.progress = 2;
        try {
            if (SalesForecastAsyncStore.ACTION_QUERY.equals(task.action)) runQuery(task);
            else runExport(task);
            task.status = SalesForecastAsyncStore.ST_DONE;
            task.progress = 100;
            task.stage = "后台处理完成";
            task.endMs = System.currentTimeMillis();
        } catch (Exception e) {
            task.status = SalesForecastAsyncStore.ST_FAILED;
            task.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            task.stage = "后台处理失败";
            task.endMs = System.currentTimeMillis();
            System.err.println("[销售预测后台任务] " + task.taskId + " 失败：" + task.error);
        }
    }

    /** 查询勾选明细：合并模式按预测单号整单展开一次，非合并仍逐行；再补 UPPH、回填计算结果 */
    private void runQuery(SalesForecastAsyncStore.AsyncTask task) {
        JSONArray trees = new JSONArray();
        JSONArray calcs = new JSONArray();
        int total = task.rows.size();
        // 2026-12-07 性能优化：合并开关从第一行取（前端同批勾选同一页面开关），
        // 合并模式下按预测单号分组：同一单号只展开一次，避免 N 行 × BOM 递归 N+1。
        boolean mergedMode = !task.rows.isEmpty()
                && Boolean.parseBoolean(String.valueOf(task.rows.get(0).get("mergeSameItemByShipDate")));
        Map<String, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < total; i++) {
            String key = mergedMode ? str(task.rows.get(i).get("xmdddocno")) : "row#" + i;
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(i);
        }
        int processed = 0;
        for (Map.Entry<String, List<Integer>> group : groups.entrySet()) {
            if (task.cancelled) throw new RuntimeException("任务已终止");
            List<Integer> indexes = group.getValue();
            Map<String, Object> row = task.rows.get(indexes.get(0));
            String docNo = str(row.get("xmdddocno"));
            String seq = str(row.get("xmddseq"));
            String item = str(row.get("xmdd001"));
            int firstIdx = indexes.get(0) + 1;
            int lastIdx = indexes.get(indexes.size() - 1) + 1;
            task.stage = indexes.size() > 1
                    ? "后台展开 BOM " + firstIdx + "-" + lastIdx + "/" + total + "：" + docNo
                            + "（整单合并展开 " + indexes.size() + " 行）"
                    : "后台展开 BOM " + lastIdx + "/" + total + "：" + docNo + " / " + seq;
            task.progress = 2 + (int) (70L * (processed + indexes.size()) / total);

            long t0 = System.currentTimeMillis();
            Map<String, Object> bomReq = new HashMap<>();
            bomReq.put("ent", task.ent);
            bomReq.put("site", task.site);
            bomReq.put("x_flag", strDefault(row.get("x_flag"), "Y"));
            bomReq.put("xmdddocno", docNo);
            // 预测源：后端 queryOrderBom 从 xmdcuc_t 取根节点数量和交期。
            // 合并模式只传单号，项次/品号/交货日全部不传，一次取该单号全部预测行；
            // 非合并模式保持三键+交货日收窄，避免同项次不同交货日混算。
            bomReq.put("xmdcucdocno", strDefault(row.get("xmdcucdocno"), docNo));
            if (!mergedMode) {
                bomReq.put("xmddseq", seq);
                bomReq.put("xmdd001", item);
                bomReq.put("xmdcucseq", seq);
                bomReq.put("xmdcuc001", item);
                String shipDate = strDefault(row.get("xmdd011"), str(row.get("deliveryDate")));
                if (!isBlank(shipDate)) bomReq.put("xmdcuc002", shipDate);
            }
            JSONObject bomRes = callIndex("queryOrderBom", bomReq);
            Object treeObj = bomRes.get("tree");
            if (treeObj instanceof JSONArray) trees.addAll((JSONArray) treeObj);

            // 合并结果按首项次落 xmdduc_t，这里也用组内第一行项次取一次即可；
            // 非合并仍逐行取，口径不变。
            Map<String, Object> calcReq = new HashMap<>();
            calcReq.put("ent", task.ent);
            calcReq.put("site", task.site);
            calcReq.put("xmdddocno", docNo);
            calcReq.put("xmddseq", seq);
            calcReq.put("source", "forecast");
            // 2026-12-07 性能修正：合并明细只存一份，querySfaluc 需按单号取整单结果
            calcReq.put("mergeSameItemByShipDate", mergedMode);
            JSONObject calcRes = callIndex("querySfaluc", calcReq);
            Object listObj = calcRes.get("list");
            if (listObj instanceof JSONArray) calcs.addAll((JSONArray) listObj);

            // 2026-12-07 A：导出/查询任务也落地逐组耗时，避免只看到进度慢却不知道慢在哪。
            System.out.println("[销售预测后台查询][TIMING] 任务=" + task.taskId
                    + " 单号=" + docNo + " 行组=" + indexes.size()
                    + " 墙钟=" + (System.currentTimeMillis() - t0) + "ms"
                    + " BOM=" + str(bomRes.get("timing")));
            processed += indexes.size();
        }

        // 树节点补齐前端显示字段（与 loadBomAndSchedule / onQueryCheckedBom 同口径）
        List<JSONObject> nodes = new ArrayList<>();
        flatten(trees, nodes);
        task.stage = "后台补充 UPPH（" + nodes.size() + " 个 BOM 节点）";
        task.progress = 76;
        Set<String> items = new LinkedHashSet<>();
        for (JSONObject n : nodes) {
            String nodeItem = "1".equals(str(n.get("level"))) ? str(n.get("bmba001")) : str(n.get("bmba003"));
            n.set("itemNo", nodeItem);
            if (isBlank(str(n.get("sfaa068"))) && !isBlank(str(n.get("imae035")))) n.set("sfaa068", n.get("imae035"));
            if (isBlank(str(n.get("ooefl003"))) && !isBlank(str(n.get("imae035Name")))) n.set("ooefl003", n.get("imae035Name"));
            if (!isBlank(nodeItem)) items.add(nodeItem);
        }
        Map<String, Object> upphReq = new HashMap<>();
        upphReq.put("imaeent", task.ent);
        upphReq.put("imaesite", task.site);
        upphReq.put("items", new ArrayList<>(items));
        JSONObject upphRes = callIndex("queryItemBasicInfoBatch", upphReq);
        Map<String, Object> upphByItem = new HashMap<>();
        Object dataObj = upphRes.get("data");
        if (dataObj instanceof JSONArray) {
            for (Object o : (JSONArray) dataObj) {
                if (o instanceof JSONObject) {
                    JSONObject d = (JSONObject) o;
                    upphByItem.put(str(d.get("imae001")), d.get("UPPH"));
                }
            }
        }
        for (JSONObject n : nodes) n.set("upph", upphByItem.getOrDefault(str(n.get("itemNo")), ""));

        // 计算结果回填（与 applySfalucToTree 完全同键）
        Map<String, JSONObject> calcByKey = new HashMap<>();
        Map<String, JSONObject> calcByItem = new HashMap<>();
        for (Object o : calcs) {
            if (!(o instanceof JSONObject)) continue;
            JSONObject c = (JSONObject) o;
            String k = key(c, "sfaluc004", "sfaluc005", "sfaluc001", "sfaluc002");
            String ik = key(c, "sfaluc004", "sfaluc005", "sfaluc002");
            calcByKey.put(k, c);
            calcByItem.putIfAbsent(ik, c);
        }
        for (Object o : trees) if (o instanceof JSONObject) applyCalc((JSONObject) o, calcByKey, calcByItem);

        // 2026-12-07：与「计算」一致，勾选「相同出货日期合并相同料号」时，
        // 后台查询结果也按 (出货日期 + 品号) 合并 calcs；前端据此平铺展示，避免同品号多行。
        // 2026-12-07：mergedMode 已在循环前算好并按单号分组展开，这里只做结果层合并
        if (mergedMode) {
            JSONArray merged = mergeCalcsByShipDateAndItem(calcs);
            calcs.clear();
            calcs.addAll(merged);
            System.out.println("[销售预测后台查询] 跨项次合并：合并后=" + calcs.size());
        }

        task.stage = "后台整理查询结果";
        task.progress = 95;
        Map<String, Object> payload = new HashMap<>();
        payload.put("tree", trees);
        payload.put("calcList", calcs);
        payload.put("merged", mergedMode); // 2026-12-07：前端据此决定是否平铺展示合并结果
        payload.put("rowCount", total);
        payload.put("nodeCount", nodes.size());
        task.payload = payload;
        task.result = "已查询 " + total + " 行预测明细，展开 " + nodes.size() + " 个 BOM 节点";
    }

    /**
     * 2026-12-07 导出口径修正：导出「左表勾选的所有预测行对应的展开明细」，
     * 不是当前右表已经加载的行。后台先按与查询任务完全相同的口径展开 BOM + 合并计算结果，
     * payload 返回 tree/calcList，前端按当前选中列生成 xlsx（格式化函数仍在前端，避免后端重复实现）。
     */
    private void runExport(SalesForecastAsyncStore.AsyncTask task) {
        runQuery(task);
        task.stage = "后台展开明细已完成，正在整理导出结果";
        task.progress = 98;
        Map<String, Object> q = task.payload == null ? new HashMap<>() : task.payload;
        Map<String, Object> payload = new HashMap<>();
        payload.put("tree", q.get("tree"));
        payload.put("calcList", q.get("calcList"));
        payload.put("merged", q.get("merged")); // 2026-12-07：导出口径与查询一致
        payload.put("rowCount", q.get("rowCount"));
        payload.put("nodeCount", q.get("nodeCount"));
        task.payload = payload;
        int cols = task.columns == null ? 0 : task.columns.size();
        task.result = "已整理导出数据 " + q.getOrDefault("nodeCount", 0) + " 行、" + cols + " 列";
    }

    /**
     * 2026-12-07：后台查询/导出的计算结果按 (出货日期 + 品号) 合并。
     * 聚合口径与 IndexController.calculateSfaluc 一致：订单需求量/净需求合计，
     * 需求日期/预计开工取最早，预计完工取最晚；sfalucseq 重新连续编号。
     */
    private JSONArray mergeCalcsByShipDateAndItem(JSONArray calcs) {
        JSONArray out = new JSONArray();
        if (calcs == null || calcs.isEmpty()) return out;
        Map<String, JSONObject> merged = new LinkedHashMap<>();
        int[] seq = {1};
        for (Object o : calcs) {
            if (!(o instanceof JSONObject)) continue;
            JSONObject c = (JSONObject) o;
            String shipDate = str(c.get("shipDate"));
            String item = str(c.get("sfaluc002"));
            // 2026-12-07 口径修正：合并只在「同一预测单号」内跨项次，不跨单号；
            // 原 key 少了单号，多单导出时会把不同预测单的相同料号/交期错误合并。
            String k = str(c.get("sfaluc004")) + "|" + shipDate + "|" + item;
            JSONObject exist = merged.get(k);
            if (exist == null) {
                exist = new JSONObject(new LinkedHashMap<>(c)); // hutool JSONObject 是 Map，浅拷贝一份避免改到原对象
                exist.set("sfalucseq", String.valueOf(seq[0]++));
                merged.put(k, exist);
                continue;
            }
            exist.set("orderDemandQty", sumNum(str(exist.get("orderDemandQty")), str(c.get("orderDemandQty"))));
            exist.set("sfaluc016", sumNum(str(exist.get("sfaluc016")), str(c.get("sfaluc016"))));
            exist.set("sfaluc006", minStr(str(exist.get("sfaluc006")), str(c.get("sfaluc006"))));
            exist.set("sfaluc012", minStr(str(exist.get("sfaluc012")), str(c.get("sfaluc012"))));
            exist.set("sfaluc013", maxStr(str(exist.get("sfaluc013")), str(c.get("sfaluc013"))));
        }
        out.addAll(merged.values());
        return out;
    }
    private String sumNum(String a, String b) {
        java.math.BigDecimal x = a == null || a.trim().isEmpty() ? java.math.BigDecimal.ZERO : new java.math.BigDecimal(a);
        java.math.BigDecimal y = b == null || b.trim().isEmpty() ? java.math.BigDecimal.ZERO : new java.math.BigDecimal(b);
        return x.add(y).stripTrailingZeros().toPlainString();
    }
    private String minStr(String a, String b) { if (isBlank(a)) return b; if (isBlank(b)) return a; return a.compareTo(b) <= 0 ? a : b; }
    private String maxStr(String a, String b) { if (isBlank(a)) return b; if (isBlank(b)) return a; return a.compareTo(b) >= 0 ? a : b; }

    private void flatten(JSONArray nodes, List<JSONObject> out) {
        if (nodes == null) return;
        for (Object o : nodes) {
            if (!(o instanceof JSONObject)) continue;
            JSONObject n = (JSONObject) o;
            out.add(n);
            Object children = n.get("children");
            if (children instanceof JSONArray) flatten((JSONArray) children, out);
        }
    }

    private void applyCalc(JSONObject n, Map<String, JSONObject> byKey, Map<String, JSONObject> byItem) {
        JSONObject calc = byKey.get(key(n, "订单号", "订单序号", "bmba001", "bmba003"));
        if (calc == null) calc = byItem.get(key(n, "订单号", "订单序号", "bmba003"));
        if (calc != null) {
            n.set("sfalucseq", str(calc.get("sfalucseq")));
            n.set("leadTime", str(calc.get("leadTime")));
            n.set("sfaluc001", isBlank(str(calc.get("sfaluc001"))) ? str(n.get("bmba001")) : str(calc.get("sfaluc001")));
            n.set("sfaluc006", str(calc.get("sfaluc006")));
            n.set("sfaluc012", str(calc.get("sfaluc012")));
            n.set("sfaluc013", str(calc.get("sfaluc013")));
            n.set("sfaluc016", str(calc.get("sfaluc016")));
        }
        Object children = n.get("children");
        if (children instanceof JSONArray) {
            for (Object o : (JSONArray) children) if (o instanceof JSONObject) applyCalc((JSONObject) o, byKey, byItem);
        }
    }

    private String key(JSONObject o, String... fields) {
        StringBuilder sb = new StringBuilder();
        for (String f : fields) {
            if (sb.length() > 0) sb.append('|');
            sb.append(str(o.get(f)));
        }
        return sb.toString();
    }

    @PostMapping("/progress")
    public JSONObject progress(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        SalesForecastAsyncStore.AsyncTask task = store.get(str(request.get("taskId")));
        if (task == null && !isBlank(str(request.get("userid")))) {
            task = store.latestForUser(str(request.get("userid")), str(request.get("action")));
        }
        if (task == null) {
            result.set("success", false);
            result.set("message", "未找到后台任务（服务重启后台账清空）");
            return result;
        }
        result.set("success", true);
        result.set("taskId", task.taskId);
        result.set("action", task.action);
        result.set("status", task.status);
        result.set("stage", task.stage);
        result.set("progress", task.progress);
        result.set("result", task.result);
        result.set("error", task.error);
        result.set("elapsedMs", task.endMs > 0 ? task.endMs - task.startMs : System.currentTimeMillis() - task.startMs);
        if (SalesForecastAsyncStore.ST_DONE.equals(task.status) && task.payload != null) result.set("payload", task.payload);
        return result;
    }

    @PostMapping("/latest")
    public JSONObject latest(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        SalesForecastAsyncStore.AsyncTask task = store.latestForUser(str(request.get("userid")), str(request.get("action")));
        if (task == null) {
            result.set("success", false);
            return result;
        }
        result.set("success", true);
        result.set("taskId", task.taskId);
        result.set("action", task.action);
        result.set("status", task.status);
        result.set("stage", task.stage);
        result.set("progress", task.progress);
        result.set("result", task.result);
        result.set("error", task.error);
        if (SalesForecastAsyncStore.ST_DONE.equals(task.status) && task.payload != null) result.set("payload", task.payload);
        return result;
    }

    private static String str(Object v) { return v == null ? "" : String.valueOf(v).trim(); }
    private static String strDefault(Object v, String d) { String s = str(v); return s.isEmpty() ? d : s; }
    private static boolean isBlank(String s) { return s == null || s.trim().isEmpty(); }
}
