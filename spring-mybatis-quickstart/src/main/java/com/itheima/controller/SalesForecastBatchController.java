package com.itheima.controller;

import cn.hutool.json.JSONObject;
import com.itheima.mapper.second.LogkucMapper;
import com.itheima.service.SalesForecastBatchStore;
import com.itheima.service.SalesForecastBatchStore.BatchTask;
import com.itheima.service.SalesForecastBatchWorker;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 销售预测「后台计算」接口（2026-12-06），与主计划 / 物料齐套后台提交同款：
 * 提交 → 写 logkuc_t 占位记录 → @Async 线程池逐行计算 → 前端按 taskId 轮询进度/终止。
 *
 * 入参为账套/据点/提交人/虚拟件开关 + orders（前端左表勾选的预测行，预测三键/交期/主件品号）；
 * 只算勾选行，浏览器关掉也能跑完。logkuc_t 五列主键口径同其它批处理：
 * 001=提交人、002=提交时间、003=完成时间(占位微秒)、004=HHMMSS、005=成功行数、006=进度、007=提交人姓名。
 * 任务号、阶段文案、取消标记只在 SalesForecastBatchStore 内存台账。
 */
@RestController
public class SalesForecastBatchController {

    @Autowired
    private SalesForecastBatchStore store;

    @Autowired
    private SalesForecastBatchWorker worker;

    @Autowired
    private LogkucMapper logkucMapper;

    @Value("${oa.workflow.defaultEnt:60}")
    private String defaultEnt;

    private static final AtomicInteger SEQ = new AtomicInteger(0);
    private static final DateTimeFormatter TASK_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    /** POST /submitSalesForecastBatch { userid, userName, ent, site, x_flag, orders:[{xmdd*三键, deliveryDate, parentItem}] } */
    @PostMapping("/submitSalesForecastBatch")
    @SuppressWarnings("unchecked")
    public JSONObject submit(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        String userid = str(request.get("userid"));
        if (userid.isEmpty()) {
            result.set("success", false);
            result.set("message", "缺少 userid，无法确定提交人");
            return result;
        }
        List<Map<String, Object>> orders = new ArrayList<>();
        Object rawOrders = request.get("orders");
        if (rawOrders instanceof List) {
            for (Object o : (List<?>) rawOrders) {
                if (o instanceof Map) orders.add((Map<String, Object>) o);
            }
        }
        if (orders.isEmpty()) {
            result.set("success", false);
            result.set("message", "请先勾选要计算的预测行");
            return result;
        }
        String ent = str(request.get("ent")).isEmpty() ? defaultEnt : str(request.get("ent"));
        String site = str(request.get("site")).isEmpty() ? "NBYL" : str(request.get("site"));
        // 同一账套据点串行：计算按行先删后写 sfaluc_t/xmdduc_t，并发会互相覆盖
        if (store.hasRunning(ent, site)) {
            result.set("success", false);
            result.set("message", "当前账套/据点已有销售预测后台计算任务在运行，请等它结束或先终止");
            return result;
        }

        BatchTask task = new BatchTask();
        task.taskId = "F" + LocalDateTime.now().format(TASK_TIME) + String.format("%03d", SEQ.incrementAndGet() % 1000);
        task.userid = userid;
        task.userName = str(request.get("userName")).isEmpty() ? userid : str(request.get("userName"));
        task.ent = ent;
        task.site = site;
        task.orders = orders;
        task.xFlag = str(request.get("x_flag"));
        task.mergeSameItemByShipDate = Boolean.parseBoolean(str(request.get("mergeSameItemByShipDate")));
        task.status = SalesForecastBatchStore.ST_QUEUED;
        task.stage = "任务已提交，等待执行";

        long nowMs = System.currentTimeMillis();
        task.submitTime = new Timestamp(nowMs / 1000 * 1000);
        task.placeholderFinishTime = new Timestamp(nowMs);
        task.placeholderFinishTime.setNanos((int) (((System.nanoTime() / 10000) % 100000) * 10000));

        try {
            Map<String, Object> p = new HashMap<>();
            p.put("ent", task.ent);
            p.put("site", task.site);
            p.put("userid", task.userid);
            p.put("submitTime", task.submitTime);
            p.put("placeholderTime", task.placeholderFinishTime);
            p.put("userName", task.userName);
            logkucMapper.insertRunning(p);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", "写入 logkuc_t 提交记录失败：" + e.getMessage());
            return result;
        }
        store.put(task);
        worker.execute(task);   // @Async 代理：立即返回，后台线程执行
        result.set("success", true);
        result.set("taskId", task.taskId);
        result.set("message", "销售预测后台计算已提交，可在进度窗口查看");
        return result;
    }

