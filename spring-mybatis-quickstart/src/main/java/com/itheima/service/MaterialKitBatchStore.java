package com.itheima.service;

import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 物料齐套性后台批处理任务的内存台账（2026-12-06）。
 *
 * 与主计划批处理 MainPlanBatchStore 同一套状态机/进度模型：
 *   queued → running → done / cancelled / failed
 * 进度百分比同时写 logkuc_t.logkuc006；任务号、阶段文案、终止标记只存这里。
 * 坑点：全量计算会先清空 sfakuc_t，同一个 ent/site 不能并发跑两个任务，
 * 因此 submit 前用 hasRunning 做互斥（主计划批处理没有这层保护）。
 */
@Component
public class MaterialKitBatchStore {

    public static final String ST_QUEUED = "queued";
    public static final String ST_RUNNING = "running";
    public static final String ST_DONE = "done";
    public static final String ST_CANCELLED = "cancelled";
    public static final String ST_FAILED = "failed";

    private final ConcurrentHashMap<String, BatchTask> tasks = new ConcurrentHashMap<>();

    /** 单任务上下文：不需要 orders，后台按 ent+site 全量重算 */
    public static class BatchTask {
        public String taskId;
        public String userid;
        public String userName;
        public String ent;
        public String site;
        /** 是否强制处理采购件未关联请购单（与前端自动计算对话框同选项） */
        public boolean forceUnmatched;
        /** volatile：Web 线程置位、异步线程检查，保证协作式终止可见 */
        public volatile boolean cancelled = false;
        public volatile String stage = "等待处理";
        public volatile String status = ST_QUEUED;
        public volatile int progress = 0;
        public volatile String result = "";
        public volatile long startMs = 0;
        public volatile long endMs = 0;
        /** logkuc_t 五列主键用：提交时间(秒精度) + 完成时间占位(微秒精度) */
        public Timestamp submitTime;
        public Timestamp placeholderFinishTime;
    }

    public void put(BatchTask task) { tasks.put(task.taskId, task); }

    public BatchTask get(String taskId) { return taskId == null ? null : tasks.get(taskId); }

    /** 同 ent/site 是否还有未结束的任务；有则拒绝再次提交，避免两个任务同时清空/写入 sfakuc_t */
    public boolean hasRunning(String ent, String site) {
        for (BatchTask t : tasks.values()) {
            if (t.endMs == 0 && t.ent != null && t.ent.equalsIgnoreCase(ent)
                    && t.site != null && t.site.equalsIgnoreCase(site)) return true;
        }
        return false;
    }

    /** 页面重开时按账号恢复最近任务：优先未结束的，否则取 startMs 最大的已结束任务 */
    public BatchTask latestForUser(String userid) {
        BatchTask running = null;
        BatchTask latest = null;
        for (BatchTask t : tasks.values()) {
            if (userid != null && !userid.equalsIgnoreCase(t.userid)) continue;
            if (t.endMs == 0 && running == null) running = t;
            if (latest == null || t.startMs > latest.startMs) latest = t;
        }
        return running != null ? running : latest;
    }
}
