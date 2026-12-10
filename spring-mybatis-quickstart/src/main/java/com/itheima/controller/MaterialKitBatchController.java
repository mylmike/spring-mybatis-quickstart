package com.itheima.controller;

import cn.hutool.json.JSONObject;
import com.itheima.mapper.second.LogkucMapper;
import com.itheima.service.MaterialKitBatchStore;
import com.itheima.service.MaterialKitBatchStore.BatchTask;
import com.itheima.service.MaterialKitBatchWorker;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 物料齐套性计算「一键后台提交」接口（2026-12-06），与主计划批处理 MainPlanBatchController 同款：
 * 提交 → 写 logkuc_t 占位记录 → @Async 线程池执行 → 前端按 taskId 轮询进度/终止。
 *
 * 入参只需要账套/据点/提交人/是否强制处理未关联请购单；工单范围由后端全量查 sfahuc_t 自行决定，
 * 不需要把左表勾选行传到后台（浏览器关掉也能跑完）。
 * logkuc_t 五列主键口径同主计划：001=提交人、002=提交时间、003=完成时间（占位微秒）、
 * 004=HHMMSS、005=落库笔数、006=进度、007=提交人姓名。
 */
@RestController
public class MaterialKitBatchController {

    @Autowired
    private MaterialKitBatchStore store;

    @Autowired
    private MaterialKitBatchWorker worker;

    @Autowired
    private LogkucMapper logkucMapper;

    @Value("${oa.workflow.defaultEnt:60}")
    private String defaultEnt;

    private static final AtomicInteger SEQ = new AtomicInteger(0);
    private static final DateTimeFormatter TASK_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    /** POST /submitMaterialKitBatch { userid, userName, ent, site, forceUnmatched } */
    @PostMapping("/submitMaterialKitBatch")
    public JSONObject submit(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        String userid = str(request.get("userid"));
        if (userid.isEmpty()) {
            result.set("success", false);
            result.set("message", "缺少 userid，无法确定提交人");
            return result;
        }
        String ent = str(request.get("ent")).isEmpty() ? defaultEnt : str(request.get("ent"));
        String site = str(request.get("site")).isEmpty() ? "NBYL" : str(request.get("site"));
        // 同一账套据点的全量重算必须串行：否则两个任务都会先 clear sfakuc_t，后写的那批会丢行
        if (store.hasRunning(ent, site)) {
            result.set("success", false);
            result.set("message", "当前账套/据点已有物料齐套后台任务在运行，请等它结束或先终止");
            return result;
        }

        BatchTask task = new BatchTask();
        task.taskId = "K" + LocalDateTime.now().format(TASK_TIME) + String.format("%03d", SEQ.incrementAndGet() % 1000);
        task.userid = userid;
        task.userName = str(request.get("userName")).isEmpty() ? userid : str(request.get("userName"));
        task.ent = ent;
        task.site = site;
        task.forceUnmatched = Boolean.parseBoolean(str(request.get("forceUnmatched")));
        task.status = MaterialKitBatchStore.ST_QUEUED;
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
        result.set("message", "物料齐套后台计算已提交，可在进度窗口查看");
        return result;
    }

    @PostMapping("/queryMaterialKitBatchProgress")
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
            result.set("message", "未找到物料齐套后台任务（服务重启后内存台账清空，logkuc_t 只保留提交/完成记录）");
            return result;
        }
        result.set("success", true);
        result.set("taskId", task.taskId);
        result.set("progress", task.progress);
        result.set("status", task.status);
        result.set("stage", task.stage);
        result.set("result", task.result);
        result.set("elapsedMs", task.startMs == 0 ? 0
                : (task.endMs > 0 ? task.endMs : System.currentTimeMillis()) - task.startMs);
        result.set("cancelable", (MaterialKitBatchStore.ST_QUEUED.equals(task.status)
                || MaterialKitBatchStore.ST_RUNNING.equals(task.status)) && !task.cancelled);
        return result;
    }

    @PostMapping("/queryLatestMaterialKitBatch")
    public JSONObject latest(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        BatchTask task = store.latestForUser(str(request.get("userid")));
        if (task == null) {
            result.set("success", false);
            result.set("message", "当前账号没有物料齐套后台任务");
            return result;
        }
        result.set("success", true);
        result.set("taskId", task.taskId);
        result.set("progress", task.progress);
        result.set("stage", task.stage);
        result.set("result", task.result);
        result.set("status", task.status);
        return result;
    }

    /** 协作式终止：只置 cancelled，Worker 在阶段边界检查后退出，不杀线程避免半批数据 */
    @PostMapping("/cancelMaterialKitBatch")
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
        result.set("message", "已发送终止指令，任务将在当前阶段结束后停止");
        return result;
    }

    private static String str(Object v) { return v == null ? "" : String.valueOf(v).trim(); }
}