    @PostMapping("/querySalesForecastBatchProgress")
    public JSONObject progress(@RequestBody Map<String, Object> request) {
        String taskId = str(request.get("taskId"));
        BatchTask task = store.get(taskId);
        if (task == null) {
            String userid = str(request.get("userid"));
            if (!userid.isEmpty()) task = store.latestForUser(userid);
        }
        JSONObject result = new JSONObject();
        if (task == null) {
            result.set("success", false);
            result.set("message", "未找到销售预测后台任务（服务重启后内存台账清空，logkuc_t 只保留提交/完成记录）");
            return result;
        }
        result.set("success", true);
        result.set("taskId", task.taskId);
        result.set("progress", task.progress);
        result.set("status", task.status);
        result.set("stage", task.stage);
        result.set("result", task.result);
        // 2026-12-06 供进度窗决定是否显示「导出错误明细」按钮，不再靠解析 result 文案
        result.set("totalCount", task.totalCount);
        result.set("successCount", task.successCount);
        result.set("failedCount", task.failedCount);
        result.set("elapsedMs", task.startMs == 0 ? 0
                : (task.endMs > 0 ? task.endMs : System.currentTimeMillis()) - task.startMs);
        result.set("cancelable", (SalesForecastBatchStore.ST_QUEUED.equals(task.status)
                || SalesForecastBatchStore.ST_RUNNING.equals(task.status)) && !task.cancelled);
        return result;
    }

    /**
     * 2026-12-06 失败明细查询：进度窗「导出错误明细」按钮调用。
     * 按 taskId 精确取任务；页面重开时前端只记得账号，则用 userid 回退最近任务（与进度口径一致）。
     * 明细来自内存台账，服务重启后会清空，提示用户重新提交即可重新产生。
     */
    @PostMapping("/querySalesForecastBatchErrors")
    public JSONObject errors(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        BatchTask task = store.get(str(request.get("taskId")));
        if (task == null) {
            String userid = str(request.get("userid"));
            if (!userid.isEmpty()) task = store.latestForUser(userid);
        }
        if (task == null) {
            result.set("success", false);
            result.set("message", "未找到销售预测后台任务（服务重启后内存台账清空），无法导出错误明细");
            return result;
        }
        result.set("success", true);
        result.set("taskId", task.taskId);
        result.set("result", task.result);
        result.set("totalCount", task.totalCount);
        result.set("successCount", task.successCount);
        result.set("failedCount", task.failedCount);
        // 直接给前端生成 Excel：后端不引入新 Excel 依赖，保持与主计划/齐套批处理同款轻量接口
        result.set("errors", task.errors);
        return result;
    }

    @PostMapping("/queryLatestSalesForecastBatch")
    public JSONObject latest(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        BatchTask task = store.latestForUser(str(request.get("userid")));
        if (task == null) {
            result.set("success", false);
            result.set("message", "当前账号没有销售预测后台计算任务");
            return result;
        }
        result.set("success", true);
        result.set("taskId", task.taskId);
        result.set("progress", task.progress);
        result.set("stage", task.stage);
        result.set("result", task.result);
        result.set("status", task.status);
        result.set("totalCount", task.totalCount);
        result.set("successCount", task.successCount);
        result.set("failedCount", task.failedCount);
        return result;
    }

    /** 协作式终止：只置 cancelled，Worker 在行边界检查后退出，不杀线程避免半批数据 */
    @PostMapping("/cancelSalesForecastBatch")
    public JSONObject cancel(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        BatchTask task = store.get(str(request.get("taskId")));
        if (task == null) {
            result.set("success", false);
            result.set("message", "任务已不在内存台账中（服务重启），无法中途终止");
            return result;
        }
        if (task.endMs > 0 || task.cancelled) {
            result.set("success", false);
            result.set("message", "任务已结束或已终止");
            return result;
        }
        task.cancelled = true;
        task.stage = "正在终止…";
        result.set("success", true);
        result.set("message", "已发送终止指令，任务将在当前行结束后停止");
        return result;
    }

    private static String str(Object v) { return v == null ? "" : String.valueOf(v).trim(); }
}
