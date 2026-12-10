package com.itheima.service;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 销售预测右表「后台查询 / 后台导出」通用任务台账（2026-12-07）。
 *
 * 与 SalesForecastBatchStore 分开：后台计算会先删后写 sfaluc_t/xmdduc_t，有互斥要求；
 * 查询/导出是只读任务，可以多个并行，不需要 hasRunning 互斥。
 * 任务结果直接放内存（tree/aoa），服务重启后清空，前端提示重新提交。
 */
@Component
public class SalesForecastAsyncStore {

    public static final String ACTION_QUERY = "query";
    public static final String ACTION_EXPORT = "export";
    public static final String ST_QUEUED = "queued";
    public static final String ST_RUNNING = "running";
    public static final String ST_DONE = "done";
    public static final String ST_FAILED = "failed";
    public static final String ST_CANCELLED = "cancelled";

    private final ConcurrentHashMap<String, AsyncTask> tasks = new ConcurrentHashMap<>();

    public static class AsyncTask {
        public String taskId;
        public String action;
        public String userid;
        public String ent;
        public String site;
        /** 查询：左表勾选行；导出：前端已排好序的扁平行（含动态日期列） */
        public List<Map<String, Object>> rows;
        /** 导出字段（key/label/dynamicDates 标记），查询任务不用 */
        public List<Map<String, Object>> columns;
        public volatile boolean cancelled = false;
        public volatile String status = ST_QUEUED;
        public volatile String stage = "等待处理";
        public volatile int progress = 0;
        public volatile String result = "";
        public volatile String error = "";
        /** 查询结果：{tree, calcList, nodeCount, rowCount}；导出结果：{aoa, rowCount, colCount} */
        public volatile Map<String, Object> payload;
        public volatile long startMs = 0;
        public volatile long endMs = 0;
    }

    public void put(AsyncTask task) { tasks.put(task.taskId, task); }

    public AsyncTask get(String taskId) { return taskId == null ? null : tasks.get(taskId); }

    /** 页面重开时按账号+动作恢复最近任务 */
    public AsyncTask latestForUser(String userid, String action) {
        AsyncTask latest = null;
        for (AsyncTask t : tasks.values()) {
            if (userid != null && !userid.equalsIgnoreCase(t.userid)) continue;
            if (action != null && !action.equals(t.action)) continue;
            if (latest == null || t.startMs > latest.startMs) latest = t;
        }
        return latest;
    }
}
