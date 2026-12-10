package com.itheima.controller;

import cn.hutool.json.JSONObject;
import com.itheima.mapper.second.LogkucMapper;
import com.itheima.mapper.second.OaWorkflowMapper;
import com.itheima.service.MainPlanBatchStore;
import com.itheima.service.MainPlanBatchStore.BatchTask;
import com.itheima.service.MainPlanBatchWorker;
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
 * 电子主计划「批处理」接口（2026-12-02）。
 *
 * 提交后由 MainPlanBatchWorker 在线程池里异步跑：批量展开 → 生成排程明细 → 自动调整日期 → 保存 → OA 推送。
 * logkuc_t 主键为 ent+site+提交人(001)+提交时间(002)+完成时间(003)；
 * 004=耗时(HHMMSS)、005=展开落库笔数、006=进度(0~100)、007=提交人姓名。
 * 提交时插占位行（003 先写微秒级占位时间），运行中实时更新 006，完成时改 003 并写 004/005/006。
 * 阶段文案/任务号/OA 结果仍放 MainPlanBatchStore 内存台账。
 * 前端提交后拿 taskId 轮询内存进度；关掉页面再打开时按当前账号找最近任务继续看/终止。
 *
 * 注意：终止是协作式的（置 cancelled 标记），接口不直接杀线程，避免半批数据落库。
 */
@RestController
public class MainPlanBatchController {

    @Autowired
    private MainPlanBatchStore store;

    @Autowired
    private MainPlanBatchWorker worker;

    @Autowired
    private LogkucMapper logkucMapper;

    @Autowired
    private OaWorkflowMapper oaWorkflowMapper;

    @Value("${oa.workflow.defaultEnt:60}")
    private String defaultEnt;

    /** 任务号 20 位以内：B + yyyyMMddHHmmss + 3 位进程内序号 */
    private static final AtomicInteger SEQ = new AtomicInteger(0);
    private static final DateTimeFormatter TASK_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    /**
     * 提交批处理：{ token, userid, userName, deptNo, ent, site, x_flag,
     *   orders:[{orderNo, orderSeq, itemNo, startDate, endDate, planDate}] }
     * 返回 { success, taskId }；submit 只写 logkuc_t 提交记录并派发异步线程，不等待处理结果。
     */
    @PostMapping("/submitMainPlanBatch")
    @SuppressWarnings("unchecked")
    public JSONObject submit(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        String userid = str(request.get("userid"));
        if (userid.isEmpty()) {
            result.set("success", false);
            result.set("message", "缺少 userid，无法确定 OA 发起人和创建人");
            return result;
        }
        Object rawOrders = request.get("orders");
        List<Map<String, Object>> orders = new ArrayList<>();
        if (rawOrders instanceof List) {
            for (Object o : (List<?>) rawOrders) {
                if (o instanceof Map) orders.add((Map<String, Object>) o);
            }
        }
        if (orders.isEmpty()) {
            result.set("success", false);
            result.set("message", "请先勾选要批处理的主计划行");
            return result;
        }
        BatchTask task = new BatchTask();
        task.taskId = "B" + LocalDateTime.now().format(TASK_TIME) + String.format("%03d", SEQ.incrementAndGet() % 1000);
        task.userid = userid;
        task.userName = str(request.get("userName"));
        task.deptNo = str(request.get("deptNo"));
        task.ent = str(request.get("ent")).isEmpty() ? defaultEnt : str(request.get("ent"));
        task.site = str(request.get("site")).isEmpty() ? "NBYL" : str(request.get("site"));
        task.xFlag = str(request.get("x_flag")).isEmpty() ? "Y" : str(request.get("x_flag"));
        task.orders = orders;
        task.stage = "任务已提交，等待执行";
        task.status = MainPlanBatchStore.ST_QUEUED;

        // logkuc_t 五列主键：提交时间 TIMESTAMP(0) 截到秒；完成时间 TIMESTAMP(5) 先用微秒级占位值，
        // 这样同一秒多次提交也不会撞主键，完成时再把 003 改成真实完成时间。
        long nowMs = System.currentTimeMillis();
        task.submitTime = new Timestamp(nowMs / 1000 * 1000);
        task.placeholderFinishTime = new Timestamp(nowMs);
        task.placeholderFinishTime.setNanos((int) (((System.nanoTime() / 10000) % 100000) * 10000));
        // logkuc007 提交人姓名：优先用前端当前用户姓名；为空时按账号查 ooag_t.ooag011，
        // 再查不到才退回账号本身，避免库中姓名列为空
        String submitterName = task.userName;
        if (submitterName.isEmpty()) {
            try {
                Map<String, Object> q = new HashMap<>();
                q.put("username", task.userid);
                q.put("ent", task.ent);
                Map<String, Object> oaUser = oaWorkflowMapper.queryOaUserDept(q);
                if (oaUser != null) {
                    Object n = oaUser.get("userName");
                    if (n != null && !str(n).isEmpty()) submitterName = str(n);
                }
            } catch (Exception e) {
                // 姓名查询失败不阻断提交，用账号兜底
            }
        }
        if (submitterName.isEmpty()) submitterName = task.userid;

        try {
            Map<String, Object> p = new HashMap<>();
            p.put("ent", task.ent);
            p.put("site", task.site);
            p.put("userid", task.userid);   // logkuc001 是提交人，不是任务号
            p.put("submitTime", task.submitTime);
            p.put("placeholderTime", task.placeholderFinishTime);
            p.put("userName", submitterName); // logkuc007 提交人姓名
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
        result.set("message", "批处理已提交，可在进度窗口查看");
        return result;
    }

    /** 前端轮询：{ taskId, userid }；taskId 为空时按 userid 找最近任务。进度只来自内存台账 */
    @PostMapping("/queryMainPlanBatchProgress")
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
            result.set("message", "未找到批处理任务（内存台账在服务重启后清空；logkuc_t 只保留最近一次提交/完成记录，不含进度）");
            return result;
        }
        result.set("success", true);
        result.set("taskId", task.taskId);
        result.set("progress", task.progress);
        result.set("status", task.status);
        result.set("stage", task.stage);
        result.set("result", task.result);
        result.set("oaRequestId", task.oaRequestId);
        result.set("elapsedMs", task.startMs == 0 ? 0
                : (task.endMs > 0 ? task.endMs : System.currentTimeMillis()) - task.startMs);
        result.set("cancelable", (MainPlanBatchStore.ST_QUEUED.equals(task.status)
                || MainPlanBatchStore.ST_RUNNING.equals(task.status)) && !task.cancelled);
        return result;
    }

    /** 重新打开页面时找当前账号最近的一条任务（先找运行中的），前端据此恢复进度弹窗 */
    @PostMapping("/queryLatestMainPlanBatch")
    public JSONObject latest(@RequestBody Map<String, Object> request) {
        String userid = str(request.get("userid"));
        JSONObject result = new JSONObject();
        BatchTask task = store.latestForUser(userid);
        if (task == null) {
            result.set("success", false);
            result.set("message", "当前账号没有批处理任务");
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

    /** 随时终止：只置内存标记，异步线程在下一个检查点退出；完成时间/耗时由 worker 结束时写 logkuc_t */
    @PostMapping("/cancelMainPlanBatch")
    public JSONObject cancel(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        String taskId = str(request.get("taskId"));
        BatchTask task = store.get(taskId);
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

    private static String str(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }
}
