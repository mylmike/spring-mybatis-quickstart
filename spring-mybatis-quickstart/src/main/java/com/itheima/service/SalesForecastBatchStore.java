package com.itheima.service;

import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 销售预测后台计算任务的内存台账（2026-12-06）。
 *
 * 与 MaterialKitBatchStore / MainPlanBatchStore 同一套状态机：
 *   queued → running → done / cancelled / failed
 * 进度百分比同时写 logkuc_t.logkuc006；任务号、阶段文案、终止标记只存这里。
 * 计算会按 账套+据点 先删后写 sfaluc_t / xmdduc_t，同一 ent/site 不能并发跑两个任务，
 * 否则后结束的任务会覆盖前一个的中间状态；submit 前用 hasRunning 做互斥。
 * 服务重启后台账清空，logkuc_t 只保留提交/完成记录，不保留阶段文案与终止能力。
 */
@Component
public class SalesForecastBatchStore {

    public static final String ST_QUEUED = "queued";
    public static final String ST_RUNNING = "running";
    public static final String ST_DONE = "done";
    public static final String ST_CANCELLED = "cancelled";
    public static final String ST_FAILED = "failed";

    private final ConcurrentHashMap<String, BatchTask> tasks = new ConcurrentHashMap<>();

    /** 单任务上下文：orders 为前端左表勾选的预测行（预测三键/交期/主件品号） */
    public static class BatchTask {
        public String taskId;
        public String userid;
        public String userName;
        public String ent;
        public String site;
        /** 只算勾选行；提交接口保证非空 */
        public List<Map<String, Object>> orders = new ArrayList<>();
        /** x_flag='N' 隐藏虚拟件，与页面当前勾选一致；传给每行 calculateSfaluc */
        public String xFlag;
        /** 2026-12-07 计算选项：同出货日+同品号合并为一条（数量汇总、日期取最早/最晚） */
        public boolean mergeSameItemByShipDate = false;
        /** volatile：Web 线程置位、异步线程检查，保证协作式终止可见 */
        public volatile boolean cancelled = false;
        public volatile String stage = "等待处理";
        public volatile String status = ST_QUEUED;
        public volatile int progress = 0;
        public volatile String result = "";
        /** 2026-12-06 失败明细：原实现只累计失败数，用户无法知道 33 行为什么失败；逐行记录键+原因供导出 Excel */
        public final List<Map<String, Object>> errors = new CopyOnWriteArrayList<>();
        public volatile int totalCount = 0;
        public volatile int successCount = 0;
        public volatile int failedCount = 0;
        public volatile long startMs = 0;
        public volatile long endMs = 0;
        /** logkuc_t 五列主键用：提交时间(秒精度) + 完成时间占位(微秒精度) */
        public Timestamp submitTime;
        public Timestamp placeholderFinishTime;
    }

    public void put(BatchTask task) { tasks.put(task.taskId, task); }

    public BatchTask get(String taskId) { return taskId == null ? null : tasks.get(taskId); }

    /** 同 ent/site 是否还有未结束任务；有则拒绝提交，避免两个批次同时先删后写同一批结果档 */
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
