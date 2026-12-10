package com.itheima.service;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 电子主计划批处理任务的内存台账（2026-12-02）。
 *
 * logkuc_t 主键为 ent+site+提交人+提交时间+完成时间（已加 logkuc006 进度列），
 * 任务号、阶段文案、请求参数、OA 结果仍只存在这里；百分比同时写 logkuc006。
 * 同一次服务运行期间重新打开页面仍可查看进度并终止；服务重启后台账清空，
 * 只能按库里的提交/完成记录看到最终进度，无法恢复中文阶段或终止。
 * 终止采用协作式：前端点终止只置 cancelled=true，异步线程在阶段边界和逐行循环里主动检查后退出。
 */
@Component
public class MainPlanBatchStore {

    /** 任务状态字符串（只存内存，不落 logkuc_t；库表没有进度列） */
    public static final String ST_QUEUED = "queued";
    public static final String ST_RUNNING = "running";
    public static final String ST_DONE = "done";
    public static final String ST_CANCELLED = "cancelled";
    public static final String ST_FAILED = "failed";

    private final ConcurrentHashMap<String, BatchTask> tasks = new ConcurrentHashMap<>();

    /** 单任务上下文：orders 为前端勾选的主计划行（订单号/序号/品号/主表开工完工/计划日期） */
    public static class BatchTask {
        public String taskId;
        public String userid;
        public String userName;
        public String deptNo;
        public String ent;
        public String site;
        public String xFlag;
        public List<Map<String, Object>> orders = new ArrayList<>();
        /** volatile：异步线程与 Web 线程之间的终止标记，必须可见 */
        public volatile boolean cancelled = false;
        /** 当前阶段文案（内存，不落库） */
        public volatile String stage = "等待处理";
        /** 当前状态与百分比（内存，不落库） */
        public volatile String status = ST_QUEUED;
        public volatile int progress = 0;
        /** 处理结果摘要（含耗时、条数、OA requestid） */
        public volatile String result = "";
        /** OA 流程号，推送成功后回填 */
        public volatile String oaRequestId = "";
        public volatile long startMs = 0;
        public volatile long endMs = 0;
        /**
         * logkuc_t 的主键包含 logkuc002(提交时间) 和 logkuc003(完成时间)。
         * 提交时 003 先写带微秒的占位时间，完成时才改成真实完成时间；
         * 这两个值必须原样带回，后续 UPDATE 才能精确命中这一行。
         */
        public java.sql.Timestamp submitTime;
        public java.sql.Timestamp placeholderFinishTime;
    }

    public void put(BatchTask task) {
        tasks.put(task.taskId, task);
    }

    public BatchTask get(String taskId) {
        return taskId == null ? null : tasks.get(taskId);
    }

    /** 重新打开页面时按账号找最近一条仍在运行的任务；没有则取最近一条已结束的供查看结果 */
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

    public boolean contains(String taskId) {
        return tasks.containsKey(taskId);
    }
}
