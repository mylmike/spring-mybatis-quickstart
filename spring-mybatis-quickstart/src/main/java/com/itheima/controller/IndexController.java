package com.itheima.controller;

import cn.hutool.http.HttpUtil;
import cn.hutool.json.JSON;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import com.itheima.mapper.primary.UserMapper;
import com.itheima.mapper.second.*;
import com.itheima.mapper.third.SrmDeliveryBodyMapper;
import com.itheima.mapper.third.SrmDeliveryHeadMapper;
import com.itheima.mapper.third.SrmLoginNumberMapper;
import com.itheima.mapper.third.SrmClearConfigMapper;
import com.itheima.pojo.SrmClearConfig;
import com.itheima.pojo.PmdsdtRow;
import com.itheima.pojo.SrmDeliveryBody;
import com.itheima.pojo.WorkOrderRow;
import com.itheima.pojo.sfaa;
import com.itheima.pojo.sfaguc;
import com.itheima.pojo.sfamuc;
import com.itheima.pojo.sfahuc;
import com.itheima.pojo.sfajuc;
import com.itheima.pojo.user;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import org.springframework.scheduling.annotation.Scheduled;

@RestController
public class  IndexController {
    @Autowired
    private UserMapper userMapper;

    @Autowired
    private SfaaMapper sfaaMapper;

    @Autowired
    private SfahucMapper sfahucMapper;

    @Autowired
    private SfajucMapper sfajucMapper;

    @Autowired
    private SfagucMapper sfagucMapper;

    /** 2026-11-25：主计划档明细表由 sfaguc_t 换表到 sfamuc_t，仅主计划 CRUD 用此 Mapper */
    @Autowired
    private SfamucMapper sfamucMapper;

    @Autowired
    private SfbaMapper sfbaMapper;

    @Autowired
    private SrmDeliveryBodyMapper srmDeliveryBodyMapper;

    @Autowired
    private PmdsMapper pmdsMapper;

    @Autowired
    private SrmDeliveryHeadMapper srmDeliveryHeadMapper;

    @Autowired
    private SrmLoginNumberMapper srmLoginNumberMapper;

    @Autowired
    private SrmClearConfigMapper srmClearConfigMapper;

    @Autowired
    private PmdlMapper pmdlMapper;

    @Autowired
    private LssdMapper lssdMapper;

    @Autowired
    private DsdataMapper dsdataMapper;

    @Autowired
    private SfalucMapper sfalucMapper;

    @Autowired
    @Qualifier("secondTransactionManager")
    private PlatformTransactionManager secondTransactionManager;

    @Autowired
    @Qualifier("secondDataSource")
    private javax.sql.DataSource secondDataSource;

    @Autowired
    private OrderMapper orderMapper;

    /**
     * 工单查询：返回单头+单身
     * 前端 POST /queryWorkOrder
     * 请求体 JSON:
     * {
     *     "token": "xxx",                           // 必填
     *     // ---- 查询条件（全部可选）----
     *     "sfbaent": "...", "sfaasite": "...", "sfaadocno": "...", "sfaastus": "...",
     *     "sfaa010": "...", "sfaa012": "...", "sfaa068": "...", "sfaadocdt": "...",
     *     "sfaa019": "...", "sfaa020": "...", "sfaa022": "...", "sfaa023": "...", "sfaa050": "...",
     *     "sfbaseq": "...", "sfba006": "...", "sfba023": "...", "sfba024": "...",
     *     "sfba013": "...", "sfba017": "...", "sfba025": "...", "sfba009": "...", "sfba028": "...",
     *     // ---- 限制返回行数（可选）----
     *     "row_max": 200                           // 不传 / <=0 / 非法 时默认 200
     * }
     * 规则：所有条件均可选；值为 null / 空串 / 纯空白 / 未传 时，视为该项条件未设置，不拼接 where。
     *      例如 sfaastus、sfaa068 前端不传或传空串，SQL 中不会出现这两个条件（而不是 =''）。
     * 返回: { "head": [{ 单头字段..., "detail": [{ 单身字段... }] }] }
     */
    @PostMapping("/queryWorkOrder")
    public JSON queryWorkOrder(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            System.out.println("[queryWorkOrder] 收到请求: " + new JSONObject(request).toString());
            // 去掉 token，其余全部作为查询条件传入 SQL
            request.remove("token");
            List<WorkOrderRow> rows = sfbaMapper.queryWorkOrder(request);

            JSONArray headArr = groupHeads(rows);

            result.set("success", true);
            result.set("head", headArr);
            result.set("total", headArr.size());
        } catch (Exception e) {
            System.err.println("[queryWorkOrder] 异常: " + e.getMessage());
            e.printStackTrace();
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
        }
        return result;
    }

    /**
     * 把 sfba_t LEFT JOIN sfaa_t 的扁平行按 sfaadocno 分组为「单头 + detail 数组」。
     * queryWorkOrder（单工单）与 queryWorkOrdersBatch（批量）共用，保证返回结构一致。
     */
    private JSONArray groupHeads(List<WorkOrderRow> rows) {
        JSONArray headArr = new JSONArray();
        Map<String, JSONObject> headMap = new LinkedHashMap<>();
        for (WorkOrderRow row : rows) {
            String docno = row.getSfaadocno();
            JSONObject head = headMap.get(docno);
            if (head == null) {
                head = new JSONObject();
                head.set("sfbaent", row.getSfbaent());
                head.set("sfaasite", row.getSfaasite());
                head.set("sfaadocno", row.getSfaadocno());
                head.set("sfaastus", row.getSfaastus());
                head.set("sfaa010", row.getSfaa010());
                head.set("sfaa012", row.getSfaa012());
                head.set("sfaa068", row.getSfaa068());
                head.set("sfaadocdt", row.getSfaadocdt());
                head.set("sfaa019", row.getSfaa019());
                head.set("sfaa020", row.getSfaa020());
                head.set("sfaa022", row.getSfaa022());
                head.set("sfaa023", row.getSfaa023());
                head.set("sfaa050", row.getSfaa050());
                head.set("sfaa047", row.getSfaa047());
                head.set("detail", new JSONArray());
                headMap.put(docno, head);
                headArr.add(head);
            }
            JSONObject detail = new JSONObject();
            detail.set("sfbaseq", row.getSfbaseq());
            detail.set("sfba006", row.getSfba006());
            detail.set("sfba023", row.getSfba023());
            detail.set("sfba024", row.getSfba024());
            detail.set("sfba013", row.getSfba013());
            detail.set("sfba016", row.getSfba016());
            detail.set("sfba017", row.getSfba017());
            detail.set("sfba025", row.getSfba025());
            detail.set("sfba009", row.getSfba009());
            detail.set("sfba028", row.getSfba028());
            detail.set("imaf013", row.getImaf013());   // 补货策略(1采购件/2自制件/3委外件)
            ((JSONArray) head.get("detail")).add(detail);
        }
        return headArr;
    }

    /**
     * 批量查询多张工单的单头+单身，一次 HTTP 返回全部。
     * POST /queryWorkOrdersBatch
     * 请求体: { "ent": "60", "site": "NBYL", "workOrders": ["WO001","WO002", ...] }
     * 返回: { "success": true, "head": [{ 单头字段..., "detail": [...] }], "total": 工单数 }
     * 用途：自动计算齐套性「展开工单单身」阶段替代逐工单 N 次请求（浏览器同域并发仅 6，逐条会形成大量串行往返）。
     */
    @PostMapping("/queryWorkOrdersBatch")
    public JSONObject queryWorkOrdersBatch(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";

            Object raw = request.get("workOrders");
            List<String> workOrders = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            if (raw instanceof List) {
                for (Object o : (List<?>) raw) {
                    String s = o == null ? "" : String.valueOf(o).trim();
                    if (!s.isEmpty() && seen.add(s)) workOrders.add(s);
                }
            }
            if (workOrders.isEmpty()) {
                result.set("success", true);
                result.set("head", new JSONArray());
                result.set("total", 0);
                return result;
            }

            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            params.put("workOrders", workOrders);
            long t0 = System.currentTimeMillis();
            List<WorkOrderRow> rows = sfbaMapper.queryWorkOrdersBatch(params);
            long dbCost = System.currentTimeMillis() - t0;
            long t1 = System.currentTimeMillis();
            JSONArray headArr = groupHeads(rows);
            long groupCost = System.currentTimeMillis() - t1;
            System.out.println("[queryWorkOrdersBatch] wo=" + workOrders.size() + " rows=" + (rows == null ? 0 : rows.size()) + " dbCost=" + dbCost + "ms groupCost=" + groupCost + "ms");

            result.set("success", true);
            result.set("head", headArr);
            result.set("total", headArr.size());
        } catch (Exception e) {
            System.err.println("[queryWorkOrdersBatch] 异常: " + e.getMessage());
            e.printStackTrace();
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
        }
        return result;
    }

    /**
     * 批量查询工单未领量（自动计算齐套性「增量模式」用）。
     * POST /queryWorkOrderUnissuedBatch
     * 请求体: { "ent": "60", "site": "NBYL", "workOrders": ["WO001","WO002", ...] }
     * 返回: { "success": true, "list": [{ sfaadocno, itemno(sfba006), sfbaseq, sfba013, sfba016, sfaa012, imaf013 }] }
     * 用途：增量模式下不变工单不重新展开 BOM（行结构从 sfakuc_t 复用），但 sfba016(已发料量) 不落库、
     *       且车间实时变动，必须对所有工单全量刷新最新未领量，否则 woUnissued 回退到 sfakuc014 旧快照，
     *       导致成套计算 / 齐套标志算错。sfaa012(主件生产数量) 同步刷新，保证成套数公式分母正确。
     */
    @PostMapping("/queryWorkOrderUnissuedBatch")
    public JSONObject queryWorkOrderUnissuedBatch(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";

            Object raw = request.get("workOrders");
            List<String> workOrders = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            if (raw instanceof List) {
                for (Object o : (List<?>) raw) {
                    String s = o == null ? "" : String.valueOf(o).trim();
                    if (!s.isEmpty() && seen.add(s)) {
                        workOrders.add(s);
                    }
                }
            }

            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            params.put("workOrders", workOrders);

            List<WorkOrderRow> rows = sfbaMapper.queryWorkOrderUnissuedBatch(params);
            JSONArray list = new JSONArray();
            if (rows != null) {
                for (WorkOrderRow r : rows) {
                    JSONObject one = new JSONObject();
                    one.set("sfaadocno", r.getSfaadocno());
                    one.set("itemno", r.getSfba006());
                    one.set("sfbaseq", r.getSfbaseq());
                    one.set("sfba013", r.getSfba013());
                    one.set("sfba016", r.getSfba016());
                    one.set("sfaa012", r.getSfaa012());
                    one.set("sfaa050", r.getSfaa050());
                    one.set("imaf013", r.getImaf013());
                    list.add(one);
                }
            }
            result.set("success", true);
            result.set("list", list);
            result.set("total", list.size());
        } catch (Exception e) {
            System.err.println("[queryWorkOrderUnissuedBatch] 异常: " + e.getMessage());
            e.printStackTrace();
            result.set("success", false);
            result.set("message", e.getMessage());
        }
        return result;
    }

    /**
     * 根据条件查询 sfahuc_t 明细
     * 前端 POST /querySfahuc
     * 请求体 JSON 示例：
     * {
     *     "token": "xxx",
     *     "sfahucent": "60",          // 账套，可选，默认 60（始终作为条件）
     *     "sfahucsite": "NBYL",       // 营运据点，可选，默认 NBYL（始终作为条件）
     *     "sfahucdocno": "单号",       // 可选
     *     "sfahuc008": "成本中心",      // 可选，支持逗号分隔多值 IN（如 'A18,A15,A16,A17'）
     *     "sfahuc004": "订单号",        // 可选
     *     "sfahuc005": "订单序号",      // 可选
     *     "sfahuc001": "工单号"         // 可选
     *     "prod_start": "生产日期最小值", // 可选：筛选期与工单生产期有重叠即返回，即 sfaa020 >= 该值
     *     "prod_end": "生产日期最大值"   // 可选：即 sfaa019 <= 该值（区间重叠语义）
     * }
     * 规则：
     *   1. 账套 sfahucent（默认 60）、营运据点 sfahucsite（默认 NBYL）为固定条件，始终拼接；前端传了则用前端的值
     *   2. 其余条件（sfahucdocno / sfahuc008 / sfahuc004 / sfahuc005 / sfahuc001）
     *      值为 null / 空串 / 纯空白 / 未传 时，视为该项条件未设置，不拼接 where（而不是 =''）
     * 返回: { "master": [{ sfahucent, sfahucsite, sfahucdocno, sfahucseq, ... }] }
     */
    @PostMapping("/querySfahuc")
    public JSON querySfahuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        JSONArray master = new JSONArray();

        // 2026-11-28 性能打点：与 /batchQuerySfahuc 一致，按阶段计时（主查询/排产子表/总耗时），
        // 目的：双击主计划行加载右表明细慢，先把真实耗时分布测出来再针对最大项优化，不凭假设动手
        long t0 = System.nanoTime();
        // 固定条件：账套、营运据点，前端不传则用默认值
        String sfahucent = getString(request, "sfahucent");
        if (isBlank(sfahucent)) sfahucent = "60";
        String sfahucsite = getString(request, "sfahucsite");
        if (isBlank(sfahucsite)) sfahucsite = "NBYL";

        Map<String, Object> params = new HashMap<>();
        params.put("sfahucent", sfahucent);
        params.put("sfahucsite", sfahucsite);
        // 可选条件：只把有效的传入 SQL，其余不拼接
        putIfNotBlank(params, request, "sfahucdocno");
        putIfNotBlank(params, request, "sfahuc008");
        putIfNotBlank(params, request, "sfahuc004");
        putIfNotBlank(params, request, "sfahuc005");
        putIfNotBlank(params, request, "sfahuc001");
        // 2026-11-26 右表查询：品号(精确)、成本中心名称(模糊 LIKE，包 %)
        putIfNotBlank(params, request, "sfahuc002");
        String ccName = getString(request, "costCenterName");
        if (!isBlank(ccName)) params.put("costCenterName", "%" + ccName.trim() + "%");
        // 工单主表 sfaa_t 的日期/状态过滤条件（空值不拼接）
        putIfNotBlank(params, request, "sfaadocdt_start");
        putIfNotBlank(params, request, "sfaadocdt_end");
        putIfNotBlank(params, request, "sfaa019_start");
        putIfNotBlank(params, request, "sfaa019_end");
        putIfNotBlank(params, request, "sfaa020_start");
        putIfNotBlank(params, request, "sfaa020_end");
        // 生产日期范围（完全包含语义）：区间内每一天都必须「在生产中」
        putIfNotBlank(params, request, "prod_start");
        putIfNotBlank(params, request, "prod_end");
        putIfNotBlank(params, request, "sfaastus");

        List<sfahuc> sfahucList = sfahucMapper.listByDocno(params);
        // 打点：主查询（sfahuc_t 大 JOIN）耗时
        long tMainMs = (System.nanoTime() - t0) / 1_000_000;
        long tPlanStart = System.nanoTime();

        // 排产子表：按 (工单号 sfajuc001 + 产线 sfajuc004) 分组，一对多挂到主表记录下
        Map<String, JSONArray> planMap = new LinkedHashMap<>();
        for (Map<String, Object> row : sfahucMapper.listSfajucPlan(params)) {
            String docno = getString(row, "SFAJUC001");
            String line = getString(row, "SFAJUC004");
            String key = docno + "|" + line;
            JSONArray arr = planMap.get(key);
            if (arr == null) {
                arr = new JSONArray();
                planMap.put(key, arr);
            }
            JSONObject plan = new JSONObject();
            plan.set("排产日期", getString(row, "PAICHANDATE"));
            plan.set("排产数量", getString(row, "PAICHANQTY"));
            arr.add(plan);
        }

        for (sfahuc h : sfahucList) {
            JSONObject item = new JSONObject();
            item.set("sfahucent", h.getSfahucent());
            item.set("sfahucsite", h.getSfahucsite());
            item.set("sfahucdocno", h.getSfahucdocno());
            item.set("sfahucseq", h.getSfahucseq());
            item.set("sfahuc001", h.getSfahuc001());
            item.set("sfahuc002", h.getSfahuc002());
            item.set("sfahuc003", h.getSfahuc003());
            item.set("sfahuc004", h.getSfahuc004());
            item.set("sfahuc005", h.getSfahuc005());
            item.set("sfahuc006", h.getSfahuc006());
            item.set("sfahuc007", h.getSfahuc007());
            item.set("sfahuc008", h.getSfahuc008());
            item.set("sfahuc009", h.getSfahuc009());
            item.set("sfahuc010", h.getSfahuc010());   // 产线
            item.set("sfahuc011", h.getSfahuc011());   // 订单需求数量
            item.set("sfahucstus", h.getSfahucstus()); // 状态码（主表 sfahuc_t 自有列）
            // 关联返回：客户简称(pmaal004) / 业务员(ooag011) / 出货日期(xmdc012)
            item.set("客户简称", h.getPmaal004());
            item.set("业务员", h.getOoag011());
            item.set("出货日期", h.getXmdc012());
            item.set("sfaastus", h.getSfaastus());     // 工单结案状态（取自 sfaa_t）
            item.set("sfaa050", h.getSfaa050());       // 入库数量（取自 sfaa_t）
            item.set("sfaa049", h.getSfaa049());       // 已发料套数（取自 sfaa_t）
            item.set("余量", h.getYuLiang());          // 余量 = sfaa012 - sfaa050（取自 sfaa_t）
            // 主表自有列：人数、工作时长、UPPH值
            item.set("sfahuc012", h.getSfahuc012());   // 人数
            item.set("sfahuc013", h.getSfahuc013());   // 工作时长
            item.set("sfahuc014", h.getSfahuc014());   // UPPH值
            // 日产量 = 人数 * 工作时长 * UPPH（空值按 0 处理）
            BigDecimal r12 = toBigDecimal(h.getSfahuc012());
            BigDecimal r13 = toBigDecimal(h.getSfahuc013());
            BigDecimal r14 = toBigDecimal(h.getSfahuc014());
            item.set("sfahuc015", r12.multiply(r13).multiply(r14));   // 日产量
            item.set("sfahuc016", h.getSfahuc016());                 // 排程数量
            item.set("sfahuc017", h.getSfahuc017());                 // 齐套数（自动计算物料齐套性回写）
            item.set("sfahuc019", h.getSfahuc019());                 // 是否齐套（自动计算物料齐套性回写）
            item.set("sfahuc020", h.getSfahuc020());                 // 采购件齐套数（所有采购件最小成套数）
            item.set("sfahuc021", h.getSfahuc021());                 // 采购件是否齐套 Y/N
            item.set("sfahuc022", h.getSfahuc022());                 // 需求日期（直接上阶工单开工日期，兜底出货日期）
            item.set("sfahuc025", h.getSfahuc025());                 // 上级工单号（直接上阶完整工单号串，多张空格分隔）
            item.set("sfahuc029", h.getSfahuc029());                 // 上阶品号（2026-12-09 新增）
            item.set("sfahuc026", h.getSfahuc026());                 // BOM层级（2026-11-26，加入右表时从左侧 level 带入）
            item.set("sfahuc028", h.getSfahuc028());                 // 需求数量（逐阶展开算出的可排数量，2026-12-04 新增）
            item.set("costCenterName", h.getCostCenterName());       // 成本中心名称（2026-11-26，ooefl_t.ooefl003）
            // 2026-11-28 左表行背景状态：calcStatus 由 SQL 用 TIMESTAMP 原生比较算出（'new'/'modified'/''），
            // 前端只按它决定行背景色；两个日期字符串只用于排查，不参与前端比较。
            item.set("calcStatus", h.getCalcStatus());
            item.set("sfahuc024", h.getCalcDateStr());               // 最后计算日期（TO_CHAR 到秒）
            item.set("sfahucmoddt", h.getModDateStr());              // 最后修改日期（TO_CHAR 到秒）
            // 来自 sfajuc_t 的排产汇总（一对多：一个工单+产线对应多天排产，以下一级子表返回）
            String planKey = h.getSfahuc001() + "|" + h.getSfahuc010();
            item.set("排产子表", planMap.getOrDefault(planKey, new JSONArray()));
            master.add(item);
        }

        // 打点：排产子表（sfajuc_t 汇总）耗时 + 整体耗时，输出 TIMING 日志并在响应体带 timing 字段
        long tPlanMs = (System.nanoTime() - tPlanStart) / 1_000_000;
        long totalMs = (System.nanoTime() - t0) / 1_000_000;
        JSONObject timing = new JSONObject();
        timing.set("totalMs", totalMs);
        timing.set("mainQueryMs", tMainMs);
        timing.set("planQueryMs", tPlanMs);
        timing.set("rowCount", master.size());
        System.out.println("[querySfahuc][TIMING] " + timing.toString());
        result.set("timing", timing);
        result.set("master", master);
        return result;
    }

    /**
     * 批量 sfahuc 排程明细查询：按多个订单号/序号 IN 一次查出所有排程明细，
     * 代替前端阶段二串行 N 次 /querySfahuc。
     * 返回结构与 /querySfahuc 完全一致（master 数组 + 每行可选 _plans 排产子表），
     * 前端 loadScheduled 可以直接复用。
     */
    @PostMapping("/batchQuerySfahuc")
    public JSONObject batchQuerySfahuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        JSONArray master = new JSONArray();
        try {
            long t0 = System.nanoTime();
            String sfahucent = getString(request, "sfahucent");
            if (isBlank(sfahucent)) sfahucent = "60";
            String sfahucsite = getString(request, "sfahucsite");
            if (isBlank(sfahucsite)) sfahucsite = "NBYL";

            // 收集订单号/序号列表（两个 List 同时传）
            List<String> orderNos = new ArrayList<>();
            List<String> orderSeqs = new ArrayList<>();
            Object rawOrders = request.get("orders");
            if (rawOrders instanceof List) {
                for (Object o : (List<?>) rawOrders) {
                    if (!(o instanceof Map)) continue;
                    Map<String, Object> m = (Map<String, Object>) o;
                    String no = String.valueOf(m.getOrDefault("sfahuc004", "")).trim();
                    String seq = String.valueOf(m.getOrDefault("sfahuc005", "")).trim();
                    if (isBlank(no)) continue;
                    orderNos.add(no);
                    if (!isBlank(seq)) orderSeqs.add(seq);
                }
            }
            // 精确组合（订单号+订单序号）：避免 orderNos × orderSeqs 的笛卡尔积带出范围外的行
            List<Map<String, Object>> pairs = new ArrayList<>();
            if (request.get("pairs") instanceof List) {
                for (Object o : (List<?>) request.get("pairs")) {
                    if (!(o instanceof Map)) continue;
                    Map<String, Object> m = (Map<String, Object>) o;
                    String no = String.valueOf(m.getOrDefault("no", "")).trim();
                    String seq = String.valueOf(m.getOrDefault("seq", "")).trim();
                    if (isBlank(no) || "null".equals(no)) continue;
                    Map<String, Object> pm = new HashMap<>();
                    pm.put("no", no);
                    pm.put("seq", "null".equals(seq) ? "" : seq);
                    pairs.add(pm);
                }
            }
            if (orderNos.isEmpty() && pairs.isEmpty()) {
                result.set("success", true);
                result.set("master", master);
                result.set("total", 0);
                return result;
            }
            // 也支持直接传 orderNos / orderSeqs 列表
            if (orderNos.isEmpty() && request.get("orderNos") instanceof List) {
                for (Object o : (List<?>) request.get("orderNos")) {
                    orderNos.add(String.valueOf(o));
                }
            }
            if (orderSeqs.isEmpty() && request.get("orderSeqs") instanceof List) {
                for (Object o : (List<?>) request.get("orderSeqs")) {
                    orderSeqs.add(String.valueOf(o));
                }
            }

            Map<String, Object> params = new HashMap<>();
            params.put("sfahucent", sfahucent);
            params.put("sfahucsite", sfahucsite);
            params.put("orderNos", orderNos);
            params.put("orderSeqs", orderSeqs);
            params.put("pairs", pairs);

            long _tm;

            // 批量主查询
            _tm = System.nanoTime();
            List<sfahuc> sfahucList = sfahucMapper.listByDocnoBatch(params);
            long tMainMs = (System.nanoTime() - _tm) / 1_000_000;

            // 批量排产子表
            _tm = System.nanoTime();
            List<Map<String, Object>> planRows = sfahucMapper.listSfajucPlanBatch(params);
            long tPlanMs = (System.nanoTime() - _tm) / 1_000_000;

            // 排产子表按 (工单号+产线) 分组 — 和单查询完全一样
            Map<String, JSONArray> planMap = new LinkedHashMap<>();
            if (planRows != null) {
                for (Map<String, Object> row : planRows) {
                    String docno = getString(row, "SFAJUC001");
                    String line = getString(row, "SFAJUC004");
                    String key = docno + "|" + line;
                    JSONArray arr = planMap.computeIfAbsent(key, k -> new JSONArray());
                    JSONObject plan = new JSONObject();
                    plan.set("排产日期", getString(row, "PAICHANDATE"));
                    plan.set("排产数量", getString(row, "PAICHANQTY"));
                    arr.add(plan);
                }
            }

            // 复用 querySfahuc 的行构建逻辑
            if (sfahucList != null) {
                for (sfahuc h : sfahucList) {
                    JSONObject item = new JSONObject();
                    item.set("sfahucent", h.getSfahucent());
                    item.set("sfahucsite", h.getSfahucsite());
                    item.set("sfahucdocno", h.getSfahucdocno());
                    item.set("sfahucseq", h.getSfahucseq());
                    item.set("sfahuc001", h.getSfahuc001());
                    item.set("sfahuc002", h.getSfahuc002());
                    item.set("sfahuc003", h.getSfahuc003());
                    item.set("sfahuc004", h.getSfahuc004());
                    item.set("sfahuc005", h.getSfahuc005());
                    item.set("sfahuc006", h.getSfahuc006());
                    item.set("sfahuc007", h.getSfahuc007());
                    item.set("sfahuc008", h.getSfahuc008());
                    item.set("sfahuc009", h.getSfahuc009());
                    item.set("sfahuc010", h.getSfahuc010());
                    item.set("sfahuc011", h.getSfahuc011());
                    item.set("sfahuc012", h.getSfahuc012());
                    item.set("sfahuc013", h.getSfahuc013());
                    item.set("sfahuc014", h.getSfahuc014());
                    BigDecimal r12 = toBigDecimal(h.getSfahuc012());
                    BigDecimal r13 = toBigDecimal(h.getSfahuc013());
                    BigDecimal r14 = toBigDecimal(h.getSfahuc014());
                    item.set("sfahuc015", r12.multiply(r13).multiply(r14));
                    item.set("sfahuc016", h.getSfahuc016());
                    item.set("sfahuc017", h.getSfahuc017());
                    item.set("sfahuc019", h.getSfahuc019());
                    item.set("sfahuc020", h.getSfahuc020());
                    item.set("sfahuc021", h.getSfahuc021());
                    item.set("sfahuc022", h.getSfahuc022());
                    // 2026-12-04 修复：批量右表查询漏映射 023/024/025/026/027，
                    // 导致「层级」「上阶工单号」「计划日期」等列在批量加载后显示为空（库里其实有值）。
                    item.set("sfahuc023", h.getSfahuc023());
                    item.set("sfahuc025", h.getSfahuc025());
                    item.set("sfahuc029", h.getSfahuc029());   // 上阶品号（2026-12-09 新增）
                    item.set("sfahuc026", h.getSfahuc026());
                    item.set("sfahuc027", h.getSfahuc027());
                    item.set("sfahuc028", h.getSfahuc028());   // 需求数量（逐阶展开算出的可排数量，2026-12-04 新增）
                    item.set("sfahucstus", h.getSfahucstus());
                    item.set("客户简称", h.getPmaal004());
                    item.set("业务员", h.getOoag011());
                    item.set("出货日期", h.getXmdc012());
                    item.set("sfaastus", h.getSfaastus());
                    item.set("sfaa050", h.getSfaa050());
                    item.set("sfaa049", h.getSfaa049());
                    item.set("余量", new BigDecimal("0").compareTo(toBigDecimal(h.getYuLiang())) < 0 ? h.getYuLiang() : new BigDecimal("0"));
                    item.set("成本中心名称", h.getCostCenterName());
                    item.set("_woOptions", null);
                    item.set("_woLoading", false);
                    // 排产子表挂接
                    String docno = h.getSfahuc001() == null ? "" : h.getSfahuc001();
                    String line = h.getSfahuc010() == null ? "" : h.getSfahuc010();
                    JSONArray plans = planMap.get(docno + "|" + line);
                    if (plans != null) item.set("_plans", plans);
                    master.add(item);
                }
            }

            long totalMs = (System.nanoTime() - t0) / 1_000_000;
            JSONObject timing = new JSONObject();
            timing.set("totalMs", totalMs);
            timing.set("mainQueryMs", tMainMs);
            timing.set("planQueryMs", tPlanMs);
            timing.set("orderCount", orderNos.size());
            timing.set("rowCount", master.size());
            System.out.println("[batchQuerySfahuc][TIMING] " + timing.toString());

            result.set("success", true);
            result.set("master", master);
            result.set("total", master.size());
            result.set("timing", timing);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 简单健康检查接口
     */
    @GetMapping("/")
    public JSON hello(){
    Map<String, String> mainMap = new HashMap<String, String>();
    JSONObject parameter = new JSONObject();
    JSONArray master = new JSONArray();
    final String[] ruser = new String[1];
    List<user> userList= userMapper.list();
    userList.stream().forEach(user -> {
        JSONObject data = new JSONObject();
        System.out.println(user.getName());
        System.out.println(user.getLoginid());
        System.out.println(user.getZb());
        ruser[0] = ruser[0] +" || "+user.getName()+" "+user.getLoginid()+" "+user.getZb();
//        mainMap.put("姓名",user.getName());
//        mainMap.put("职位",user.getLoginid());
        data.set("xm",user.getName());
        data.set("zw",user.getLoginid());
        master.add(data);

    });

    parameter.set("master",master);
    return parameter;
}

    /**
     * 清空 MySQL 数据源中的在线用户记录表 srm_login_number.
     * 前端可定时 POST /clearSrmLoginNumber 调用，执行成功返回“成功”，异常返回“失败”。
     */
    @PostMapping("/clearSrmLoginNumber")
    @Transactional("thirdTransactionManager")
    public String clearSrmLoginNumber(@RequestBody Map<String, Object> request) {
        String name = getString(request, "name");
        if (isBlank(name)) {
            return "失败";
        }
        return doClearSrmLogin(name.trim());
    }

    /**
     * 真正执行清除逻辑，供 POST 接口与后端定时任务共用（调用方已开启 third 事务）。
     */
    private String doClearSrmLogin(String name) {
        try {
            srmLoginNumberMapper.disableSafeUpdates();
            if ("ALL".equalsIgnoreCase(name)) {
                srmLoginNumberMapper.clearAll();
            } else {
                srmLoginNumberMapper.clearByName(name);
            }
            return "成功";
        } catch (Exception e) {
            e.printStackTrace();
            return "失败";
        } finally {
            try {
                srmLoginNumberMapper.enableSafeUpdates();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * 后端定时任务：每分钟检查一次配置，若已启用且当前时间(服务器本地)等于设定时间，
     * 则清除全部在线用户。定时放在后端，不依赖前端页面保持打开。
     */
    @Scheduled(cron = "0 * * * * ?")
    @Transactional("thirdTransactionManager")
    public void scheduledClearSrmLogin() {
        try {
            SrmClearConfig cfg = srmClearConfigMapper.selectConfig();
            if (cfg == null || !Boolean.TRUE.equals(cfg.getEnabled()) || isBlank(cfg.getClearTime())) {
                return;
            }
            LocalTime now = LocalTime.now();
            String hhmm = String.format("%02d:%02d", now.getHour(), now.getMinute());
            if (hhmm.equals(cfg.getClearTime().trim())) {
                doClearSrmLogin("ALL");
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * 保存自动清除在线用户的定时配置（前端「启用/停用」时调用）。
     * 请求体：{ token, enabled(布尔), time("HH:mm") }
     */
    @PostMapping("/setClearSrmLoginTime")
    @Transactional("thirdTransactionManager")
    public String setClearSrmLoginTime(@RequestBody Map<String, Object> request) {
        try {
            boolean enabled = Boolean.parseBoolean(getString(request, "enabled"));
            String time = getString(request, "time");
            if (isBlank(time)) {
                return "失败";
            }
            SrmClearConfig existing = srmClearConfigMapper.selectConfig();
            if (existing == null) {
                srmClearConfigMapper.insertConfig(enabled, time.trim());
            } else {
                srmClearConfigMapper.updateConfig(enabled, time.trim());
            }
            return "成功";
        } catch (Exception e) {
            e.printStackTrace();
            return "失败";
        }
    }

    /**
     * 查询当前自动清除配置（前端初始化时调用）。
     * 返回：{ enabled(布尔), clearTime(字符串), success(布尔) }
     */
    @PostMapping("/getClearSrmLoginConfig")
    public JSONObject getClearSrmLoginConfig() {
        JSONObject result = new JSONObject();
        try {
            SrmClearConfig cfg = srmClearConfigMapper.selectConfig();
            result.set("enabled", cfg != null && Boolean.TRUE.equals(cfg.getEnabled()));
            result.set("clearTime", cfg != null && cfg.getClearTime() != null ? cfg.getClearTime() : "");
            result.set("success", true);
        } catch (Exception e) {
            result.set("success", false);
        }
        return result;
    }

    /**
     * 按可选条件查询工单（sfaa_t）
     * 前端 POST /queryOrder
     * 请求体 JSON 示例：
     * {
     *     "token": "xxx",
     *     "sfaaent": "60",          // 可选，账套，默认 60（始终作为条件）
     *     "sfaasite": "NBYL",       // 可选，营运据点，默认 NBYL（始终作为条件）
     *     "orderNo": "订单号",       // 可选，来源单号 sfaa022
     *     "sfaa023": "来源序号",      // 可选
     *     "sfaa068": "成本中心",      // 可选，支持逗号分隔多值 IN（如 'A18,A15,A16,A17'）
     *     "sfaadocno": "工单号",      // 可选
     *     "sfaa010": "生产料号",      // 可选
     *     "rowMax": 500             // 可选，最多 2000
     * }
     * 规则：
     *   固定条件（始终拼接）：sfaaent(默认60)、sfaasite(默认NBYL)、sfaastus='F'（只查已发放工单）
     *   其余条件为 null / 空串 / 纯空白 / 未传 时，视为不设置该条件，不拼接 where
     *   rowMax 可选，期望返回行数；最多返回 2000 条（不传/<=0 取 2000，超过 2000 截断为 2000）
     * 返回: { "master": [{ sfaadocno, sfaa010, ... }], "total": n, "truncated": true/false }
     *   truncated=true 表示结果已被截断到上限
     *   master 每项含：sfaastus(工单状态码)、sfaa050(入库合格数量)、
     *                 余量 = sfaa012(生产数量) - sfaa050（空值按 0 处理）
     */
    @PostMapping("/queryOrder")
    public JSON queryOrder(@RequestBody Map<String, Object> request) {
        // 固定条件：账套、营运据点，前端不传则用默认值
        String sfaaent = getString(request, "sfaaent");
        if (isBlank(sfaaent)) sfaaent = "60";
        String sfaasite = getString(request, "sfaasite");
        if (isBlank(sfaasite)) sfaasite = "NBYL";
        String orderNo = (String) request.get("orderNo");
        String sfaa023 = getString(request, "sfaa023");
        String sfaa068 = (String) request.get("sfaa068");
        String sfaadocno = (String) request.get("sfaadocno");
        String sfaa010 = (String) request.get("sfaa010");
        String sfaastus = getString(request, "sfaastus");
        // 期望行数：不传或非法传 0，由 Provider 兜底为上限 2000
        int rowMax = 0;
        Object rowMaxObj = request.get("rowMax");
        if (rowMaxObj != null) {
            try {
                rowMax = Integer.parseInt(String.valueOf(rowMaxObj).trim());
            } catch (NumberFormatException ignore) {
                rowMax = 0;
            }
        }
        JSONObject result = new JSONObject();
        JSONArray master = new JSONArray();

        // 参数统一用 Map 传入 Mapper
        Map<String, Object> params = new HashMap<>();
        params.put("sfaaent", sfaaent);
        params.put("sfaasite", sfaasite);
        params.put("orderNo", orderNo);
        params.put("sfaa023", sfaa023);
        params.put("sfaa068", sfaa068);
        params.put("sfaadocno", sfaadocno);
        params.put("sfaa010", sfaa010);
        putIfNotBlank(params, request, "sfaadocdt_start");
        putIfNotBlank(params, request, "sfaadocdt_end");
        putIfNotBlank(params, request, "sfaa019_start");
        putIfNotBlank(params, request, "sfaa019_end");
        putIfNotBlank(params, request, "sfaa020_start");
        putIfNotBlank(params, request, "sfaa020_end");
        params.put("sfaastus", sfaastus);
        params.put("rowMax", rowMax);

        try {
            List<sfaa> sfaaList = sfaaMapper.listByOrderNo(params);
            for (sfaa s : sfaaList) {
                JSONObject item = new JSONObject();
                item.set("sfaadocno", s.getSfaadocno());
                item.set("sfaastus", s.getSfaastus());
                item.set("sfaa010", s.getSfaa010());
                item.set("sfaa012", s.getSfaa012());
                item.set("sfaa019", s.getSfaa019());
                item.set("sfaa020", s.getSfaa020());
                item.set("sfaa021", s.getSfaa021());
                item.set("sfaa022", s.getSfaa022());
                item.set("sfaa023", s.getSfaa023());
                item.set("sfaa068", s.getSfaa068());
                item.set("sfaa050", s.getSfaa050());
                // 余量 = 生产数量(sfaa012) - 入库合格数量(sfaa050)，空值按 0 处理
                BigDecimal produceQty = toBigDecimal(s.getSfaa012());
                BigDecimal qualifiedQty = toBigDecimal(s.getSfaa050());
                item.set("余量", produceQty.subtract(qualifiedQty));
                item.set("ooefl003", s.getOoefl003());
                item.set("UPPH", s.getUpph());   // UPPH = 3600 / imae051（标准工时），imae051 为 0 或 NULL 时为 0
                // 关联返回：客户简称(pmaal004) / 业务员(ooag011) / 出货日期(xmdc012)
                // 键名与 /querySfahuc 保持一致，前端左表 > 移到右表时直接带入对应列
                item.set("客户简称", s.getPmaal004());
                item.set("业务员", s.getOoag011());
                item.set("出货日期", s.getXmdc012());
                master.add(item);
            }
            result.set("success", true);
        } catch (Exception e) {
            // 把 SQL 异常暴露出来，避免前端只看到空数据却不知道原因
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }

        // 硬上限
        final int MAX_ROWS = 2000;
        int effectiveMax = rowMax <= 0 ? MAX_ROWS : Math.min(rowMax, MAX_ROWS);
        result.set("total", master.size());
        result.set("limit", effectiveMax);
        result.set("truncated", master.size() >= effectiveMax);
        result.set("master", master);
        return result;
    }

    /**
     * 订单未交货查询清单（用于前端下拉框绑定）
     * 基于 xmdd_t / xmdc_t / xmda_t，返回未交货订单明细行
     * 限制：仅返回开单日期(xmdadocdt)最近 6 个月的记录
     * 返回：{ success, list: [{ docno, seq, item, undeliveredQty, customer, docDate }], total }
     */
    @PostMapping("/queryUndeliveredOrders")
    public JSONObject queryUndeliveredOrders(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            java.util.Map<String, Object> p = new java.util.HashMap<>();
            List<Map<String, Object>> rows = orderMapper.queryUndeliveredOrders(p);

            JSONArray list = new JSONArray();
            for (Map<String, Object> row : rows) {
                JSONObject opt = new JSONObject();
                opt.set("docno", stringValueIgnoreCase(row, "docno"));
                opt.set("seq", stringValueIgnoreCase(row, "seq"));
                opt.set("item", stringValueIgnoreCase(row, "item"));
                opt.set("undeliveredQty", getValueIgnoreCase(row, "undeliveredQty"));
                opt.set("customer", stringValueIgnoreCase(row, "customer"));
                opt.set("docDate", stringValueIgnoreCase(row, "docDate"));
                // 下拉框展示用
                opt.set("value", stringValueIgnoreCase(row, "docno"));
                String label = stringValueIgnoreCase(row, "docno");
                String cust = stringValueIgnoreCase(row, "customer");
                if (!isBlank(cust)) {
                    label = label + " - " + cust;
                }
                opt.set("label", label);
                list.add(opt);
            }

            result.set("success", true);
            result.set("list", list);
            result.set("total", list.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("error", e.getMessage());
        }
        return result;
    }

    /**
     * 保存/更新 sfahuc_t 数据
     * 前端 POST /saveSfahuc
     * 请求体 JSON 示例：
     * {
     *     "token": "xxx",
     *     "list": [
     *         {
     *             "sfahucent": "60",        // 可选，默认 60
     *             "sfahucsite": "NBYL",     // 可选，默认 NBYL
     *             "sfahuc001": "工单号",      // 必填，判重关键字（表主键）
     *             "sfahuc002": "品号",        // 必填，判重关键字（表主键）
     *             "sfahucdocno": "单号",     // 可选
     *             "sfahucseq": "1",        // 可选
     *             "sfahuc003": "数量", "sfahuc004": "订单号",
     *             "sfahuc005": "订单序号", "sfahuc006": "2026-09-02", "sfahuc007": "2026-09-20",
     *             "sfahuc008": "成本中心", "sfahuc009": "已入库数量",
     *             "sfahuc010": "产线", "sfahuc011": "订单需求数量（数值）",
     *             "sfahucstus": "状态码",       // 可选，按行传入，写入 sfahucstus
     *             "userid": "用户账号或ID"      // 可选，操作人，优先按行，否则顶层传入
     *         }
     *     ]
     * }
     * 判重条件（= 表主键，4 字段）：sfahucent(默认60) + sfahucsite(默认NBYL)
     *                              + sfahuc001(工单号) + sfahuc002(品号)
     *   四者相同 → 更新该行（where 用主键四列，set 不改主键字段，可改 docno/seq/其它列）
     *   不存在 → 插入新行
     *   插入新行：sfahuccrtdt=sysdate（数据库系统时间）、sfahuccrtid=userid；更新已有行：sfahucmoddt=sysdate、sfahucmodid=userid
     *   （创建人/创建时间仅在插入时写入，更新时不改动）；userid 为空则对应人员列写入 NULL
     *
     *   一个工单号(sfahuc001) 可对应多个品号(sfahuc002)，每个品号组合都是独立行
     *   注意：update 的 set 中【不修改】主键四列（sfahucent/site/001/002），否则会把多行撞成同一主键 ORA-00001
     * 返回: { "success": true, "insertCount": x, "updateCount": y, "skipCount": z,
     *         "verifiedCount": v, "sfaaUpdateCount": u }
     *   保存成功(insert+update>0)后，会按 工单号 将 sfahuc_t 的 订单号/订单序号/预计开工/预计完工
     *   同步回写 sfaa_t（匹配 sfaaent=sfahucent and sfaasite=sfahucsite and sfaadocno=sfahuc001），
     *   仅当源值非空且与目标列不同才更新；sfaaUpdateCount 为回写影响行数，异常写入 sfaaSyncMsg
     */
    @PostMapping("/saveSfahuc")
    @Transactional("secondTransactionManager")
    public JSON saveSfahuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        int insertCount = 0;
        int updateCount = 0;
        int skipCount = 0;
        List<sfahuc> savedRecords = new ArrayList<>();
        // 当前正在处理的行描述/行号，用于错误场景把失败定位到具体行（前端标黄并定位光标）
        String curRowDesc = "";
        String curRowNo = "";

        // ===== 性能打点（2026-11-20，用户口径：先打点实测再优化，不凭假设改代码）=====
        // 按「阶段耗时 + 关键查询调用次数/耗时」埋点，结果随响应 timing 返回并打印到后端日志。
        // 命名用 __ 前缀避免与业务变量冲突；System.nanoTime() 测耗时，毫秒取整。
        long __t0 = System.currentTimeMillis();
        long __mark = __t0;
        Map<String, Object> __timing = new LinkedHashMap<>();
        int[] __cntFind = {0};   long[] __msFind = {0};      // findByEntSiteDocno（扣减取旧值 / 主循环判重 / 落库自校验 三处合计）
        int[] __cntSumItem = {0}; long[] __msSumItem = {0};  // sumScheduleQtyByOrderItem（超量扣减分组合计）
        int[] __cntWrite = {0};  long[] __msWrite = {0};     // insert + updateByPk
        int[] __cntSfaa = {0};   long[] __msSfaa = {0};      // syncSfaaFromSfahuc（回写工单主表）
        int[] __cntSumSeq = {0}; long[] __msSumSeq = {0};    // sumScheduleQtyByOrderSeq + upsertSfagucSupply
        try {
            List<Map<String, Object>> list = (List<Map<String, Object>>) request.get("list");
            // 操作人（前端传入，优先取每条 item 的 userid，否则取请求级顶层 userid）
            String reqUserId = getString(request, "userid");
            // 单号生成（用户 2026-11-20 口径）：insert sfahuc_t 时 sfahucdocno = 系统日期(yyyyMMdd)_当前账号所在部门编号；
            //   部门编号由前端从登录信息 deptInfo.deptNo 传入（如 A30）；只在新增行写入，更新行保留原单号。
            //   部门编号为空时仍生成「日期_」前缀单号，避免整列留空；日期用后端系统日期，不信任客户端时间。
            String reqDeptNo = getString(request, "deptNo");
            String autoDocNo = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd")) + "_" + (reqDeptNo == null ? "" : reqDeptNo.trim());

            // 预校验：NUMBER 型列必须是合法数字或空，否则直接给出明确提示（避免 Oracle ORA-01722 难以定位）
            if (list != null) {
                // 覆盖 sfahuc_t 全部 NUMBER 型列：含排程数量 sfahuc016 及人数/工时/UPPH(012~014)
                String[] numericFields = {"sfahucseq", "sfahuc003", "sfahuc005", "sfahuc009", "sfahuc011",
                                          "sfahuc012", "sfahuc013", "sfahuc014", "sfahuc016"};
                for (int i = 0; i < list.size(); i++) {
                    Map<String, Object> item = list.get(i);
                    String rowDesc = saveRowDesc(item, i);
                    for (String f : numericFields) {
                        String v = getString(item, f);
                        if (!isBlank(v) && !isNumeric(v)) {
                            result.set("success", false);
                            result.set("rowNo", getString(item, "_rowNo"));
                            result.set("message", "[" + rowDesc + "] 字段 " + f + " 是数值列，收到非法数字值 [" + v
                                    + "]。请传数字或留空，不能传文本。");
                            return result;
                        }
                    }
                }
            }

            long __t1 = System.currentTimeMillis(); __timing.put("①预校验ms", __t1 - __mark); __mark = __t1;

            // ===== 批量预取（2026-11-27 保存提速）=====
            // 原来每行要查 3 次 findByEntSiteDocno（扣减取旧值、判重、落库自校验）→ 3N 次；
            // 每个分组再查 2 次 sumScheduleQtyByOrderItem（超量校验、回写 sfaguc）→ 2G 次。
            // 现在：旧记录与分组合计各一次批量预取（写入前状态），主循环/自校验直接复用。
            Map<String, sfahuc> __oldByKey = new HashMap<>();           // c|s|工单号|品号 -> 库中旧行
            Map<String, BigDecimal> __sumByGroup = new HashMap<>();     // c|s|订单号|序号|品号 -> 写入前 SUM(sfahuc016)
            Set<String> __pkKeys = new LinkedHashSet<>();               // 去重后的主键键
            if (list != null && !list.isEmpty()) {
                Map<String, List<Map<String, String>>> __keyByEntSite = new LinkedHashMap<>();
                Map<String, Map<String, String>> __groupParams = new LinkedHashMap<>();
                for (Map<String, Object> item : list) {
                    String c = getString(item, "sfahucent"); if (isBlank(c)) c = "60";
                    String s = getString(item, "sfahucsite"); if (isBlank(s)) s = "NBYL";
                    String a = getString(item, "sfahuc001");
                    String b = getString(item, "sfahuc002");
                    if (!isBlank(a) && !isBlank(b) && __pkKeys.add(c + "|" + s + "|" + a + "|" + b)) {
                        Map<String, String> km = new HashMap<>();
                        km.put("a", a); km.put("b", b);
                        __keyByEntSite.computeIfAbsent(c + "|" + s, x -> new ArrayList<>()).add(km);
                    }
                    String d = getString(item, "sfahuc004");
                    if (!isBlank(d) && !isBlank(b)) {
                        String sq = normNumSeq(getString(item, "sfahuc005"));
                        String gk = c + "|" + s + "|" + d + "|" + sq + "|" + b;
                        Map<String, String> gp = new HashMap<>();
                        gp.put("d", d); gp.put("sq", sq); gp.put("b", b);
                        __groupParams.putIfAbsent(gk, gp);
                    }
                }
                // 旧记录批量预取：按 账套|据点 分组，每 200 个一批
                for (Map.Entry<String, List<Map<String, String>>> e : __keyByEntSite.entrySet()) {
                    String[] cs = e.getKey().split("\\|", -1);
                    List<Map<String, String>> ks = e.getValue();
                    for (int i = 0; i < ks.size(); i += 200) {
                        List<Map<String, String>> chunk = ks.subList(i, Math.min(i + 200, ks.size()));
                        long __qb = System.nanoTime();
                        List<sfahuc> olds = sfahucMapper.findByEntSiteDocnoBatch(cs[0], cs[1], chunk);
                        __cntFind[0]++; __msFind[0] += (System.nanoTime() - __qb) / 1000000;
                        if (olds != null) {
                            for (sfahuc o : olds) {
                                __oldByKey.put(cs[0] + "|" + cs[1] + "|" + trimOrEmpty(o.getSfahuc001()) + "|" + trimOrEmpty(o.getSfahuc002()), o);
                            }
                        }
                    }
                }
                // 分组合计批量预取（超量校验用）：按 账套|据点 分组，每 200 个一批
                Map<String, List<Map<String, String>>> __sumByEntSite = new LinkedHashMap<>();
                for (Map.Entry<String, Map<String, String>> ge : __groupParams.entrySet()) {
                    String[] gparts = ge.getKey().split("\\|", -1);
                    Map<String, String> gp = new HashMap<>(ge.getValue());
                    gp.put("c", gparts[0]);
                    gp.put("s", gparts[1]);
                    __sumByEntSite.computeIfAbsent(gparts[0] + "|" + gparts[1], x -> new ArrayList<>()).add(gp);
                }
                for (Map.Entry<String, List<Map<String, String>>> e : __sumByEntSite.entrySet()) {
                    String[] cs = e.getKey().split("\\|", -1);
                    List<Map<String, String>> ks = e.getValue();
                    for (int i = 0; i < ks.size(); i += 200) {
                        List<Map<String, String>> chunk = ks.subList(i, Math.min(i + 200, ks.size()));
                        long __qs = System.nanoTime();
                        List<Map<String, Object>> rows = sfahucMapper.sumScheduleQtyByOrderItemBatch(cs[0], cs[1], chunk);
                        __cntSumItem[0]++; __msSumItem[0] += (System.nanoTime() - __qs) / 1000000;
                        if (rows != null) {
                            for (Map<String, Object> r2 : rows) {
                                String rd = stringValueIgnoreCase(r2, "sfahuc004");
                                String rsq = normNumSeq(stringValueIgnoreCase(r2, "sfahuc005"));
                                String rb = stringValueIgnoreCase(r2, "sfahuc002");
                                __sumByGroup.put(cs[0] + "|" + cs[1] + "|" + rd + "|" + rsq + "|" + rb,
                                        toBigDecimal(getValueIgnoreCase(r2, "QTY")));
                            }
                        }
                    }
                }
            }

            // 排程数量超订单需求：不再直接报错，而是把超出量从本次提交行的 sfahuc016 中自动扣除。
            // 分组键：账套+据点+订单号(sfahuc004)+订单序号(sfahuc005)+品号(sfahuc002)。
            // 扣减优先级（用户 2026-11-20 口径）：同一分组有多行时，先扣排程数量小的行；
            //   该行扣到 0 仍不够（排程数量 < 待扣差异）才继续扣下一行（数量大的）。
            // 只调整本次提交的行；DB 中未参与本次提交的存量若已超需求，则无法扣减，仍然报错。
            // 单次请求内同组需把本次新排程量整体纳入、并扣掉将被覆盖的旧值，避免重复计数。
            if (list != null) {
                Map<String, BigDecimal> reqGroupNewSum = new LinkedHashMap<>(); // 分组键 -> 本次请求新排程量合计
                Map<String, String> pkToGroup = new LinkedHashMap<>();           // 主键键 -> 分组键
                Map<String, BigDecimal> pkOldQty = new LinkedHashMap<>();         // 主键键 -> 库里旧排程量(将被覆盖)

                for (Map<String, Object> item : list) {
                    String c = getString(item, "sfahucent"); if (isBlank(c)) c = "60";
                    String s = getString(item, "sfahucsite"); if (isBlank(s)) s = "NBYL";
                    String a = getString(item, "sfahuc001");   // 工单号
                    String b = getString(item, "sfahuc002");   // 品号
                    String d = getString(item, "sfahuc004");   // 订单号
                    String sq = normNumSeq(getString(item, "sfahuc005"));  // 订单序号（统一数值格式，保证分组键一致）
                    if (isBlank(a) || isBlank(b)) continue;
                    String groupKey = c + "|" + s + "|" + d + "|" + sq + "|" + b;
                    String pkKey = c + "|" + s + "|" + trimOrEmpty(a) + "|" + trimOrEmpty(b);
                    BigDecimal q = toBigDecimal(getString(item, "sfahuc016"));
                    reqGroupNewSum.merge(groupKey, q, BigDecimal::add);
                    pkToGroup.put(pkKey, groupKey);
                    // 旧值直接取批量预取结果（原来每行一次单查）
                    sfahuc __oldRec = __oldByKey.get(pkKey);
                    BigDecimal oldQ = __oldRec != null ? toBigDecimal(__oldRec.getSfahuc016()) : BigDecimal.ZERO;
                    pkOldQty.put(pkKey, oldQ);
                }

                Set<String> handledGroups = new HashSet<>();   // 同一分组只处理一次（扣减后不再重复判定）
                List<String> deductNotes = new ArrayList<>();  // 供响应提示用户已自动扣减多少
                for (int i = 0; i < list.size(); i++) {
                    Map<String, Object> item = list.get(i);
                    String c = getString(item, "sfahucent"); if (isBlank(c)) c = "60";
                    String s = getString(item, "sfahucsite"); if (isBlank(s)) s = "NBYL";
                    String a = getString(item, "sfahuc001");   // 工单号
                    String b = getString(item, "sfahuc002");   // 品号
                    String d = getString(item, "sfahuc004");   // 订单号
                    String sq = normNumSeq(getString(item, "sfahuc005"));  // 订单序号（统一数值格式，与批量聚合的分组键一致）
                    String orderReq = getString(item, "sfahuc011"); // 订单需求数量
                    if (isBlank(a) || isBlank(b) || isBlank(d) || isBlank(sq) || isBlank(orderReq)) continue;
                    String groupKey = c + "|" + s + "|" + d + "|" + sq + "|" + b;
                    if (!handledGroups.add(groupKey)) continue;
                    // 该分组内、本次请求涉及主键的旧排程量合计（需从 DB 合计中扣除，避免重复计算）
                    BigDecimal oldReqTotal = BigDecimal.ZERO;
                    for (Map.Entry<String, String> e : pkToGroup.entrySet()) {
                        if (groupKey.equals(e.getValue())) {
                            oldReqTotal = oldReqTotal.add(pkOldQty.getOrDefault(e.getKey(), BigDecimal.ZERO));
                        }
                    }
                    // 分组合计直接取写入前的批量聚合结果（原来每组一次单查）
                    BigDecimal dbSum = __sumByGroup.getOrDefault(groupKey, BigDecimal.ZERO);
                    BigDecimal reqNew = reqGroupNewSum.getOrDefault(groupKey, BigDecimal.ZERO);
                    BigDecimal finalTotal = dbSum.subtract(oldReqTotal).add(reqNew);
                    BigDecimal orderReqQty = toBigDecimal(orderReq);
                    BigDecimal exceed = finalTotal.subtract(orderReqQty);
                    if (exceed.compareTo(BigDecimal.ZERO) <= 0) continue;

                    // 扣减队列：本次提交中属于该分组的所有行，按排程数量升序（小的先扣）
                    List<Map<String, Object>> groupItems = new ArrayList<>();
                    for (Map<String, Object> gi : list) {
                        String gc = getString(gi, "sfahucent"); if (isBlank(gc)) gc = "60";
                        String gs = getString(gi, "sfahucsite"); if (isBlank(gs)) gs = "NBYL";
                        String ga = getString(gi, "sfahuc001");
                        String gb = getString(gi, "sfahuc002");
                        if (isBlank(ga) || isBlank(gb)) continue;
                        String gKey = gc + "|" + gs + "|" + getString(gi, "sfahuc004") + "|"
                                + normNumSeq(getString(gi, "sfahuc005")) + "|" + gb;
                        if (groupKey.equals(gKey)) groupItems.add(gi);
                    }
                    groupItems.sort((x, y) -> toBigDecimal(getString(x, "sfahuc016"))
                            .compareTo(toBigDecimal(getString(y, "sfahuc016"))));

                    BigDecimal remain = exceed; // 还需扣减的数量
                    for (Map<String, Object> gi : groupItems) {
                        if (remain.compareTo(BigDecimal.ZERO) <= 0) break;
                        BigDecimal q = toBigDecimal(getString(gi, "sfahuc016"));
                        if (q.compareTo(BigDecimal.ZERO) <= 0) continue;
                        BigDecimal cut = remain.min(q);
                        gi.put("sfahuc016", q.subtract(cut).toPlainString()); // 直接改本次提交值，后续 insert/update 用调整后的值
                        remain = remain.subtract(cut);
                    }
                    if (remain.compareTo(BigDecimal.ZERO) > 0) {
                        // DB 中未参与本次提交的存量已经超出需求，改本次提交行无法扣完，仍按错误处理
                        result.set("success", false);
                        result.set("rowNo", getString(item, "_rowNo"));
                        result.set("message", "[" + saveRowDesc(item, i) + "] 订单号[" + d + "]序号[" + sq + "]品号[" + b
                                + "] 累计排程数量超出订单需求 " + exceed.toPlainString() + " 个，本次提交行不足以扣减，仍差 "
                                + remain.toPlainString() + " 个（其余为库中未参与本次提交的排程），请调整后再保存。");
                        return result;
                    }
                    deductNotes.add("订单[" + d + "]序号[" + sq + "]品号[" + b + "] 超出 " + exceed.toPlainString()
                            + " 个，已自动从排程数量（小量行优先）扣除");
                }
                if (!deductNotes.isEmpty()) {
                    result.set("deductMessage", String.join("；", deductNotes));
                }
            }
            long __t2 = System.currentTimeMillis(); __timing.put("②超量扣减ms", __t2 - __mark); __mark = __t2;

            if (list != null) {
                Set<String> __pkWritten = new HashSet<>();   // 本次请求内已 insert 的主键（重复项走 update）
                for (int i = 0; i < list.size(); i++) {
                    Map<String, Object> item = list.get(i);
                    curRowDesc = saveRowDesc(item, i);
                    curRowNo = getString(item, "_rowNo");
                    // 判重关键字（= 表主键）：账套、据点取默认值；工单号、品号必填
                    String sfahucent = getString(item, "sfahucent");
                    if (isBlank(sfahucent)) sfahucent = "60";
                    String sfahucsite = getString(item, "sfahucsite");
                    if (isBlank(sfahucsite)) sfahucsite = "NBYL";
                    String sfahuc001 = getString(item, "sfahuc001");
                    String sfahuc002 = getString(item, "sfahuc002");

                    // 工单号、品号为表主键，必填
                    if (isBlank(sfahuc001) || isBlank(sfahuc002)) {
                        System.out.println("[saveSfahuc] 跳过本条：sfahuc001/sfahuc002 为空（主键必填）");
                        skipCount++;
                        continue;
                    }

                    sfahuc record = new sfahuc();
                    record.setSfahucent(sfahucent);
                    record.setSfahucsite(sfahucsite);
                    record.setSfahuc001(sfahuc001);
                    record.setSfahuc002(sfahuc002);
                    record.setSfahucdocno(getString(item, "sfahucdocno"));
                    record.setSfahucseq(getString(item, "sfahucseq"));
                    record.setSfahuc003(getString(item, "sfahuc003"));
                    record.setSfahuc004(getString(item, "sfahuc004"));
                    record.setSfahuc005(getString(item, "sfahuc005"));
                    record.setSfahuc006(getString(item, "sfahuc006"));
                    record.setSfahuc007(getString(item, "sfahuc007"));
                    record.setSfahuc008(getString(item, "sfahuc008"));
                    record.setSfahuc009(getString(item, "sfahuc009"));
                    record.setSfahuc010(getString(item, "sfahuc010"));   // 产线（字符）
                    record.setSfahuc011(getString(item, "sfahuc011"));   // 订单需求数量（NUMBER）
                    // 人数、工作时长、UPPH值
                    record.setSfahuc012(getString(item, "sfahuc012"));   // 人数
                    record.setSfahuc013(getString(item, "sfahuc013"));   // 工作时长
                    record.setSfahuc014(getString(item, "sfahuc014"));   // UPPH值
                    record.setSfahuc016(getString(item, "sfahuc016"));   // 排程数量（前端传入）
                    record.setSfahuc022(getString(item, "sfahuc022"));   // 需求日期（YYYY-MM-DD，直接上阶工单开工日期）
                    record.setSfahuc023(getString(item, "sfahuc023"));   // 是否计划排程自动匹配（Y/N），自动适配的库存/工单行传 'Y'
                    // 上级工单号（2026-12-04 口径：直接上阶的完整工单号串，多张空格分隔）。
                    // 原来只取第一张并截 20 字符是为兼容 VARCHAR2(20)；字段已提交 DBA 扩容到 200，
                    // 这里仅归一空白并按 200 兜底截断，不再丢掉后续工单号（未扩容前保存会 ORA-12899）。
                    String wo025 = getString(item, "sfahuc025");
                    if (wo025 != null && !wo025.trim().isEmpty()) {
                        wo025 = wo025.trim().replaceAll("\\s+", " ");
                        if (wo025.length() > 200) wo025 = wo025.substring(0, 200);
                    }
                    record.setSfahuc025(wo025);
                    record.setSfahuc029(getString(item, "sfahuc029"));   // 上阶品号（2026-12-09 新增列，与上级工单号一起计算）
                    record.setSfahuc026(getString(item, "sfahuc026"));   // BOM层级（2026-11-26，加入右表时从左侧 level 带入）
                    // 2026-12-01 计划日期（YYYY-MM-DD）：前端取自主计划档 sfaguc013，落库 sfahuc_t.sfahuc027
                    record.setSfahuc027(getString(item, "sfahuc027"));
                    record.setSfahuc028(getString(item, "sfahuc028"));   // 需求数量（逐阶展开算出的可排数量，2026-12-04 新增列）
                    // 状态码（前端每条传入）：新增默认 'N'，更新时未传则保持原值（在分支内分别处理）
                    // 日产量 = 人数 * 工作时长 * UPPH：三项都有值才重算写入；
                    // 任一项缺失时置 null，配合 updateByPk 的「有值才更新」不覆盖库里原有日产量
                    if (!isBlank(record.getSfahuc012()) && !isBlank(record.getSfahuc013()) && !isBlank(record.getSfahuc014())) {
                        BigDecimal d12 = toBigDecimal(record.getSfahuc012());
                        BigDecimal d13 = toBigDecimal(record.getSfahuc013());
                        BigDecimal d14 = toBigDecimal(record.getSfahuc014());
                        record.setSfahuc015(d12.multiply(d13).multiply(d14).toPlainString());
                    } else {
                        record.setSfahuc015(null);
                    }
                    String sfahucstusVal = getString(item, "sfahucstus");
                    // 操作人：优先 item.userid，否则请求级 userid；insert 写入 crtid，update 写入 modid
                    String uid = getString(item, "userid");
                    if (isBlank(uid)) uid = reqUserId;
                    record.setSfahuccrtid(uid);
                    record.setSfahucmodid(uid);

                    // 按新主键判重：账套+据点+工单号+品号（复用批量预取结果，同请求内已写入的也按更新处理）
                    String __pk = sfahucent + "|" + sfahucsite + "|" + trimOrEmpty(sfahuc001) + "|" + trimOrEmpty(sfahuc002);
                    boolean __exists = __oldByKey.containsKey(__pk) || __pkWritten.contains(__pk);

                    long __w = System.nanoTime();
                    if (!__exists) {
                        // 新增：默认未审核 'N'，除非前端明确传值（如 'Y'）
                        record.setSfahucstus(isBlank(sfahucstusVal) ? "N" : sfahucstusVal);
                        // 用户 2026-11-20 口径：insert 时单号写「yyyyMMdd_部门编号」，覆盖前端传入值（新增行原本为空）
                        record.setSfahucdocno(autoDocNo);
                        sfahucMapper.insert(record);
                        __pkWritten.add(__pk);
                        insertCount++;
                    } else {
                        // 更新时 where 主键四列，set 不改主键字段，可改 docno/seq/其它列
                        // 前端未传 sfahucstus 则保持原行审核状态不变（record 置 null，updateByPk 不更新该列）
                        record.setSfahucstus(isBlank(sfahucstusVal) ? null : sfahucstusVal);
                        sfahucMapper.updateByPk(record);
                        updateCount++;
                    }
                    __cntWrite[0]++; __msWrite[0] += (System.nanoTime() - __w) / 1000000;
                    // 记录已保存（insert/update）的 sfahuc，供后续同步回写 sfaa_t
                    savedRecords.add(record);
                }
            }
            long __t3 = System.currentTimeMillis(); __timing.put("③主循环insertUpdate ms", __t3 - __mark); __mark = __t3;

            // 保存成功后，将 sfahuc_t 的 订单号/订单序号/预计开工/预计完工 按工单号同步回写 sfaa_t
            // 匹配条件：sfaaent=sfahucent and sfaasite=sfahucsite and sfaadocno=sfahuc001（工单号务必对应）
            int sfaaUpdateCount = 0;
            StringBuilder sfaaSyncMsg = new StringBuilder();
            if ((insertCount + updateCount) > 0 && !savedRecords.isEmpty()) {
                // 2026-12-08：先查 sfahuc_t，同一工单排多次时取最早开工/最晚完工回写 sfaa_t
                Map<String, Map<String, Object>> __woRange = new HashMap<>();
                try {
                    List<String> __wos = new ArrayList<>();
                    for (sfahuc r : savedRecords) {
                        String wo = r.getSfahuc001();
                        if (!isBlank(wo) && !__wos.contains(wo.trim())) __wos.add(wo.trim());
                    }
                    if (!__wos.isEmpty()) {
                        String __ent = savedRecords.get(0).getSfahucent();
                        String __site = savedRecords.get(0).getSfahucsite();
                        List<Map<String, Object>> __ranges = sfahucMapper.minMaxDatesByWorkOrders(__ent, __site, __wos);
                        if (__ranges != null) {
                            for (Map<String, Object> g : __ranges) {
                                String wo = stringValueIgnoreCase(g, "wo");
                                if (!isBlank(wo)) __woRange.put(wo.trim(), g);
                            }
                        }
                    }
                } catch (Exception ex) {
                    // 汇总查询失败时回退原单行回写口径，不影响保存结果
                }
                // 同一工单只回写一次（取该工单最早开工/最晚完工；来源单号/序号取第一条）
                Map<String, Map<String, Object>> __sfaaParams = new LinkedHashMap<>();
                for (sfahuc r : savedRecords) {
                    String o = r.getSfahuc004();   // 订单号
                    String s = r.getSfahuc005();   // 订单序号
                    String sd = r.getSfahuc006();  // 预计开工日期
                    String ed = r.getSfahuc007();  // 预计完工日期
                    // 四个同步字段都为空则无需更新
                    if (isBlank(o) && isBlank(s) && isBlank(sd) && isBlank(ed)) {
                        continue;
                    }
                    String wo = r.getSfahuc001();
                    Map<String, Object> range = __woRange.get(isBlank(wo) ? "" : wo.trim());
                    if (range != null) {
                        String minS = stringValueIgnoreCase(range, "minStart");
                        String maxE = stringValueIgnoreCase(range, "maxEnd");
                        if (!isBlank(minS)) sd = minS;
                        if (!isBlank(maxE)) ed = maxE;
                    }
                    Map<String, Object> sp = new HashMap<>();
                    sp.put("ent", r.getSfahucent());
                    sp.put("site", r.getSfahucsite());
                    sp.put("docno", wo);
                    sp.put("o", o);
                    sp.put("s", s);
                    sp.put("sd", sd);
                    sp.put("ed", ed);
                    __sfaaParams.putIfAbsent(wo, sp);
                }
                for (Map<String, Object> sp : __sfaaParams.values()) {
                    try {
                        long __q4 = System.nanoTime();
                        int n = sfaaMapper.syncSfaaFromSfahuc(sp);
                        __cntSfaa[0]++; __msSfaa[0] += (System.nanoTime() - __q4) / 1000000;
                        sfaaUpdateCount += n;
                    } catch (Exception ex) {
                        sfaaSyncMsg.append("工单号[").append(sp.get("docno"))
                                .append("]同步sfaa失败:").append(ex.getMessage()).append("; ");
                    }
                }
            }
            long __t4 = System.currentTimeMillis(); __timing.put("④回写sfaa_t ms", __t4 - __mark); __mark = __t4;

            // 保存成功后：按 订单号+订单序号+品号 汇总 sfahuc_t 排程数量 SUM(sfahuc016)，回写 sfaguc_t.sfaguc004（供给总数）。
            // 2026-11-25 主键扩品号：原来只按订单+序号会把同序号下多个品号的供给合并写在一行，
            // 现在按 5 列（账套/据点/订单号/序号/品号）定位主计划行；失败仅记录消息，不影响 sfahuc 保存结果。
            StringBuilder sfagucMsg = new StringBuilder();
            Map<String, String[]> sfagucKeys = new LinkedHashMap<>();
            for (sfahuc r : savedRecords) {
                String o = r.getSfahuc004();          // 订单号
                String sq = r.getSfahuc005();         // 订单序号
                String it = r.getSfahuc002();         // 品号（主键第 5 列）
                if (isBlank(o)) continue;
                String k = r.getSfahucent() + "|" + r.getSfahucsite() + "|" + o + "|" + sq + "|" + it;
                sfagucKeys.putIfAbsent(k, new String[]{r.getSfahucent(), r.getSfahucsite(), o, sq, it});
            }
            // 写入后按分组重新聚合供给总数：一次批量查询（原来每分组一次查询）
            Map<String, BigDecimal> __supplyByGroup = new HashMap<>();
            if (!sfagucKeys.isEmpty()) {
                Map<String, List<Map<String, String>>> __supplyByEntSite = new LinkedHashMap<>();
                for (String[] p : sfagucKeys.values()) {
                    String gparts = p[0] + "|" + p[1];
                    Map<String, String> gp = new HashMap<>();
                    gp.put("d", p[2]); gp.put("sq", normNumSeq(p[3])); gp.put("b", p[4]);
                    __supplyByEntSite.computeIfAbsent(gparts, x -> new ArrayList<>()).add(gp);
                }
                for (Map.Entry<String, List<Map<String, String>>> e : __supplyByEntSite.entrySet()) {
                    String[] cs = e.getKey().split("\\|", -1);
                    List<Map<String, String>> ks = e.getValue();
                    for (int i = 0; i < ks.size(); i += 200) {
                        List<Map<String, String>> chunk = ks.subList(i, Math.min(i + 200, ks.size()));
                        long __qb = System.nanoTime();
                        List<Map<String, Object>> rows = sfahucMapper.sumScheduleQtyByOrderItemBatch(cs[0], cs[1], chunk);
                        __cntSumItem[0]++; __msSumItem[0] += (System.nanoTime() - __qb) / 1000000;
                        if (rows != null) {
                            for (Map<String, Object> r2 : rows) {
                                String rd = stringValueIgnoreCase(r2, "sfahuc004");
                                String rsq = normNumSeq(stringValueIgnoreCase(r2, "sfahuc005"));
                                String rb = stringValueIgnoreCase(r2, "sfahuc002");
                                __supplyByGroup.put(cs[0] + "|" + cs[1] + "|" + rd + "|" + rsq + "|" + rb,
                                        toBigDecimal(getValueIgnoreCase(r2, "QTY")));
                            }
                        }
                    }
                }
            }
            for (String[] p : sfagucKeys.values()) {
                try {
                    long __q5 = System.nanoTime();
                    String gk = p[0] + "|" + p[1] + "|" + p[2] + "|" + normNumSeq(p[3]) + "|" + p[4];
                    BigDecimal supplyTotal = __supplyByGroup.getOrDefault(gk, BigDecimal.ZERO);
                    upsertSfagucSupply(p[0], p[1], p[2], p[3], p[4], supplyTotal);
                    __cntSumSeq[0]++; __msSumSeq[0] += (System.nanoTime() - __q5) / 1000000;
                } catch (Exception ex) {
                    sfagucMsg.append("订单号[").append(p[2]).append("]序号[").append(p[3])
                            .append("]品号[").append(p[4]).append("]回写sfaguc失败:").append(ex.getMessage()).append("; ");
                }
            }
            long __t5 = System.currentTimeMillis(); __timing.put("⑤回写sfaguc_t ms", __t5 - __mark); __mark = __t5;

            // 落库自校验：按主键回查，确认数据确实已写入（排查「显示成功但库里没有」）
            // 一次批量回查（原来每行一次单查）
            int verifiedCount = 0;
            if (list != null && !list.isEmpty()) {
                Set<String> __verifySeen = new LinkedHashSet<>();
                Map<String, List<Map<String, String>>> __verifyByEntSite = new LinkedHashMap<>();
                List<String> __verifyItemKeys = new ArrayList<>();
                for (Map<String, Object> item : list) {
                    String c = getString(item, "sfahucent");
                    if (isBlank(c)) c = "60";
                    String s = getString(item, "sfahucsite");
                    if (isBlank(s)) s = "NBYL";
                    String a = getString(item, "sfahuc001");
                    String b = getString(item, "sfahuc002");
                    if (isBlank(a) || isBlank(b)) continue;
                    String vk = c + "|" + s + "|" + trimOrEmpty(a) + "|" + trimOrEmpty(b);
                    __verifyItemKeys.add(vk);
                    if (__verifySeen.add(vk)) {
                        Map<String, String> km = new HashMap<>();
                        km.put("a", a); km.put("b", b);
                        __verifyByEntSite.computeIfAbsent(c + "|" + s, x -> new ArrayList<>()).add(km);
                    }
                }
                Set<String> __verifyFound = new HashSet<>();
                for (Map.Entry<String, List<Map<String, String>>> e : __verifyByEntSite.entrySet()) {
                    String[] cs = e.getKey().split("\\|", -1);
                    List<Map<String, String>> ks = e.getValue();
                    for (int i = 0; i < ks.size(); i += 200) {
                        List<Map<String, String>> chunk = ks.subList(i, Math.min(i + 200, ks.size()));
                        long __q6 = System.nanoTime();
                        List<sfahuc> ex = sfahucMapper.findByEntSiteDocnoBatch(cs[0], cs[1], chunk);
                        __cntFind[0]++; __msFind[0] += (System.nanoTime() - __q6) / 1000000;
                        if (ex != null) {
                            for (sfahuc o : ex) {
                                __verifyFound.add(cs[0] + "|" + cs[1] + "|" + trimOrEmpty(o.getSfahuc001()) + "|" + trimOrEmpty(o.getSfahuc002()));
                            }
                        }
                    }
                }
                for (String vk : __verifyItemKeys) {
                    if (__verifyFound.contains(vk)) verifiedCount++;
                }
            }
            long __t6 = System.currentTimeMillis(); __timing.put("⑥落库自校验ms", __t6 - __mark); __mark = __t6;

            result.set("success", true);
            result.set("insertCount", insertCount);
            result.set("updateCount", updateCount);
            result.set("skipCount", skipCount);
            result.set("verifiedCount", verifiedCount);
            result.set("sfaaUpdateCount", sfaaUpdateCount);
            if (sfaaSyncMsg.length() > 0) {
                result.set("sfaaSyncMsg", sfaaSyncMsg.toString());
            }
            if (sfagucMsg.length() > 0) {
                result.set("sfagucMsg", sfagucMsg.toString());
            }
            // 【性能打点】查询次数/耗时明细 + 总耗时，随响应返回并打印到后端日志
            __timing.put("findByEntSiteDocno", __cntFind[0] + "次/" + __msFind[0] + "ms");
            __timing.put("sumScheduleQtyByOrderItem", __cntSumItem[0] + "次/" + __msSumItem[0] + "ms");
            __timing.put("insertUpdate", __cntWrite[0] + "次/" + __msWrite[0] + "ms");
            __timing.put("syncSfaaFromSfahuc", __cntSfaa[0] + "次/" + __msSfaa[0] + "ms");
            __timing.put("sumSeq+upsertSfaguc", __cntSumSeq[0] + "次/" + __msSumSeq[0] + "ms");
            __timing.put("提交行数", list == null ? 0 : list.size());
            __timing.put("总耗时ms", System.currentTimeMillis() - __t0);
            result.set("timing", __timing);
            System.out.println("[saveSfahuc][timing] " + __timing);
        } catch (Exception e) {
            result.set("success", false);
            // 附上行号/项次，避免只返回 ORA-xxxxx 时无法知道是哪一行出错
            result.set("message", (isBlank(curRowDesc) ? "" : "[" + curRowDesc + "] ") + e.getMessage());
            result.set("rowDesc", curRowDesc);
            result.set("rowNo", curRowNo);
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            // 【性能打点】异常时也把已采集的耗时/次数带出，便于定位慢在哪一步
            __timing.put("总耗时ms", System.currentTimeMillis() - __t0);
            __timing.put("findByEntSiteDocno", __cntFind[0] + "次/" + __msFind[0] + "ms");
            __timing.put("sumScheduleQtyByOrderItem", __cntSumItem[0] + "次/" + __msSumItem[0] + "ms");
            __timing.put("insertUpdate", __cntWrite[0] + "次/" + __msWrite[0] + "ms");
            __timing.put("syncSfaaFromSfahuc", __cntSfaa[0] + "次/" + __msSfaa[0] + "ms");
            __timing.put("sumSeq+upsertSfaguc", __cntSumSeq[0] + "次/" + __msSumSeq[0] + "ms");
            result.set("timing", __timing);
            System.out.println("[saveSfahuc][timing-异常] " + __timing);
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 保存失败提示用的行定位描述：右表第N行（项次[x]，工单号[y]，品号[z]）。
     * _rowNo 由主计划排程前端提交（右表行号，1 起）；其它调用方不传则退回 list 下标 + 1。
     */
    private String saveRowDesc(Map<String, Object> item, int idx) {
        String rowNo = getString(item, "_rowNo");
        if (isBlank(rowNo)) rowNo = String.valueOf(idx + 1);
        String seq = getString(item, "sfahucseq");
        String wo = getString(item, "sfahuc001");
        String pn = getString(item, "sfahuc002");
        return "右表第" + rowNo + "行（项次[" + (isBlank(seq) ? "空" : seq)
                + "]，工单号[" + (isBlank(wo) ? "空" : wo)
                + "]，品号[" + (isBlank(pn) ? "空" : pn) + "]）";
    }

    /**
     * 车间计划排程「审核」联动：把工单状态从 已审核(Y) 更新为 已发放(F)
     * 仅当 sfaa_t.sfaastus='Y' 才更新，其余状态保持不变；逐工单处理，单工单失败不影响其它工单
     * 前端 POST /releaseSfaaOnAudit
     * 请求体 JSON 示例：
     * {
     *     "token": "xxx",
     *     "list": [ { "workOrderNo": "工单号", "ent": "60"(可选，默认60), "site": "NBYL"(可选，默认NBYL) } ]
     * }
     * 返回: { success, releasedCount, message? }  releasedCount=实际发生 Y→F 更新的工单数
     */
    @PostMapping("/releaseSfaaOnAudit")
    public JSON releaseSfaaOnAudit(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        int releasedCount = 0;
        StringBuilder errMsg = new StringBuilder();
        try {
            Object listObj = request.get("list");
            if (!(listObj instanceof List)) {
                result.set("success", false);
                result.set("message", "缺少 list 参数");
                return result;
            }
            List<?> list = (List<?>) listObj;
            for (int i = 0; i < list.size(); i++) {
                @SuppressWarnings("unchecked")
                Map<String, Object> item = (Map<String, Object>) list.get(i);
                String wo = getString(item, "workOrderNo");
                if (isBlank(wo)) continue;
                String ent = getString(item, "ent");
                if (isBlank(ent)) ent = "60";
                String site = getString(item, "site");
                if (isBlank(site)) site = "NBYL";
                Map<String, Object> p = new HashMap<>();
                p.put("ent", ent);
                p.put("site", site);
                p.put("docno", wo);
                try {
                    releasedCount += sfaaMapper.releaseSfaaIfApproved(p);
                } catch (Exception ex) {
                    errMsg.append("工单[").append(wo).append("]状态更新失败:").append(ex.getMessage()).append("; ");
                }
            }
            result.set("success", errMsg.length() == 0);
            result.set("releasedCount", releasedCount);
            if (errMsg.length() > 0) {
                result.set("message", errMsg.toString());
            }
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 删除 sfahuc_t 记录，并同步删除 sfajuc_t 中对应工单号的日计划记录
     * 前端 POST /deleteSfahuc
     * 请求体 JSON 示例：
     * {
     *     "token": "xxx",
     *     "sfahucent": "60",        // 可选，默认 60
     *     "sfahucsite": "NBYL",     // 可选，默认 NBYL
     *     "sfahuc001": "...",       // 必填，工单号
     *     "sfahuc002": "...",       // 必填
     *     "sfahuc008": "成本中心",     // 可选，有值才作为条件
     *     "sfahuc004": "订单号",       // 可选，有值才作为条件
     *     "sfahuc005": "订单序号"      // 可选，有值才作为条件
     * }
     * 删除条件：账套 + 据点 + sfahuc001 + sfahuc002 [+ 成本中心 sfahuc008] [+ 订单号 sfahuc004 + 订单序号 sfahuc005]
     * 同步删除 sfajuc_t：sfajucent=sfahucent and sfajucsite=sfahucsite and sfajuc001=sfahuc001
     *   （仅当 sfahuc_t 实际删到记录时才执行，避免误删日计划）
     * 返回: { success, deletedCount, sfajucDeletedCount, deleted, condition }
     */
    @PostMapping("/deleteSfahuc")
    public JSON deleteSfahuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String sfahucent = getString(request, "sfahucent");
            if (isBlank(sfahucent)) sfahucent = "60";
            String sfahucsite = getString(request, "sfahucsite");
            if (isBlank(sfahucsite)) sfahucsite = "NBYL";
            String sfahuc001 = getString(request, "sfahuc001");
            String sfahuc002 = getString(request, "sfahuc002");
            String sfahuc008 = getString(request, "sfahuc008");
            String sfahuc004 = getString(request, "sfahuc004");
            String sfahuc005 = getString(request, "sfahuc005");

            // 必填校验
            if (isBlank(sfahuc001) || isBlank(sfahuc002)) {
                result.set("success", false);
                result.set("message", "sfahuc001 和 sfahuc002 为必填");
                return result;
            }

            Map<String, Object> params = new HashMap<>();
            params.put("sfahucent", sfahucent);
            params.put("sfahucsite", sfahucsite);
            params.put("sfahuc001", sfahuc001);
            params.put("sfahuc002", sfahuc002);
            if (!isBlank(sfahuc008)) {
                params.put("sfahuc008", sfahuc008);
            }
            if (!isBlank(sfahuc004)) {
                params.put("sfahuc004", sfahuc004);
            }
            if (!isBlank(sfahuc005)) {
                params.put("sfahuc005", sfahuc005);
            }

            // 删除前先按同一条件取回受影响的「订单号 + 订单序号」，删除后据此重算 sfaguc_t.sfaguc004（供给总数）；
            // 不回写的话删掉排程行后供给总数虚高，wpsl(订单未排数量 = 需求 - 供给) 会算错甚至为负
            Map<String, String[]> sfagucKeys = new LinkedHashMap<>();
            List<String> auditedSeqs = new ArrayList<>();
            try {
                List<sfahuc> affected = sfahucMapper.listByDocno(params);
                if (affected != null) {
                    for (sfahuc r : affected) {
                        // 已审核（sfahucstus='Y'）禁止删除：按项次提示，整单不删
                        if ("Y".equalsIgnoreCase(nvl(r.getSfahucstus()))) {
                            auditedSeqs.add(isBlank(r.getSfahucseq()) ? "-" : r.getSfahucseq());
                        }
                        if (isBlank(r.getSfahuc004())) continue;
                        String seq = r.getSfahuc005() == null ? "" : r.getSfahuc005();
                        // 2026-11-25 主键扩品号：供给总数回写键加 sfahuc002(品号)
                        String itemNo = r.getSfahuc002() == null ? "" : r.getSfahuc002();
                        String k = r.getSfahucent() + "|" + r.getSfahucsite() + "|" + r.getSfahuc004() + "|" + seq + "|" + itemNo;
                        sfagucKeys.putIfAbsent(k, new String[]{r.getSfahucent(), r.getSfahucsite(), r.getSfahuc004(), seq, itemNo});
                    }
                }
            } catch (Exception ex) {
                System.out.println("[deleteSfahuc] 取回受影响的订单号/序号失败，跳过供给总数回写: " + ex.getMessage());
            }
            if (!auditedSeqs.isEmpty()) {
                result.set("success", false);
                result.set("message", "项次 " + String.join("、", auditedSeqs) + " 已审核 禁止删除");
                return result;
            }

            int deletedCount = sfahucMapper.deleteByKey(params);

            // 同步删除 sfajuc_t 中该工单号的日计划（仅当主表确实删到记录）
            int sfajucDeletedCount = 0;
            if (deletedCount > 0) {
                sfajucDeletedCount = sfajucMapper.deleteByDocno(sfahucent, sfahucsite, sfahuc001);
            }

            // 回写供给总数 sfaguc004（与 /saveSfahuc 对称）：按删除后剩余行重算，无剩余行则为 0
            StringBuilder sfagucMsg = new StringBuilder();
            if (deletedCount > 0) {
                for (String[] p : sfagucKeys.values()) {
                    try {
                        BigDecimal supplyTotal = sfahucMapper.sumScheduleQtyByOrderItem(p[0], p[1], p[2], p[3], p[4]);
                        upsertSfagucSupply(p[0], p[1], p[2], p[3], p[4], supplyTotal);
                    } catch (Exception ex) {
                        sfagucMsg.append("订单号[").append(p[2]).append("]序号[").append(p[3])
                                .append("]品号[").append(p[4]).append("]回写sfaguc失败:").append(ex.getMessage()).append("; ");
                    }
                }
            }
            if (sfagucMsg.length() > 0) {
                result.set("sfagucMsg", sfagucMsg.toString());
            }

            result.set("success", true);
            result.set("deletedCount", deletedCount);
            result.set("sfajucDeletedCount", sfajucDeletedCount);
            result.set("deleted", deletedCount > 0);

            JSONObject condition = new JSONObject();
            condition.set("sfahucent", sfahucent);
            condition.set("sfahucsite", sfahucsite);
            condition.set("sfahuc001", sfahuc001);
            condition.set("sfahuc002", sfahuc002);
            condition.set("sfahuc008", sfahuc008);
            condition.set("sfahuc004", sfahuc004);
            condition.set("sfahuc005", sfahuc005);
            result.set("condition", condition);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 批量删除 sfahuc_t 明细（/deleteSfahuc 的批量版）：一次 HTTP 删除多行，避免前端发 N 个请求。
     * 请求体：{ list: [ { sfahucent, sfahucsite, sfahuc001, sfahuc002, sfahuc008, sfahuc004, sfahuc005 }, ... ] }
     * 每条复用 /deleteSfahuc 的完整逻辑（已审核拦截、sfajuc_t 同步删除、sfaguc_t 供给回写）。
     * 返回：{ success, deletedCount, failed:[{sfahuc001,sfahuc002,message}], failedCount }
     */
    @PostMapping("/batchDeleteSfahuc")
    public JSONObject batchDeleteSfahuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        int deletedCount = 0;
        JSONArray failed = new JSONArray();
        try {
            Object raw = request.get("list");
            if (!(raw instanceof List) || ((List<?>) raw).isEmpty()) {
                result.set("success", true);
                result.set("deletedCount", 0);
                result.set("failed", failed);
                result.set("failedCount", 0);
                return result;
            }
            for (Object o : (List<?>) raw) {
                if (!(o instanceof Map)) continue;
                Map<String, Object> m = new HashMap<>((Map<String, Object>) o);
                JSONObject r = (JSONObject) deleteSfahuc(m);
                if (Boolean.FALSE.equals(r.getBool("success"))) {
                    JSONObject f = new JSONObject();
                    f.set("sfahuc001", getString(m, "sfahuc001"));
                    f.set("sfahuc002", getString(m, "sfahuc002"));
                    f.set("message", r.getStr("message"));
                    failed.add(f);
                } else {
                    deletedCount += r.getInt("deletedCount", 0);
                }
            }
            result.set("success", true);
            result.set("deletedCount", deletedCount);
            result.set("failed", failed);
            result.set("failedCount", failed.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 2026-12-03 重排前清理：查同一「订单号+序号+品号」下的自动匹配行(sfahuc023='Y')与占位行(无法配到工单/上阶已领料)。
     * 2026-12-09：补上「上阶已领料」占位行，否则存量占位重排后一直显示，看起来像又新生成了一行。
     * 前端/后端 Worker 查到后调用 /batchDeleteSfahuc 删除，再重算已排量，避免旧自动行把额度占满。
     * 请求：{ sfahucent, sfahucsite, orders:[{no,seq,item}] }
     * 返回：{ success, list:[{sfahuc001,sfahuc002,sfahuc004,sfahuc005,sfahuc008}] }
     */
    @PostMapping("/queryAutoScheduleRows")
    public JSONObject queryAutoScheduleRows(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "sfahucent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "sfahucsite");
            if (isBlank(site)) site = "NBYL";
            List<Map<String, Object>> orders = new ArrayList<>();
            Object raw = request.get("orders");
            if (raw instanceof List) {
                for (Object o : (List<?>) raw) {
                    if (!(o instanceof Map)) continue;
                    Map<String, Object> one = new LinkedHashMap<>();
                    one.put("no", getString((Map<String, Object>) o, "no"));
                    one.put("seq", getString((Map<String, Object>) o, "seq"));
                    one.put("item", getString((Map<String, Object>) o, "item"));
                    orders.add(one);
                }
            }
            Map<String, Object> qp = new HashMap<>();
            qp.put("sfahucent", ent);
            qp.put("sfahucsite", site);
            qp.put("orders", orders);
            // 2026-12-03 同样统一小写键，避免 /batchDeleteSfahuc 入参拿到空工单号
            List<Map<String, Object>> autoList = new ArrayList<>();
            if (!orders.isEmpty()) {
                for (Map<String, Object> r : sfahucMapper.listAutoScheduleRowsByOrders(qp)) {
                    Map<String, Object> n = new LinkedHashMap<>();
                    n.put("sfahuc001", nvl(getValueIgnoreCase(r, "sfahuc001")));
                    n.put("sfahuc002", nvl(getValueIgnoreCase(r, "sfahuc002")));
                    n.put("sfahuc004", nvl(getValueIgnoreCase(r, "sfahuc004")));
                    n.put("sfahuc005", nvl(getValueIgnoreCase(r, "sfahuc005")));
                    n.put("sfahuc008", nvl(getValueIgnoreCase(r, "sfahuc008")));
                    autoList.add(n);
                }
            }
            result.set("success", true);
            result.set("list", autoList);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", "查询自动匹配/占位排程行失败：" + e.getMessage());
        }
        return result;
    }

    /**
     * 发货-收货匹配查询（跨 MySQL + Oracle 数据源）
     * 前端 POST /queryDeliveryMatch
     * 请求体 JSON: { "token": "xxx", "ent": "60", "site": "NBYL",
     *                "receiptQty": "0",        // 收货数量条件，不传默认 0（未收货）
     *                "czf": ">",               // 收货数量操作符：> < = >= <=，不传默认 =，非法值回退 =
     *                "status": "2",            // 单头状态条件，不传默认非 X/4/1
     *                "deliveryDateStart": "2026-08-01",  // 送货日期起始（含），可选
     *                "deliveryDateEnd": "2026-08-12" }   // 送货日期截止（含），可选
     * 逻辑:
     *   1. MySQL srm_delivery_body JOIN srm_delivery_head 按条件查询
     *   2. Oracle pmds_t JOIN pmdt_t WHERE pmds000='1'
     *   3. Java 中匹配: deliver_no=pmds010 AND purchase_no=pmdt001 AND purchase_seq=pmdt002
     * 返回每行: deliverNo, purchaseNo, purchaseSeq, itemNo, deliveryQty, pmdtdocno, pmdt020
     */
    @PostMapping("/queryDeliveryMatch")
    public JSON queryDeliveryMatch(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();

        String ent = getString(request, "ent");
        if (ent == null || ent.isEmpty()) ent = "60";

        // 查询条件：不传则使用默认值
        String receiptQty = getString(request, "receiptQty");
        String czf = getString(request, "czf");
        // 标准化操作符，避免在 Mapper XML 的 OGNL 中比较 XML 特殊字符（> < >= <=）导致解析异常
        if (czf == null || czf.isEmpty()) {
            czf = "eq";
        } else if (czf.equals(">")) {
            czf = "gt";
        } else if (czf.equals("<")) {
            czf = "lt";
        } else if (czf.equals(">=")) {
            czf = "ge";
        } else if (czf.equals("<=")) {
            czf = "le";
        } else if (czf.equals("=")) {
            czf = "eq";
        } else {
            czf = "eq"; // 非法值回退为等于
        }
        String status = getString(request, "status");
        String deliveryDateStart = getString(request, "deliveryDateStart");
        String deliveryDateEnd = getString(request, "deliveryDateEnd");

        JSONArray matches = new JSONArray();

        // 1. 查 MySQL：按条件查询送货单（未传 receiptQty 时默认只查未收货 receipt_qty=0）
        List<SrmDeliveryBody> deliveryList = srmDeliveryBodyMapper.findUnreceived(receiptQty, czf, status, deliveryDateStart, deliveryDateEnd);

        if (deliveryList.isEmpty()) {
            result.set("matches", matches);
            return result;
        }

        // 2. 收集送货单号，去重后到 Oracle 按条件精确查询（避免全表扫描）
        List<String> deliverNos = new ArrayList<>();
        for (SrmDeliveryBody d : deliveryList) {
            if (d.getDeliveryNo() != null && !d.getDeliveryNo().isEmpty()) {
                deliverNos.add(d.getDeliveryNo());
            }
        }

        // Oracle IN 子句最多 1000 个，分批查询后合并
        List<PmdsdtRow> pmdsList = new ArrayList<>();
        if (!deliverNos.isEmpty()) {
            for (int i = 0; i < deliverNos.size(); i += 1000) {
                int end = Math.min(i + 1000, deliverNos.size());
                List<String> batch = deliverNos.subList(i, end);
                pmdsList.addAll(pmdsMapper.findByDeliverNos(batch));
            }
        }

        // 3. Java 中匹配: deliver_no=pmds010 AND purchase_no=pmdt001 AND purchase_seq=pmdt002
        //    未匹配到的送货单也返回，pmdtdocno/pmdt020 为空
        java.util.Date today = new java.util.Date();
        for (SrmDeliveryBody delivery : deliveryList) {
            // 计算延误天数
            Long delayDays = null;
            if (delivery.getDeliveryDate() != null) {
                long diff = today.getTime() - delivery.getDeliveryDate().getTime();
                delayDays = diff / (1000 * 60 * 60 * 24);
            }

            boolean found = false;
            for (PmdsdtRow pmds : pmdsList) {
                if (delivery.getDeliveryNo() != null && pmds.getPmds010() != null
                        && delivery.getDeliveryNo().equals(pmds.getPmds010())
                        && delivery.getPurchaseNo() != null && pmds.getPmdt001() != null
                        && delivery.getPurchaseNo().equals(pmds.getPmdt001())
                        && delivery.getPurchaseSeq() != null && pmds.getPmdt002() != null
                        && delivery.getPurchaseSeq().equals(pmds.getPmdt002())) {

                    JSONObject match = new JSONObject();
                    match.set("deliveryNo", delivery.getDeliveryNo());
                    match.set("deliverySeq", delivery.getDeliverySeq());
                    match.set("purchaseNo", delivery.getPurchaseNo());
                    match.set("purchaseSeq", delivery.getPurchaseSeq());
                    match.set("itemNo", delivery.getItemNo());
                    match.set("deliveryQty", delivery.getDeliveryQty());
                    match.set("deliveryDate", delivery.getDeliveryDate());
                    match.set("delayDays", delayDays);
                    match.set("supplierNo", delivery.getSupplierNo());
                    match.set("pmdtdocno", pmds.getPmdtdocno());
                    match.set("pmdtseq", pmds.getPmdtseq());
                    match.set("pmdt020", pmds.getPmdt020());

                    matches.add(match);
                    found = true;
                }
            }
            // 未匹配到收货单的送货单，收货字段为空也返回
            if (!found) {
                JSONObject match = new JSONObject();
                match.set("deliveryNo", delivery.getDeliveryNo());
                match.set("deliverySeq", delivery.getDeliverySeq());
                match.set("purchaseNo", delivery.getPurchaseNo());
                match.set("purchaseSeq", delivery.getPurchaseSeq());
                match.set("itemNo", delivery.getItemNo());
                match.set("deliveryQty", delivery.getDeliveryQty());
                match.set("deliveryDate", delivery.getDeliveryDate());
                match.set("delayDays", delayDays);
                match.set("supplierNo", delivery.getSupplierNo());
                match.set("pmdtdocno", "");
                match.set("pmdtseq", "");
                match.set("pmdt020", "");

                matches.add(match);
            }
        }

        // 批量查询采购员姓名，缓存结果避免重复查库
        java.util.Map<String, String> purchaserCache = new java.util.HashMap<>();
        for (Object obj : matches) {
            JSONObject m = (JSONObject) obj;
            String pno = m.getStr("purchaseNo");
            if (pno != null && !pno.isEmpty()) {
                if (!purchaserCache.containsKey(pno)) {
                    String name = pmdlMapper.findPurchaserName(ent, pno);
                    purchaserCache.put(pno, name != null ? name : "");
                }
                m.set("purchaserName", purchaserCache.get(pno));
            } else {
                m.set("purchaserName", "");
            }
        }

        result.set("matches", matches);
        return result;
    }

    /**
     * 手动同步收货状态（处理送货系统 receipt_qty=0 但 ERP 已收货的异常）
     * 前端 POST /syncReceiptManual
     * 请求体 JSON: { "deliveryNo": "xxx", "deliverySeq": "x", "purchaseNo": "xxx",
     *                "purchaseSeq": "x", "deliveryQty": "x", "pmdt020Qty": "x",
     *                "ent": "60",  "site": "NBYL" }
     * ent 默认 60，site 默认 NBYL
     */
    @PostMapping("/syncReceiptManual")
    public JSONObject syncReceiptManual(@RequestBody(required = false) Object request) {
        JSONObject result = new JSONObject();

        // 兼容两种格式：JSON 对象 {token:..., deliveryNo:...} 或 JSON 数组 [{...}]
        Map<String, Object> reqMap;
        if (request instanceof List) {
            List<?> list = (List<?>) request;
            if (list.isEmpty()) {
                result.set("success", false);
                result.set("message", "请求体不能为空");
                return result;
            }
            Object first = list.get(0);
            if (!(first instanceof Map)) {
                result.set("success", false);
                result.set("message", "请求体格式错误：数组元素必须是对象");
                return result;
            }
            reqMap = (Map<String, Object>) first;
        } else if (request instanceof Map) {
            reqMap = (Map<String, Object>) request;
        } else {
            result.set("success", false);
            result.set("message", "请求体格式错误：必须是 JSON 对象或数组");
            return result;
        }

        final Map<String, Object> data = reqMap;

        String deliveryNo = getString(data, "deliveryNo");
        String deliverySeq = getString(data, "deliverySeq");
        String purchaseNo = getString(data, "purchaseNo");
        String purchaseSeq = getString(data, "purchaseSeq");
        String deliveryQtyStr = getString(data, "deliveryQty");
        String pmdt020QtyStr = getString(data, "pmdt020Qty");

        // 账套/据点，默认 ENT=60, SITE=NBYL
        String ent = getString(data, "ent");
        if (ent == null || ent.isEmpty()) ent = "60";
        String site = getString(data, "site");
        if (site == null || site.isEmpty()) site = "NBYL";

        // 回显接收到的参数，方便排查
        result.set("params", new JSONObject()
            .set("deliveryNo", deliveryNo)
            .set("deliverySeq", deliverySeq)
            .set("purchaseNo", purchaseNo)
            .set("purchaseSeq", purchaseSeq)
            .set("deliveryQty", deliveryQtyStr)
            .set("pmdt020Qty", pmdt020QtyStr)
            .set("ent", ent)
            .set("site", site));

        if (deliveryNo == null || deliverySeq == null) {
            result.set("success", false);
            result.set("message", "deliveryNo 和 deliverySeq 不能为空");
            return result;
        }

        // ========== 步骤0：先查询更新前的数据 ==========
        SrmDeliveryBody bodyBefore = srmDeliveryBodyMapper.findByNoAndSeq(deliveryNo, deliverySeq, ent, site);
        result.set("rowExists", bodyBefore != null);
        if (bodyBefore != null) {
            JSONObject beforeInfo = new JSONObject();
            beforeInfo.set("deliveryNo_db", bodyBefore.getDeliveryNo());
            beforeInfo.set("deliverySeq_db", bodyBefore.getDeliverySeq());
            beforeInfo.set("receiptQty_before", bodyBefore.getReceiptQty());
            beforeInfo.set("ent_db", bodyBefore.getEnt());
            beforeInfo.set("site_db", bodyBefore.getSite());
            beforeInfo.set("purchaseNo_db", bodyBefore.getPurchaseNo());
            beforeInfo.set("purchaseSeq_db", bodyBefore.getPurchaseSeq());
            result.set("beforeRow", beforeInfo);
        }

        // 条件：收货数量 = 送货数量（使用 BigDecimal 比较）
        boolean qtyMatch = false;
        // 结清未收部分：送货数量 > 收货数量 且 单头状态非 'X'/'1' 时触发（这张单没收完但不想再收了）
        boolean finishUnreceived = false;
        BigDecimal deliveryQtyBd = null;
        BigDecimal pmdt020QtyBd = null;
        if (deliveryQtyStr != null && pmdt020QtyStr != null) {
            try {
                deliveryQtyBd = new BigDecimal(deliveryQtyStr);
                pmdt020QtyBd = new BigDecimal(pmdt020QtyStr);
                qtyMatch = deliveryQtyBd.compareTo(pmdt020QtyBd) == 0;
                result.set("qtyMatch", qtyMatch);
                result.set("deliveryQtyNum", deliveryQtyBd.stripTrailingZeros().toPlainString());
                result.set("pmdt020QtyNum", pmdt020QtyBd.stripTrailingZeros().toPlainString());

                // 送货数量 > 收货数量：说明有未收部分
                // 若单头状态非 'X'/'1'，说明这张单没收完但不想再收了，结清未收部分
                if (deliveryQtyBd.compareTo(pmdt020QtyBd) > 0) {
                    String headStatus = srmDeliveryHeadMapper.findStatus(deliveryNo, ent, site);
                    result.set("headStatus", headStatus);
                    if (headStatus != null && !"X".equals(headStatus) && !"1".equals(headStatus)) {
                        finishUnreceived = true;
                        BigDecimal unreceived = deliveryQtyBd.subtract(pmdt020QtyBd);
                        result.set("unreceivedQty", unreceived.stripTrailingZeros().toPlainString());
                    }
                }
            } catch (NumberFormatException e) {
                result.set("success", false);
                result.set("message", "数量格式错误: " + e.getMessage());
                return result;
            }
        } else {
            result.set("qtyMatch", false);
        }

        if (qtyMatch) {

            // 1. 更新 srm_delivery_body 收货数量和标记
            System.out.println("=== syncReceiptManual 开始更新 ===");
            System.out.println("deliveryNo=" + deliveryNo + ", deliverySeq=" + deliverySeq + ", receiptQty=" + pmdt020QtyStr + ", ent=" + ent + ", site=" + site);
            int bodyUpdated = srmDeliveryBodyMapper.updateReceiptQty(deliveryNo, deliverySeq, pmdt020QtyStr, ent, site);
            System.out.println("bodyUpdated 返回值: " + bodyUpdated);
            result.set("bodyUpdated", bodyUpdated);

            // 更新后立即回查验证
            SrmDeliveryBody bodyAfter = srmDeliveryBodyMapper.findByNoAndSeq(deliveryNo, deliverySeq, ent, site);
            result.set("verifyAfter", bodyAfter != null);
            if (bodyAfter != null) {
                result.set("receiptQty_after", bodyAfter.getReceiptQty());
                result.set("remark2_after", bodyAfter.getRemark2());
                System.out.println("更新后 receiptQty=" + bodyAfter.getReceiptQty() + ", remark2=" + bodyAfter.getRemark2());
            }

            // 2. 检查该送货单号下是否全部收完
            int unreceivedCount = srmDeliveryBodyMapper.countUnreceivedByDeliveryNo(deliveryNo, ent, site);
            result.set("unreceivedCount", unreceivedCount);
            if (unreceivedCount == 0) {
                int headUpdated = srmDeliveryHeadMapper.updateStatusToComplete(deliveryNo, ent, site);
                result.set("headUpdated", headUpdated > 0);
            } else {
                result.set("headUpdated", false);
            }

            // 3. 查询 ERP 表 lssd_t（采购送货收货记录）
            Map<String, Object> lssdRow = lssdMapper.findByPurchase(ent, site, purchaseNo, purchaseSeq);
            if (lssdRow != null && !lssdRow.isEmpty()) {
                result.set("lssdFound", true);
                Object lssd005 = lssdRow.get("LSSD005");
                if (lssd005 == null || "0".equals(String.valueOf(lssd005))) {
                    int lssdUpdated = lssdMapper.updateReceiptQty(ent, site, purchaseNo, purchaseSeq, deliveryQtyStr);
                    result.set("lssdUpdated", lssdUpdated);
                } else {
                    result.set("lssdUpdated", 0);
                }
            } else {
                result.set("lssdFound", false);
                result.set("lssdUpdated", 0);
            }

            result.set("success", true);
            result.set("message", "同步完成");
        } else if (finishUnreceived) {
            // ===== 结清未收部分：这张单没收完但不想再收了 =====
            // 1. 更新送货单明细：delivery_qty = receipt_qty（把送货数量清成已收货数量）
            int bodyClosed = srmDeliveryBodyMapper.updateDeliveryQtyToReceiptQty(deliveryNo, deliverySeq, ent, site);
            result.set("bodyClosed", bodyClosed);

            // 2. 更新送货单头状态为 '4'（完成）
            int headClosed = srmDeliveryHeadMapper.updateStatusToComplete(deliveryNo, ent, site);
            result.set("headClosed", headClosed > 0);

            // 3. ERP lssd_t 减去未收差异数量（相当于这批没送，下次可重新开送货）
            BigDecimal unreceivedQty = deliveryQtyBd.subtract(pmdt020QtyBd);
            int lssdClosed = lssdMapper.reduceDeliveryQty(ent, site, purchaseNo, purchaseSeq, unreceivedQty.toPlainString());
            result.set("lssdClosed", lssdClosed);

            result.set("success", true);
            result.set("message", "未收部分已结清，送货单置为完成");
        } else {
            result.set("success", false);
            result.set("message", "收货数量与送货数量不相等，不执行更新");
        }

        return result;
    }

    /**
     * 删除送货单
     */
    @PostMapping("/deleteDelivery")
    public JSONObject deleteDelivery(@RequestBody(required = false) Object request) {
        JSONObject result = new JSONObject();

        // 兼容数组和对象两种格式
        Map<String, Object> data;
        if (request instanceof List) {
            List<?> list = (List<?>) request;
            if (list.isEmpty()) {
                result.set("success", false);
                result.set("message", "请求体不能为空");
                return result;
            }
            Object first = list.get(0);
            if (!(first instanceof Map)) {
                result.set("success", false);
                result.set("message", "请求体格式错误：数组元素必须是对象");
                return result;
            }
            data = (Map<String, Object>) first;
        } else if (request instanceof Map) {
            data = (Map<String, Object>) request;
        } else {
            result.set("success", false);
            result.set("message", "请求体格式错误：必须是 JSON 对象或数组");
            return result;
        }

        String deliveryNo  = getString(data, "deliveryNo");
        String deliverySeq = getString(data, "deliverySeq");
        String purchaseNo  = getString(data, "purchaseNo");
        String purchaseSeq = getString(data, "purchaseSeq");
        String deliveryQtyStr = getString(data, "deliveryQty");

        String ent  = getString(data, "ent");
        if (ent == null || ent.isEmpty()) ent = "60";
        String site = getString(data, "site");
        if (site == null || site.isEmpty()) site = "NBYL";

        if (deliveryNo == null || deliverySeq == null || purchaseNo == null || purchaseSeq == null) {
            result.set("success", false);
            result.set("message", "deliveryNo/deliverySeq/purchaseNo/purchaseSeq 不能为空");
            return result;
        }

        // 1. 查 lssd_t 送货记录
        Map<String, Object> lssdRow = lssdMapper.findByPurchase(ent, site, purchaseNo, purchaseSeq);
        if (lssdRow == null || lssdRow.isEmpty()) {
            // ERP 中无对应记录，跳过 ERP 处理直接删送货单
            result.set("deliveredQty", 0);
            result.set("receivedQty", 0);
            result.set("unreceivedQty", 0);
            result.set("deliveryQty", 0);
            result.set("lssdNotExist", true);
            result.set("lssdSkipped", true);
            result.set("lssdUpdated", 0);
        } else {
            // 计算未收货数量: lssd004 - lssd005
            BigDecimal deliveredQty = toBigDecimal(lssdRow.get("LSSD004"));  // 已送货
            BigDecimal receivedQty = toBigDecimal(lssdRow.get("LSSD005"));  // 已收货
            BigDecimal unreceivedQty = deliveredQty.subtract(receivedQty);
            BigDecimal deliveryQty = toBigDecimal(deliveryQtyStr);

            result.set("deliveredQty", deliveredQty);
            result.set("receivedQty", receivedQty);
            result.set("unreceivedQty", unreceivedQty);
            result.set("deliveryQty", deliveryQty);

            // 2. 处理 ERP lssd_t
            // 如果 lssd004=0 且 lssd005=0，跳过 ERP 更新直接删送货单
            if (deliveredQty.compareTo(BigDecimal.ZERO) == 0 && receivedQty.compareTo(BigDecimal.ZERO) == 0) {
                result.set("lssdNotExist", false);
                result.set("lssdSkipped", true);
                result.set("lssdUpdated", 0);
            } else {
                result.set("lssdNotExist", false);
            result.set("lssdSkipped", false);
            if (unreceivedQty.compareTo(deliveryQty) < 0) {
                result.set("success", false);
                result.set("message", "未收货数量小于该笔送货数量");
                result.set("deliveryNo", deliveryNo);
                result.set("deliverySeq", deliverySeq);
                result.set("purchaseNo", purchaseNo);
                result.set("purchaseSeq", purchaseSeq);
                return result;
            }
            int lssdUpdated = lssdMapper.reduceDeliveryQty(ent, site, purchaseNo, purchaseSeq, deliveryQtyStr);
            result.set("lssdUpdated", lssdUpdated);
            }
        }

        // 3. 删除送货单身记录
        int bodyDeleted = srmDeliveryBodyMapper.deleteByKeys(ent, site, deliveryNo, deliverySeq, purchaseNo, purchaseSeq);
        result.set("bodyDeleted", bodyDeleted);

        // 4. 检查该送货单号下是否还有记录，没有则删除单头
        int bodyCount = srmDeliveryBodyMapper.countByDeliveryNo(ent, site, deliveryNo);
        result.set("bodyCountAfterDelete", bodyCount);
        if (bodyCount == 0) {
            int headDeleted = srmDeliveryHeadMapper.deleteByDeliveryNo(ent, site, deliveryNo);
            result.set("headDeleted", headDeleted);
        } else {
            result.set("headDeleted", 0);

            // 5. 单头还存在，检查是否所有记录的送货数量都已收完
            //    若 delivery_qty = receipt_qty 全部成立，更新单头状态为 '4'
            int notFullyReceived = srmDeliveryBodyMapper.countNotFullyReceived(ent, site, deliveryNo);
            result.set("notFullyReceivedAfterDelete", notFullyReceived);
            if (notFullyReceived == 0) {
                int statusUpdated = srmDeliveryHeadMapper.updateStatusToComplete(deliveryNo, ent, site);
                result.set("headStatusUpdated", statusUpdated);
            } else {
                result.set("headStatusUpdated", 0);
            }
        }

        result.set("success", true);
        result.set("message", "删除完成");
        return result;
    }

    private BigDecimal toBigDecimal(Object val) {
        if (val == null) return BigDecimal.ZERO;
        try {
            return new BigDecimal(String.valueOf(val));
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    /**
     * 统一订单序号（NUMBER 列）的字符串形态：去空白、去多余小数位（如 "1.0"/" 01 " → "1"）。
     * 用于保存时把前端传入的 seq 与数据库返回值拼出同一个分组键，避免 "1" 与 "1.0" 不匹配。
     * 非数字原样返回（trim 后）。
     */
    private String normNumSeq(String val) {
        if (val == null) return "";
        String t = val.trim();
        if (t.isEmpty()) return "";
        try {
            return new BigDecimal(t).stripTrailingZeros().toPlainString();
        } catch (NumberFormatException e) {
            return t;
        }
    }

    /** null 安全的 trim，用于拼主键键（避免 CHAR 列补齐空格导致键不一致） */
    private String trimOrEmpty(String val) {
        return val == null ? "" : val.trim();
    }

    /**
     * 保存/更新 bgbsuc_t 预算结存表
     * 前端 POST /saveBgbsuc
     * 请求体 JSON 示例：
     * {
     *     "list": [
     *         {
     *             "bgbsucent": "60", "bgbsucld": "NBYL",
     *             "bgbsuc001": "...", "bgbsuc002": "...", "bgbsuc003": "...", "bgbsuc004": "...",
     *             "bgbsuc005": 100.00, ...
     *         },
     *         ...
     *     ],
     *     "pkFields": ["bgbsucent", "bgbsucld", "bgbsuc001", "bgbsuc002", "bgbsuc003", "bgbsuc004"]
     * }
     * 返回: { "success": true, "insertCount": x, "updateCount": y }
     */
    @PostMapping("/saveBgbsuc")
    public JSONObject saveBgbsuc(@RequestBody Map<String, Object> request) {
        final String DEFAULT_ENT_FIELD = "bgbsucent";
        final String DEFAULT_SITE_FIELD = "bgbsucld";
        final List<String> DEFAULT_PK_FIELDS = java.util.Arrays.asList(
                "bgbsucent", "bgbsucld", "bgbsuc001", "bgbsuc002", "bgbsucseq");

        JSONObject result = new JSONObject();
        int insertCount = 0;
        int updateCount = 0;
        int deleteCount = 0;

        try {
            List<Map<String, Object>> list;
            if (request.containsKey("list")) {
                list = (List<Map<String, Object>>) request.get("list");
            } else if (request.containsKey("data")) {
                list = new ArrayList<>();
                list.add((Map<String, Object>) request.get("data"));
            } else {
                list = new ArrayList<>();
                list.add(request);
            }

            List<String> pkFields = DEFAULT_PK_FIELDS;
            if (request.containsKey("pkFields")) {
                pkFields = (List<String>) request.get("pkFields");
            }

            if (list != null) {
                // 补默认值
                for (Map<String, Object> item : list) {
                    if (isBlank(item.get(DEFAULT_ENT_FIELD))) {
                        item.put(DEFAULT_ENT_FIELD, "60");
                    }
                    if (isBlank(item.get(DEFAULT_SITE_FIELD))) {
                        item.put(DEFAULT_SITE_FIELD, "NBYL");
                    }
                }

                // 一、保存/更新
                for (Map<String, Object> item : list) {
                    Map<String, Object> params = new HashMap<>(item);
                    params.put("pkFields", pkFields);

                    Map<String, Object> existing = dsdataMapper.findBgbsucByPk(params);
                    if (existing == null || existing.isEmpty()) {
                        insertCount += dsdataMapper.insertBgbsuc(params);
                    } else {
                        updateCount += dsdataMapper.updateBgbsuc(params);
                    }
                }

                // 二、同步删除：收集前端所有主键，查DB同账套据点下全部记录，删掉前端没有的
                Set<String> allFrontendPks = new HashSet<>();
                Set<String> entSiteSet = new HashSet<>();
                for (Map<String, Object> item : list) {
                    allFrontendPks.add(buildPkKey(item, pkFields));
                    String es = item.get(DEFAULT_ENT_FIELD) + "|" + item.get(DEFAULT_SITE_FIELD);
                    entSiteSet.add(es);
                }
                System.out.println("[saveBgbsuc] 前端主键集合: " + allFrontendPks);

                for (String es : entSiteSet) {
                    String[] parts = es.split("\\|");
                    Map<String, Object> filter = new HashMap<>();
                    filter.put("bgbsucent", parts[0]);
                    filter.put("bgbsucld", parts[1]);

                    List<Map<String, Object>> dbRows = dsdataMapper.queryBgbsuc(filter);
                    System.out.println("[saveBgbsuc] 账套=" + parts[0] + " 据点=" + parts[1] + " DB查回记录数: " + dbRows.size());
                    for (Map<String, Object> dbRow : dbRows) {
                        String dbPk = buildPkKey(dbRow, pkFields);
                        System.out.println("[saveBgbsuc]   DB行PK: " + dbPk + "  是否在前端: " + allFrontendPks.contains(dbPk));
                        if (!allFrontendPks.contains(dbPk)) {
                            Map<String, Object> delParams = new HashMap<>();
                            for (String pk : pkFields) {
                                delParams.put(pk, getValueIgnoreCase(dbRow, pk));
                            }
                            delParams.put("pkFields", pkFields);
                            deleteCount += dsdataMapper.deleteBgbsucByPk(delParams);
                        }
                    }
                }
            }

            result.set("success", true);
            result.set("insertCount", insertCount);
            result.set("updateCount", updateCount);
            result.set("deleteCount", deleteCount);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 按条件删除 bgbsuc_t 记录
     * 前端传入：token + bgbsucent(账套) + bgbsucld(据点) + bgbsuc001(部门) + bgbsuc002(年度)
     * 删除匹配所有非空字段的全部记录
     */
    @PostMapping("/deleteBgbsuc")
    public JSONObject deleteBgbsuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            int deleteCount = dsdataMapper.deleteBgbsucByCondition(request);
            result.set("success", true);
            result.set("deleteCount", deleteCount);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 查询部门编号和名称
     * 必传：token
     * 可选：ooefl001(部门编号)、ooefl003(部门名称)、ooefl002(语言，默认zh_CN)、
     *       ooeg003(责任中心类型，有值才作为条件)
     * 固定：ooegent=60, ooeg009='NBYL', ooegstus='Y'
     */
    @PostMapping("/queryDept")
    public JSONObject queryDept(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            List<Map<String, Object>> list = dsdataMapper.queryDept(request);
            result.set("success", true);
            result.set("data", list);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 2026-11-27 主计划查询下拉：成本中心 / 生产部门选项。
     * 编号=ooeg_t.ooeg001，显示值=ooefl_t.ooefl003（部门名称 zh_CN；2026-11-27 用户修正，原用 ooefl004）。
     * 请求 { ent?, site?, ooeg003? }（ooeg003='3' 只取成本中心，空=全部部门）
     * 返回 { success, data: [{ deptNo, deptFullName, respType }] }
     */
    @PostMapping("/queryPlanDeptOptions")
    public JSONObject queryPlanDeptOptions(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            putIfNotBlank(params, request, "ooeg003");
            List<Map<String, Object>> list = dsdataMapper.queryPlanDeptOptions(params);
            JSONArray data = new JSONArray();
            if (list != null) {
                for (Map<String, Object> row : list) {
                    JSONObject item = new JSONObject();
                    item.set("deptNo", trimToEmpty(getValueIgnoreCase(row, "deptNo")));
                    item.set("deptFullName", trimToEmpty(getValueIgnoreCase(row, "deptFullName")));
                    item.set("respType", trimToEmpty(getValueIgnoreCase(row, "respType")));
                    data.add(item);
                }
            }
            result.set("success", true);
            result.set("data", data);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 查询科目编码和名称
     * 必传：token
     * 可选：glacl002(科目编码)、glacl004(科目名称)、glacl003(语言，默认zh_CN)
     * 固定：glaclent=60
     */
    @PostMapping("/querySubject")
    public JSONObject querySubject(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            List<Map<String, Object>> list = dsdataMapper.querySubject(request);
            result.set("success", true);
            result.set("data", list);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 查询产线名和成本中心（ooeluc_t）
     * 前端 POST /queryOoeluc
     * 请求体 JSON 示例：
     * {
     *     "token": "xxx",
     *     "ooleucent": "60",        // 账套，默认 60（前端参数名，兼容 ooelucent）
     *     "ooelucsite": "NBYL",     // 据点，默认 NBYL
     *     "ooeluc003": "产线名",     // 产线名，可选，模糊匹配
     *     "ooeluc004": "成本中心编码" // 成本中心编码，可选，精确匹配
     * }
     * 返回: { "success": true, "data": [...], "total": n }
     * 数据列: ooelucent, ooelucsite, ooeluc003(产线名), ooeluc004(成本中心编码)
     */
    @PostMapping("/queryOoeluc")
    public JSONObject queryOoeluc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            // 前端参数名 ooleucent/ooelucent 均可，数据库列名为 ooelucent
            String ent = getString(request, "ooleucent");
            if (isBlank(ent)) ent = getString(request, "ooelucent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "ooelucsite");
            if (isBlank(site)) site = "NBYL";
            String productLine = getString(request, "ooeluc003");
            String costCenter = getString(request, "ooeluc004");

            Map<String, Object> params = new HashMap<>();
            params.put("ooelucent", ent);
            params.put("ooelucsite", site);
            if (!isBlank(productLine)) params.put("ooeluc003", productLine);
            if (!isBlank(costCenter)) params.put("ooeluc004", costCenter);

            List<Map<String, Object>> list = dsdataMapper.queryOoeluc(params);

            JSONArray data = new JSONArray();
            for (Map<String, Object> row : list) {
                JSONObject item = new JSONObject();
                for (Map.Entry<String, Object> entry : row.entrySet()) {
                    item.set(entry.getKey(), entry.getValue());
                }
                data.add(item);
            }

            result.set("success", true);
            result.set("data", data);
            result.set("total", data.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 2026-11-26 主计划「线体」下拉：按成本中心编号联动查询线体列表。
     * 前端 POST /queryLinesByCostCenter，请求 { ent, site, costCenter }。
     * 返回 { success, list: [{ lineName, costCenterDept, costCenterNo }] }。
     * ooeluc001=部门、ooeluc004=成本中心编码，两者都匹配（兼容用户口径与实测数据）。
     */
    @PostMapping("/queryLinesByCostCenter")
    public JSONObject queryLinesByCostCenter(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        JSONArray list = new JSONArray();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = getString(request, "ooleucent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = getString(request, "ooelucsite");
            if (isBlank(site)) site = "NBYL";
            String costCenter = getString(request, "costCenter");
            if (isBlank(costCenter)) costCenter = getString(request, "sfamuc016");

            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            params.put("costCenter", costCenter);
            List<Map<String, Object>> rows = dsdataMapper.queryLinesByCostCenter(params);
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    item.set("lineName", trimToEmpty(getValueIgnoreCase(row, "lineName")));
                    item.set("costCenterDept", trimToEmpty(getValueIgnoreCase(row, "costCenterDept")));
                    item.set("costCenterNo", trimToEmpty(getValueIgnoreCase(row, "costCenterNo")));
                    list.add(item);
                }
            }
            result.set("success", true);
            result.set("list", list);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("list", list);
            e.printStackTrace();
        }
        return result;
    }

    /** 用主键字段构造主键字符串（用于比较），字段名大小写不敏感 */
    private String buildPkKey(Map<String, Object> item, List<String> pkFields) {
        StringBuilder sb = new StringBuilder();
        for (String f : pkFields) {
            Object val = getValueIgnoreCase(item, f);
            sb.append(val != null ? val : "NULL").append("|");
        }
        return sb.toString();
    }

    /** 大小写不敏感地从 Map 中取字段值 */
    private Object getValueIgnoreCase(Map<String, Object> map, String key) {
        if (map == null || key == null) {
            return null;
        }
        if (map.containsKey(key)) {
            return map.get(key);
        }
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(key)) {
                return entry.getValue();
            }
        }
        return null;
    }

    /** 将 null 转为空串，避免 fastjson 序列化时丢弃为 null 的字段 */
    private static String nvl(Object val) {
        return val == null ? "" : String.valueOf(val);
    }

    /** 空值取默认值：oolfuc_t 等按账套/据点隔离的表，未传时固定 60 / NBYL */
    private String defaultIfBlank(String val, String defaultValue) {
        return isBlank(val) ? defaultValue : val.trim();
    }

    /**
     * 查询 bgbsuc_t 预算结存表
     * 前端 POST /queryBgbsuc
     * 请求体 JSON 示例：
     * {
     *     "token": "xxx",                // 会被忽略
     *     "bgbsucent": "60",             // 可选
     *     "bgbsucld": "NBYL",            // 可选
     *     "bgbsuc001": "...",            // 可选
     *     "bgbsuc002": "...",            // 可选
     *     ... bgbsuc_t 任意字段均可作为条件
     * }
     * 返回: { "master": [{ 所有字段... }], "total": n }
     * 规则：一个条件都没有时不返回数据；有查询条件时补充默认值 bgbsucent=60, bgbsucld=NBYL。
     */
    @PostMapping("/queryBgbsuc")
    public JSONObject queryBgbsuc(@RequestBody Map<String, Object> request) {
        final String DEFAULT_ENT_FIELD = "bgbsucent";
        final String DEFAULT_SITE_FIELD = "bgbsucld";

        JSONObject result = new JSONObject();
        JSONArray master = new JSONArray();

        // 1. 收集非空查询条件（token 不作为条件）
        Map<String, Object> condition = new HashMap<>();
        for (Map.Entry<String, Object> entry : request.entrySet()) {
            String key = entry.getKey();
            if ("token".equalsIgnoreCase(key)) continue;
            Object val = entry.getValue();
            if (val == null) continue;
            if (val instanceof String && ((String) val).trim().isEmpty()) continue;
            condition.put(key, val);
        }

        // 2. 没有任何条件时直接返回空
        if (condition.isEmpty()) {
            result.set("master", master);
            result.set("total", 0);
            return result;
        }

        // 3. 补充默认值
        if (isBlank(condition.get(DEFAULT_ENT_FIELD))) {
            condition.put(DEFAULT_ENT_FIELD, "60");
        }
        if (isBlank(condition.get(DEFAULT_SITE_FIELD))) {
            condition.put(DEFAULT_SITE_FIELD, "NBYL");
        }

        // 4. 查询并统一把字段名转小写返回
        List<Map<String, Object>> rows = dsdataMapper.queryBgbsuc(condition);
        for (Map<String, Object> row : rows) {
            JSONObject item = new JSONObject();
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                item.set(entry.getKey().toLowerCase(), entry.getValue());
            }
            master.add(item);
        }

        result.set("master", master);
        result.set("total", master.size());
        return result;
    }

    /**
     * 查询 bgbtuc_t 采购价格预算表
     * 前端 POST /queryBgbtuc
     * 请求体 JSON 示例：
     * {
     *     "token": "xxx",                // 会被忽略
     *     "bgbtucent": "60",             // 可选，默认 60
     *     "bgbtucld": "NBYL",            // 可选，默认 NBYL
     *     "bgbtuc001": "...",            // 物料编号，可选
     *     "bgbtuc002": "2026",           // 年度，可选
     *     ... bgbtuc_t 任意字段均可作为条件
     * }
     * 返回: { "master": [{ 所有字段... }], "total": n }
     * 规则：一个条件都没有时不返回数据；有查询条件时补充默认值 bgbtucent=60, bgbtucld=NBYL。
     */
    @PostMapping("/queryBgbtuc")
    public JSONObject queryBgbtuc(@RequestBody Map<String, Object> request) {
        final String DEFAULT_ENT_FIELD = "bgbtucent";
        final String DEFAULT_SITE_FIELD = "bgbtucld";

        JSONObject result = new JSONObject();
        JSONArray master = new JSONArray();

        // 1. 收集非空查询条件（token 不作为条件）
        Map<String, Object> condition = new HashMap<>();
        for (Map.Entry<String, Object> entry : request.entrySet()) {
            String key = entry.getKey();
            if ("token".equalsIgnoreCase(key)) continue;
            Object val = entry.getValue();
            if (val == null) continue;
            if (val instanceof String && ((String) val).trim().isEmpty()) continue;
            condition.put(key, val);
        }

        // 2. 没有任何条件时直接返回空
        if (condition.isEmpty()) {
            result.set("master", master);
            result.set("total", 0);
            return result;
        }

        // 3. 补充默认值
        if (isBlank(condition.get(DEFAULT_ENT_FIELD))) {
            condition.put(DEFAULT_ENT_FIELD, "60");
        }
        if (isBlank(condition.get(DEFAULT_SITE_FIELD))) {
            condition.put(DEFAULT_SITE_FIELD, "NBYL");
        }

        // 4. 查询并统一把字段名转小写返回
        List<Map<String, Object>> rows = dsdataMapper.queryBgbtuc(condition);
        for (Map<String, Object> row : rows) {
            JSONObject item = new JSONObject();
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                item.set(entry.getKey().toLowerCase(), entry.getValue());
            }
            master.add(item);
        }

        result.set("master", master);
        result.set("total", master.size());
        return result;
    }

    /**
     * 保存/更新 bgbtuc_t 采购价格预算表
     * 前端 POST /saveBgbtuc
     * 请求体 JSON 示例：
     * {
     *     "list": [
     *         {
     *             "bgbtucent": "60",       // 企业代码，默认 60
     *             "bgbtucld": "NBYL",      // 账别，默认 NBYL
     *             "bgbtuc001": "...",      // 物料编号
     *             "bgbtuc002": "2026",     // 年度
     *             "bgbtuc005": 100.00,     // 本币金额
     *             "bgbtuc003": "..."       // 参考供应商
     *         },
     *         ...
     *     ],
     *     "pkFields": ["bgbtucent", "bgbtucld", "bgbtuc001", "bgbtuc002"]   // 可覆盖
     * }
     * 返回: { "success": true, "insertCount": x, "updateCount": y, "deleteCount": z }
     */
    @PostMapping("/saveBgbtuc")
    public JSONObject saveBgbtuc(@RequestBody Map<String, Object> request) {
        final String DEFAULT_ENT_FIELD = "bgbtucent";
        final String DEFAULT_SITE_FIELD = "bgbtucld";
        final List<String> DEFAULT_PK_FIELDS = java.util.Arrays.asList(
                "bgbtucent", "bgbtucld", "bgbtuc001", "bgbtuc002");

        JSONObject result = new JSONObject();
        int insertCount = 0;
        int updateCount = 0;
        int deleteCount = 0;

        try {
            List<Map<String, Object>> list;
            if (request.containsKey("list")) {
                list = (List<Map<String, Object>>) request.get("list");
            } else if (request.containsKey("data")) {
                list = new ArrayList<>();
                list.add((Map<String, Object>) request.get("data"));
            } else {
                list = new ArrayList<>();
                list.add(request);
            }

            List<String> pkFields = DEFAULT_PK_FIELDS;
            if (request.containsKey("pkFields")) {
                pkFields = (List<String>) request.get("pkFields");
            }

            if (list != null) {
                // 补默认值
                for (Map<String, Object> item : list) {
                    if (isBlank(item.get(DEFAULT_ENT_FIELD))) {
                        item.put(DEFAULT_ENT_FIELD, "60");
                    }
                    if (isBlank(item.get(DEFAULT_SITE_FIELD))) {
                        item.put(DEFAULT_SITE_FIELD, "NBYL");
                    }
                }

                // 一、保存/更新
                for (Map<String, Object> item : list) {
                    Map<String, Object> params = new HashMap<>(item);
                    params.put("pkFields", pkFields);

                    Map<String, Object> existing = dsdataMapper.findBgbtucByPk(params);
                    if (existing == null || existing.isEmpty()) {
                        insertCount += dsdataMapper.insertBgbtuc(params);
                    } else {
                        updateCount += dsdataMapper.updateBgbtuc(params);
                    }
                }

                // 二、同步删除：收集前端所有主键，查DB同账套据点下全部记录，删掉前端没有的
                Set<String> allFrontendPks = new HashSet<>();
                Set<String> entSiteSet = new HashSet<>();
                for (Map<String, Object> item : list) {
                    allFrontendPks.add(buildPkKey(item, pkFields));
                    String es = item.get(DEFAULT_ENT_FIELD) + "|" + item.get(DEFAULT_SITE_FIELD);
                    entSiteSet.add(es);
                }
                System.out.println("[saveBgbtuc] 前端主键集合: " + allFrontendPks);

                for (String es : entSiteSet) {
                    String[] parts = es.split("\\|");
                    Map<String, Object> filter = new HashMap<>();
                    filter.put("bgbtucent", parts[0]);
                    filter.put("bgbtucld", parts[1]);

                    List<Map<String, Object>> dbRows = dsdataMapper.queryBgbtuc(filter);
                    System.out.println("[saveBgbtuc] 账套=" + parts[0] + " 据点=" + parts[1] + " DB查回记录数: " + dbRows.size());
                    for (Map<String, Object> dbRow : dbRows) {
                        String dbPk = buildPkKey(dbRow, pkFields);
                        System.out.println("[saveBgbtuc]   DB行PK: " + dbPk + "  是否在前端: " + allFrontendPks.contains(dbPk));
                        if (!allFrontendPks.contains(dbPk)) {
                            Map<String, Object> delParams = new HashMap<>();
                            for (String pk : pkFields) {
                                delParams.put(pk, getValueIgnoreCase(dbRow, pk));
                            }
                            delParams.put("pkFields", pkFields);
                            deleteCount += dsdataMapper.deleteBgbtucByPk(delParams);
                        }
                    }
                }
            }

            result.set("success", true);
            result.set("insertCount", insertCount);
            result.set("updateCount", updateCount);
            result.set("deleteCount", deleteCount);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 删除 bgbtuc_t 采购价格预算记录
     * 前端 POST /deleteBgbtuc
     * 请求体 JSON 示例：
     * {
     *     "bgbtucent": "60",             // 可选，默认 60
     *     "bgbtucld": "NBYL",            // 可选，默认 NBYL
     *     "bgbtuc001": "...",            // 物料编号，可选
     *     "bgbtuc002": "2026"            // 年度，必填
     * }
     * 删除匹配所有非空字段的全部记录
     */
    @PostMapping("/deleteBgbtuc")
    public JSONObject deleteBgbtuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> condition = new HashMap<>();
            for (Map.Entry<String, Object> entry : request.entrySet()) {
                String key = entry.getKey();
                if ("token".equalsIgnoreCase(key)) continue;
                Object val = entry.getValue();
                if (val == null) continue;
                if (val instanceof String && ((String) val).trim().isEmpty()) continue;
                condition.put(key, val);
            }

            // 补充默认值
            if (isBlank(condition.get("bgbtucent"))) {
                condition.put("bgbtucent", "60");
            }
            if (isBlank(condition.get("bgbtucld"))) {
                condition.put("bgbtucld", "NBYL");
            }

            // bgbtuc002 年度必填
            if (isBlank(condition.get("bgbtuc002"))) {
                result.set("success", false);
                result.set("message", "bgbtuc002(年度)不能为空");
                return result;
            }

            int deleteCount = dsdataMapper.deleteBgbtucByCondition(condition);
            result.set("success", true);
            result.set("deleteCount", deleteCount);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    private boolean isBlank(Object val) {
        if (val == null) return true;
        if (val instanceof String) return ((String) val).trim().isEmpty();
        return false;
    }

    /** 判断是否为合法数字（用于校验 NUMBER 型列，避免 Oracle ORA-01722） */
    private boolean isNumeric(String val) {
        if (val == null) return false;
        String t = val.trim();
        if (t.isEmpty()) return false;
        try {
            new BigDecimal(t);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 账号认证接口
     * 前端 POST /auth
     * 请求体 JSON: { "username": "账号", "password": "密码" }
     * 返回: { "flag": 1, "userName": 姓名, "deptNo": 部门编号, "deptName": 部门名称 } 密码匹配
     *      / { "flag": 0 } 密码不匹配或异常
     */
    @PostMapping("/auth")
    public JSONObject auth(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();

        String username = getString(request, "username");
        String password = getString(request, "password");

        if (username == null || username.isEmpty() || password == null || password.isEmpty()) {
            result.set("flag", 0);
            result.set("message", "用户名或密码不能为空");
            return result;
        }

        try {
            // 构建请求 ERP API 的 JSON
            JSONObject erpRequest = new JSONObject();
            erpRequest.set("key", "F8B78770712B4580AFC84BA9E35297DE");
            erpRequest.set("type", "sync");

            JSONObject host = new JSONObject();
            host.set("prod", "OA");
            host.set("ip", "192.168.0.84");
            host.set("lang", "zh_CN");
            host.set("acct", "tiptop");
            host.set("timestamp", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()));
            erpRequest.set("host", host);

            JSONObject service = new JSONObject();
            service.set("prod", "T100");
            service.set("name", "user-pass");
            service.set("ip", "192.168.0.80");
            service.set("id", "topprd");
            erpRequest.set("service", service);

            JSONObject datakey = new JSONObject();
            datakey.set("EntId", "60");
            datakey.set("CompanyId", "NBYL");
            erpRequest.set("datakey", datakey);

            JSONObject payload = new JSONObject();
            JSONObject stdData = new JSONObject();
            JSONObject parameter = new JSONObject();
            parameter.set("gzxd001", username);
            stdData.set("parameter", parameter);
            payload.set("std_data", stdData);
            erpRequest.set("payload", payload);

            // 调用 ERP API
            String erpResponse = HttpUtil.post("http://192.168.0.80/wstopprd/ws/r/awsp920",
                    erpRequest.toString());

            // 解析返回 JSON，提取 r_mm（密码）
            JSONObject erpJson = new JSONObject(erpResponse);
            String erpPassword = erpJson.getJSONObject("payload")
                    .getJSONObject("std_data")
                    .getJSONObject("parameter")
                    .getStr("r_mm");

            if (erpPassword == null) {
                result.set("flag", 0);
                result.set("message", "ERP 未返回密码");
                return result;
            }

            // 比较密码
            if (password.equals(erpPassword)) {
                result.set("flag", 1);
                // 认证通过后查询用户所属部门（ooag_t + ooefl_t）
                Map<String, Object> deptParams = new HashMap<>();
                deptParams.put("username", username);
                Map<String, Object> dept = dsdataMapper.queryAuthDept(deptParams);
                if (dept != null) {
                    result.set("userName", dept.get("userName"));
                    result.set("deptNo", dept.get("deptNo"));
                    result.set("deptName", dept.get("deptName"));
                } else {
                    result.set("userName", "");
                    result.set("deptNo", "");
                    result.set("deptName", "");
                }
            } else {
                result.set("flag", 0);
            }
        } catch (Exception e) {
            result.set("flag", 0);
            result.set("message", "认证服务异常: " + e.getMessage());
            e.printStackTrace();
        }

        return result;
    }

    /**
     * 预算与实际差异明细表
     * 前端 POST /queryBudgetActualVariance
     * 请求体 JSON 示例：
     * {
     *     "token": "xxx",
     *     "ent": "60",          // 账套，默认 60
     *     "site": "NBYL",       // 账别，默认 NBYL
     *     "year": "2026",       // 年度
     *     "dept": "...",        // 部门（模糊匹配），可选
     *     "subjectName": "...", // 科目名称（模糊匹配），可选
     *     "summary": "..."      // 摘要（模糊匹配），可选
     * }
     */
    @PostMapping("/queryBudgetActualVariance")
    public JSONObject queryBudgetActualVariance(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            String year = getString(request, "year");
            String dept = getString(request, "dept");
            String subjectName = getString(request, "subjectName");
            String summary = getString(request, "summary");

            System.out.println("[queryBudgetActualVariance] params: ent=" + ent
                    + ", site=" + site + ", year=" + year + ", dept=" + dept
                    + ", subjectName=" + subjectName + ", summary=" + summary);

            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            params.put("year", year);
            if (!isBlank(dept)) params.put("dept", dept);
            if (!isBlank(subjectName)) params.put("subjectName", subjectName);
            if (!isBlank(summary)) params.put("summary", summary);

            List<Map<String, Object>> list = dsdataMapper.queryBudgetActualVariance(params);

            JSONArray data = new JSONArray();
            for (Map<String, Object> row : list) {
                JSONObject item = new JSONObject();
                for (Map.Entry<String, Object> entry : row.entrySet()) {
                    String key = entry.getKey();
                    Object value = entry.getValue();
                    // 统一差异月份字段为两位：差异1月 -> 差异01月
                    if (key.matches("差异\\d+月")) {
                        String month = key.replaceAll("[^\\d]", "");
                        key = "差异" + String.format("%02d", Integer.parseInt(month)) + "月";
                    }
                    // 合计字段名统一
                    if ("预算合计金额".equals(key)) {
                        key = "预算合计";
                    } else if ("实际合计金额".equals(key)) {
                        key = "实际合计";
                    } else if ("合计差异金额".equals(key)) {
                        key = "合计差异";
                    }
                    // 数值列如果为 null 输出 0，避免字段丢失
                    if (value == null && (key.startsWith("实际") || key.startsWith("预算")
                            || key.startsWith("差异") || key.endsWith("合计"))) {
                        value = 0;
                    }
                    item.set(key, value);
                }
                data.add(item);
            }

            result.set("success", true);
            result.set("data", data);
            result.set("total", data.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 预算采购核价分析报表
     * 前端 POST /queryBudgetPurchaseAnalysis
     * 请求体 JSON 示例：
     * {
     *     "token": "xxx",
     *     "ent": "60",          // 账套 APBAENT，默认 60
     *     "site": "NBYL",       // 据点 APBBCOMP，默认 NBYL
     *     "lang": "zh_CN",      // 语言 imaal002，默认 zh_CN
     *     "year": "2026",       // 年度
     *     "month": "8"          // 月份
     * }
     * 返回: { "success": true, "data": [...], "total": n }
     * 数据列: 年 月 品号 品名 规格 分群号 分群名 采购单号 入库单号 供应商 供应商名称
     *         对账数量 单位 实际采购含税单价 参考供应商 预算采购含税单价
     *         采购价差 偏差率 差异额
     */
    @PostMapping("/queryBudgetPurchaseAnalysis")
    public JSONObject queryBudgetPurchaseAnalysis(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            String lang = getString(request, "lang");
            if (isBlank(lang)) lang = "zh_CN";
            String year = getString(request, "year");
            String month = getString(request, "month");

            System.out.println("[queryBudgetPurchaseAnalysis] params: ent=" + ent
                    + ", site=" + site + ", lang=" + lang + ", year=" + year + ", month=" + month);

            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            params.put("lang", lang);
            if (!isBlank(year)) params.put("year", year);
            if (!isBlank(month)) params.put("month", month);

            List<Map<String, Object>> list = dsdataMapper.queryBudgetPurchaseAnalysis(params);

            JSONArray data = new JSONArray();
            for (Map<String, Object> row : list) {
                JSONObject item = new JSONObject();
                for (Map.Entry<String, Object> entry : row.entrySet()) {
                    item.set(entry.getKey(), entry.getValue());
                }
                data.add(item);
            }

            result.set("success", true);
            result.set("data", data);
            result.set("total", data.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 根据订单品号递归展开 BOM，返回树形结构（用于前端树形目录显示）
     * 前端 POST /queryOrderBom
     * 请求体 JSON 示例：
     * {
     *     "token": "xxx",          // 会被忽略
     *     "ent": "60",             // 账套，默认 60
     *     "site": "NBYL",          // 据点，默认 NBYL
     *     "xmdddocno": "SO-001",   // 订单单号，可选
     *     "xmdd001": "A-001",      // 品号，可选
     *     "x_flag": "Y"            // 是否展示虚拟件(imaa004='X')：默认 Y 展示；N 不展示，其下阶子件向上提升
     * }
     * 关联工单主表 sfaa_t（条件：sfaaent=ent and sfaasite=site and sfaa022=订单号
     *   and sfaa023=订单序号 and sfaa010=bmba003），每个节点附加：
     *   sfaadocno(工单号)、sfaa068(站点)、sfaa019(预计开工日)、sfaa020(预计完工日)、
     *   sfaa012(生产数量)、sfaa050(入库数量)、sfaastus(状态码)、ooefl003(成本中心名)
     *   同一品号命中多张工单（一对多）时合并：sfaadocno 多个单号空格分隔；sfaa019 取最早；
     *   sfaa020 取最晚；sfaa012/sfaa050 求和；sfaa068/sfaastus/ooefl003 取第一条
     *   未匹配到工单时这些字段为空串
     * 采购件(imaf013='1')额外关联「请购单/采购单」(qgd：pmdb_t/pmda_t/pmdp_t/pmdo_t)，
     *   写入同一组字段：sfaadocno=请购单号(多张空格分隔)、sfaa012=请购数量、sfaa050=收货数量；
     *   条件含订单号/序号(从 pmdb050 解析) + 请购品号=bmba003
     * 采购件的 sfaa019/sfaa020/sfaadocno 继承「最近一个有关联工单的非采购上阶」的工单（最早开工/最晚完工/工单号串）：
     *   采购件由直接上阶自制件展开得到，其需求期间即上阶工单开完工期间；上阶为虚拟件时向上追溯；
     *   上阶无工单时继续向上找；整条链都无工单时保留原请购需求日(pmdb030)与请购单号；
     *   sfaadocno 被工单号覆盖时，请购需求日仍由 pmdb030 单独带回
     * 返回: { "success": true, "tree": [根节点(含children, level)], "flat": [扁平明细], "total": n }
     * 节点字段: 订单品号, bmba001(主件), bmba009(BOM项序), bmba003(元件),
     *         BOM用量, bmba010(单位), 实际用量, 订单需求用量, xmdd011(出货日期), level, children,
     *         imae035(默认成本中心), imae035Name(默认成本中心名),
     *         sfaadocno, sfaa068, sfaa019, sfaa020, sfaa012, sfaa050, sfaastus,
     *         pmdb030(采购件专属：请购单需求日期；=覆盖前暂存的请购单身需求日),
     *         pmdbdocno(采购件专属：请购单号；=覆盖前暂存的 qgd 请购单号，随 sfaadocno 继承上阶工单号后仍保留原值)
     */
    @PostMapping("/queryOrderBom")
    public JSONObject queryOrderBom(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            // ===== 性能打点（排障用，不影响返回数据）=====
            // tXmdd/tSfaaDirect/tSfaaSched/tQgd/tYpgds/tRootDict/tExpand/tSfaguc = 各阶段累计毫秒
            // bomStats = [queryBomChildren 实际DB调用次数, 累计纳秒, 递归节点数]
            final long t0 = System.nanoTime();
            long tXmddMs = 0, tSfaaDirectMs = 0, tSfaaSchedMs = 0, tQgdMs = 0, tYpgdsMs = 0;
            long tRootDictMs = 0, tExpandMs = 0, tSfagucMs = 0;
            long[] bomStats = new long[3];
            // 子件查询缓存：品号 -> queryBomChildren 结果。整棵树（含多个订单行）共用，
            // 同一品号重复出现时只查一次库。ent/site/imaf013/lang 单次请求内恒定，按品号缓存安全
            Map<String, List<Map<String, Object>>> bomCache = new HashMap<>();
            long _tm = 0;
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            String docNo = getString(request, "xmdddocno");
            String itemNo = getString(request, "xmdd001");
            String seq = getString(request, "xmddseq");
            // 备单分支：传入 psabdocno 时根节点改从备单单身 psab_t 取（按备单中的品号展开 BOM），
            // 备单号/序号当作订单号/序号使用：工单关联 sfaa022=备单号、已排数量 sfahuc004=备单号，
            // 与订单来源逻辑完全一致；根节点列名由 queryPsabItems 映射为 xmdd* 后复用原有构建逻辑
            boolean backupMode = !isBlank(getString(request, "psabdocno"));
            boolean openingMode = !backupMode && !isBlank(getString(request, "kdocno"));
            // 销售预测分支（2026-12-06）：预测单号 = 'YL' + xmdcuc003(YYYY/MM/DD)，由前端按左表行传入；
            // xmdcucseq(项次)当订单序号、xmdcuc001 当品号，根节点从 xmdcuc_t 取。
            // 与订单/备单一样把根节点列名映射成 xmdd*，整棵树展开/工单关联/净需求口径完全复用。
            boolean forecastMode = !backupMode && !openingMode && !isBlank(getString(request, "xmdcucdocno"));
            if (backupMode) {
                docNo = getString(request, "psabdocno");
                seq = getString(request, "psabseq");
                itemNo = getString(request, "psab001");
                if (isBlank(seq)) seq = "";
            } else if (forecastMode) {
                docNo = getString(request, "xmdcucdocno");
                seq = getString(request, "xmdcucseq");
                itemNo = getString(request, "xmdcuc001");
                if (isBlank(seq)) seq = "";
            } else if (openingMode) {
                // 期初数据：表 K 的 A/B/C 当作订单号/序号/品号，根节点按 C 品号展开
                docNo = getString(request, "kdocno");
                seq = getString(request, "kseq");
                itemNo = getString(request, "kitem");
                if (isBlank(seq)) seq = "";
            }
            String imaf013 = getString(request, "imaf013");
            // x_flag：是否展示虚拟件（imaa004='X'）。'N'=不展示（下阶子件向上提升），其它/不传=展示
            String xFlag = getString(request, "x_flag");
            if (isBlank(xFlag)) xFlag = "Y";
            String lang = getString(request, "lang");
            if (isBlank(lang)) lang = "zh_CN";

            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            if (backupMode) {
                if (!isBlank(docNo)) params.put("psabdocno", docNo);
                if (!isBlank(itemNo)) params.put("psab001", itemNo);
                if (!isBlank(seq)) params.put("psabseq", seq);
            } else if (forecastMode) {
                // 2026-12-08 性能优化 E：非合并后台批量传 forecastKeys，仅取勾选行；
                // 未传时维持 2026-12-07 的三键+交货日收窄口径。
                if (!isBlank(docNo)) params.put("xmdcucdocno", docNo);
                Object rawForecastKeys = request.get("forecastKeys");
                if (rawForecastKeys instanceof List && !((List<?>) rawForecastKeys).isEmpty()) {
                    params.put("forecastKeys", rawForecastKeys);
                } else {
                    if (!isBlank(itemNo)) params.put("xmdcuc001", itemNo);
                    if (!isBlank(seq)) params.put("xmdcucseq", seq);
                    String shipDate = getStringAny(request, "xmdcuc002", "xmdd011");
                    if (!isBlank(shipDate)) params.put("xmdcuc002", shipDate);
                }
            } else if (openingMode) {
                if (!isBlank(docNo)) params.put("kdocno", docNo);
                if (!isBlank(itemNo)) params.put("kitem", itemNo);
                if (!isBlank(seq)) params.put("kseq", seq);
            } else {
                if (!isBlank(docNo)) params.put("xmdddocno", docNo);
                if (!isBlank(itemNo)) params.put("xmdd001", itemNo);
                if (!isBlank(seq)) params.put("xmddseq", seq);
            }

            _tm = System.nanoTime();
            List<Map<String, Object>> orderItems;
            if (backupMode) orderItems = dsdataMapper.queryPsabItems(params);
            else if (forecastMode) {
                // 展开行数列(xmdcuc005)按数据字典探测后再让 SQL 引用，未同步时 BOM 展开照常
                detectXmdcucExpandedRows();
                Object rawForecastKeys = params.get("forecastKeys");
                if (rawForecastKeys instanceof List) {
                    // 2026-12-08：按 500 键分批，避免 OR 链过长；仍只取勾选行。
                    orderItems = new ArrayList<>();
                    List<?> keys = (List<?>) rawForecastKeys;
                    for (int from = 0; from < keys.size(); from += 500) {
                        Map<String, Object> keyParams = new HashMap<>(params);
                        keyParams.put("forecastKeys", new ArrayList<>(keys.subList(from, Math.min(from + 500, keys.size()))));
                        List<Map<String, Object>> part = dsdataMapper.queryXmdcucItemsByKeys(keyParams);
                        if (part != null) orderItems.addAll(part);
                    }
                } else {
                    orderItems = dsdataMapper.queryXmdcucItems(params);
                }
            }
            else if (openingMode) orderItems = orderMapper.queryKItems(params);
            else orderItems = dsdataMapper.queryXmddItems(params);
            tXmddMs = (System.nanoTime() - _tm) / 1_000_000;

            // 2026-12-08 性能优化 E/F：批量展开时所有根节点品号字典一次预取；
            // 主件品号(parentItem)来自 Excel 透传、不在预测表里，按行键传入避免整单共用一个代表值。
            Map<String, Map<String, String>> forecastRootDict = null;
            Map<String, Object> parentItemByKey = new HashMap<>();
            if (forecastMode) {
                Set<String> rootItemSet = new LinkedHashSet<>();
                for (Map<String, Object> oi : orderItems) {
                    String ri = stringValueIgnoreCase(oi, "xmdd001");
                    if (!isBlank(ri)) rootItemSet.add(ri.trim());
                }
                long _rootDictTm = System.nanoTime();
                forecastRootDict = loadForecastRootDict(ent, site, lang, new ArrayList<>(rootItemSet));
                tRootDictMs += (System.nanoTime() - _rootDictTm) / 1_000_000;
                Object rawParent = request.get("parentItemByKey");
                if (rawParent instanceof Map) parentItemByKey = (Map<String, Object>) rawParent;
            }

            JSONArray tree = new JSONArray();
            JSONArray flat = new JSONArray();

            // 按「订单号+订单序号」预先查出该订单的全部工单，按生产料号 sfaa010 建索引（整棵树只查一次）。
            // 同一品号可能对应多张工单（一对多），全部保留。优先级：
            //   1) 关联「工单计划排程档 sfahuc_t」(scheduleIndex) —— 高优先级
            //   2) 直接关联 sfaa_t (directIndex) —— 当某品号在排程档无记录时退回使用
            Map<String, List<Map<String, Object>>> sfaaIndex = new HashMap<>();
            Map<String, List<Map<String, Object>>> qgdIndex = new HashMap<>();  // 品号 -> 采购件请购/采购关联(整树只查一次)
            Map<String, BigDecimal> ypgdsByItem = new HashMap<>();   // 品号 -> 已排工单数量(ypgds)
            // 只展开采购件（imaf013='1'）标记保留：仅用于日志/语义区分。
            // 注意：工单索引 sfaaIndex 必须「始终构建」——采购件的 sfaa019/sfaa020/sfaadocno
            // 要继承「最近非采购上阶」的工单信息，跳过查询会导致继承链为空、
            // 采购件 sfaadocno 退回请购单号（与 pmdbdocno 相同）
            boolean onlyPurchase = "1".equals(imaf013);
            if (!isBlank(docNo)) {
                Map<String, Object> sfaaParams = new HashMap<>();
                sfaaParams.put("ent", ent);
                sfaaParams.put("site", site);
                sfaaParams.put("orderNo", docNo);
                sfaaParams.put("lang", lang);
                if (!isBlank(seq)) {
                    sfaaParams.put("orderSeq", seq);
                }

                // 1) 直接关联工单（sfaa_t，按来源单号/序号）—— 低优先级
                _tm = System.nanoTime();
                List<Map<String, Object>> sfaaRows = dsdataMapper.querySfaaByOrder(sfaaParams);
                tSfaaDirectMs = (System.nanoTime() - _tm) / 1_000_000;
                Map<String, List<Map<String, Object>>> directIndex = new HashMap<>();
                if (sfaaRows != null) {
                    for (Map<String, Object> r : sfaaRows) {
                        String item010 = stringValueIgnoreCase(r, "sfaa010");
                        if (!isBlank(item010)) {
                            directIndex.computeIfAbsent(item010, k -> new ArrayList<>()).add(r);
                        }
                    }
                }

                // 2) 关联工单计划排程档（sfahuc_t -> sfaa_t）—— 高优先级
                _tm = System.nanoTime();
                List<Map<String, Object>> scheduleRows = dsdataMapper.querySfaaBySchedule(sfaaParams);
                tSfaaSchedMs = (System.nanoTime() - _tm) / 1_000_000;
                Map<String, List<Map<String, Object>>> scheduleIndex = new HashMap<>();
                if (scheduleRows != null) {
                    for (Map<String, Object> r : scheduleRows) {
                        String item010 = stringValueIgnoreCase(r, "sfaa010");
                        if (!isBlank(item010)) {
                            scheduleIndex.computeIfAbsent(item010, k -> new ArrayList<>()).add(r);
                        }
                    }
                }

                // 3) 合并：优先取计划排程档；该品号无排程记录时退回直接关联工单
                Set<String> allItems = new HashSet<>();
                allItems.addAll(directIndex.keySet());
                allItems.addAll(scheduleIndex.keySet());
                for (String item : allItems) {
                    List<Map<String, Object>> primary = scheduleIndex.get(item);
                    if (primary != null && !primary.isEmpty()) {
                        sfaaIndex.put(item, primary);
                    } else {
                        sfaaIndex.put(item, directIndex.get(item));
                    }
                }

                System.out.println("[queryOrderBom] 工单索引: 订单号=" + docNo + ", 序号=" + seq
                        + ", 只展开采购件=" + onlyPurchase
                        + ", 排程档工单数=" + (scheduleRows == null ? 0 : scheduleRows.size())
                        + ", 直接关联工单数=" + (sfaaRows == null ? 0 : sfaaRows.size())
                        + ", 合并后品号数=" + sfaaIndex.size());

                // 3.5) 采购件关联请购单/采购单（qgd）：按请购品号(pmdb004)建索引，整棵树只查一次
                //      无论是否只展开采购件都需要（采购件正是靠它取请购/采购关联）
                Map<String, Object> qgdParams = new HashMap<>();
                qgdParams.put("ent", ent);
                qgdParams.put("site", site);
                qgdParams.put("orderNo", docNo);
                qgdParams.put("lang", lang);
                if (!isBlank(seq)) {
                    qgdParams.put("orderSeq", seq);
                }
                _tm = System.nanoTime();
                List<Map<String, Object>> qgdRows = dsdataMapper.queryQgd(qgdParams);
                tQgdMs = (System.nanoTime() - _tm) / 1_000_000;
                if (qgdRows != null) {
                    for (Map<String, Object> r : qgdRows) {
                        String item = stringValueIgnoreCase(r, "itemNo");
                        if (!isBlank(item)) {
                            qgdIndex.computeIfAbsent(item, k -> new ArrayList<>()).add(r);
                        }
                    }
                }
                // 4) 该订单各品号已排工单数量（ypgds = sum(sfahuc003)），用于计算订单可排数量 ddkpsj
                //    ↓ 仅在不「只展开采购件」时查询：采购件无工单，ddkpsj 恒为 需求数-0，无需此查询
                if (!onlyPurchase) {
                Map<String, Object> ypgdsParams = new HashMap<>();
                ypgdsParams.put("sfahucent", ent);
                ypgdsParams.put("sfahucsite", site);
                ypgdsParams.put("sfahuc004", docNo);
                if (!isBlank(seq)) {
                    ypgdsParams.put("sfahuc005", seq);
                }
                _tm = System.nanoTime();
                List<Map<String, Object>> ypgdsRows = sfaaMapper.queryOrderScheduledQtyByItem(ypgdsParams);
                tYpgdsMs = (System.nanoTime() - _tm) / 1_000_000;
                if (ypgdsRows != null) {
                    for (Map<String, Object> r : ypgdsRows) {
                        String item002 = stringValueIgnoreCase(r, "sfahuc002");
                        if (!isBlank(item002)) {
                            ypgdsByItem.put(item002, toBigDecimal(getValueIgnoreCase(r, "ypgds")));
                        }
                    }
                }
                }
            }

            for (Map<String, Object> item : orderItems) {
                String rootItem = stringValueIgnoreCase(item, "xmdd001");
                // 主件品号(上阶品号)：Excel 透传不落预测表；整单批量展开时按行键取回，避免共用代表行
                String rootParentItem = stringValueIgnoreCase(item, "parentItem");
                String orderDocNo = stringValueIgnoreCase(item, "xmdddocno");
                String orderSeq = stringValueIgnoreCase(item, "xmddseq");
                BigDecimal orderQty = toBigDecimal(getValueIgnoreCase(item, "xmdd005"));
                String shipDate = stringValueIgnoreCase(item, "xmdd011");
                if (isBlank(rootItem)) continue;
                if (isBlank(rootParentItem) && !parentItemByKey.isEmpty()) {
                    String parentKey = orderDocNo + "|" + orderSeq + "|" + rootItem + "|" + shipDate;
                    rootParentItem = strVal(parentItemByKey, parentKey);
                }

                // 2026-12-08 性能优化 F：批量预取命中直接用内存字典；未命中/失败回退原单行查询。
                String rootIm013, rootUnit, rootImaal003, rootImaal004, rootIm035, rootIm035Name;
                Map<String, String> rootDict = forecastRootDict == null ? null : forecastRootDict.get(rootItem);
                if (rootDict != null) {
                    rootIm013 = rootDict.getOrDefault("imaf013", "");
                    rootUnit = rootDict.getOrDefault("unit", "");
                    rootImaal003 = rootDict.getOrDefault("imaal003", "");
                    rootImaal004 = rootDict.getOrDefault("imaal004", "");
                    rootIm035 = rootDict.getOrDefault("imae035", "");
                    rootIm035Name = rootDict.getOrDefault("imae035Name", "");
                } else {
                    _tm = System.nanoTime();   // 根节点 3 次字典查询（补货策略/单位/品名规格/成本中心）
                    Map<String, Object> rootIm = dsdataMapper.queryItemIm(ent, site, rootItem);
                    rootIm013 = (rootIm == null) ? "" : stringValueIgnoreCase(rootIm, "imaf013");
                    // 2026-12-07：根节点「单位」取品号主档 imaa006（随上面查询一并带回，不额外查库）
                    rootUnit = (rootIm == null) ? "" : stringValueIgnoreCase(rootIm, "unit");
                    Map<String, Object> rootDesc = dsdataMapper.queryItemDesc(ent, lang, rootItem);
                    rootImaal003 = (rootDesc == null) ? "" : stringValueIgnoreCase(rootDesc, "imaal003");
                    rootImaal004 = (rootDesc == null) ? "" : stringValueIgnoreCase(rootDesc, "imaal004");
                    Map<String, Object> rootCC = dsdataMapper.queryItemCostCenter(ent, site, rootItem, lang);
                    rootIm035 = (rootCC == null) ? "" : stringValueIgnoreCase(rootCC, "imae035");
                    rootIm035Name = (rootCC == null) ? "" : stringValueIgnoreCase(rootCC, "imae035Name");
                    tRootDictMs += (System.nanoTime() - _tm) / 1_000_000;
                }

                // 根节点：订单品号本身，实际用量=1
                JSONObject root = new JSONObject();
                root.set("订单号", orderDocNo);
                root.set("订单序号", orderSeq);
                root.set("订单品号", rootItem);
                // 2026-12-06 右表「最上层品号」列：根节点本身即最上层，对应 xmdduc_t.xmdduc009
                root.set("xmdduc009", rootItem);
                // 主件品号(上阶品号)：2026-12-06 新增，采购件成本中心取它的 imae035
                root.set("parentItem", rootParentItem);
                root.set("imaf013", rootIm013);
                root.set("imaal003", rootImaal003);
                root.set("imaal004", rootImaal004);
                root.set("xmdd011", shipDate);
                root.set("imae035", rootIm035);
                root.set("imae035Name", rootIm035Name);
                root.set("bmba001", rootItem);
                root.set("bmba009", "");
                root.set("bmba003", rootItem);
                root.set("BOM用量", BigDecimal.ONE);
                root.set("bmba010", "");
                root.set("实际用量", BigDecimal.ONE);
                root.set("订单需求用量", orderQty.setScale(0, RoundingMode.HALF_UP));
                // 2026-12-07：根节点单位 = 品号主档 imaa006，与 BOM 子件行同口径
                root.set("unit", rootUnit);
                root.set("level", 1);
                // 关联工单（按生产料号 sfaa010 = 根节点品号匹配）
                attachSfaaInfo(root, sfaaIndex, qgdIndex, rootItem);
                // 订单可排数量 ddkpsj = 订单需求用量 - 已排工单量(ypgds)，均取整数
                attachDdkpsj(root, orderQty, ypgdsByItem, rootItem);
                JSONArray children = new JSONArray();
                root.set("children", children);
                tree.add(root);

                // 根节点同时加入扁平明细
                JSONObject flatRoot = buildFlatNode(orderDocNo, orderSeq, rootItem, rootItem, "", rootItem,
                        BigDecimal.ONE, "", BigDecimal.ONE, orderQty, 1, shipDate);
                // 同上：imaf013 先写入，attachSfaaInfo 才能按采购件取请购/采购关联
                flatRoot.set("imaf013", rootIm013);
                attachSfaaInfo(flatRoot, sfaaIndex, qgdIndex, rootItem);
                attachDdkpsj(flatRoot, orderQty, ypgdsByItem, rootItem);
                flatRoot.set("imaal003", rootImaal003);
                flatRoot.set("imaal004", rootImaal004);
                // 2026-12-07：根节点平铺行单位与树节点同口径，取品号主档 imaa006
                flatRoot.set("unit", rootUnit);
                flatRoot.set("xmdd011", shipDate);
                flatRoot.set("imae035", rootIm035);
                flatRoot.set("imae035Name", rootIm035Name);
                flat.add(flatRoot);

                // 从第一层 BOM 开始递归下展
                // 初始继承日期 = 根品号（订单品号，通常为自制件）自身工单的开完工日期
                String[] rootDates = mergedSfaaDates(sfaaIndex, rootItem);
                _tm = System.nanoTime();
                expandBomTree(ent, site, orderDocNo, orderSeq, shipDate, rootItem, rootItem, BigDecimal.ONE, orderQty,
                        children, flat, 2, new HashSet<>(), sfaaIndex, qgdIndex, ypgdsByItem, imaf013, xFlag, lang,
                        rootDates == null ? "" : rootDates[0], rootDates == null ? "" : rootDates[1],
                        rootDates == null ? "" : rootDates[2], rootIm035, rootIm035Name, bomStats, bomCache);
                tExpandMs += (System.nanoTime() - _tm) / 1_000_000;
            }

            // 展开完成后：按 订单号+订单序号+品号 合计「订单需求用量」，写入/更新 sfaguc_t.sfaguc003（需求总数）。
            // 2026-11-25 主键扩品号：原来只按订单+序号会把同序号下多个品号合并为一行，
            // 现在按 订单号|序号|品号 分组，品号取 BOM 节点品号(bmba003)，根节点取「订单品号」，写库失败不影响 BOM 返回。
            _tm = System.nanoTime();
            // 2026-12-07 性能优化 C：销售预测计算/查询不需要 sfaguc_t 需求汇总和 sfamuc_t 阶数回写，
            // 原实现每行展开都做 findByKey+INSERT/UPDATE（每键 2 次 SQL），3549 行放大成上万次往返；
            // 仅 forecastMode 跳过这两段，订单/备单/期初来源口径不变。
            if (!forecastMode) {
            try {
                Map<String, BigDecimal> demandByKey = new LinkedHashMap<>();
                Map<String, String[]> keyParts = new LinkedHashMap<>();
                for (int i = 0; i < flat.size(); i++) {
                    JSONObject node = flat.getJSONObject(i);
                    String orderNo = node.getStr("订单号");
                    if (isBlank(orderNo)) continue;
                    String orderSeq = node.getStr("订单序号");
                    String bomItemNo = node.getStr("bmba003");
                    if (isBlank(bomItemNo)) bomItemNo = node.getStr("订单品号");
                    String key = orderNo + "|" + orderSeq + "|" + (bomItemNo == null ? "" : bomItemNo);
                    BigDecimal demandQty = toBigDecimal(node.get("订单需求用量"));
                    demandByKey.merge(key, demandQty, BigDecimal::add);
                    keyParts.putIfAbsent(key, new String[]{orderNo, orderSeq, bomItemNo});
                }
                for (Map.Entry<String, BigDecimal> entry : demandByKey.entrySet()) {
                    String[] p = keyParts.get(entry.getKey());
                    upsertSfagucDemand(ent, site, p[0], p[1], p[2], entry.getValue());
                }
            } catch (Exception ex) {
                System.out.println("[queryOrderBom] 汇总订单需求用量写入 sfaguc_t 失败: " + ex.getMessage());
            }

            // 2026-11-25 追加：按 订单号+订单序号 统计 BOM 展开节点总行数，回写 sfamuc_t.sfamuc014（阶数）。
            // 用途：判断主计划是否发放完成（部分发放场景：已发放行数 < 总行数）。
            // 注意：DDL(sql/sfamuc014_alter.sql) 未执行时字段不存在，回写会失败——只打日志，不影响 BOM 返回。
            try {
                Map<String, Integer> rowCountByOrder = new LinkedHashMap<>();
                for (int i = 0; i < flat.size(); i++) {
                    JSONObject node = flat.getJSONObject(i);
                    String orderNo = node.getStr("订单号");
                    if (isBlank(orderNo)) continue;
                    String orderSeq = node.getStr("订单序号");
                    String ok = orderNo + "|" + orderSeq;
                    rowCountByOrder.merge(ok, 1, Integer::sum);
                }
                for (Map.Entry<String, Integer> entry : rowCountByOrder.entrySet()) {
                    String[] parts = entry.getKey().split("\\|", -1);
                    sfamucMapper.updateLevelCountByOrder(ent, site, parts[0], parts[1], entry.getValue());
                }
            } catch (Exception ex) {
                System.out.println("[queryOrderBom] 回写 sfamuc_t.sfamuc014 阶数失败(字段是否已建?): " + ex.getMessage());
            }
            } // 2026-12-07：end if (!forecastMode)，销售预测跳过 sfaguc/sfamuc 回写
            tSfagucMs = forecastMode ? 0 : (System.nanoTime() - _tm) / 1_000_000;

            // 预计结存量：AMRP 版本 psoz001 默认 PMC，取最近计划后按料号汇总 SUM(psoz036)，写到节点 stockQty
            // 2026-12-07 性能优化 A/C：原 timing 在库存查询之前就计算 totalMs，漏掉了最慢的一段；
            // 现在把库存查询纳入打点，并在 calculateSfaluc 里复用节点 stockQty，避免一次计算重复扫 psoz_t。
            long _stockTm = System.nanoTime();
            Map<String, BigDecimal> stockQtyMap = loadStockQtyMap(ent, site, getString(request, "psoz001"));
            long stockMs = (System.nanoTime() - _stockTm) / 1_000_000;
            attachStockQty(tree, stockQtyMap);
            attachStockQty(flat, stockQtyMap);

            // 「只展开采购件」节点过滤在下面分支处理；虚拟件（x_flag='N'）一律不返回
            // ===== 性能打点汇总：写入返回体 timing（Postman 直接可见）+ 服务器日志 =====
            long bomQueryMs = bomStats[1] / 1_000_000;
            JSONObject timing = new JSONObject();
            timing.set("xmddMs", tXmddMs);
            timing.set("sfaaDirectMs", tSfaaDirectMs);
            timing.set("sfaaSchedMs", tSfaaSchedMs);
            timing.set("qgdMs", tQgdMs);
            timing.set("ypgdsMs", tYpgdsMs);
            timing.set("rootDictMs", tRootDictMs);
            timing.set("expandMs", tExpandMs);
            timing.set("bomQueryMs", bomQueryMs);              // queryBomChildren 累计（expandMs 的子集）
            timing.set("bomQueryCount", bomStats[0]);          // queryBomChildren 实际DB调用次数
            timing.set("bomNodeCount", bomStats[2]);           // 递归节点数（与上一值对比可见重复查询量）
            timing.set("sfagucWriteMs", tSfagucMs);
            timing.set("stockMs", stockMs);                    // 2026-12-07：预计结存查询，原先未计入 totalMs
            timing.set("totalMs", (System.nanoTime() - t0) / 1_000_000);
            System.out.println("[queryOrderBom][TIMING] " + timing.toString());

            boolean hideVirtual = "N".equalsIgnoreCase(String.valueOf(xFlag).trim());
            if ("1".equals(imaf013)) {
                // 2026-12-07 修复：原逻辑只保留 imaf013='1'(采购件)，把委外件('3')一起过滤掉了，
                // 导致用户反馈「计算后没有委外件品号」。委外件与采购件同属外发性质（计算里 purchaseLike 口径），
                // 选择「采购件」筛选时也应包含委外件，与 queryBomChildren 的 IN('2','3') 自制口径对称。
                JSONArray only = new JSONArray();
                for (int i = 0; i < flat.size(); i++) {
                    JSONObject n = flat.getJSONObject(i);
                    String nodeIm013 = n.getStr("imaf013");
                    if (!"1".equals(nodeIm013) && !"3".equals(nodeIm013)) continue;
                    if (hideVirtual && isVirtualNode(n)) continue;   // 兜底：虚拟件一律剔除
                    // flat 节点本身不含 children，直接复用其对象即可平铺展示
                    only.add(n);
                }
                result.set("success", true);
                result.set("tree", only);
                result.set("flat", only);
                result.set("total", only.size());
                result.set("timing", timing);
            } else {
                // 兜底清理：正常流程虚拟件在递归阶段已跳过（其下阶已向上提升），
                // 此处再剔除一次，保证「勾选不展示虚拟件 → 无论补货策略是什么都不展示」
                JSONArray outTree = hideVirtual ? stripVirtual(tree) : tree;
                JSONArray outFlat = hideVirtual ? stripVirtual(flat) : flat;
                result.set("success", true);
                result.set("tree", outTree);
                result.set("flat", outFlat);
                result.set("total", outTree.size());
                result.set("timing", timing);
            }
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 需求评审「计算」：复用 /queryOrderBom 的 BOM 展开结果，自上而下倒推日期与净需求，写入 sfaluc_t。
     *
     * 入参：ent/site/订单号(xmdddocno)/订单序号(xmddseq)/品号(xmdd001)，备单来源传 psabdocno/psabseq/psab001；
     *      销售预测来源(source='forecast')时上述三键来自 xmdcuc_t：单号='YL'+开单日(YYYY/MM/DD)、
     *      序号=xmdcucseq(项次)、品号=xmdcuc001、数量=xmdcuc004（2026-12-06 新增）；
     *      x_flag='N' 不展示虚拟件（与左表一致）。
     * 规则：
     *   1) 当阶预计完工 sfaluc013 = 父级预计完工 - 1 天；无父级（订单根）时父级取订单交期；
     *   2) 自制/委外：预计开工 sfaluc012 = 完工 - 固定前置(imae071)
     *      - 净需求*变动前置(imae072)/变动批量(imae073)（批量与前置均 >0 时才计算）；
     *      需求日期 sfaluc006 = 预计开工；
     *   3) 采购件与委外件：需求日期 sfaluc006 = 父级预计开工 - 交货前置(imaf171) - 到厂前置(imaf172)；
     *      采购件不写 sfaluc012/013，委外件仍写预计开完工；
     *   4) 净需求 sfaluc016 = 订单需求用量 - 预计结存 SUM(psoz036)，下限 0；
     *      预计结存只取 AMRP 版本 psoz001（默认 PMC）+ 最近一个计划 psoz002（按时间生成的编号，MAX），料号取 psoz038；
     *      采购件再按最小采购量(imaf146)与采购单位批量(imaf145)向上取整。
     * 写入前按 账套+据点+订单号+订单序号 删除旧结果，整体事务。
     * 2026-12-06：销售预测来源额外写预算结果档 xmdduc_t——每个预测行（BOM 根）一行，
     *   项次=xmdcucseq、品号=xmdcuc001、主件品号(上阶品号)=导入文件的 parentItem(没有则=xmdcuc001)、
     *   数量=xmdcuc004、交货日=xmdcuc002、006/007/008=根节点的 sfaluc006/012/013；sfaluc_t 原写入不变。
     *   成本中心：采购件(imaf013='1')取上阶品号(主件品号)的 imae035，自制/委外取自身 imae035。
     *   009=最上层品号：取 BOM 最上层料号，即预测表对应料号 xmdcuc001（根节点 bmba003/订单品号），
     *   用户 2026-12-06 在 T100 字段设计器新增该列，供下游按顶层料号汇总/匹配使用。
     *   xmdduc_t 主键仅(ent,seq)，重算按项次先删后插；006~008/009 未同步时只写已存在的列。
     * 2026-12-06 追加：xmdcuc_t.xmdcuc005 改存「计算后展开行数」(NUMBER(5,0))，不是主件品号字符串；
     *   本接口按每个预测根节点实际写入的 sfaluc_t 行数回写，前端左表最后一列直接显示该值。
     */
    @PostMapping("/calculateSfaluc")
    public JSONObject calculateSfaluc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            long t0 = System.nanoTime();
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            String docNo = getStringAny(request, "xmdddocno", "docNo", "orderNo");
            String seq = getStringAny(request, "xmddseq", "orderSeq");
            String itemNo = getStringAny(request, "xmdd001", "itemNo");
            String xFlag = getString(request, "x_flag");
            // 与 /queryOrderBom 保持一致：不传默认展示虚拟件（'Y'），传 'N' 才上提隐藏
            if (isBlank(xFlag)) xFlag = "Y";
            // 2026-12-07 计算选项：相同出货日期+相同品号合并为一条（数量汇总、日期取最早/最晚）
            boolean mergeSameItemByShipDate = Boolean.parseBoolean(String.valueOf(request.get("mergeSameItemByShipDate")));
            // 2026-12-08 性能优化 E：后台非合并也按单号整单展开（wideExpand），但不做结果合并。
            // 仅销售预测后台批提交会传该开关，单条「计算」按钮不传，保持原逐行口径。
            boolean batchExpandByDocNo = "forecast".equals(getString(request, "source"))
                    && Boolean.parseBoolean(String.valueOf(request.get("batchExpandByDocNo")));
            boolean wideExpand = mergeSameItemByShipDate || batchExpandByDocNo;
            if (isBlank(docNo)) {
                result.set("success", false);
                result.set("message", "缺少订单号，无法计算");
                return result;
            }

            // 复用 queryOrderBom：与左表完全同一棵 BOM（虚拟件上提、采购件叶子、工单/需求数量口径一致）
            Map<String, Object> bomReq = new HashMap<>(request);
            bomReq.put("ent", ent);
            bomReq.put("site", site);
            bomReq.put("x_flag", xFlag);
            bomReq.put("xmdddocno", docNo);
            // 2026-12-08 性能优化 E：wideExpand=合并模式或后台非合并批量模式。
            // 合并模式按单号取整单（原口径）；非合并批量模式按 forecastKeys 只取勾选行，
            // 两者都一次展开、区别只在展开后是否调用合并步骤。单条「计算」按钮仍按三键收窄。
            if (wideExpand) {
                bomReq.put("xmddseq", "");
                bomReq.put("xmdd001", "");
                if (mergeSameItemByShipDate) bomReq.remove("forecastKeys");
            } else {
                bomReq.put("xmddseq", seq == null ? "" : seq);
                bomReq.put("xmdd001", itemNo == null ? "" : itemNo);
            }
            if ("backup".equals(getString(request, "source"))) {
                bomReq.put("psabdocno", docNo);
                bomReq.put("psabseq", seq == null ? "" : seq);
                bomReq.put("psab001", itemNo == null ? "" : itemNo);
            } else if ("forecast".equals(getString(request, "source"))) {
                // 销售预测：docNo/seq/itemNo 已经按 xmdd* 传入，这里补上预测表列名，
                // 让 /queryOrderBom 走 forecastMode 从 xmdcuc_t 取根节点（数量 xmdcuc004）
                bomReq.put("xmdcucdocno", docNo);
                if (wideExpand) {
                    // 2026-12-08 性能优化 E：合并/后台非合并都按单号取全部预测行，一次展开。
                    // 坑：bomReq 是原始 request 的副本，Worker 已放入 xmdcucseq/xmdcuc001/xmdcuc002，
                    // 不显式 remove 的话 queryXmdcucItems 仍会按代表行收窄，3549 行照样展开 3549 次。
                    bomReq.remove("xmdcucseq");
                    bomReq.remove("xmdcuc001");
                    bomReq.remove("xmdcuc002");
                    bomReq.remove("xmddseq");
                    bomReq.remove("xmdd001");
                    bomReq.remove("xmdd011");
                } else {
                    bomReq.put("xmdcucseq", seq == null ? "" : seq);
                    bomReq.put("xmdcuc001", itemNo == null ? "" : itemNo);
                    // 2026-12-07：计算也按主键第 4 列（预计交货日）定位预测行，避免同项次不同交货日混算
                    String calcShipDate = getStringAny(request, "deliveryDate", "xmdd011");
                    if (!isBlank(calcShipDate)) bomReq.put("xmdcuc002", calcShipDate);
                }
            }
            JSONObject bomRes = queryOrderBom(bomReq);
            if (bomRes == null || !Boolean.TRUE.equals(bomRes.get("success"))) {
                result.set("success", false);
                result.set("message", bomRes == null ? "BOM 展开失败" : bomRes.getStr("message"));
                return result;
            }
            JSONArray tree = bomRes.getJSONArray("tree");
            if (tree == null || tree.isEmpty()) {
                result.set("success", false);
                result.set("message", "未查询到 BOM 结构，无法计算");
                return result;
            }

            // 2026-12-07 性能优化 C：queryOrderBom 已查过预计结存并把 stockQty 挂到 BOM 节点，
            // 这里直接从树收集即可，避免同一次计算对 psoz_t 扫两遍（原第 2 遍在 queryOrderBom 返回后）。
            // 若节点上没有 stockQty（极端兜底路径），再回退原查询，口径不变。
            Map<String, BigDecimal> stockCache = collectStockQtyMap(tree);
            if (stockCache.isEmpty()) {
                String planType = getString(request, "psoz001");
                if (isBlank(planType)) planType = getString(request, "amrpVersion");
                stockCache = loadStockQtyMap(ent, site, planType);
            }

            List<Map<String, Object>> rows = new ArrayList<>();
            Map<String, Map<String, Object>> attrCache = new HashMap<>();
            int[] lineNo = {1};
            String headerShipDate = getStringAny(request, "deliveryDate", "xmdd011");
            // 预算结果档 xmdduc_t（2026-12-06）：仅销售预测来源写，每个预测行（BOM 根）一行。
            // sfaluc_t 的写入口径完全不变；xmdduc_t 的 006~008/009 列未同步时只写已存在的列。
            boolean budgetMode = "forecast".equals(getString(request, "source"));
            boolean budgetDatesReady = budgetMode && detectXmdducExtraColumns();
            // 2026-12-07 销售预测已完全停用 sfaluc_t：xmdduc_t 主键含 010/011/012，
            // 明细列未同步时不能写（否则 ORA-00904/ORA-01400），直接给明确错误而不是静默丢结果。
            if (budgetMode && !OrderSqlProvider.XMDDUC_DETAIL_MODE) {
                result.set("success", false);
                result.set("message", "xmdduc_t 明细列(010~014)或主键(需含010)未就绪，无法计算；请先同步表结构后重启服务");
                return result;
            }
            // 2026-12-06 排查用：实测 xmdduc_t 全表 0 行，这里把开关打到控制台，重算一次即可定位是 source 没到还是探测没过
            System.out.println("[xmdduc_t] 写入开关 source=" + getString(request, "source")
                    + ", budgetMode=" + budgetMode + ", detailMode=" + OrderSqlProvider.XMDDUC_DETAIL_MODE
                    + ", datesReady=" + budgetDatesReady);
            // ent/site 前面有空值兜底赋值，不是 effectively final；lambda 里必须用副本
            final String calcEnt = ent;
            final String calcSite = site;
            List<Map<String, Object>> budgetRows = new ArrayList<>();
            Map<String, String> costCenterCache = new HashMap<>();
            // 2026-12-07 性能优化 C：整棵 BOM 的品号一次性批量预取属性/成本中心，
            // 替代 calculateSfalucNode / 明细节点循环里逐品号查字典（每行几十次往返）。
            Set<String> bomItems = new LinkedHashSet<>();
            collectBomItems(tree, bomItems);
            preloadItemPlanAttrs(calcEnt, calcSite, bomItems, attrCache);
            Set<String> ccItems = new LinkedHashSet<>(bomItems);
            for (int i = 0; i < tree.size(); i++) {
                String rootParent = tree.getJSONObject(i).getStr("parentItem");
                if (!isBlank(rootParent)) ccItems.add(rootParent.trim());
            }
            preloadCostCenters(calcEnt, calcSite, ccItems, costCenterCache);
            // 2026-12-06 计算后展开行数回写：记录每个根节点在 rows 中的起始下标，
            // 循环结束后用「下一个根节点起始下标 - 本节点起始下标」算该预测行自己的行数。
            // 不能直接用 rows.size()：一次计算可能返回多个根节点，必须按行分别回写 xmdcuc005。
            List<Integer> rootRowStarts = new ArrayList<>();
            // 2026-12-06 budgetRows=0 排查：打印树规模与请求三键，区分「没 BOM 根节点」和「根节点键为空」
            System.out.println("[xmdduc_t] 开始展开 tree=" + tree.size() + " 请求三键=" + docNo + "/" + seq + "/" + itemNo);
            for (int i = 0; i < tree.size(); i++) {
                JSONObject root = tree.getJSONObject(i);
                String shipDate = root.getStr("xmdd011");
                if (isBlank(shipDate)) shipDate = headerShipDate;
                LocalDate rootDate = parseSfalucDate(shipDate);
                // 根节点没有父级：父级完工/开工都以订单交期为基准
                int rowStart = rows.size(); // calculateSfalucNode 先写根节点，再递归子件，取 index 即根行
                rootRowStarts.add(rowStart); // 2026-12-06 展开行数回写：本预测行的行数起点
                // 展开本预测行的 BOM；合并模式要跨项次合并，故这里不逐根合并，等全部项次展开后统一处理
                calculateSfalucNode(root, rootDate, rootDate, root.getStr("bmba001"),
                        ent, site, docNo, seq, attrCache, stockCache, rows, lineNo, shipDate);
                if (!budgetMode) continue;
                String item = root.getStr("xmdd001");
                if (isBlank(item)) item = root.getStr("bmba003");
                if (isBlank(item)) item = root.getStr("bmba001");
                // 2026-12-06：预算行为 0 的实测排查——根节点偶发没带 xmdd* 别名，兜底取请求三键，
                // 避免因 queryOrderBom 别名差异导致整批预算结果被跳过。
                if (isBlank(item)) item = itemNo;
                String budgetSeq = root.getStr("xmddseq"); // 项次（xmdcucseq）
                if (isBlank(budgetSeq)) budgetSeq = seq;
                if (isBlank(item) || isBlank(budgetSeq)) {
                    System.out.println("[xmdduc_t] 跳过根节点：xmdd001=" + root.getStr("xmdd001")
                            + ", bmba003=" + root.getStr("bmba003") + ", bmba001=" + root.getStr("bmba001")
                            + ", xmddseq=" + root.getStr("xmddseq") + ", 请求三键=" + docNo + "/" + seq + "/" + itemNo);
                    continue;
                }
                Map<String, Object> rootCalc = rowStart < rows.size() ? rows.get(rowStart) : null;
                // 主件品号(上阶品号)：优先取根节点携带的预测表主件品号；没有则回退为预测品号自身
                String parentItem = root.getStr("parentItem");
                if (isBlank(parentItem)) parentItem = getString(request, "parentItem");
                if (isBlank(parentItem)) parentItem = item;
                // 2026-12-06 用户口径：采购件(imaf013='1')本身没有成本中心，取「上阶品号(主件品号)」的 imae035；
                // 自制/委外仍取自身 imae035。同品号只查一次字典，避免 N 次往返。
                String rootMakeType = root.getStr("imaf013");
                boolean rootPurchase = "1".equals(rootMakeType == null ? "" : rootMakeType.trim());
                String rootCcItem = rootPurchase ? parentItem : item;
                // 2026-12-07 性能优化 C：明细模式下 rootCostCenter 从未被使用（写库取 nodeCostCenter），
                // 原先无条件查一次属于纯浪费；只有老口径才需要它。
                String rootCostCenter = "";
                if (!OrderSqlProvider.XMDDUC_DETAIL_MODE) {
                    rootCostCenter = costCenterCache.computeIfAbsent(rootCcItem, k -> {
                        Map<String, Object> cc = dsdataMapper.queryItemCostCenter(calcEnt, calcSite, k, "zh_CN");
                        return cc == null ? "" : strVal(cc, "imae035");
                    });
                }

                if (OrderSqlProvider.XMDDUC_DETAIL_MODE) {
                    // 2026-12-06 明细模式：xmdduc_t 一行 = 一个 BOM 计算节点，右表不再读 sfaluc_t。
                    // 001/002/006~008/010~014 写本节点结果，003/004/005/009 保留预测行抬头。
                    for (int ri = rowStart; ri < rows.size(); ri++) {
                        Map<String, Object> calc = rows.get(ri);
                        String nodeParent = strVal(calc, "sfaluc001");
                        String nodeItem = strVal(calc, "sfaluc002");
                        boolean nodePurchase = "1".equals(strVal(calc, "makeType"));
                        String nodeCcItem = nodePurchase ? nodeParent : nodeItem;
                        String nodeCostCenter = costCenterCache.computeIfAbsent(nodeCcItem, k -> {
                            Map<String, Object> cc = dsdataMapper.queryItemCostCenter(calcEnt, calcSite, k, "zh_CN");
                            return cc == null ? "" : strVal(cc, "imae035");
                        });
                        Map<String, Object> b = new HashMap<>();
                        b.put("ent", ent);
                        b.put("site", site);
                        b.put("seq", budgetSeq);
                        // 2026-12-06 用户最新口径：明细模式下 xmdduc001=BOM行品号(本阶)，
                        // xmdduc002=订单需求量(BOM 节点的「订单需求用量」，扣库存前)，
                        // 与 xmdduc014 的净需求量(sfaluc016=订单需求-预计结存)不是同一个值。
                        b.put("item", nodeItem);                              // xmdduc001 BOM行品号
                        b.put("parentItem", parentItem);                      // 主件品号 → xmdduc004
                        b.put("qty", strVal(calc, "orderDemandQty"));           // xmdduc002 订单需求量
                        b.put("deliveryDate", shipDate);                      // 预计交货日 → xmdduc003
                        b.put("costCenter", nodeCostCenter);                  // 本节点成本中心 → xmdduc005
                        b.put("demandDate", strVal(calc, "sfaluc006"));
                        b.put("startDate", strVal(calc, "sfaluc012"));
                        b.put("finishDate", strVal(calc, "sfaluc013"));
                        b.put("topItem", item);                               // xmdduc009 最上层品号
                        b.put("docNo", strVal(calc, "sfaluc004"));            // xmdducdocno
                        b.put("lineNo", strVal(calc, "sfalucseq"));           // xmdduc010 计算序号
                        b.put("parentNode", nodeParent);                      // xmdduc011 上阶品号
                        b.put("itemNode", nodeItem);                          // xmdduc012 本阶品号
                        b.put("leadTime", strVal(calc, "leadTime"));          // xmdduc013
                        b.put("netQty", strVal(calc, "sfaluc016"));           // xmdduc014
                        budgetRows.add(b);
                    }
                } else {
                    // 主键未扩到 docno+计算序号时继续老口径：每个预测行只写一行，避免 ORA-00001
                    Map<String, Object> b = new HashMap<>();
                    b.put("ent", ent);
                    b.put("site", site);
                    b.put("seq", budgetSeq);
                    b.put("item", item);
                    b.put("parentItem", parentItem);
                    b.put("qty", root.getStr("xmdd014"));
                    b.put("deliveryDate", shipDate);
                    b.put("costCenter", rootCostCenter);
                    b.put("demandDate", rootCalc == null ? "" : strVal(rootCalc, "sfaluc006"));
                    b.put("startDate", rootCalc == null ? "" : strVal(rootCalc, "sfaluc012"));
                    b.put("finishDate", rootCalc == null ? "" : strVal(rootCalc, "sfaluc013"));
                    b.put("topItem", item);
                    // 2026-12-07：主键含 010/011/012，老口径每行也必须写，否则 ORA-01400
                    b.put("docNo", strVal(rootCalc, "sfaluc004"));
                    b.put("lineNo", "1");
                    b.put("parentNode", item);
                    b.put("itemNode", item);
                    b.put("leadTime", "");
                    b.put("netQty", strVal(rootCalc, "sfaluc016"));
                    budgetRows.add(b);
                }
            }
            // 2026-12-07 跨项次合并：同一预测单号下全部项次已展开完，按(出货日期+品号)整批合并。
            // 合并后行数变化，之前按根片段构建的 budgetRows 全部作废，用合并后的行 + 首根抬头重建。
            if (mergeSameItemByShipDate && !rows.isEmpty()) {
                int beforeMerge = rows.size();
                List<Map<String, Object>> mergedAll = mergeRowsByShipDateAndItem(rows);
                rows.clear();
                rows.addAll(mergedAll); // 原地替换，保持 rows 引用不变（后续事务 lambda 要求 effectively final）
                System.out.println("[xmdduc_t] 跨项次合并：单号=" + docNo + " 合并前=" + beforeMerge + " 合并后=" + rows.size());
                if (budgetMode) {
                    budgetRows.clear();
                    rootRowStarts.clear();
                    rootRowStarts.add(0); // 合并后整批视为一个整体；该列表只在非合并回写分支使用
                    String firstItem = tree.size() > 0 ? strVal(tree.getJSONObject(0), "xmdd001") : itemNo;
                    if (isBlank(firstItem)) firstItem = itemNo;
                    String firstParent = tree.size() > 0 ? strVal(tree.getJSONObject(0), "parentItem") : "";
                    if (isBlank(firstParent)) firstParent = getString(request, "parentItem");
                    if (isBlank(firstParent)) firstParent = firstItem;
                    // 先按原口径生成一份「合并结果」基础行，抬头取首项次
                    List<Map<String, Object>> baseBudgetRows = new ArrayList<>();
                    for (Map<String, Object> calc : rows) {
                        Map<String, Object> b = new HashMap<>();
                        b.put("ent", calcEnt);
                        b.put("site", calcSite);
                        b.put("seq", seq);
                        b.put("item", strVal(calc, "sfaluc002"));
                        b.put("parentItem", firstParent);
                        b.put("qty", strVal(calc, "orderDemandQty"));
                        // xmdduc003 保留合并行的出货日期（本行数据的业务口径），不要用目标预测行的交期覆盖，
                        // 否则同一 seq 下不同交期的合并行会显示错误日期、且可能撞 xmdduc_t 主键。
                        b.put("deliveryDate", strVal(calc, "shipDate"));
                        String ccItem = "1".equals(strVal(calc, "makeType")) ? strVal(calc, "sfaluc001") : strVal(calc, "sfaluc002");
                        b.put("costCenter", costCenterCache.computeIfAbsent(ccItem, k -> {
                            Map<String, Object> cc = dsdataMapper.queryItemCostCenter(calcEnt, calcSite, k, "zh_CN");
                            return cc == null ? "" : strVal(cc, "imae035");
                        }));
                        b.put("demandDate", strVal(calc, "sfaluc006"));
                        b.put("startDate", strVal(calc, "sfaluc012"));
                        b.put("finishDate", strVal(calc, "sfaluc013"));
                        b.put("topItem", firstItem);
                        b.put("docNo", strVal(calc, "sfaluc004"));
                        b.put("lineNo", strVal(calc, "sfalucseq"));
                        b.put("parentNode", strVal(calc, "sfaluc001"));
                        b.put("itemNode", strVal(calc, "sfaluc002"));
                        b.put("leadTime", strVal(calc, "leadTime"));
                        b.put("netQty", strVal(calc, "sfaluc016"));
                        baseBudgetRows.add(b);
                    }
                    // 2026-12-07 性能修正：不要按项次复制合并明细。
                    // 复制一份/项次会让 xmdduc_t 行数成倍放大（312 行同单时会放大上万行），
                    // 批量 INSERT/DELETE 反而把计算拖慢。合并结果只存一份，
                    // 其它预测行通过 querySfaluc(mergeSameItemByShipDate=true) 按单号读取同一份结果。
                    budgetRows.addAll(baseBudgetRows);
                }
            }
            // 006~008/009 未同步到数据库时不写这些列，但日志里明确提示，避免用户以为已落库
            if (budgetMode && !budgetDatesReady) {
                System.out.println("[xmdduc_t] 计算日期列 XMDDUC006/007/008 尚未同步，本次仅写入 XMDDUC001~005");
            }
            if (budgetMode && !OrderSqlProvider.XMDDUC_TOP_ITEM_PRESENT) {
                System.out.println("[xmdduc_t] 最上层品号列 XMDDUC009 尚未同步，本次不写入 xmdduc009");
            }

            // 2026-12-06 最终口径：xmdcuc005 是 NUMBER(5,0)，存「计算后展开的行数」，
            // 不再存主件品号字符串（旧写法会 ORA-01722）。按预测行(ent+项次+单号)回写，
            // 列未同步到数据字典时整段跳过，避免 ORA-00904 让计算失败。
            List<Map<String, Object>> expandedRowUpdates = new ArrayList<>();
            if (budgetMode && budgetRows.isEmpty()) {
                System.out.println("[xmdduc_t] budgetMode=true 但 budgetRows=0，请检查 tree 是否为空 / 是否命中 forecast 分支");
            }
            if (budgetMode && detectXmdcucExpandedRows()) {
                if (mergeSameItemByShipDate && !tree.isEmpty()) {
                    // 2026-12-07 用户反馈：合并后 xmdcuc005（展开行数）原来只写首项次，其它预测行左表显示空白。
                    // 现在遍历整单展开后的全部根节点，每项次都写同一份合并后的展开行数；
                    // 根节点序号取「订单序号」（queryOrderBom 写入），xmddseq 可能为空，不能只取后者。
                    Set<String> updKeys = new HashSet<>();
                    for (int i = 0; i < tree.size(); i++) {
                        JSONObject root = tree.getJSONObject(i);
                        String updSeq = root.getStr("订单序号");
                        if (isBlank(updSeq)) updSeq = root.getStr("xmddseq");
                        if (isBlank(updSeq)) updSeq = seq;
                        String updShipDate = root.getStr("xmdd011");
                        if (isBlank(updShipDate)) updShipDate = headerShipDate;
                        String updDocNo = root.getStr("订单号");
                        if (isBlank(updDocNo)) updDocNo = docNo;
                        if (isBlank(updSeq) || isBlank(updShipDate)) continue;
                        if (!updKeys.add(updSeq + "|" + updShipDate + "|" + updDocNo)) continue;
                        Map<String, Object> upd = new HashMap<>();
                        upd.put("ent", calcEnt);
                        upd.put("site", calcSite);
                        upd.put("seq", updSeq);
                        upd.put("deliveryDate", updShipDate);
                        upd.put("docno", updDocNo);
                        upd.put("expandedRows", rows.size());
                        expandedRowUpdates.add(upd);
                    }
                } else {
                    for (int i = 0; i < tree.size(); i++) {
                        JSONObject root = tree.getJSONObject(i);
                        int start = rootRowStarts.get(i);
                        int end = (i + 1 < rootRowStarts.size()) ? rootRowStarts.get(i + 1) : rows.size();
                        String updSeq = root.getStr("xmddseq");
                        if (isBlank(updSeq)) updSeq = seq;
                        // 2026-12-07：xmdcuc_t 主键含预计交货日，回写必须带它，否则同项次不同交货日会互相覆盖展开行数
                        String updShipDate = root.getStr("xmdd011");
                        if (isBlank(updShipDate)) updShipDate = headerShipDate;
                        if (isBlank(updSeq) || isBlank(updShipDate)) continue;
                        Map<String, Object> upd = new HashMap<>();
                        upd.put("ent", calcEnt);
                        upd.put("site", calcSite);
                        upd.put("seq", updSeq);
                        upd.put("deliveryDate", updShipDate);
                        // 2026-12-07 单号已加入主键，回写必须带单号定位到本批次预测行
                        String updDocNo = root.getStr("xmdddocno");
                        if (isBlank(updDocNo)) updDocNo = docNo;
                        upd.put("docno", updDocNo);
                        upd.put("expandedRows", end - start);
                        expandedRowUpdates.add(upd);
                    }
                }
            }

            Map<String, Object> key = new HashMap<>();
            key.put("ent", ent);
            key.put("site", site);
            key.put("docNo", docNo);
            key.put("seq", seq == null ? "" : seq);
            // 一个订单号+序号只保留一份计算结果：重算前先在同一事务里删掉该订单旧结果。
            // 显式指定 second 数据源事务；数据库异常在模板内回滚并由外层统一转成 JSON 错误，
            // 避免 @Transactional 未指定事务管理器时直接 500
            int[] deleted = {0};
            new TransactionTemplate(secondTransactionManager).execute(status -> {
                // 2026-12-07 销售预测完全停用 sfaluc_t：forecast 来源只写 xmdduc_t，
                // 非 forecast（需求评审/备单/期初）仍沿用 sfaluc_t，避免影响其它模块。
                if (!budgetMode) {
                    deleted[0] = sfalucMapper.deleteByOrder(key);
                    if (!rows.isEmpty()) {
                        sfalucMapper.batchInsert(Collections.singletonMap("rows", rows));
                    }
                }
                // 预算结果档：先删后插，重算不产生重复行
                if (budgetMode && !budgetRows.isEmpty()) {
                    if (mergeSameItemByShipDate) {
                        // 跨项次合并后整单归到首项次，必须按单号删净该预测单全部旧明细
                        Map<String, Object> del = new HashMap<>();
                        del.put("ent", calcEnt);
                        del.put("site", calcSite);
                        del.put("docno", docNo);
                        deleted[0] += orderMapper.deleteXmdducByDocNo(del);
                    } else {
                        // 2026-12-07 性能优化 D：原按 budgetRow 逐条 DELETE（明细模式下一节点一删），
                        // 改成 collect 本次涉及的项次后一次 IN 删除；ent/site/docno 仍带上，范围不扩大。
                        Set<String> seqs = new LinkedHashSet<>();
                        for (Map<String, Object> b : budgetRows) seqs.add(strVal(b, "seq"));
                        Map<String, Object> del = new HashMap<>();
                        del.put("ent", calcEnt);
                        del.put("site", calcSite);
                        del.put("docno", docNo);
                        del.put("seqs", new ArrayList<>(seqs));
                        deleted[0] += orderMapper.deleteXmdducBySeqs(del);
                    }
                    // 2026-12-07 性能优化 B/D：整单展开后单次结果可能很大，
                    // 原 UNION ALL 拼大 SQL 容易超长/绑定变量过多，按 500 行分块插入（仍远少于逐行 N+1）。
                    int inserted = 0;
                    for (int from = 0; from < budgetRows.size(); from += 500) {
                        Map<String, Object> ins = new HashMap<>();
                        ins.put("rows", new ArrayList<>(budgetRows.subList(from, Math.min(from + 500, budgetRows.size()))));
                        inserted += orderMapper.batchInsertXmdduc(ins);
                    }
                    System.out.println("[xmdduc_t] 本次写入 budgetRows=" + budgetRows.size()
                            + ", insert=" + inserted + ", detailMode=" + OrderSqlProvider.XMDDUC_DETAIL_MODE);
                }
                // 2026-12-06 xmdcuc005 回写与 sfaluc_t / xmdduc_t 同一事务：
                // 任一步失败一起回滚，避免左表展开行数与右表计算结果不一致。
                // 2026-12-07 性能优化 D：多行回写合并成一次 CASE UPDATE，减少逐行往返。
                if (!expandedRowUpdates.isEmpty()) {
                    Map<String, Object> updParams = new HashMap<>();
                    updParams.put("ent", calcEnt);
                    updParams.put("site", calcSite);
                    updParams.put("rows", expandedRowUpdates);
                    orderMapper.updateForecastExpandedRowsBatch(updParams);
                }
                return null;
            });

            JSONArray list = new JSONArray();
            for (Map<String, Object> row : rows) {
                JSONObject o = sfalucRowJson(row);
                o.set("leadTime", strVal(row, "leadTime"));
                list.add(o);
            }
            result.set("success", true);
            result.set("list", list);
            result.set("total", list.size());
            result.set("deleted", deleted[0]);
            result.set("budgetInserted", budgetRows.size()); // 预算结果档写入行数（仅 forecast 来源）
            // 2026-12-06 返回本次 sfaluc_t 展开行数，前端计算成功后直接更新左表最后一列，不用重新查询
            result.set("expandedRows", rows.size());
            result.set("elapsedMs", (System.nanoTime() - t0) / 1_000_000);
            // 2026-12-07 性能优化 A：把 queryOrderBom 的 timing 透出给后台 Worker，
            // 每行 2 秒的瓶颈就能落到 xmdd/工单/BOM/库存/写库哪个阶段，避免凭猜优化。
            result.set("timing", bomRes.get("timing"));
        } catch (Exception e) {
            String msg = e.getMessage();
            if (msg != null && msg.contains("ORA-00001")) {
                msg = msg + "；sfaluc_t 主键尚未按业务键改造，请先让 DBA 执行主键变更脚本";
            }
            result.set("success", false);
            result.set("message", msg);
            e.printStackTrace();
        }
        return result;
    }

    /** 按 账套+据点+订单号+订单序号 查询已保存的计算结果（右表关联用） */
    @PostMapping("/querySfaluc")
    public JSONObject querySfaluc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            String docNo = getStringAny(request, "xmdddocno", "docNo", "orderNo");
            if (isBlank(docNo)) {
                result.set("success", false);
                result.set("message", "缺少订单号");
                return result;
            }
            String seq = getStringAny(request, "xmddseq", "orderSeq");
            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            params.put("docNo", docNo);
            params.put("seq", seq == null ? "" : seq);
            // 2026-12-07 销售预测完全停用 sfaluc_t：forecast 来源只读 xmdduc_t，不再回退老表；
            // 其它来源（需求评审/备单/期初）继续读 sfaluc_t。
            boolean isForecastSource = "forecast".equals(getString(request, "source"));
            boolean forecastDetail = isForecastSource
                    && detectXmdducExtraColumns() && OrderSqlProvider.XMDDUC_DETAIL_MODE;
            // 2026-12-07 性能修正：合并模式明细只存一份，按单号取整单结果；
            // 非合并仍按 docNo+seq 取该预测行自己的明细，口径不变。
            boolean mergedMode = Boolean.parseBoolean(String.valueOf(request.get("mergeSameItemByShipDate")));
            List<Map<String, Object>> dbRows = isForecastSource
                    ? (mergedMode ? orderMapper.queryXmdducByDocNo(params) : orderMapper.queryXmdducByOrder(params))
                    : sfalucMapper.queryByOrder(params);
            if (isForecastSource && (dbRows == null || dbRows.isEmpty())) {
                System.out.println("[querySfaluc] xmdduc_t 无明细（销售预测已停用 sfaluc_t，不再回退）：" + docNo + "/" + seq);
            }
            JSONArray list = new JSONArray();
            final String queryEnt = ent;
            final String querySite = site;
            if (dbRows != null) {
                Map<String, Map<String, Object>> attrCache = new HashMap<>();
                for (Map<String, Object> row : dbRows) {
                    JSONObject o = sfalucRowJson(row);
                    if (!forecastDetail) {
                        // 老 sfaluc_t 没存前置时间，按品号字典补算；xmdduc 明细已从 xmdduc013 带出
                        String item = strVal(row, "sfaluc002");
                        Map<String, Object> attrs = attrCache.computeIfAbsent(item, k -> {
                            Map<String, Object> p = new HashMap<>();
                            p.put("ent", queryEnt);
                            p.put("site", querySite);
                            p.put("item", k);
                            Map<String, Object> r = sfalucMapper.queryItemPlanAttrs(p);
                            return r == null ? new HashMap<>() : r;
                        });
                        o.set("leadTime", leadTimeOf(attrs, strVal(attrs, "imaf013")));
                    }
                    list.add(o);
                }
            }
            result.set("success", true);
            result.set("list", list);
            result.set("total", list.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
        }
        return result;
    }

    /**
     * 2026-12-08 性能优化 F：销售预测整单批量展开时，一次预取所有根节点品号字典。
     * 原实现每根节点 3 次 SQL（补货策略/单位、品名规格、成本中心），3549 行放大成上万次往返；
     * 这里复用 DsdataMapper 已有的 Batch 方法，按 500 品号分批避免绑定变量过多。
     * 返回 null 表示批量查询失败，调用方回退单行查询，保证不丢字段口径。
     */
    private Map<String, Map<String, String>> loadForecastRootDict(String ent, String site, String lang,
                                                                  List<String> items) {
        if (items == null || items.isEmpty()) return new HashMap<>();
        Map<String, Map<String, String>> dict = new HashMap<>();
        // 先给每个品号放空字典：主档无数据时也不回退单行查询，避免空结果放大成 N 次往返
        for (String item : items) dict.put(item, new HashMap<>());
        try {
            for (int from = 0; from < items.size(); from += 500) {
                List<String> chunk = new ArrayList<>(items.subList(from, Math.min(from + 500, items.size())));
                Map<String, Object> p = new HashMap<>();
                p.put("ent", ent);
                p.put("site", site);
                p.put("lang", lang);
                p.put("items", chunk);

                List<Map<String, Object>> imRows = dsdataMapper.queryItemImBatch(p);
                if (imRows != null) {
                    for (Map<String, Object> r : imRows) {
                        String item = stringValueIgnoreCase(r, "imaf001");
                        if (isBlank(item)) continue;
                        Map<String, String> d = dict.computeIfAbsent(item.trim(), k -> new HashMap<>());
                        d.put("imaf013", stringValueIgnoreCase(r, "imaf013"));
                        d.put("unit", stringValueIgnoreCase(r, "unit"));
                    }
                }
                List<Map<String, Object>> descRows = dsdataMapper.queryItemDescBatch(p);
                if (descRows != null) {
                    for (Map<String, Object> r : descRows) {
                        String item = stringValueIgnoreCase(r, "imaal001");
                        if (isBlank(item)) continue;
                        Map<String, String> d = dict.computeIfAbsent(item.trim(), k -> new HashMap<>());
                        d.put("imaal003", stringValueIgnoreCase(r, "imaal003"));
                        d.put("imaal004", stringValueIgnoreCase(r, "imaal004"));
                    }
                }
                List<Map<String, Object>> ccRows = dsdataMapper.queryItemCostCenterBatch(p);
                if (ccRows != null) {
                    for (Map<String, Object> r : ccRows) {
                        String item = stringValueIgnoreCase(r, "itemNo");
                        if (isBlank(item)) continue;
                        Map<String, String> d = dict.computeIfAbsent(item.trim(), k -> new HashMap<>());
                        d.put("imae035", stringValueIgnoreCase(r, "imae035"));
                        d.put("imae035Name", stringValueIgnoreCase(r, "imae035Name"));
                    }
                }
            }
        } catch (Exception e) {
            System.out.println("[queryOrderBom][TIMING] 根节点字典批量预取失败，回退单行查询: " + e.getMessage());
            return null;
        }
        return dict;
    }

    /**
     * 预计结存：只取指定 AMRP 版本(psoz001，默认 PMC) + 最近计划 psoz002，按料号 psoz038 汇总 SUM(psoz036)。
     * 返回 料号 -> 结存量；无计划数据时返回空 Map。
     */
    private Map<String, BigDecimal> loadStockQtyMap(String ent, String site, String planType) {
        Map<String, BigDecimal> map = new HashMap<>();
        try {
            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            params.put("planType", isBlank(planType) ? "PMC" : planType.trim());
            String latestPlan = strVal(sfalucMapper.queryLatestPlanNo(params), "planNo");
            if (isBlank(latestPlan)) return map;
            params.put("planNo", latestPlan);
            List<Map<String, Object>> stockRows = sfalucMapper.queryStockByPlan(params);
            if (stockRows != null) {
                for (Map<String, Object> stockRow : stockRows) {
                    String item = strVal(stockRow, "item");
                    if (!isBlank(item)) map.put(item.trim(), decVal(stockRow, "stockQty"));
                }
            }
        } catch (Exception e) {
            System.out.println("[stockQty] 预计结存查询失败: " + e.getMessage());
        }
        return map;
    }

    /** 把预计结存量写入 BOM 节点 stockQty（树按 children 递归，扁平列表逐条写入，无数据记 0） */
    private void attachStockQty(JSONArray nodes, Map<String, BigDecimal> stockMap) {
        if (nodes == null || stockMap == null) return;
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject n = nodes.getJSONObject(i);
            if (n == null) continue;
            String item = n.getStr("bmba003");
            if (isBlank(item)) item = n.getStr("bmba001");
            BigDecimal qty = isBlank(item) ? null : stockMap.get(item.trim());
            n.set("stockQty", qty == null ? BigDecimal.ZERO : qty);
            Object kids = n.get("children");
            if (kids instanceof JSONArray) attachStockQty((JSONArray) kids, stockMap);
        }
    }

    /**
     * 2026-12-07 性能优化 C：从 queryOrderBom 已带 stockQty 的 BOM 树收集 品号->预计结存。
     * 只用于 calculateSfaluc 内部复用，避免重复查 psoz_t；递归取 children，节点缺 stockQty 时跳过。
     */
    private Map<String, BigDecimal> collectStockQtyMap(JSONArray nodes) {
        Map<String, BigDecimal> map = new HashMap<>();
        if (nodes == null) return map;
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject n = nodes.getJSONObject(i);
            if (n == null) continue;
            String item = n.getStr("bmba003");
            if (isBlank(item)) item = n.getStr("bmba001");
            Object qty = n.get("stockQty");
            if (!isBlank(item) && qty != null) map.put(item.trim(), toBigDecimal(qty));
            Object kids = n.get("children");
            if (kids instanceof JSONArray) map.putAll(collectStockQtyMap((JSONArray) kids));
        }
        return map;
    }

    /** 查询当前账套+据点下已计算过的订单号+序号，前端给左表对应行加浅蓝底 */
    @PostMapping("/queryCalculatedOrders")
    public JSONObject queryCalculatedOrders(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            // 2026-12-07 销售预测已计算标记只读 xmdduc_t，不再回退 sfaluc_t；其它来源仍读 sfaluc_t
            boolean isForecastSource = "forecast".equals(getString(request, "source"));
            List<Map<String, Object>> dbRows = isForecastSource
                    ? orderMapper.queryCalculatedForecastOrders(params)
                    : sfalucMapper.queryCalculatedOrders(params);
            JSONArray list = new JSONArray();
            if (dbRows != null) {
                for (Map<String, Object> row : dbRows) {
                    JSONObject o = new JSONObject();
                    o.set("docNo", strVal(row, "docNo"));
                    o.set("seq", strVal(row, "seq"));
                    list.add(o);
                }
            }
            result.set("success", true);
            result.set("list", list);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
        }
        return result;
    }

    /**
     * 2026-12-07 性能优化 C：收集整棵 BOM 的品号（含根节点），用于批量预取属性/成本中心。
     * 用 LinkedHashSet 去重并保持展开顺序，避免 calculateSfalucNode 每节点一次字典查询。
     */
    private void collectBomItems(JSONArray nodes, Set<String> items) {
        if (nodes == null) return;
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject n = nodes.getJSONObject(i);
            if (n == null) continue;
            String item = n.getStr("bmba003");
            if (isBlank(item)) item = n.getStr("bmba001");
            if (!isBlank(item)) items.add(item.trim());
            Object kids = n.get("children");
            if (kids instanceof JSONArray) collectBomItems((JSONArray) kids, items);
        }
    }

    /** 2026-12-07 性能优化 C：按 500 品号一批预取计算属性，失败时保留原逐节点兜底口径 */
    private void preloadItemPlanAttrs(String ent, String site, Set<String> items,
                                      Map<String, Map<String, Object>> attrCache) {
        List<String> list = new ArrayList<>(items);
        for (int from = 0; from < list.size(); from += 500) {
            Map<String, Object> p = new HashMap<>();
            p.put("ent", ent);
            p.put("site", site);
            p.put("items", new ArrayList<>(list.subList(from, Math.min(from + 500, list.size()))));
            try {
                List<Map<String, Object>> rows = sfalucMapper.queryItemPlanAttrsBatch(p);
                if (rows != null) {
                    for (Map<String, Object> row : rows) {
                        String item = stringValueIgnoreCase(row, "item");
                        if (!isBlank(item)) attrCache.putIfAbsent(item.trim(), row);
                    }
                }
            } catch (Exception e) {
                System.out.println("[itemPlanAttrs] 批量预取失败，回退逐品号查询: " + e.getMessage());
            }
        }
    }

    /** 2026-12-07 性能优化 C：按 500 品号一批预取默认成本中心，替代逐节点 queryItemCostCenter */
    private void preloadCostCenters(String ent, String site, Set<String> items, Map<String, String> cache) {
        List<String> list = new ArrayList<>(items);
        for (int from = 0; from < list.size(); from += 500) {
            Map<String, Object> p = new HashMap<>();
            p.put("ent", ent);
            p.put("site", site);
            p.put("lang", "zh_CN");
            p.put("items", new ArrayList<>(list.subList(from, Math.min(from + 500, list.size()))));
            try {
                List<Map<String, Object>> rows = dsdataMapper.queryItemCostCenterBatch(p);
                if (rows != null) {
                    for (Map<String, Object> row : rows) {
                        String item = stringValueIgnoreCase(row, "itemNo");
                        if (!isBlank(item)) cache.putIfAbsent(item.trim(), strVal(row, "imae035"));
                    }
                }
            } catch (Exception e) {
                System.out.println("[costCenter] 批量预取失败，回退逐品号查询: " + e.getMessage());
            }
        }
    }

    /**
     * 递归计算单个 BOM 节点并把结果加入待写入列表。
     * parentFinish：父级预计完工（根节点为订单交期）；parentStart：父级预计开工（采购件需求日期基准）；
     * overrideParentItem：虚拟件上提后的实际上阶品号。
     */
    private void calculateSfalucNode(JSONObject node, LocalDate parentFinish, LocalDate parentStart, String overrideParentItem,
                                     String ent, String site, String docNo, String seq,
                                     Map<String, Map<String, Object>> attrCache,
                                     Map<String, BigDecimal> stockCache,
                                     List<Map<String, Object>> rows, int[] lineNo,
                                     String shipDate) {
        if (node == null) return;
        String item = node.getStr("bmba003");
        if (isBlank(item)) item = node.getStr("bmba001");
        if (isBlank(item)) return;
        String parentItem = isBlank(overrideParentItem) ? node.getStr("bmba001") : overrideParentItem;
        boolean virtual = "X".equalsIgnoreCase(strVal(node.get("imaa004")));

        Map<String, Object> attrs = attrCache.computeIfAbsent(item, k -> {
            Map<String, Object> p = new HashMap<>();
            p.put("ent", ent);
            p.put("site", site);
            p.put("item", k);
            Map<String, Object> r = sfalucMapper.queryItemPlanAttrs(p);
            return r == null ? new HashMap<>() : r;
        });
        BigDecimal stock = stockCache.getOrDefault(item, BigDecimal.ZERO);

        BigDecimal demand = toBigDecimal(node.get("订单需求用量"));
        BigDecimal net = demand.subtract(stock);
        if (net.signum() < 0) net = BigDecimal.ZERO;

        String makeType = node.getStr("imaf013");
        if (isBlank(makeType)) makeType = strVal(attrs, "imaf013");
        boolean purchase = "1".equals(makeType.trim());
        boolean outsourced = "3".equals(makeType.trim());
        boolean purchaseLike = purchase || outsourced;
        if (purchase && net.signum() > 0) {
            BigDecimal minQty = decVal(attrs, "minPurchaseQty");
            BigDecimal lot = decVal(attrs, "purchaseLot");
            if (minQty.compareTo(net) > 0) net = minQty;
            if (lot.signum() > 0) {
                net = net.divide(lot, 0, RoundingMode.CEILING).multiply(lot);
            }
        }
        net = net.setScale(6, RoundingMode.HALF_UP).stripTrailingZeros();

        LocalDate finish = parentFinish == null ? null : parentFinish.minusDays(1);
        LocalDate start = null;
        LocalDate demandDate = null;
        // 自制/委外都要倒推预计开完工；采购件没有开工完工
        if (!purchase) {
            BigDecimal fixed = decVal(attrs, "fixedLead");
            BigDecimal variable = BigDecimal.ZERO;
            BigDecimal varLead = decVal(attrs, "variableLead");
            BigDecimal varLot = decVal(attrs, "variableLot");
            if (varLot.signum() > 0 && varLead.signum() > 0) {
                variable = net.multiply(varLead).divide(varLot, 6, RoundingMode.HALF_UP);
            }
            start = finish == null ? null : finish.minusDays(ceilDays(fixed.add(variable)));
            demandDate = start;
        }
        // 采购件与委外件的需求日期统一按父级预计开工倒推采购提前期
        if (purchaseLike) {
            BigDecimal days = decVal(attrs, "deliveryLead").add(decVal(attrs, "arrivalLead"));
            demandDate = parentStart == null ? null : parentStart.minusDays(ceilDays(days));
        }

        Map<String, Object> row = new HashMap<>();
        row.put("sfalucent", ent);
        row.put("sfalucsite", site);
        row.put("sfalucdocno", docNo);
        row.put("sfalucseq", String.valueOf(lineNo[0]++));
        row.put("sfaluc001", parentItem == null ? "" : parentItem);
        row.put("sfaluc002", item);
        row.put("sfaluc004", docNo);
        row.put("sfaluc005", seq == null ? "" : seq);
        row.put("sfaluc006", ymd(demandDate));
        row.put("sfaluc012", ymd(start));
        // 预计开/完工只对自制件、委外件有意义；采购件只写需求日期
        row.put("sfaluc013", purchase ? "" : ymd(finish));
        row.put("sfaluc016", net.toPlainString());
        // 2026-12-06：订单需求用量(sfaluc016 扣库存前的原始需求)与净需求不同，明细模式 xmdduc002 要用它
        row.put("orderDemandQty", demand.toPlainString());
        // 2026-12-07 合并选项用：出货日期来自预测行预计交货日，仅内存字段，不写 sfaluc_t/xmdduc_t
        row.put("shipDate", shipDate == null ? "" : shipDate);
        row.put("leadTime", leadTimeOf(attrs, makeType));
        // 2026-12-06 明细模式需要按节点判断采购件成本中心；此字段只留内存，不写 sfaluc_t
        row.put("makeType", makeType);
        rows.add(row);

        Object childObj = node.get("children");
        if (childObj instanceof JSONArray && finish != null) {
            String nextParentItem = virtual ? overrideParentItem : item;
            for (Object child : (JSONArray) childObj) {
                if (child instanceof JSONObject) {
                    calculateSfalucNode((JSONObject) child, finish, start, nextParentItem,
                            ent, site, docNo, seq, attrCache, stockCache, rows, lineNo, shipDate);
                }
            }
        }
    }

    /**
     * 2026-12-07 计算选项：相同出货日期 + 相同品号合并为一条展开行（平铺，不保留树形）。
     * 聚合口径（用户确认）：
     *   订单需求量 orderDemandQty = 合计；净需求 sfaluc016 = 合计；
     *   需求日期 sfaluc006 = 最早；预计开工 sfaluc012 = 最早；预计完工 sfaluc013 = 最晚。
     * 其他字段（品号/上阶/成本中心/前置时间/是否采购件等）取组内第一行，sfalucseq 重新连续编号。
     * 注意：合并发生在写入 sfaluc_t / xmdduc_t 之前，故落库与右表显示都是合并后的行。
     */
    private List<Map<String, Object>> mergeRowsByShipDateAndItem(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) return rows;
        LinkedHashMap<String, Map<String, Object>> merged = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            if (row == null) continue;
            String shipDate = strVal(row, "shipDate");
            String item = strVal(row, "sfaluc002");
            String key = shipDate + "|" + item;
            Map<String, Object> exist = merged.get(key);
            if (exist == null) {
                merged.put(key, new LinkedHashMap<>(row));
                continue;
            }
            exist.put("orderDemandQty", sumDecimal(strVal(exist, "orderDemandQty"), strVal(row, "orderDemandQty")));
            exist.put("sfaluc016", sumDecimal(strVal(exist, "sfaluc016"), strVal(row, "sfaluc016")));
            exist.put("sfaluc006", minDate(strVal(exist, "sfaluc006"), strVal(row, "sfaluc006")));
            exist.put("sfaluc012", minDate(strVal(exist, "sfaluc012"), strVal(row, "sfaluc012")));
            exist.put("sfaluc013", maxDate(strVal(exist, "sfaluc013"), strVal(row, "sfaluc013")));
        }
        List<Map<String, Object>> result = new ArrayList<>(merged.values());
        int[] line = {1};
        for (Map<String, Object> row : result) row.put("sfalucseq", String.valueOf(line[0]++));
        return result;
    }

    /** 两个 YYYY-MM-DD 日期字符串求和/比较辅助：空串按 0 或无穷处理 */
    private String sumDecimal(String a, String b) {
        BigDecimal x = a == null || a.trim().isEmpty() ? BigDecimal.ZERO : new BigDecimal(a);
        BigDecimal y = b == null || b.trim().isEmpty() ? BigDecimal.ZERO : new BigDecimal(b);
        return x.add(y).stripTrailingZeros().toPlainString();
    }
    private String minDate(String a, String b) {
        if (isBlank(a)) return b == null ? "" : b;
        if (isBlank(b)) return a;
        return a.compareTo(b) <= 0 ? a : b;
    }
    private String maxDate(String a, String b) {
        if (isBlank(a)) return b == null ? "" : b;
        if (isBlank(b)) return a;
        return a.compareTo(b) >= 0 ? a : b;
    }

    /** 展示用固定前置时间：采购/委外取 imaf171+imaf172，自制取 imae071 */
    private String leadTimeOf(Map<String, Object> attrs, String makeType) {
        String t = makeType == null ? "" : makeType.trim();
        BigDecimal value;
        if ("1".equals(t) || "3".equals(t)) {
            value = decVal(attrs, "deliveryLead").add(decVal(attrs, "arrivalLead"));
        } else {
            value = decVal(attrs, "fixedLead");
        }
        return value.stripTrailingZeros().toPlainString();
    }

    /** 计算时的天数换算：前置时间为天，向上取整保证不早于应开工日 */
    private long ceilDays(BigDecimal days) {
        if (days == null || days.signum() <= 0) return 0;
        return days.setScale(0, RoundingMode.CEILING).longValue();
    }

    /** 解析 YYYY-MM-DD（兼容 datetime 字符串），非法日期返回 null */
    private LocalDate parseSfalucDate(Object val) {
        if (val == null) return null;
        String s = String.valueOf(val).trim();
        if (s.length() >= 10) s = s.substring(0, 10);
        try {
            return LocalDate.parse(s, DateTimeFormatter.ISO_LOCAL_DATE);
        } catch (Exception e) {
            return null;
        }
    }

    private String ymd(LocalDate date) {
        return date == null ? "" : date.format(DateTimeFormatter.ISO_LOCAL_DATE);
    }

    /** 忽略大小写取 Map 值并转字符串（兼容 Oracle 返回的大写列名） */
    private String strVal(Object val) {
        if (val == null) return "";
        if (val instanceof Map) return "";
        return String.valueOf(val).trim();
    }

    private String strVal(Map<String, Object> map, String key) {
        if (map == null) return "";
        for (Map.Entry<String, Object> e : map.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(key)) return strVal(e.getValue());
        }
        return "";
    }

    private BigDecimal decVal(Map<String, Object> map, String key) {
        String v = strVal(map, key);
        if (v.isEmpty()) return BigDecimal.ZERO;
        try {
            return new BigDecimal(v);
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    /** 统一 sfaluc_t 查询结果（数据库返回大写列名）与计算结果的 JSON 字段名 */
    private JSONObject sfalucRowJson(Map<String, Object> row) {
        JSONObject o = new JSONObject();
        o.set("sfalucseq", strVal(row, "sfalucseq"));
        o.set("sfaluc001", strVal(row, "sfaluc001"));
        o.set("sfaluc002", strVal(row, "sfaluc002"));
        o.set("sfaluc004", strVal(row, "sfaluc004"));
        o.set("sfaluc005", strVal(row, "sfaluc005"));
        o.set("sfaluc006", strVal(row, "sfaluc006"));
        o.set("sfaluc012", strVal(row, "sfaluc012"));
        o.set("sfaluc013", strVal(row, "sfaluc013"));
        o.set("sfaluc016", strVal(row, "sfaluc016"));
        // 2026-12-06 明细模式从 xmdduc013 直接带出前置时间；老 sfaluc 查询仍由调用方另行补算
        o.set("leadTime", strVal(row, "leadTime"));
        // 2026-12-07 跨项次合并展示用：出货日期 + 订单需求量（扣库存前），仅内存字段不落库
        o.set("shipDate", strVal(row, "shipDate"));
        o.set("orderDemandQty", strVal(row, "orderDemandQty"));
        return o;
    }

    /**
     * 查询物料计划档（sfakuc_t）：按 账套 + 营运据点 + 订单号 + 订单序号，查询前期已排好的物料计划，
     * 返回给前端「物料计划排程」右表展示。
     *
     * 前端入参：{ ent(账套), site(营运据点), orderno(订单号), orderseq(订单序号) }
     * 未录订单条件时可传 workorders（逗号分隔的工单号列表），改按 sfakuc010 工单号批量查询。
     */
    @RequestMapping("/queryMaterialPlan")
    public JSONObject queryMaterialPlan(@RequestBody JSONObject req) {
        JSONObject result = new JSONObject();
        try {
            detectSfakuc020();   // 探测 sfakuc020 列是否存在，决定 SELECT 是否引用该列
            detectSfakuc021();   // 探测 sfakuc021（库存总数量）列是否存在，决定 SELECT 是否回显 stockQty
            String ent = req.getStr("ent");
            String site = req.getStr("site");
            String orderNo = req.getStr("orderno");
            String orderSeq = req.getStr("orderseq");
            // workorders：不录订单条件时，前端把左侧车间排程的全部工单号逗号拼接传入
            String workOrdersStr = req.getStr("workorders");
            List<String> workOrders = new ArrayList<>();
            if (!isBlank(workOrdersStr)) {
                Set<String> seen = new HashSet<>();
                for (String w : workOrdersStr.split(",")) {
                    String t = w == null ? "" : w.trim();
                    // Oracle IN 列表上限 1000：去重并限量，避免动态 SQL 过长
                    if (!t.isEmpty() && seen.add(t) && workOrders.size() < 1000) workOrders.add(t);
                }
            }
            // leftkeys：右表「查询」默认来源——左表记录的（工单号|订单号|订单序号|品号）键，
            // 多组以逗号分隔。前三段必填，第4段品号可选（向后兼容原三键）。
            // 拆成平行 List 写入 params，SQL 用独立占位符拼 (wo AND ord AND seq [AND item]) OR ...
            // 坑点：各段都要 TRIM 对齐（ERP CHAR 列带尾空格），序号按字符串比较，不做 TO_NUMBER（避免非数字序号报错）。
            // 库存项工单号='库存'，同一订单项次可能有多个库存品号行，必须带第4段品号才能精确定位。
            List<String> leftWos = new ArrayList<>();
            List<String> leftOrds = new ArrayList<>();
            List<String> leftSeqs = new ArrayList<>();
            List<String> leftItems = new ArrayList<>();
            String leftKeysStr = req.getStr("leftkeys");
            if (!isBlank(leftKeysStr)) {
                java.util.Set<String> seenKey = new java.util.HashSet<>();
                for (String g : leftKeysStr.split(",")) {
                    String t = g == null ? "" : g.trim();
                    if (t.isEmpty()) continue;
                    String[] parts = t.split("\\|", -1);
                    if (parts.length < 3) continue;
                    String wo = parts[0].trim(), ord = parts[1].trim(), seq = parts[2].trim();
                    String item = parts.length >= 4 ? parts[3].trim() : "";
                    if (wo.isEmpty() || ord.isEmpty() || seq.isEmpty()) continue;
                    String key = wo + "||" + ord + "||" + seq + "||" + item;
                    // 每组 3~4 条绑定变量，控制总量避免动态 SQL 过长（上限 300 组）
                    if (!seenKey.add(key) || leftWos.size() >= 300) continue;
                    leftWos.add(wo); leftOrds.add(ord); leftSeqs.add(seq); leftItems.add(item);
                }
            }
            // lang: language for imaal_t, default zh_CN when not provided
            String lang = req.getStr("lang");
            if (isBlank(lang)) lang = "zh_CN";
            boolean byOrder = !isBlank(orderNo) && !isBlank(orderSeq);
            if (isBlank(ent) || isBlank(site)) {
                result.set("success", false);
                result.set("message", "参数不全：ent/site 必填");
                return result;
            }
            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            params.put("orderNo", orderNo);
            params.put("orderSeq", orderSeq);
            params.put("lang", lang);
            params.put("workOrders", workOrders);
            for (int i = 0; i < workOrders.size(); i++) params.put("wo" + i, workOrders.get(i));
            params.put("leftWos", leftWos);
            params.put("leftOrds", leftOrds);
            params.put("leftSeqs", leftSeqs);
            params.put("leftItems", leftItems);
            // 【坑点】SfakucSqlProvider 的 leftkeys 分支用的是 #{lw0}/#{lw0o}/#{lw0s}/#{lw0i} 标量占位符，
            // 只 put 上面 4 个 List 是不够的：MyBatis 取不到标量会绑成 NULL，条件恒 false → 右表查 0 行。
            // 典型症状：工单号='库存' 走 leftkeys 四键查询，数据库有行但点击左表右表空（其他工单走 workorder 分支正常）。
            // 这里按 workOrders→wo0 的同款写法补齐标量，多组键用 OR 拼（上限 300 组已在上面控制）。
            for (int i = 0; i < leftWos.size(); i++) {
                params.put("lw" + i, leftWos.get(i));
                params.put("lw" + i + "o", leftOrds.get(i));
                params.put("lw" + i + "s", leftSeqs.get(i));
                params.put("lw" + i + "i", leftItems.get(i));
            }
            // 右表独立查询：单头高级过滤条件（全部可选，直接下推到 sfakuc_t / sfaa_t）
            String itemNo = req.getStr("itemno");
            String workOrderNo = req.getStr("workorder");
            if (!isBlank(itemNo)) params.put("itemNo", itemNo.trim());
            if (!isBlank(workOrderNo)) params.put("workOrderNo", workOrderNo.trim());
            List<String> costCenters = new ArrayList<>();
            List<String> statuses = new ArrayList<>();
            if (!isBlank(req.getStr("sfaa068"))) {
                for (String v : req.getStr("sfaa068").split(",")) {
                    String t = v == null ? "" : v.trim();
                    if (!t.isEmpty() && !costCenters.contains(t) && costCenters.size() < 200) costCenters.add(t);
                }
            }
            if (!isBlank(req.getStr("sfaastus"))) {
                for (String v : req.getStr("sfaastus").split(",")) {
                    String t = v == null ? "" : v.trim();
                    if (!t.isEmpty() && !statuses.contains(t) && statuses.size() < 100) statuses.add(t);
                }
            }
            params.put("costCenters", costCenters);
            params.put("statuses", statuses);
            for (int i = 0; i < costCenters.size(); i++) params.put("cc" + i, costCenters.get(i));
            for (int i = 0; i < statuses.size(); i++) params.put("st" + i, statuses.get(i));
            putIfNotBlank(params, req, "sfaadocdt_start");
            putIfNotBlank(params, req, "sfaadocdt_end");
            putIfNotBlank(params, req, "sfaa019_start");
            putIfNotBlank(params, req, "sfaa019_end");
            putIfNotBlank(params, req, "sfaa020_start");
            putIfNotBlank(params, req, "sfaa020_end");
            // 分批加载：默认 1000 行/页；多取 1 行判断是否还有下一页
            int pageSize = 1000;
            Object limitObj = req.get("limit");
            if (limitObj != null) {
                try {
                    int v = Integer.parseInt(String.valueOf(limitObj).trim());
                    if (v > 0) pageSize = Math.min(v, 5000);
                } catch (NumberFormatException ignore) { }
            }
            params.put("rowLimit", pageSize + 1);
            // 翻页：已加载行数（前端「加载更多」时传）
            int offset = 0;
            Object offsetObj = req.get("offset");
            if (offsetObj != null) {
                try {
                    offset = Math.max(0, Integer.parseInt(String.valueOf(offsetObj).trim()));
                } catch (NumberFormatException ignore) { }
            }
            params.put("offset", offset);
            List<Map<String, Object>> rows = dsdataMapper.queryMaterialPlan(params);
            boolean hasMore = rows != null && rows.size() > pageSize;
            if (hasMore) rows = new ArrayList<>(rows.subList(0, pageSize));
            // 采购回复备注 / 已收货数量：只对当前页的请购键批量聚合补值（替代原逐行相关子查询）
            enrichMaterialPlanRows(ent, rows);
            result.set("success", true);
            JSONArray dataList = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    for (Map.Entry<String, Object> entry : row.entrySet()) {
                        // 分页包裹用的行号列不返回给前端
                        if ("rn".equalsIgnoreCase(entry.getKey())) continue;
                        item.set(entry.getKey().toLowerCase(), entry.getValue());
                    }
                    dataList.add(item);
                }
            }
            result.set("data", dataList);
            result.set("total", rows == null ? 0 : rows.size());
            result.set("hasMore", hasMore);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 物料计划档分页结果补值：按当前页的「请购单号+请购序号」批量聚合
     * 已收货数量(recvqty) 与 采购回复备注(pmdnud002)。
     * 原 SQL 用逐行相关子查询，全量查询时每行各执行一次，是右表全量查询超时的主因；
     * 现改为每 200 个键一次 IN 聚合查询，最多 2 次/批。
     */
    private void enrichMaterialPlanRows(String ent, List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) return;
        List<String> docs = new ArrayList<>();
        List<String> seqs = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Map<String, Object> row : rows) {
            String doc = trimToEmpty(valueIgnoreCase(row, "pmdocno"));
            String seq = trimToEmpty(valueIgnoreCase(row, "pmseq"));
            // 库存行 / 自制件无对应工单行没有真实请购单号，跳过
            if (doc.isEmpty() || "库存".equals(doc) || "无对应工单".equals(doc)) continue;
            if (seen.add(doc + "||" + seq)) {
                docs.add(doc);
                seqs.add(seq);
            }
        }
        if (docs.isEmpty()) return;
        Map<String, Object> recvMap = new HashMap<>();
        Map<String, Object> remarkMap = new HashMap<>();
        final int BATCH = 200;
        for (int from = 0; from < docs.size(); from += BATCH) {
            int to = Math.min(from + BATCH, docs.size());
            Map<String, Object> p = new HashMap<>();
            p.put("ent", ent);
            p.put("keyCount", to - from);
            for (int i = from; i < to; i++) {
                p.put("k" + (i - from) + "doc", docs.get(i));
                p.put("k" + (i - from) + "seq", seqs.get(i));
            }
            try {
                List<Map<String, Object>> recvRows = dsdataMapper.queryRecvQtyByKeys(p);
                if (recvRows != null) {
                    for (Map<String, Object> r : recvRows) {
                        recvMap.put(trimToEmpty(valueIgnoreCase(r, "pmdocno")) + "||"
                                + trimToEmpty(valueIgnoreCase(r, "pmseq")), valueIgnoreCase(r, "recvqty"));
                    }
                }
                List<Map<String, Object>> remarkRows = dsdataMapper.queryPmReplyRemarkByKeys(p);
                if (remarkRows != null) {
                    for (Map<String, Object> r : remarkRows) {
                        remarkMap.put(trimToEmpty(valueIgnoreCase(r, "pmdocno")) + "||"
                                + trimToEmpty(valueIgnoreCase(r, "pmseq")), valueIgnoreCase(r, "pmdnud002"));
                    }
                }
            } catch (Exception e) {
                // 补值失败不影响主数据展示（与原左连接口径一致：留空）
                System.out.println("[queryMaterialPlan] 补值失败: " + e.getMessage());
            }
        }
        for (Map<String, Object> row : rows) {
            String key = trimToEmpty(valueIgnoreCase(row, "pmdocno")) + "||"
                    + trimToEmpty(valueIgnoreCase(row, "pmseq"));
            // 已收货数量：自制件/委外件优先取保存写入的工单入库数(sfakuc009)，为空才用采购买单聚合值
            Object base = valueIgnoreCase(row, "sfakuc009");
            if (base == null || trimToEmpty(base).isEmpty()) {
                Object recv = recvMap.get(key);
                row.put("RECVQTY", recv == null ? BigDecimal.ZERO : recv);
            } else {
                row.put("RECVQTY", base);
            }
            Object remark = remarkMap.get(key);
            if (remark != null) row.put("PMDNUD002", remark);
        }
    }

    /** 忽略大小写读取 Map 中的列值（MyBatis 返回列标签大小写不固定） */
    private static Object valueIgnoreCase(Map<String, Object> row, String key) {
        if (row == null) return null;
        for (Map.Entry<String, Object> e : row.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(key)) return e.getValue();
        }
        return null;
    }

    private static String trimToEmpty(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    /**
     * 批量查询品号「当时实际库存」：inag_t 账面库存合计，仅统计纳入 MRP(inaa009='Y')
     * 且仓库状态有效(inaastus='Y') 的库位，inag008 > 0。
     * 前端 POST /queryStockByItems，入参 { ent, site, items: "品号1,品号2,..." }
     * 返回 data: [{ itemno, stockqty }]
     */
    @RequestMapping("/queryStockByItems")
    public JSONObject queryStockByItems(@RequestBody JSONObject req) {
        JSONObject result = new JSONObject();
        try {
            String ent = req.getStr("ent");
            String site = req.getStr("site");
            if (isBlank(ent)) ent = "60";
            if (isBlank(site)) site = "NBYL";
            String itemsStr = req.getStr("items");
            List<String> items = new ArrayList<>();
            if (!isBlank(itemsStr)) {
                Set<String> seen = new HashSet<>();
                for (String s : itemsStr.split(",")) {
                    String t = s == null ? "" : s.trim();
                    // Oracle IN 列表上限 1000：去重并限量
                    if (!t.isEmpty() && seen.add(t) && items.size() < 1000) items.add(t);
                }
            }
            if (items.isEmpty()) {
                result.set("success", false);
                result.set("message", "参数不全：items(品号列表) 不能为空");
                return result;
            }
            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            params.put("items", items);
            for (int i = 0; i < items.size(); i++) params.put("item" + i, items.get(i));
            List<Map<String, Object>> rows = sfaaMapper.queryMrpStockByItems(params);
            JSONArray dataList = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    for (Map.Entry<String, Object> entry : row.entrySet()) {
                        item.set(entry.getKey().toLowerCase(), entry.getValue());
                    }
                    dataList.add(item);
                }
            }
            result.set("success", true);
            result.set("data", dataList);
            result.set("total", dataList.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 2026-12-03 主计划无原配工单时的可供应库存：M1=SUM(inag008) - M2=SUM(sfakuc016 where 开工更早)。
     * 请求：{ ent, site, pairs:[{itemno,planStart}] }（planStart=右表预计开工日期 YYYY-MM-DD）
     * 返回：{ success, list:[{itemno,planStart,availqty}] }，availqty 已按 0 封底。
     */
    @PostMapping("/queryAvailableStockByItems")
    public JSONObject queryAvailableStockByItems(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            List<Map<String, Object>> pairs = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            Object raw = request.get("pairs");
            if (raw instanceof List) {
                for (Object o : (List<?>) raw) {
                    if (!(o instanceof Map)) continue;
                    String item = getString((Map<String, Object>) o, "itemno");
                    String date = getString((Map<String, Object>) o, "planStart");
                    if (item.isEmpty() || date.length() < 10) continue;
                    String key = item + "||" + date.substring(0, 10);
                    if (!seen.add(key) || pairs.size() >= 500) continue;
                    Map<String, Object> one = new LinkedHashMap<>();
                    one.put("itemno", item);
                    one.put("planStart", date.substring(0, 10));
                    pairs.add(one);
                }
            }
            Map<String, Object> qp = new HashMap<>();
            qp.put("ent", ent);
            qp.put("site", site);
            qp.put("pairs", pairs);
            for (int i = 0; i < pairs.size(); i++) {
                qp.put("item" + i, pairs.get(i).get("itemno"));
                qp.put("date" + i, pairs.get(i).get("planStart"));
            }
            // 2026-12-03 Oracle 返回的列别名是大写，统一转成前端/Worker 使用的小写键，
            // 否则前端读 it.itemno/it.availqty 全为 undefined，可供应库存永远配不上。
            List<Map<String, Object>> stockList = new ArrayList<>();
            if (!pairs.isEmpty()) {
                for (Map<String, Object> r : sfaaMapper.queryAvailableStockByItems(qp)) {
                    Map<String, Object> n = new LinkedHashMap<>();
                    n.put("itemno", nvl(getValueIgnoreCase(r, "itemno")));
                    n.put("planStart", nvl(getValueIgnoreCase(r, "planStart")));
                    n.put("availqty", nvl(getValueIgnoreCase(r, "availqty")));
                    stockList.add(n);
                }
            }
            result.set("success", true);
            result.set("list", stockList);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", "查询可供应库存失败：" + e.getMessage());
        }
        return result;
    }

    /**
     * 自动计算物料齐套性：取「按订单批次管控」物料的品名关键字（imaduc_t.imaduc001）。
     * 2026-11-24 需求：品名含不干胶/外箱/外盖/彩盒等关键字的包装物料是专单专用库存，
     * 检查库存时只能用批次号里订单号与右表该行订单号一致的批次。关键字由业务在 imaduc_t 维护，
     * 按 账套(ent)+据点(site) 过滤；接口只读，不加 FOR UPDATE（避免无谓行锁）。
     * 入参 { ent, site }；返回 { success, keywords:["不干胶","外箱",...] }。
     */
    @RequestMapping("/queryLotControlKeywords")
    public JSONObject queryLotControlKeywords(@RequestBody JSONObject req) {
        JSONObject result = new JSONObject();
        try {
            String ent = req.getStr("ent");
            if (isBlank(ent)) ent = "60";
            String site = req.getStr("site");
            if (isBlank(site)) site = "NBYL";
            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            List<Map<String, Object>> rows = sfaaMapper.queryLotControlKeywords(params);
            JSONArray keywords = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    String kw = trimToEmpty(getValueIgnoreCase(row, "imaduc001"));
                    if (!kw.isEmpty()) keywords.add(kw);
                }
            }
            result.set("success", true);
            result.set("keywords", keywords);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 自动计算物料齐套性：按「品号 + 订单号」批量查专用批次库存（inag_t）。
     * 仅对品名命中 imaduc_t 关键字的物料调用；SQL 里 inag006 = 订单号 或 订单号||'-'||订单项次，
     * 保证「订单号段完全相等、项次后缀可不同」，不会把前缀相似的其他订单批次算进来。
     * 其余过滤（inag008>0 / inaa009='Y' / inaastus='Y'）与原 /queryStockByItems 一致。
     * 入参 { ent, site, pairs:[{itemno, orderno}, ...] }；同对去重、单批上限 500 对（控制 SQL 长度）。
     * 返回 { success, data:[{itemno, orderno, stockqty}] }；无匹配的组合不返回行，前端按 0 处理
     * （查不到就是该订单没有可用批次库存，绝不能退回按品号汇总串用其他订单库存）。
     */
    @RequestMapping("/queryStockByItemOrders")
    public JSONObject queryStockByItemOrders(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            Object raw = request.get("pairs");
            List<Map<String, Object>> pairs = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            if (raw instanceof List) {
                for (Object o : (List<?>) raw) {
                    if (!(o instanceof Map)) continue;
                    @SuppressWarnings("unchecked")
                    Map<String, Object> m = (Map<String, Object>) o;
                    String item = trimToEmpty(getValueIgnoreCase(m, "itemno"));
                    String order = trimToEmpty(getValueIgnoreCase(m, "orderno"));
                    if (item.isEmpty() || order.isEmpty()) continue;
                    if (!seen.add(item + "||" + order)) continue;
                    if (pairs.size() >= 500) break;   // 前端按 200 一批，这里兜底防 UNION ALL 过长
                    Map<String, Object> one = new HashMap<>();
                    one.put("itemno", item);
                    one.put("orderno", order);
                    pairs.add(one);
                }
            }
            JSONArray dataList = new JSONArray();
            if (!pairs.isEmpty()) {
                Map<String, Object> params = new HashMap<>();
                params.put("ent", ent);
                params.put("site", site);
                params.put("pairs", pairs);
                for (int i = 0; i < pairs.size(); i++) {
                    params.put("item" + i, pairs.get(i).get("itemno"));
                    params.put("order" + i, pairs.get(i).get("orderno"));
                }
                List<Map<String, Object>> rows = sfaaMapper.queryMrpStockByItemOrders(params);
                if (rows != null) {
                    for (Map<String, Object> row : rows) {
                        JSONObject item = new JSONObject();
                        for (Map.Entry<String, Object> entry : row.entrySet()) {
                            item.set(entry.getKey().toLowerCase(), entry.getValue());
                        }
                        dataList.add(item);
                    }
                }
            }
            result.set("success", true);
            result.set("data", dataList);
            result.set("total", dataList.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 物料计划排程：保存/更新 sfakuc_t（新增/编辑行 + 移除行）。
     * 前端 POST /saveMaterialPlan
     *
     * 请求体 JSON：
     * {
     *   "token":"...",
     *   "ent":"60", "site":"NBYL",
     *   "orderno":"订单号", "orderseq":"订单序号",
     *   "added":[ { 8 列主键 + sfakuc003 请购单数量 + sfakuc006 需求日期 + sfakuc016 排程数量 (+ sfakuc011 订单需求数量) } ],
     *   "deleted":[ { sfakucent, sfakucsite, sfakuc004, sfakuc005, sfakuc002, sfakuc001, sfakuc0012, sfakuc010 } ]
     * }
     *
     * 判重主键（8 列）：sfakucent + sfakucsite + sfakuc004(订单号) + sfakuc005(订单序号)
     *             + sfakuc002(品号) + sfakuc001(请购单号) + sfakuc0012(请购序号)
     *             + sfakuc010(工单号)  ← 新增：同订单项次+同品号+同请购单的多张工单要分开算，必须带工单号
     *   背景：数据库实物主键 SFAKUC_PK 原只有 4 列（账套+据点+请购单号+品号），缺少工单号/订单序号，
     *         导致后写工单行撞主键被丢弃（如 YLM109-261000065）。需 DBA 扩成上述 8 列，代码口径同步。
     *   相同主键存在 → 更新值列 sfakuc003 / sfakuc006 / sfakuc016
     *   相同主键不存在 → 插入 8 主键列 + 值列 sfakuc003 / sfakuc006 / sfakuc016 (+ sfakuc011)
     * deleted 中按相同 8 列主键逐条删除（DELETE 仅删匹配行，无匹配则影响 0 行，不会误删）
     *
     * 返回: { success, insertCount, updateCount, skipCount, deleteCount }
     */
    @PostMapping("/saveMaterialPlan")
    @Transactional("secondTransactionManager")
    public JSON saveMaterialPlan(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        int insertCount = 0, updateCount = 0, skipCount = 0, deleteCount = 0;
        final long saveT0 = System.currentTimeMillis();
        try {
            detectSfakuc020();   // 探测 sfakuc020 列是否存在，决定 INSERT/UPDATE 是否引用该列
            detectSfakuc021();   // 探测 sfakuc021（库存总数量）列是否存在，决定 INSERT/UPDATE 是否写入
            detectSfakucCrtCols(); // 探测创建时间/创建人列，INSERT 时写 sysdate + userid
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            // 自动计算前已清空 sfakuc_t：前端已按 8 列主键（含工单号）全局去重，无需再逐行查重。
            // findByPk 用 TRIM(col) 判重导致普通主键索引失效，逐行调用是保存阶段的主要耗时来源。
            // 跳过查重后仍保留 ORA-00001 撞主键转更新兜底，手动保存（右表编辑）仍走原判重逻辑。
            boolean skipExistCheck = Boolean.parseBoolean(getString(request, "skipExistCheck"));
            // 操作人账号：新增 sfakuc_t 行时写 sfakuccrtid。前端 saveMaterialPlan 已随请求带上；
            // 为空时写 NULL，不阻断保存（与 sfahuc_t 的 userid 口径一致）。
            String reqUserId = getString(request, "userid");

            // 1) 先处理删除：仅对 deleted 中按主键匹配到的行删除（存在才删）
            List<Map<String, Object>> deleted = (List<Map<String, Object>>) request.get("deleted");
            if (deleted != null && !deleted.isEmpty()) {
                deleteCount += deleteSfakucRecords(ent, site, deleted);
            }

            // 2) 再处理新增/更新：added 中逐行判重
            // 请购单号/序号变更 → 回写请购备注(pmdb050)；需求日期变更 → 回写 pmdb030；两者均记录变更历程 logiuc_t。
            // 同一请购单(单号+序号)可能对应多个品号，这里按单据去重，只写一次、只记一条日志。
            java.util.Map<String, String[]> reqChanged = new java.util.LinkedHashMap<>();
            java.util.Map<String, String[]> dateChanged = new java.util.LinkedHashMap<>();
            String userName = getString(request, "userName");
            List<Map<String, Object>> added = (List<Map<String, Object>>) request.get("added");
            if (added != null) {
                // 批内判重：同一批 added 出现相同主键时，第二条起直接走更新，
                // 避免「第一条 INSERT 刚写入、第二条再 INSERT」撞主键(ORA-00001)
                java.util.Set<String> seenPk = new java.util.HashSet<>();
                // 【性能】自动计算保存改用 INSERT ALL 批量写入：攒够 100 行执行一次
                java.util.List<Map<String, Object>> pendingInserts = new java.util.ArrayList<>();
                for (Map<String, Object> row : added) {
                    String c = getString(row, "sfakucent");
                    if (isBlank(c)) c = ent;
                    String s = getString(row, "sfakucsite");
                    if (isBlank(s)) s = site;
                    String f004 = getString(row, "sfakuc004");   // 订单号
                    String f005 = getString(row, "sfakuc005");   // 订单序号
                    String f002 = getString(row, "sfakuc002");   // 品号
                    String f001 = getString(row, "sfakuc001");   // 请购单号
                    String f0012 = getString(row, "sfakuc0012"); // 请购序号
                    String f010 = getString(row, "sfakuc010");   // 工单号（8 列主键之一，分开算的关键）
                    // 主键必填校验（订单号/序号/品号/请购单号/请购序号任一为空则跳过，避免撞到 NULL 主键或脏数据）
                    if (isBlank(f004) || isBlank(f005) || isBlank(f002) || isBlank(f001) || isBlank(f0012)) {
                        System.out.println("[saveMaterialPlan] 跳过本条：主键(订单号/序号/品号/请购单号/请购序号)存在空值");
                        skipCount++;
                        continue;
                    }
                    // 主键值统一 TRIM，保证「批内判重 / 查重 / 插入」三处取值口径一致
                    c = c.trim(); s = s.trim();
                    f004 = f004.trim(); f005 = f005.trim(); f002 = f002.trim(); f001 = f001.trim(); f0012 = f0012.trim();
                    // 工单号是 8 列主键之一，Oracle 主键列不能为 NULL（空串也按 NULL 处理）。
                    // 手工新增、未关联到工单的行可能为空，统一用占位符，保证判重口径一致、不丢行。
                    f010 = isBlank(f010) ? "(无工单)" : f010.trim();

                    // 变更识别：oldPmdocno/oldPmseq/oldReqdate 由前端按加载快照(_origin)回传，没有旧快照的新行不参与
                    String oldDoc = getString(row, "oldPmdocno");
                    String oldSeq = getString(row, "oldPmseq");
                    String oldDate = getString(row, "oldReqdate");
                    if (!isBlank(oldDoc)) {
                        boolean reqChangedRow = !oldDoc.trim().equals(f001)
                                || !(oldSeq == null ? "" : oldSeq.trim()).equals(f0012);
                        if (reqChangedRow) {
                            // 请购备注新值：订单号-订单序号-1-1
                            reqChanged.putIfAbsent(f001 + "|" + f0012,
                                    new String[]{f001, f0012, f004 + "-" + f005 + "-1-1"});
                        }
                        String newDate = getString(row, "sfakuc006");
                        if (!isBlank(oldDate) && !isBlank(newDate) && !oldDate.trim().equals(newDate.trim())) {
                            dateChanged.putIfAbsent(f001 + "|" + f0012,
                                    new String[]{f001, f0012, newDate.trim()});
                        }
                    }

                    Map<String, Object> pk = new HashMap<>();
                    pk.put("sfakucent", c);
                    pk.put("sfakucsite", s);
                    pk.put("sfakuc004", f004);
                    pk.put("sfakuc005", f005);
                    pk.put("sfakuc002", f002);
                    pk.put("sfakuc001", f001);
                    pk.put("sfakuc0012", f0012);
                    pk.put("sfakuc010", f010);   // 工单号入主键：同订单项次+同品号+同请购单的多张工单分开存

                    Map<String, Object> upd = new HashMap<>(pk);
                    upd.put("sfakuc003", getString(row, "sfakuc003"));
                    upd.put("sfakuc006", getString(row, "sfakuc006"));
                    upd.put("sfakuc016", getString(row, "sfakuc016"));
                    upd.put("sfakuc010", f010);   // 与 pk 同一个值（空值已占位），避免主键与实际写入不一致
                    upd.put("sfakuc012", getString(row, "sfakuc012"));
                    upd.put("sfakuc013", getString(row, "sfakuc013"));
                    upd.put("sfakuc014", getString(row, "sfakuc014"));   // 工单未领量
                    upd.put("sfakuc015", getString(row, "sfakuc015"));   // 工单优先级(左表 sfahucseq)
                    upd.put("sfakuc009", getString(row, "sfakuc009"));   // 已收货数量(自制件取工单入库数)
                    upd.put("sfakuc017", getString(row, "sfakuc017"));   // 库存可供应量
                    upd.put("sfakuc018", getString(row, "sfakuc018"));   // 成套数
                    upd.put("sfakucstus", getString(row, "sfakucstus")); // 审核码 Y/N
                    upd.put("sfakuc020", getString(row, "sfakuc020"));   // 是否关联请购单 Y/N
                    // sfakuc021 库存总数量是 NUMBER 列：空串必须转 null，否则 ORA-01722 无效数字
                    String stockQtyStr = getString(row, "sfakuc021");
                    upd.put("sfakuc021", isBlank(stockQtyStr) ? null : stockQtyStr);
                    // 创建人：insert 时写 sfakuccrtid；按行传入优先，否则取请求级 userid
                    String rowUserId = getString(row, "userid");
                    upd.put("userid", isBlank(rowUserId) ? reqUserId : rowUserId);

                    // 批内已出现过同主键：直接更新（该行多半是本批前一条刚 INSERT 的）
                    // 批内判重键补上工单号 f010：同订单项次+同品号+同请购单的多张工单不能互相覆盖
                    boolean dupInBatch = !seenPk.add(c + "|" + s + "|" + f004 + "|" + f005 + "|" + f002 + "|" + f001 + "|" + f0012 + "|" + f010);
                    Map<String, Object> existing = dupInBatch ? pk : (skipExistCheck ? null : dsdataMapper.findSfakucByPk(pk));
                    if (existing == null || existing.isEmpty()) {
                        Map<String, Object> ins = new HashMap<>(pk);
                        ins.put("sfakuc003", upd.get("sfakuc003"));
                        ins.put("sfakuc006", upd.get("sfakuc006"));
                        ins.put("sfakuc016", upd.get("sfakuc016"));
                        ins.put("sfakuc011", getString(row, "sfakuc011"));
                        // 工单号/开工日期/完工日期：点「>」从中间表带出，随保存落库（漏拷会导致写库恒为 NULL）
                        ins.put("sfakuc010", upd.get("sfakuc010"));
                        ins.put("sfakuc012", upd.get("sfakuc012"));
                        ins.put("sfakuc013", upd.get("sfakuc013"));
                        ins.put("sfakuc014", upd.get("sfakuc014"));   // 工单未领量（漏拷会导致写库恒为 NULL）
                        ins.put("sfakuc015", upd.get("sfakuc015"));   // 工单优先级（漏拷会导致写库恒为 NULL）
                        ins.put("sfakuc009", upd.get("sfakuc009"));
                        ins.put("sfakuc017", upd.get("sfakuc017"));
                        ins.put("sfakuc018", upd.get("sfakuc018"));
                        ins.put("sfakuc020", upd.get("sfakuc020"));   // 是否关联请购单 Y/N
                        ins.put("sfakuc021", upd.get("sfakuc021"));   // 库存总数量（成套计算时合计）
                        ins.put("userid", upd.get("userid"));         // 创建人账号（INSERT 写 sfakuccrtid）
                        ins.put("sfakucstus", upd.get("sfakucstus"));   // 审核码（漏拷会导致写库恒为 N）
                        if (skipExistCheck) {
                            // 【性能】自动计算保存：攒够 500 行用 INSERT ALL + APPEND 直路径一次写入，
                            // 减少往返与 redo；每批独立事务提交（规避直路径插入的 ORA-12838）。
                            // 阈值与前端 saveAllInBatches 的 batchSize 保持一致，保证一次请求只提交一次。
                            pendingInserts.add(ins);
                            if (pendingInserts.size() >= 500) {
                                int[] flushed = flushSfakucInserts(pendingInserts);
                                insertCount += flushed[0];
                                updateCount += flushed[1];
                                skipCount += flushed[2];
                            }
                        } else {
                        try {
                            dsdataMapper.insertSfakuc(ins);
                            insertCount++;
                        } catch (Exception insEx) {
                            // 兜底：判重遗漏（历史数据带尾空格/类型差异导致 TRIM 匹配不上）或跨请求分批写入
                            // 撞主键时，MyBatis 抛的原始异常可能是 SQLIntegrityConstraintViolationException
                            // 而非 Spring 的 DuplicateKeyException。仅对 ORA-00001/唯一约束冲突转更新；
                            // 其余异常必须原样抛出，不能吞掉真实故障。
                            String msg = String.valueOf(insEx.getMessage());
                            boolean uniqueViolation = msg.contains("ORA-00001")
                                    || msg.toLowerCase().contains("unique constraint")
                                    || insEx instanceof org.springframework.dao.DuplicateKeyException;
                            if (!uniqueViolation) {
                                if (insEx instanceof RuntimeException) throw (RuntimeException) insEx;
                                throw new RuntimeException(insEx);
                            }
                            // 转更新：更新影响 0 行也不再抛出，避免整批事务回滚导致自动计算全盘失败，
                            // 仅计入跳过数（前端已在保存前按 8 列主键全局去重，这里只作最后一层保护）。
                            int n = 0;
                            try {
                                n = dsdataMapper.updateSfakucByPk(upd);
                            } catch (Exception upEx) {
                                // 事务已被标记回滚等情形下 UPDATE 也可能失败：不扩散，按跳过处理
                                System.out.println("[saveMaterialPlan] 主键冲突转更新失败，跳过本行：" + upEx.getMessage());
                            }
                            if (n > 0) updateCount++;
                            else skipCount++;
                        }
                        }
                    } else {
                        dsdataMapper.updateSfakucByPk(upd);
                        updateCount++;
                    }
                }
                // 收尾：把剩余不足 100 行的待新增行一次写入
                if (!pendingInserts.isEmpty()) {
                    int[] flushed = flushSfakucInserts(pendingInserts);
                    insertCount += flushed[0];
                    updateCount += flushed[1];
                    skipCount += flushed[2];
                }
            }

            // 3) 请购单相关回写 + 变更历程：日志写失败不影响主数据保存，单独计数返回
            int logCount = 0, logFailCount = 0;
            for (String[] v : reqChanged.values()) {
                String oldRemark = dsdataMapper.selectPmdb050(ent, v[0], v[1]);
                dsdataMapper.updatePmdb050(ent, v[0], v[1], v[2]);
                try {
                    dsdataMapper.insertLogiuc(userName, oldRemark, v[2], "pmdb050", "请购备注", v[0], v[1]);
                    logCount++;
                } catch (Exception logEx) {
                    logFailCount++;
                    System.out.println("[saveMaterialPlan] 写 logiuc_t 失败(pmdb050)：" + logEx.getMessage());
                }
            }
            for (String[] v : dateChanged.values()) {
                String oldNeedDate = dsdataMapper.selectPmdb030(ent, v[0], v[1]);
                dsdataMapper.updatePmdb030(ent, v[0], v[1], v[2]);
                try {
                    dsdataMapper.insertLogiuc(userName, oldNeedDate, v[2], "pmdb030", "需求日期", v[0], v[1]);
                    logCount++;
                } catch (Exception logEx) {
                    logFailCount++;
                    System.out.println("[saveMaterialPlan] 写 logiuc_t 失败(pmdb030)：" + logEx.getMessage());
                }
            }

            result.set("success", true);
            result.set("insertCount", insertCount);
            result.set("updateCount", updateCount);
            result.set("skipCount", skipCount);
            result.set("deleteCount", deleteCount);
            result.set("logCount", logCount);
            result.set("logFailCount", logFailCount);
            System.out.println("[saveMaterialPlan] OK ent=" + ent + " site=" + site
                    + " skipExistCheck=" + skipExistCheck
                    + " insert=" + insertCount + " update=" + updateCount + " skip=" + skipCount + " delete=" + deleteCount
                    + " cost=" + (System.currentTimeMillis() - saveT0) + "ms");
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
            System.out.println("[saveMaterialPlan] FAIL cost=" + (System.currentTimeMillis() - saveT0) + "ms msg=" + e.getMessage());
        }
        return result;
    }

    /**
     * 批量写入 sfakuc_t（自动计算保存用）：优先 INSERT ALL 一次写 100 行；
     * 撞主键（ORA-00001）时回退逐行 INSERT，仍冲突则转 UPDATE，避免整批事务回滚。
     * @param batch 待写入行（方法内清空）
     * @return int[]{insertCount, updateCount, skipCount}
     */
    private int[] flushSfakucInserts(List<Map<String, Object>> batch) {
        int ins = 0, upd = 0, skip = 0;
        if (batch == null || batch.isEmpty()) return new int[]{0, 0, 0};
        List<Map<String, Object>> rows = new ArrayList<>(batch);
        batch.clear();

        // 每批一个独立事务（REQUIRES_NEW）：INSERT-SELECT 用了 APPEND 直路径插入，
        // Oracle 要求直路径插入后同一事务内不能再 DML 该表（ORA-12838），故逐批提交隔离。
        TransactionTemplate tt = new TransactionTemplate(secondTransactionManager);
        tt.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        try {
            Map<String, Object> params = new HashMap<>();
            params.put("list", rows);
            long bt = System.currentTimeMillis();
            tt.execute(status -> {
                dsdataMapper.insertSfakucBatch(params);
                return null;
            });
            System.out.println("[sfakuc-save] INSERT-SELECT +APPEND size=" + rows.size() + " cost=" + (System.currentTimeMillis() - bt) + "ms");
            return new int[]{rows.size(), 0, 0};
        } catch (Exception ex) {
            String msg = String.valueOf(ex.getMessage());
            boolean uniqueViolation = msg.contains("ORA-00001")
                    || msg.toLowerCase().contains("unique constraint")
                    || ex instanceof org.springframework.dao.DuplicateKeyException;
            System.out.println("[sfakuc-save] batch FAILED size=" + rows.size() + " uniqueViolation=" + uniqueViolation
                    + " msg=" + (msg.length() > 400 ? msg.substring(0, 400) : msg));
            if (!uniqueViolation) {
                if (ex instanceof RuntimeException) throw (RuntimeException) ex;
                throw new RuntimeException(ex);
            }
        }
        // 回退：逐行普通 INSERT/UPDATE（无 APPEND），每行独立事务（直路径失败后同事务不能再 DML 该表）
        for (Map<String, Object> row : rows) {
            final Map<String, Object> r = row;
            try {
                tt.execute(status -> {
                    dsdataMapper.insertSfakuc(r);
                    return null;
                });
                ins++;
            } catch (Exception ex) {
                String msg = String.valueOf(ex.getMessage());
                boolean uniqueViolation = msg.contains("ORA-00001")
                        || msg.toLowerCase().contains("unique constraint")
                        || ex instanceof org.springframework.dao.DuplicateKeyException;
                if (!uniqueViolation) {
                    if (ex instanceof RuntimeException) throw (RuntimeException) ex;
                    throw new RuntimeException(ex);
                }
                int n = 0;
                try {
                    n = tt.execute(status -> dsdataMapper.updateSfakucByPk(r));
                } catch (Exception upEx) {
                    System.out.println("[saveMaterialPlan] 主键冲突转更新失败，跳过本行：" + upEx.getMessage());
                }
                if (n > 0) upd++;
                else skip++;
            }
        }
        return new int[]{ins, upd, skip};
    }

    /**
     * 物料计划排程：独立删除功能（与 /saveMaterialPlan 内删除逻辑一致）。
     * 前端 POST /deleteMaterialPlan
     * 请求体：{ ent, site, list:[ {sfakucent,sfakucsite,sfakuc004,sfakuc005,sfakuc002,sfakuc001,sfakuc0012,sfakuc010} ] }
     * 仅删除按 8 列主键（含工单号）匹配到的记录；无匹配则影响 0 行。
     * 返回: { success, deleteCount }
     */
    @PostMapping("/deleteMaterialPlan")
    @Transactional("secondTransactionManager")
    public JSON deleteMaterialPlan(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            List<Map<String, Object>> list = (List<Map<String, Object>>) request.get("list");
            int deleteCount = 0;
            if (list != null && !list.isEmpty()) {
                deleteCount = deleteSfakucRecords(ent, site, list);
            }
            result.set("success", true);
            result.set("deleteCount", deleteCount);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 「自动计算物料齐套性」：计算前清空当前账套 + 营运据点下的全部 sfakuc_t 记录。
     * 前端 POST /clearMaterialPlan，入参 { ent, site }；删除范围严格限定在该 ent/site。
     * 返回 { success, deleteCount }。
     */
    @PostMapping("/clearMaterialPlan")
    @Transactional("secondTransactionManager")
    public JSONObject clearMaterialPlan(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent.trim());
            params.put("site", site.trim());
            int n = dsdataMapper.clearSfakucByEntSite(params);
            result.set("success", true);
            result.set("deleteCount", n);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 预算结果档 xmdduc_t 新增列是否已同步到数据库（按数据字典探测一次并缓存）：
     *   006/007/008 = 计算后的需求/开工/完工日期；
     *   009 = 最上层品号（BOM 顶层料号，即预测表 xmdcuc001，2026-12-06 新增）。
     * 用户刚在 T100 字段设计器加列，实测 DSDATA 实表可能还没有；
     * 与 sfakuc020/021 一样按列探测，未同步的列 INSERT 不引用，避免计算接口 ORA-00904。
     * 返回值仍是 006/007/008 是否齐备；009 单独缓存到 OrderSqlProvider.XMDDUC_TOP_ITEM_PRESENT。
     */
    private static Boolean xmdducCalcDatesPresent = null;
    private static Boolean xmdducTopItemPresent = null;
    private static Boolean xmdducDetailMode = null;
    private boolean detectXmdducExtraColumns() {
        if (xmdducCalcDatesPresent == null || xmdducTopItemPresent == null || xmdducDetailMode == null) {
            boolean c6 = false, c7 = false, c8 = false, c9 = false;
            boolean cDoc = false, c10 = false, c11 = false, c12 = false, c13 = false, c14 = false;
            // 2026-12-07 字段映射：sfaluc004→xmdduc015、sfaluc005→xmdduc016、建立日期/人员→xmdduccrtdt/crtid
            boolean c15 = false, c16 = false, cCrtdt = false, cCrtid = false;
            // 2026-12-07：用户把 xmdducdocno 从主键移除，明细模式只看主键是否含 010（计算序号）
            boolean pk10 = false;
            try {
                // 2026-12-06 坑点：queryPlanColumns 的白名单只含 SFAKUC/SFAHUC，用它探测预算表列恒为 false；
                // 必须用专门的 queryForecastColumns，否则 xmdduc006~009 明明已同步也不会写。
                List<Map<String, Object>> cols = dsdataMapper.queryForecastColumns();
                if (cols != null) {
                    for (Map<String, Object> m : cols) {
                        String t = String.valueOf(getValueIgnoreCase(m, "table_name")).toUpperCase();
                        String c = String.valueOf(getValueIgnoreCase(m, "column_name")).toUpperCase();
                        if (!"XMDDUC_T".equals(t)) continue;
                        if ("XMDDUC006".equals(c)) c6 = true;
                        if ("XMDDUC007".equals(c)) c7 = true;
                        if ("XMDDUC008".equals(c)) c8 = true;
                        if ("XMDDUC009".equals(c)) c9 = true;
                        if ("XMDDUCDOCNO".equals(c)) cDoc = true;
                        if ("XMDDUC010".equals(c)) c10 = true;
                        if ("XMDDUC011".equals(c)) c11 = true;
                        if ("XMDDUC012".equals(c)) c12 = true;
                        if ("XMDDUC013".equals(c)) c13 = true;
                        if ("XMDDUC014".equals(c)) c14 = true;
                        if ("XMDDUC015".equals(c)) c15 = true;
                        if ("XMDDUC016".equals(c)) c16 = true;
                        if ("XMDDUCCRTDT".equals(c)) cCrtdt = true;
                        if ("XMDDUCCRTID".equals(c)) cCrtid = true;
                    }
                }
                // 明细模式必须主键也扩了，否则一个项次写多行会 ORA-00001；未扩键就继续用老口径
                List<Map<String, Object>> pk = dsdataMapper.queryXmdducPkColumns();
                if (pk != null) {
                    for (Map<String, Object> m : pk) {
                        String c = String.valueOf(getValueIgnoreCase(m, "column_name")).toUpperCase();
                        if ("XMDDUC010".equals(c)) pk10 = true;
                    }
                }
            } catch (Exception e) {
                c6 = c7 = c8 = c9 = false;
                cDoc = c10 = c11 = c12 = c13 = c14 = false;
                c15 = c16 = cCrtdt = cCrtid = false;
                pk10 = false;
            }
            xmdducCalcDatesPresent = c6 && c7 && c8;
            xmdducTopItemPresent = c9;
            // 2026-12-07：明细查询 SELECT 会用 006/007/008；主键已改为 9 列（去掉 docno，保留 010），
            // 只要求 010 在主键中即可，否则每次重算多行会撞主键 ORA-00001。
            // 2026-12-07：明细模式只要求 010~014 + 主键含 010；015/016/crtdt/crtid 是可选增强列。
            // 坑点：若把 015/016 当硬条件，新列未同步时明细模式关闭会走老口径 INSERT（只写 001~009），
            // 而主键含 011 会直接 ORA-01400。缺 015/016 时用 xmdducdocno/xmdducseq 映射 sfaluc004/005。
            xmdducDetailMode = c6 && c7 && c8 && cDoc && c10 && c11 && c12 && c13 && c14 && pk10;
            OrderSqlProvider.XMDDUC_CALC_DATES_PRESENT = xmdducCalcDatesPresent;
            OrderSqlProvider.XMDDUC_TOP_ITEM_PRESENT = xmdducTopItemPresent;
            OrderSqlProvider.XMDDUC_FULL_MAP_PRESENT = c15 && c16 && cCrtdt && cCrtid;
            OrderSqlProvider.XMDDUC_DETAIL_MODE = xmdducDetailMode;
            if (!xmdducDetailMode && cDoc && c10 && c11 && c12 && c13 && c14) {
                System.out.println("[xmdduc_t] 明细列已同步但主键缺 010（计算序号），暂不启用按节点明细；"
                        + "请 DBA 将主键改为(ent,site,seq,001,003,004,010,011,012)后重启服务");
            }
        }
        return xmdducCalcDatesPresent;
    }

    /**
     * 预测表展开行数列 xmdcuc005 是否已同步（2026-12-06 最终口径）。
     * 该列是 NUMBER(5,0)：计算后回写该预测行实际展开的 sfaluc_t 行数，不再存主件品号字符串。
     * 按数据字典探测一次并缓存，未同步时查询/回写都不引用该列，避免 ORA-00904。
     */
    private static Boolean xmdcucExpandedRowsPresent = null;
    private boolean detectXmdcucExpandedRows() {
        if (xmdcucExpandedRowsPresent != null) return xmdcucExpandedRowsPresent;
        boolean present = false;
        try {
            // 2026-12-06 坑点：同 detectXmdducExtraColumns，queryPlanColumns 白名单不含 XMDCUC_T，
            // 曾导致展开行数明明已同步却被判未同步、回写整段跳过。这里改走预测表专用探测。
            List<Map<String, Object>> cols = dsdataMapper.queryForecastColumns();
            if (cols != null) {
                for (Map<String, Object> m : cols) {
                    String t = String.valueOf(getValueIgnoreCase(m, "table_name")).toUpperCase();
                    String c = String.valueOf(getValueIgnoreCase(m, "column_name")).toUpperCase();
                    if ("XMDCUC_T".equals(t) && "XMDCUC005".equals(c)) { present = true; break; }
                }
            }
        } catch (Exception e) { present = false; }
        xmdcucExpandedRowsPresent = present;
        OrderSqlProvider.XMDCUC_EXPANDED_ROWS_PRESENT = present;
        return present;
    }

    /** sfakuc020（是否关联请购单）是否真实存在：按数据字典探测一次并缓存，供 SQL 构造器决定是否引用该列 */
    private static Boolean sfakuc020Present = null;
    private boolean detectSfakuc020() {
        if (sfakuc020Present != null) return sfakuc020Present;
        boolean present = false;
        try {
            List<Map<String, Object>> cols = dsdataMapper.queryPlanColumns();
            if (cols != null) {
                for (Map<String, Object> m : cols) {
                    String t = String.valueOf(getValueIgnoreCase(m, "table_name")).toUpperCase();
                    String c = String.valueOf(getValueIgnoreCase(m, "column_name")).toUpperCase();
                    if ("SFAKUC_T".equals(t) && "SFAKUC020".equals(c)) { present = true; break; }
                }
            }
        } catch (Exception e) { present = false; }
        sfakuc020Present = present;
        SfakucSqlProvider.SFAKUC020_PRESENT = present;
        return present;
    }

    /** sfakuc021（库存总数量，物料成套计算时合计）是否存在：与 sfakuc020 同样探测一次并缓存。
     *  列不存在时 SQL 构造器跳过该列，避免 ORA-00904。 */
    private static Boolean sfakuc021Present = null;
    private boolean detectSfakuc021() {
        if (sfakuc021Present != null) return sfakuc021Present;
        boolean present = false;
        try {
            List<Map<String, Object>> cols = dsdataMapper.queryPlanColumns();
            if (cols != null) {
                for (Map<String, Object> m : cols) {
                    String t = String.valueOf(getValueIgnoreCase(m, "table_name")).toUpperCase();
                    String c = String.valueOf(getValueIgnoreCase(m, "column_name")).toUpperCase();
                    if ("SFAKUC_T".equals(t) && "SFAKUC021".equals(c)) { present = true; break; }
                }
            }
        } catch (Exception e) { present = false; }
        sfakuc021Present = present;
        SfakucSqlProvider.SFAKUC021_PRESENT = present;
        return present;
    }

    /** sfakuccrtdt/sfakuccrtid（创建时间/创建人）是否都已加列：新增 INSERT 时写 sysdate + userid。
     *  与 sfakuc021 同样走 queryPlanColumns 白名单探测，缺列时跳过不引用。 */
    private static Boolean sfakucCrtColsPresent = null;
    private boolean detectSfakucCrtCols() {
        if (sfakucCrtColsPresent != null) return sfakucCrtColsPresent;
        boolean dt = false, id = false;
        try {
            List<Map<String, Object>> cols = dsdataMapper.queryPlanColumns();
            if (cols != null) {
                for (Map<String, Object> m : cols) {
                    String t = String.valueOf(getValueIgnoreCase(m, "table_name")).toUpperCase();
                    String c = String.valueOf(getValueIgnoreCase(m, "column_name")).toUpperCase();
                    if ("SFAKUC_T".equals(t)) {
                        if ("SFAKUCCRTDT".equals(c)) dt = true;
                        if ("SFAKUCCRTID".equals(c)) id = true;
                    }
                }
            }
        } catch (Exception e) { dt = false; id = false; }
        // 两列必须同时存在才写，避免只加了一列时 INSERT 报 ORA-00904
        sfakucCrtColsPresent = dt && id;
        SfakucSqlProvider.SFAKUC_CRT_COLS_PRESENT = sfakucCrtColsPresent;
        return sfakucCrtColsPresent;
    }

    /** sfahuc020/sfahuc021（采购件齐套数/采购件是否齐套）是否都已加列：按数据字典探测一次并缓存 */
    private static Boolean sfahucNewColsPresent = null;
    private boolean detectSfahucNewCols() {
        if (sfahucNewColsPresent != null) return sfahucNewColsPresent;
        boolean p020 = false, p021 = false;
        try {
            List<Map<String, Object>> cols = dsdataMapper.queryPlanColumns();
            if (cols != null) {
                for (Map<String, Object> m : cols) {
                    String t = String.valueOf(getValueIgnoreCase(m, "table_name")).toUpperCase();
                    String c = String.valueOf(getValueIgnoreCase(m, "column_name")).toUpperCase();
                    if ("SFAHUC_T".equals(t) && "SFAHUC020".equals(c)) p020 = true;
                    if ("SFAHUC_T".equals(t) && "SFAHUC021".equals(c)) p021 = true;
                }
            }
        } catch (Exception e) { p020 = false; p021 = false; }
        sfahucNewColsPresent = p020 && p021;
        return sfahucNewColsPresent;
    }

    /**
     * 「自动计算物料齐套性」前置检查：确认 sfakuc009 / sfakuc017 / sfakuc018 / sfahuc017 已加到表中。
     * 只读数据字典，缺列时前端在计算前中止（避免先清空 sfakuc_t 才发现列不存在）。
     * 返回 { success, columns:[...], missing:[...] }
     */
    @RequestMapping("/querySfakucColumns")
    public JSONObject querySfakucColumns(@RequestBody JSONObject req) {
        JSONObject result = new JSONObject();
        try {
            List<Map<String, Object>> rows = dsdataMapper.queryPlanColumns();
            JSONArray columns = new JSONArray();
            java.util.Set<String> found = new java.util.HashSet<>();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    String t = String.valueOf(getValueIgnoreCase(row, "table_name")).toUpperCase();
                    String c = String.valueOf(getValueIgnoreCase(row, "column_name")).toUpperCase();
                    String key = t + "." + c;
                    columns.add(key + " " + String.valueOf(getValueIgnoreCase(row, "data_type")));
                    found.add(key);
                }
            }
            String[] required = {
                    "SFAKUC_T.SFAKUC009", "SFAKUC_T.SFAKUC017", "SFAKUC_T.SFAKUC018", "SFAKUC_T.SFAKUC019", "SFAKUC_T.SFAKUC020",
                    "SFAHUC_T.SFAHUC017", "SFAHUC_T.SFAHUC019", "SFAHUC_T.SFAHUC020", "SFAHUC_T.SFAHUC021"
            };
            JSONArray missing = new JSONArray();
            for (String r : required) {
                if (!found.contains(r)) missing.add(r);
            }
            result.set("success", true);
            result.set("columns", columns);
            result.set("missing", missing);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 自制件 / 委外件：按 订单号+订单序号+品号 查对应生产工单，用于代替请购单。
     * 返回 { success, data: { sfaadocno, sfaa012(生产数量), sfaa050(入库数量) } | null }
     */
    @RequestMapping("/querySubWorkOrder")
    public JSONObject querySubWorkOrder(@RequestBody JSONObject req) {
        JSONObject result = new JSONObject();
        try {
            String ent = req.getStr("ent");
            if (isBlank(ent)) ent = "60";
            String site = req.getStr("site");
            if (isBlank(site)) site = "NBYL";
            String orderno = req.getStr("orderno");
            String orderseq = req.getStr("orderseq");
            String itemno = req.getStr("itemno");
            if (isBlank(orderno) || isBlank(orderseq) || isBlank(itemno)) {
                result.set("success", true);
                result.set("data", null);
                return result;
            }
            Map<String, Object> row = dsdataMapper.querySubWorkOrder(
                    ent.trim(), site.trim(), orderno.trim(), orderseq.trim(), itemno.trim());
            JSONObject data = null;
            if (row != null && !row.isEmpty()) {
                data = new JSONObject();
                for (Map.Entry<String, Object> e : row.entrySet()) {
                    data.set(e.getKey().toLowerCase(), e.getValue());
                }
            }
            result.set("success", true);
            result.set("data", data);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 自制件 / 委外件：批量按 (订单号, 订单序号, 品号) 查对应生产工单，用 ROW_NUMBER 一次算完。
     * 请求体: { "ent":"60", "site":"NBYL", "keys":[ {"orderno":"..","orderseq":"..","itemno":".."}, ... ] }
     * 返回: { "success":true, "data":[ {sfaadocno,sfaa012,sfaa050,sfaa020,orderno,orderseq,itemno}, ... ], "total":N }
     * 用途：自动计算「展开工单单身」阶段替代上千次逐 key 请求（前端按 key 建 Map 回填 subMap）。
     */
    @RequestMapping("/querySubWorkOrderBatch")
    public JSONObject querySubWorkOrderBatch(@RequestBody JSONObject req) {
        JSONObject result = new JSONObject();
        try {
            String ent = req.getStr("ent");
            if (isBlank(ent)) ent = "60";
            String site = req.getStr("site");
            if (isBlank(site)) site = "NBYL";
            List<Map<String, Object>> keys = new ArrayList<>();
            Object rawKeys = req.get("keys");
            if (rawKeys instanceof JSONArray) {
                for (Object o : (JSONArray) rawKeys) {
                    if (o instanceof JSONObject) {
                        JSONObject jo = (JSONObject) o;
                        Map<String, Object> m = new HashMap<>();
                        m.put("orderno", jo.getStr("orderno"));
                        m.put("orderseq", jo.getStr("orderseq"));
                        m.put("itemno", jo.getStr("itemno"));
                        keys.add(m);
                    }
                }
            }
            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            params.put("keys", keys);
            long t0 = System.currentTimeMillis();
            List<Map<String, Object>> rows = dsdataMapper.querySubWorkOrderBatch(params);
            long dbCost = System.currentTimeMillis() - t0;
            JSONArray dataList = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    for (Map.Entry<String, Object> e : row.entrySet()) {
                        item.set(e.getKey().toLowerCase(), e.getValue());
                    }
                    dataList.add(item);
                }
            }
            System.out.println("[querySubWorkOrderBatch] keys=" + keys.size()
                    + " rows=" + (rows == null ? 0 : rows.size()) + " dbCost=" + dbCost + "ms");
            result.set("success", true);
            result.set("data", dataList);
            result.set("total", rows == null ? 0 : rows.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 采购件：批量按 (订单号, 订单序号) 查该订单项次下全部品号的请购单。
     * 请求体: { "ent":"60", "site":"NBYL", "keys":[ {"orderno":"..","orderseq":".."}, ... ] }
     * 返回: { "success":true, "data":[ {orderno,orderseq,itemno,pmdocno,pmseq,reqdate,reqqty,recvqty}, ... ], "total":N }
     * 用途：自动计算「展开工单单身」阶段替代逐个订单项次请求（前端按 orderno||orderseq||itemno 分组回填）。
     */
    @RequestMapping("/queryRequisitionByOrderBatch")
    public JSONObject queryRequisitionByOrderBatch(@RequestBody JSONObject req) {
        JSONObject result = new JSONObject();
        try {
            String ent = req.getStr("ent");
            if (isBlank(ent)) ent = "60";
            String site = req.getStr("site");
            if (isBlank(site)) site = "NBYL";
            List<Map<String, Object>> keys = new ArrayList<>();
            Object rawKeys = req.get("keys");
            if (rawKeys instanceof JSONArray) {
                for (Object o : (JSONArray) rawKeys) {
                    if (o instanceof JSONObject) {
                        JSONObject jo = (JSONObject) o;
                        Map<String, Object> m = new HashMap<>();
                        m.put("orderno", jo.getStr("orderno"));
                        m.put("orderseq", jo.getStr("orderseq"));
                        keys.add(m);
                    }
                }
            }
            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            params.put("keys", keys);
            long t0 = System.currentTimeMillis();
            List<Map<String, Object>> rows = dsdataMapper.queryRequisitionByOrderBatch(params);
            long dbCost = System.currentTimeMillis() - t0;
            // SQL 按订单号 IN 取回（命中函数索引），同一订单其它订单序号的行在这里按请求精确过滤
            if (rows != null && !rows.isEmpty()) {
                Set<String> wantedKeys = new HashSet<>();
                for (Map<String, Object> k : keys) {
                    wantedKeys.add(trimToEmpty(k.get("orderno")) + "||" + trimToEmpty(k.get("orderseq")));
                }
                rows.removeIf(r -> !wantedKeys.contains(trimToEmpty(valueIgnoreCase(r, "orderno")) + "||"
                        + trimToEmpty(valueIgnoreCase(r, "orderseq"))));
            }
            // recvqty 已从 SQL 拆出：按去重的 (请购单号,序号) 批量聚合 pmdo015 后合并，
            // 口径与单条版相关子查询一致（NVL(SUM(pmdo015),0)），避免数千行逐行执行子查询
            long recvKeys = 0;
            long recvCost = 0;
            if (rows != null && !rows.isEmpty()) {
                List<String> docs = new ArrayList<>();
                List<String> seqs = new ArrayList<>();
                Set<String> seenKeys = new HashSet<>();
                for (Map<String, Object> row : rows) {
                    String doc = trimToEmpty(valueIgnoreCase(row, "pmdocno"));
                    String seq = trimToEmpty(valueIgnoreCase(row, "pmseq"));
                    if (doc.isEmpty()) continue;
                    if (seenKeys.add(doc + "||" + seq)) {
                        docs.add(doc);
                        seqs.add(seq);
                    }
                }
                recvKeys = docs.size();
                long rt0 = System.currentTimeMillis();
                Map<String, Object> recvMap = new HashMap<>();
                final int RK_BATCH = 200;
                for (int from = 0; from < docs.size(); from += RK_BATCH) {
                    int to = Math.min(from + RK_BATCH, docs.size());
                    Map<String, Object> p = new HashMap<>();
                    p.put("ent", ent);
                    p.put("keyCount", to - from);
                    for (int i = from; i < to; i++) {
                        p.put("k" + (i - from) + "doc", docs.get(i));
                        p.put("k" + (i - from) + "seq", seqs.get(i));
                    }
                    List<Map<String, Object>> recvRows = dsdataMapper.queryRecvQtyByKeys(p);
                    if (recvRows != null) {
                        for (Map<String, Object> r : recvRows) {
                            recvMap.put(trimToEmpty(valueIgnoreCase(r, "pmdocno")) + "||"
                                    + trimToEmpty(valueIgnoreCase(r, "pmseq")), valueIgnoreCase(r, "recvqty"));
                        }
                    }
                }
                for (Map<String, Object> row : rows) {
                    Object v = recvMap.get(trimToEmpty(valueIgnoreCase(row, "pmdocno")) + "||"
                            + trimToEmpty(valueIgnoreCase(row, "pmseq")));
                    row.put("recvqty", v == null ? 0 : v);
                }
                recvCost = System.currentTimeMillis() - rt0;
            }
            JSONArray dataList = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    for (Map.Entry<String, Object> e : row.entrySet()) {
                        item.set(e.getKey().toLowerCase(), e.getValue());
                    }
                    dataList.add(item);
                }
            }
            System.out.println("[queryRequisitionByOrderBatch] keys=" + keys.size()
                    + " rows=" + (rows == null ? 0 : rows.size()) + " dbCost=" + dbCost + "ms"
                    + " recvKeys=" + recvKeys + " recvCost=" + recvCost + "ms");
            result.set("success", true);
            result.set("data", dataList);
            result.set("total", rows == null ? 0 : rows.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 自动计算齐套性：把每个工单的最小成套数回写到 sfahuc_t.sfahuc017。
     * 入参 { ent, site, list:[{ workOrderNo, kits }] }；返回 { success, updated }
     */
    @PostMapping("/saveWorkOrderKits")
    @Transactional("secondTransactionManager")
    public JSONObject saveWorkOrderKits(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            List<Map<String, Object>> list = (List<Map<String, Object>>) request.get("list");
            int updated = 0;
            if (list != null && !list.isEmpty()) {
                // 【性能】原实现每张工单一条 UPDATE，且 WHERE 的 TRIM(sfahuc001) 只能全表扫，
                // 几十~几百张工单会放大成大量全表扫描。改为一次批量 CASE 更新，全表只扫一次。
                // 同一工单号重复出现时以最后一条为准（与逐条顺序更新的结果一致）。
                Map<String, String> kitsByWo = new LinkedHashMap<>();
                for (Map<String, Object> item : list) {
                    String wo = getString(item, "workOrderNo");
                    if (isBlank(wo)) continue;
                    String kits = getString(item, "kits");
                    kitsByWo.put(wo.trim(), kits == null ? "" : kits.trim());
                }
                if (!kitsByWo.isEmpty()) {
                    List<Map<String, Object>> params = new ArrayList<>(kitsByWo.size());
                    for (Map.Entry<String, String> e : kitsByWo.entrySet()) {
                        Map<String, Object> p = new HashMap<>(2);
                        p.put("workOrderNo", e.getKey());
                        p.put("kits", e.getValue());
                        params.add(p);
                    }
                    updated = sfahucMapper.updateSfahucKitsBatch(ent.trim(), site.trim(), params);
                }
            }
            result.set("success", true);
            result.set("updated", updated);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 自动计算齐套性：回写两档的「是否齐套」标志（须在 sfakuc_t 与 sfahuc017 全部写入之后调用）。
     *   sfakuc019 = 'Y' 当 NVL(sfakuc017,0) - NVL(sfakuc014,0) >= 0，否则 'N'
     *   sfahuc019 = 'Y' 当 NVL(sfaa049,0) + NVL(sfahuc017,0) >= NVL(sfaa012,0)，否则 'N'
     * workOrders 为空时回写整个账套/据点（仅重算标志入口用）；非空时只回写本次计算涉及的工单。
     * 说明：此段描述的是 calculateKitFlags（方法体在本方法之后）。
     */
    /**
     * 左表「>」展开前：工单余量为 0（已入库完成）时不计算物料，
     * 直接把 sfahuc_t 的「是否齐套 sfahuc019」「采购件是否齐套 sfahuc020」置为 Y。
     */
    @PostMapping("/markKitFlagsY")
    @Transactional("secondTransactionManager")
    public JSONObject markKitFlagsY(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            List<String> workOrders = new ArrayList<>();
            Object woRaw = request.get("workOrders");
            if (woRaw instanceof List) {
                for (Object o : (List<?>) woRaw) {
                    String wo = o == null ? null : String.valueOf(o).trim();
                    if (!isBlank(wo)) workOrders.add(wo);
                }
            }
            if (workOrders.isEmpty()) {
                result.set("success", false);
                result.set("message", "未指定工单号");
                return result;
            }
            int updated = sfahucMapper.markKitFlagsY(ent, site, workOrders);
            result.set("success", true);
            result.set("updatedCount", updated);
        } catch (Exception e) {
            e.printStackTrace();
            result.set("success", false);
            result.set("message", "置齐套标志失败：" + e.getMessage());
        }
        return result;
    }

    /**
     * 批量 BOM 展开处理：一次性处理多条主计划排程档记录，避免前端串行 10 次 HTTP 请求。
     * 与 /queryOrderBom 逻辑完全一致，但预查询（sfaa_t/sfahuc_t/qgd/ypgds/根节点字典）
     * 都用 IN 条件批量一次查完，所有订单行共享同一个 bomCache 缓存 BOM 子件结果
     * （同一品号在不同订单的 BOM 中出现时只查一次数据库），极大减少 SQL 次数。
     *
     * 请求体 JSON：
     * {
     *     "ent": "60",           // 账套，默认 60
     *     "site": "NBYL",        // 据点，默认 NBYL
     *     "imaf013": "2",        // 补货策略过滤：'2'=只返自制件；不传=全返
     *     "x_flag": "N",         // 是否隐藏虚拟件：'N'=隐藏（上提子件）；不传=展示
     *     "lang": "zh_CN",       // 语言，默认 zh_CN
     *     "orders": [            // 批量订单行，每批建议 ≤ 50 条
     *         {"xmdddocno": "...", "xmddseq": "...", "xmdd001": "..."},
     *         ...
     *     ]
     * }
     *
     * 返回：{ "success": true, "tree": [...], "flat": [...], "timing": {...} }
     * tree 为所有订单合并后的根节点数组，flat 为合并后的扁平明细
     */
    @PostMapping("/batchQueryOrderBom")
    public JSONObject batchQueryOrderBom(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            long t0 = System.nanoTime();
            long[] bomStats = new long[3];
            Map<String, List<Map<String, Object>>> bomCache = new HashMap<>();

            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            String imaf013 = getString(request, "imaf013");
            if (isBlank(imaf013)) imaf013 = "2";
            String xFlag = getString(request, "x_flag");
            if (isBlank(xFlag)) xFlag = "Y";
            String lang = getString(request, "lang");
            if (isBlank(lang)) lang = "zh_CN";

            // 1. 解析批量订单行
            Object rawOrders = request.get("orders");
            List<Map<String, Object>> orders = new ArrayList<>();
            if (rawOrders instanceof List) {
                for (Object o : (List<?>) rawOrders) {
                    if (o instanceof Map) orders.add((Map<String, Object>) o);
                }
            }
            if (orders.isEmpty()) {
                result.set("success", false);
                result.set("message", "orders 为空");
                return result;
            }

            // 2. 收集所有订单号、序号、根节点品号（去重）
            Set<String> orderNoSet = new LinkedHashSet<>();
            Set<String> orderSeqSet = new LinkedHashSet<>();
            Set<String> rootItemSet = new LinkedHashSet<>();
            List<String[]> orderPairs = new ArrayList<>();  // docNo|seq|itemNo 保持原始顺序
            for (Map<String, Object> o : orders) {
                String docNo = String.valueOf(o.getOrDefault("xmdddocno", "")).trim();
                String seq = String.valueOf(o.getOrDefault("xmddseq", "")).trim();
                String itemNo = String.valueOf(o.getOrDefault("xmdd001", "")).trim();
                if (isBlank(docNo)) continue;
                orderNoSet.add(docNo);
                if (!isBlank(seq)) orderSeqSet.add(seq);
                if (!isBlank(itemNo)) rootItemSet.add(itemNo);
                orderPairs.add(new String[]{docNo, seq, itemNo});
            }
            if (orderNoSet.isEmpty()) {
                result.set("success", false);
                result.set("message", "所有订单的订单号(xmdddocno)为空");
                return result;
            }

            List<String> orderNos = new ArrayList<>(orderNoSet);
            List<String> orderSeqs = new ArrayList<>(orderSeqSet);
            List<String> rootItems = new ArrayList<>(rootItemSet);

            long _tm;

            // ===== 3. 批量预查询：所有 SQL 都用 IN 条件一次查出 =====

            // 3a. sfaa_t 直接关联工单（按多个订单号 IN 查）
            _tm = System.nanoTime();
            Map<String, Object> sfaaBatchParams = new HashMap<>();
            sfaaBatchParams.put("ent", ent);
            sfaaBatchParams.put("site", site);
            sfaaBatchParams.put("lang", lang);
            sfaaBatchParams.put("orderNos", orderNos);
            sfaaBatchParams.put("orderSeqs", orderSeqs);
            List<Map<String, Object>> sfaaDirectRows = dsdataMapper.querySfaaByOrderBatch(sfaaBatchParams);
            long tSfaaBatchMs = (System.nanoTime() - _tm) / 1_000_000;

            // 3b. sfahuc_t + sfaa_t 排程档关联工单（批量）
            _tm = System.nanoTime();
            List<Map<String, Object>> sfaaScheduleRows = dsdataMapper.querySfaaByScheduleBatch(sfaaBatchParams);
            tSfaaBatchMs += (System.nanoTime() - _tm) / 1_000_000;

            // 合并 sfaaIndex（排程档优先，按品号建索引）
            // 注意：批量查的结果包含所有订单的工单，要按订单号+序号区分归属
            // —— 但 expandBomTree 里用 sfaaIndex 只按品号匹配，不按订单！
            // 这里的处理方式是：把所有订单的工单合并到同一个 sfaaIndex，只要品号对上就可以关联到工单
            // 这与单个 queryOrderBom 行为一致（它也只按 sfaa010 品号匹配，不区订单）
            // 唯一的差异：不同订单同一品号的工单被合并。这在批量展开场景下是可接受的
            Map<String, List<Map<String, Object>>> sfaaIndex = new HashMap<>();
            if (sfaaScheduleRows != null) {
                for (Map<String, Object> r : sfaaScheduleRows) {
                    String item010 = stringValueIgnoreCase(r, "sfaa010");
                    if (!isBlank(item010)) sfaaIndex.computeIfAbsent(item010, k -> new ArrayList<>()).add(r);
                }
            }
            if (sfaaDirectRows != null) {
                for (Map<String, Object> r : sfaaDirectRows) {
                    String item010 = stringValueIgnoreCase(r, "sfaa010");
                    if (!isBlank(item010)) {
                        // 排程档优先：若 sfaaIndex 已有此品号则跳过 direct
                        sfaaIndex.computeIfAbsent(item010, k -> new ArrayList<>()).add(r);
                    }
                }
            }

            // 3c. qgd 请购单/采购单（批量）
            _tm = System.nanoTime();
            List<Map<String, Object>> qgdRows = dsdataMapper.queryQgdBatch(sfaaBatchParams);
            long tQgdBatchMs = (System.nanoTime() - _tm) / 1_000_000;
            Map<String, List<Map<String, Object>>> qgdIndex = new HashMap<>();
            if (qgdRows != null) {
                for (Map<String, Object> r : qgdRows) {
                    String item = stringValueIgnoreCase(r, "itemNo");
                    if (!isBlank(item)) qgdIndex.computeIfAbsent(item, k -> new ArrayList<>()).add(r);
                }
            }

            // 3d. ypgds 已排工单数量（批量，按所有订单号一次查）
            _tm = System.nanoTime();
            Map<String, Object> ypgdsParams = new HashMap<>();
            ypgdsParams.put("sfahucent", ent);
            ypgdsParams.put("sfahucsite", site);
            ypgdsParams.put("orderNos", orderNos);
            List<Map<String, Object>> ypgdsRows = sfaaMapper.queryOrderScheduledQtyByItemBatch(ypgdsParams);
            long tYpgdsBatchMs = (System.nanoTime() - _tm) / 1_000_000;
            Map<String, BigDecimal> ypgdsByItem = new HashMap<>();
            if (ypgdsRows != null) {
                for (Map<String, Object> r : ypgdsRows) {
                    String item = stringValueIgnoreCase(r, "sfahuc002");
                    if (!isBlank(item)) ypgdsByItem.put(item, toBigDecimal(getValueIgnoreCase(r, "ypgds")));
                }
            }

            // 3e. 根节点字典查询（批量，所有根节点品号一次查）
            _tm = System.nanoTime();
            Map<String, Object> rootImBatchParams = new HashMap<>();
            rootImBatchParams.put("ent", ent);
            rootImBatchParams.put("site", site);
            rootImBatchParams.put("items", rootItems);
            List<Map<String, Object>> rootImRows = dsdataMapper.queryItemImBatch(rootImBatchParams);
            Map<String, String> rootIm013Map = new HashMap<>();
            if (rootImRows != null) {
                for (Map<String, Object> r : rootImRows) {
                    String item = stringValueIgnoreCase(r, "imaf001");
                    rootIm013Map.put(item, stringValueIgnoreCase(r, "imaf013"));
                }
            }

            Map<String, Object> rootDescBatchParams = new HashMap<>();
            rootDescBatchParams.put("ent", ent);
            rootDescBatchParams.put("lang", lang);
            rootDescBatchParams.put("items", rootItems);
            List<Map<String, Object>> rootDescRows = dsdataMapper.queryItemDescBatch(rootDescBatchParams);
            Map<String, String> rootDescMap = new HashMap<>();
            Map<String, String> rootSpecMap = new HashMap<>();
            if (rootDescRows != null) {
                for (Map<String, Object> r : rootDescRows) {
                    String item = stringValueIgnoreCase(r, "imaal001");
                    rootDescMap.put(item, stringValueIgnoreCase(r, "imaal003"));
                    rootSpecMap.put(item, stringValueIgnoreCase(r, "imaal004"));
                }
            }

            Map<String, Object> rootCCBatchParams = new HashMap<>();
            rootCCBatchParams.put("ent", ent);
            rootCCBatchParams.put("site", site);
            rootCCBatchParams.put("lang", lang);
            rootCCBatchParams.put("items", rootItems);
            List<Map<String, Object>> rootCCRows = dsdataMapper.queryItemCostCenterBatch(rootCCBatchParams);
            Map<String, String> rootCCMap = new HashMap<>();
            Map<String, String> rootCCNameMap = new HashMap<>();
            if (rootCCRows != null) {
                for (Map<String, Object> r : rootCCRows) {
                    String item = stringValueIgnoreCase(r, "itemNo");
                    rootCCMap.put(item, stringValueIgnoreCase(r, "imae035"));
                    rootCCNameMap.put(item, stringValueIgnoreCase(r, "imae035Name"));
                }
            }
            long tRootDictBatchMs = (System.nanoTime() - _tm) / 1_000_000;

            // 3f. stockQty 预计结存（一次查所有品号）
            _tm = System.nanoTime();
            String planType = getString(request, "psoz001");
            Map<String, BigDecimal> stockQtyMap = loadStockQtyMap(ent, site, planType);
            long tStockMs = (System.nanoTime() - _tm) / 1_000_000;

            // ===== 4. 逐个订单行展开 BOM（共用 bomCache / sfaaIndex / qgdIndex / ypgdsByItem / stockQtyMap） =====
            JSONArray mergedTree = new JSONArray();
            JSONArray mergedFlat = new JSONArray();
            long tExpandMs = 0;

            for (String[] pair : orderPairs) {
                String orderDocNo = pair[0];
                String orderSeq = pair[1];
                String rootItem = pair[2];
                if (isBlank(rootItem)) continue;

                // 根节点批量查好的字典
                String rootIm013 = rootIm013Map.getOrDefault(rootItem, "");
                String rootImaal003 = rootDescMap.getOrDefault(rootItem, "");
                String rootImaal004 = rootSpecMap.getOrDefault(rootItem, "");
                String rootIm035 = rootCCMap.getOrDefault(rootItem, "");
                String rootIm035Name = rootCCNameMap.getOrDefault(rootItem, "");

                // 订单数量 + 出货日期：从订单单身查（单个 queryXmddItems，因为订单行是精确匹配）
                Map<String, Object> xmddParams = new HashMap<>();
                xmddParams.put("ent", ent);
                xmddParams.put("site", site);
                xmddParams.put("xmdddocno", orderDocNo);
                xmddParams.put("xmddseq", orderSeq);
                xmddParams.put("xmdd001", rootItem);
                List<Map<String, Object>> orderItems = dsdataMapper.queryXmddItems(xmddParams);
                if (orderItems == null || orderItems.isEmpty()) continue;

                for (Map<String, Object> oi : orderItems) {
                    BigDecimal orderQty = toBigDecimal(getValueIgnoreCase(oi, "xmdd005"));
                    String shipDate = stringValueIgnoreCase(oi, "xmdd011");
                    String actualOrderItem = stringValueIgnoreCase(oi, "xmdd001");
                    if (isBlank(actualOrderItem)) continue;

                    // 根节点
                    JSONObject root = new JSONObject();
                    root.set("订单号", orderDocNo);
                    root.set("订单序号", orderSeq);
                    root.set("订单品号", actualOrderItem);
                    // 2026-12-06 右表「最上层品号」列：根节点本身即最上层，对应 xmdduc_t.xmdduc009
                    root.set("xmdduc009", actualOrderItem);
                    root.set("imaf013", rootIm013);
                    root.set("imaal003", rootImaal003);
                    root.set("imaal004", rootImaal004);
                    root.set("xmdd011", shipDate);
                    root.set("imae035", rootIm035);
                    root.set("imae035Name", rootIm035Name);
                    root.set("bmba001", actualOrderItem);
                    root.set("bmba009", "");
                    root.set("bmba003", actualOrderItem);
                    root.set("BOM用量", BigDecimal.ONE);
                    root.set("bmba010", "");
                    root.set("实际用量", BigDecimal.ONE);
                    root.set("订单需求用量", orderQty.setScale(0, RoundingMode.HALF_UP));
                    root.set("level", 1);
                    root.set("imaa004", "");
                    attachSfaaInfo(root, sfaaIndex, qgdIndex, actualOrderItem);
                    attachDdkpsj(root, orderQty, ypgdsByItem, actualOrderItem);

                    JSONArray children = new JSONArray();
                    root.set("children", children);
                    mergedTree.add(root);

                    JSONArray flat = new JSONArray();
                    JSONObject flatRoot = buildFlatNode(orderDocNo, orderSeq, actualOrderItem, actualOrderItem, "", actualOrderItem,
                            BigDecimal.ONE, "", BigDecimal.ONE, orderQty, 1, shipDate);
                    flatRoot.set("imaf013", rootIm013);
                    attachSfaaInfo(flatRoot, sfaaIndex, qgdIndex, actualOrderItem);
                    attachDdkpsj(flatRoot, orderQty, ypgdsByItem, actualOrderItem);
                    flatRoot.set("imaal003", rootImaal003);
                    flatRoot.set("imaal004", rootImaal004);
                    flatRoot.set("imae035", rootIm035);
                    flatRoot.set("imae035Name", rootIm035Name);
                    flatRoot.set("xmdd011", shipDate);
                    mergedFlat.add(flatRoot);

                    String[] rootDates = mergedSfaaDates(sfaaIndex, actualOrderItem);
                    _tm = System.nanoTime();
                    expandBomTree(ent, site, orderDocNo, orderSeq, shipDate, actualOrderItem, actualOrderItem,
                            BigDecimal.ONE, orderQty, children, mergedFlat, 2, new HashSet<>(),
                            sfaaIndex, qgdIndex, ypgdsByItem, imaf013, xFlag, lang,
                            rootDates == null ? "" : rootDates[0], rootDates == null ? "" : rootDates[1],
                            rootDates == null ? "" : rootDates[2], rootIm035, rootIm035Name, bomStats, bomCache);
                    tExpandMs += (System.nanoTime() - _tm) / 1_000_000;
                }
            }

            // ===== 5. attachStockQty + 过滤虚拟件 =====
            attachStockQty(mergedTree, stockQtyMap);
            attachStockQty(mergedFlat, stockQtyMap);
            boolean hideVirtual = "N".equalsIgnoreCase(String.valueOf(xFlag).trim());
            JSONArray outTree = hideVirtual ? stripVirtual(mergedTree) : mergedTree;
            JSONArray outFlat = hideVirtual ? stripVirtual(mergedFlat) : mergedFlat;

            // ===== 6. 汇总写回 sfaguc_t 需求总数 + sfamuc 阶数 =====
            _tm = System.nanoTime();
            try {
                Map<String, BigDecimal> demandByKey = new LinkedHashMap<>();
                Map<String, String[]> keyParts = new LinkedHashMap<>();
                for (int i = 0; i < outFlat.size(); i++) {
                    JSONObject node = outFlat.getJSONObject(i);
                    String orderNo = node.getStr("订单号");
                    if (isBlank(orderNo)) continue;
                    String orderSeq = node.getStr("订单序号");
                    String bomItemNo = node.getStr("bmba003");
                    if (isBlank(bomItemNo)) bomItemNo = node.getStr("订单品号");
                    String key = orderNo + "|" + orderSeq + "|" + (bomItemNo == null ? "" : bomItemNo);
                    BigDecimal demandQty = toBigDecimal(node.get("订单需求用量"));
                    demandByKey.merge(key, demandQty, BigDecimal::add);
                    keyParts.putIfAbsent(key, new String[]{orderNo, orderSeq, bomItemNo});
                }
                for (Map.Entry<String, BigDecimal> entry : demandByKey.entrySet()) {
                    String[] p = keyParts.get(entry.getKey());
                    upsertSfagucDemand(ent, site, p[0], p[1], p[2], entry.getValue());
                }
            } catch (Exception ex) {
                System.out.println("[batchQueryOrderBom] 汇总需求用量写入 sfaguc_t 失败: " + ex.getMessage());
            }
            try {
                Map<String, Integer> rowCountByOrder = new LinkedHashMap<>();
                for (int i = 0; i < outFlat.size(); i++) {
                    JSONObject node = outFlat.getJSONObject(i);
                    String orderNo = node.getStr("订单号");
                    if (isBlank(orderNo)) continue;
                    String orderSeq = node.getStr("订单序号");
                    String ok = orderNo + "|" + orderSeq;
                    rowCountByOrder.merge(ok, 1, Integer::sum);
                }
                for (Map.Entry<String, Integer> entry : rowCountByOrder.entrySet()) {
                    String[] parts = entry.getKey().split("\\|", -1);
                    sfamucMapper.updateLevelCountByOrder(ent, site, parts[0], parts[1], entry.getValue());
                }
            } catch (Exception ex) {
                System.out.println("[batchQueryOrderBom] 回写 sfamuc_t.sfamuc014 阶数失败: " + ex.getMessage());
            }
            long tSfagucMs = (System.nanoTime() - _tm) / 1_000_000;

            // ===== 7. 返回 =====
            long totalMs = (System.nanoTime() - t0) / 1_000_000;
            JSONObject timing = new JSONObject();
            timing.set("totalMs", totalMs);
            timing.set("orderCount", orders.size());
            timing.set("sfaaBatchMs", tSfaaBatchMs);
            timing.set("qgdBatchMs", tQgdBatchMs);
            timing.set("ypgdsBatchMs", tYpgdsBatchMs);
            timing.set("rootDictBatchMs", tRootDictBatchMs);
            timing.set("stockMs", tStockMs);
            timing.set("expandMs", tExpandMs);
            timing.set("bomQueryMs", bomStats[1] / 1_000_000);
            timing.set("bomQueryCount", bomStats[0]);
            timing.set("bomNodeCount", bomStats[2]);
            timing.set("sfagucWriteMs", tSfagucMs);
            System.out.println("[batchQueryOrderBom][TIMING] " + timing.toString());

            result.set("success", true);
            result.set("tree", outTree);
            result.set("flat", outFlat);
            result.set("total", outTree.size());
            result.set("timing", timing);

        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 自动计算齐套性：回写两档的「是否齐套」标志（须在 sfakuc_t 与 sfahuc017 全部写入之后调用）。
     * 返回 { success, sfakucUpdated, sfahucUpdated, sfahucPurchaseUpdated }
     */
    @PostMapping("/calculateKitFlags")
    @Transactional("secondTransactionManager")
    public JSONObject calculateKitFlags(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            // 可选：本次计算涉及的工单集合，用于把整据点更新收敛到本次范围
            List<String> workOrders = new ArrayList<>();
            Object woRaw = request.get("workOrders");
            if (woRaw instanceof List) {
                for (Object o : (List<?>) woRaw) {
                    String wo = o == null ? null : String.valueOf(o).trim();
                    if (!isBlank(wo)) workOrders.add(wo);
                }
            }
            List<String> scope = workOrders.isEmpty() ? null : workOrders;
            int n1 = dsdataMapper.updateSfakucKitFlag(ent.trim(), site.trim(), scope);
            int n2 = sfahucMapper.updateSfahucKitFlag(ent.trim(), site.trim(), scope);
            // 9) 采购件维度：sfahuc020 = 该工单所有采购件最小成套数、sfahuc021 = 所有采购件是否齐套。
            // 必须在 n1 之后（sfakuc019 刚落库）；列未就绪时跳过而不使整轮计算失败。
            int n3 = 0;
            if (detectSfahucNewCols()) {
                n3 = sfahucMapper.updateSfahucPurchaseKits(ent.trim(), site.trim(), scope);
            } else {
                System.out.println("[calculateKitFlags] 跳过采购件齐套回写：sfahuc020/sfahuc021 尚未加列");
            }
            result.set("success", true);
            result.set("sfakucUpdated", n1);
            result.set("sfahucUpdated", n2);
            result.set("sfahucPurchaseUpdated", n3);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 按 8 列主键（含工单号）删除 sfakuc_t 记录（供 /saveMaterialPlan 与 /deleteMaterialPlan 共用）。
     * 主键任一为空时按 NULL 匹配；无匹配行 DELETE 影响 0 行（不会误删）。
     * 工单号必须带入：否则同订单项次+同品号+同请购单的多张工单行会被一起删掉，违背「分开算」。
     */
    private int deleteSfakucRecords(String ent, String site, List<Map<String, Object>> list) {
        int deleteCount = 0;
        for (Map<String, Object> d : list) {
            Map<String, Object> pk = new HashMap<>();
            String c = getString(d, "sfakucent");
            pk.put("sfakucent", isBlank(c) ? ent : c);
            String s = getString(d, "sfakucsite");
            pk.put("sfakucsite", isBlank(s) ? site : s);
            pk.put("sfakuc004", getString(d, "sfakuc004"));
            pk.put("sfakuc005", getString(d, "sfakuc005"));
            pk.put("sfakuc002", getString(d, "sfakuc002"));
            pk.put("sfakuc001", getString(d, "sfakuc001"));
            pk.put("sfakuc0012", getString(d, "sfakuc0012"));
            String f010 = getString(d, "sfakuc010");
            pk.put("sfakuc010", isBlank(f010) ? "(无工单)" : f010.trim());  // 与保存口径一致：空工单号统一占位
            deleteCount += dsdataMapper.deleteSfakucByPk(pk);
        }
        return deleteCount;
    }

    /**
     * 物料计划排程「>」：按 订单号 + 订单序号 + 品号 从请购单身(pmdb_t) 带出默认请购数据。
     * 前端入参：{ ent, site, orderno, orderseq, itemno }
     */
    @RequestMapping("/queryRequisitionByOrder")
    public JSONObject queryRequisitionByOrder(@RequestBody JSONObject req) {
        JSONObject result = new JSONObject();
        try {
            String ent = req.getStr("ent");
            String site = req.getStr("site");
            String orderNo = req.getStr("orderno");
            String orderSeq = req.getStr("orderseq");
            String itemNo = req.getStr("itemno");
            if (isBlank(ent)) ent = "60";
            if (isBlank(site)) site = "NBYL";
            if (isBlank(orderNo) || isBlank(orderSeq)) {
                result.set("success", false);
                result.set("message", "参数不全：orderno/orderseq 均为必填");
                return result;
            }
            // itemNo 可选：不传时返回该订单项次下所有品号的请购单（自动计算批量展开用）
            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            params.put("orderNo", orderNo);
            params.put("orderSeq", orderSeq);
            params.put("itemNo", itemNo);
            List<Map<String, Object>> rows = dsdataMapper.queryRequisitionByOrder(params);
            result.set("success", true);
            JSONArray dataList = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    for (Map.Entry<String, Object> entry : row.entrySet()) {
                        item.set(entry.getKey().toLowerCase(), entry.getValue());
                    }
                    dataList.add(item);
                }
            }
            result.set("data", dataList);
            result.set("total", rows == null ? 0 : rows.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 物料计划排程右表「请购单号」候选列表：按 需求品号(pmdb004) 抓取系统对应请购单。
     * 前端入参：{ ent, site, itemno }
     * 返回 data：auditstatus/pmdocno/pmseq/sourceno/itemno/sourceseq/reqdate/reqqty/transferqty/recvqty/instockqty/remark
     */
    @RequestMapping("/queryRequisitionByItem")
    public JSONObject queryRequisitionByItem(@RequestBody JSONObject req) {
        JSONObject result = new JSONObject();
        try {
            String ent = req.getStr("ent");
            String site = req.getStr("site");
            String itemNo = req.getStr("itemno");
            if (isBlank(ent)) ent = "60";
            if (isBlank(site)) site = "NBYL";
            if (isBlank(itemNo)) {
                result.set("success", false);
                result.set("message", "参数不全：itemno(需求品号) 必填");
                return result;
            }
            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            params.put("itemNo", itemNo);
            List<Map<String, Object>> rows = dsdataMapper.queryRequisitionByItem(params);
            result.set("success", true);
            JSONArray dataList = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    for (Map.Entry<String, Object> entry : row.entrySet()) {
                        item.set(entry.getKey().toLowerCase(), entry.getValue());
                    }
                    dataList.add(item);
                }
            }
            result.set("data", dataList);
            result.set("total", rows == null ? 0 : rows.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 批量版 /queryRequisitionByItem：按品号列表一次返回候选请购单（自动计算「未关联请购单」用）。
     * 原实现按品号逐个请求（每品号一条 SQL，100 个品号实测约 60s），改为单次 IN 查询。
     * 入参：{ ent, site, items: ["品号1", ...] }（单批 ≤300，超出截断）
     * 返回 data：每行含 pmdb004(品号，用于前端分组)，其余字段与单条接口一致；行按品号、需求日期排序。
     */
    @RequestMapping("/queryRequisitionByItems")
    public JSONObject queryRequisitionByItems(@RequestBody JSONObject req) {
        JSONObject result = new JSONObject();
        try {
            String ent = req.getStr("ent");
            String site = req.getStr("site");
            if (isBlank(ent)) ent = "60";
            if (isBlank(site)) site = "NBYL";
            JSONArray arr = req.getJSONArray("items");
            List<String> items = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            if (arr != null) {
                for (Object o : arr) {
                    String t = o == null ? "" : String.valueOf(o).trim();
                    if (!t.isEmpty() && seen.add(t) && items.size() < 300) items.add(t);
                }
            }
            if (items.isEmpty()) {
                result.set("success", false);
                result.set("message", "参数不全：items(品号列表) 必填");
                return result;
            }
            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            params.put("items", items);
            List<Map<String, Object>> rows = dsdataMapper.queryRequisitionByItemBatch(params);
            JSONArray dataList = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    for (Map.Entry<String, Object> entry : row.entrySet()) {
                        item.set(entry.getKey().toLowerCase(), entry.getValue());
                    }
                    dataList.add(item);
                }
            }
            result.set("success", true);
            result.set("data", dataList);
            result.set("total", dataList.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 物料计划排程右表「请购单号」默认值（供需平衡）：取最新 MRP 计划编号(MAX(pspc002))，
     * 从计划档(pspa_t 联 psph_t) 返回 ERP 系统推荐的默认请购单号 或 库存。
     * 前端入参：{ ent, site, itemno(生产品号) }
     * 返回 data：supplyno/reqqty/availqty/sourceno/sourceseq/supplydate/origsource/reqdate/isdefault
     */
    /**
     * 物料计划排程右表「请购单号」：合并 系统请购单(Part1) 与 供需平衡默认供给(Part2)，
     * 由 ERP 推荐的默认请购单/库存 置顶（isdefault=1）。即用户需求三的“默认值置顶”逻辑。
     *
     * 入参：{ ent, site, itemno(需求品号), sourceorderno(来源订单号), sourceorderseq(来源订单序号) }
     * 返回 data（数组，默认行置顶）：
     *   与 Part1 统一字段：pmdastus/pmdbdocno/pmdbseq/来源单号/来源序号/pmdb030/pmdb006/pmdb046/pmdp025/pmdp026/pmdb050
     *   补充字段：supplytype(请购单/库存)、availqty(可供给数量)、supplydate(供需日期)、isdefault(1=默认,0=普通)
     *
     * 置顶规则：
     *   1) 供给类型为'库存' → ERP 推荐用库存，生成一行 pmdbdocno='库存'，置顶(isdefault=1)
     *   2) 供给类型为'请购单' 且其 请购单号 出现在 Part1 候选列表中 → 该 Part1 行标记 isdefault=1 并置顶
     */
    @RequestMapping("/queryScheduleRequisition")
    public JSONObject queryScheduleRequisition(@RequestBody JSONObject req) {
        JSONObject result = new JSONObject();
        JSONArray data = new JSONArray();
        try {
            String ent = req.getStr("ent");
            String site = req.getStr("site");
            String itemNo = req.getStr("itemno");
            String sourceOrderNo = req.getStr("sourceorderno");
            String sourceOrderSeq = req.getStr("sourceorderseq");
            if (isBlank(ent)) ent = "60";
            if (isBlank(site)) site = "NBYL";
            if (isBlank(itemNo)) {
                result.set("success", false);
                result.set("message", "参数不全：itemno(需求品号) 必填");
                return result;
            }

            // Part1：系统对应料号的请购单候选列表
            Map<String, Object> p1 = new HashMap<>();
            p1.put("ent", ent);
            p1.put("site", site);
            p1.put("itemNo", itemNo);
            List<Map<String, Object>> rows1 = dsdataMapper.queryRequisitionByItem(p1);
            if (rows1 == null) rows1 = new ArrayList<>();

            // Part2：供需平衡默认供给（最新 MRP 计划编号 + 来源订单号/序号）
            List<Map<String, Object>> rows2 = new ArrayList<>();
            Map<String, Object> p2 = new HashMap<>();
            p2.put("ent", ent);
            p2.put("site", site);
            String planNo = sfaaMapper.latestPlanNo(p2);
            if (!isBlank(planNo)) {
                Map<String, Object> p3 = new HashMap<>();
                p3.put("ent", ent);
                p3.put("site", site);
                p3.put("itemNo", itemNo);
                p3.put("planNo", planNo);
                p3.put("sourceOrderNo", sourceOrderNo);
                p3.put("sourceOrderSeq", sourceOrderSeq);
                rows2 = sfaaMapper.defaultSupplyByPlan(p3);
                if (rows2 == null) rows2 = new ArrayList<>();
            }

            // 兜底：既无该订单的供给行、也无对应料号的请购单（rows1/rows2 均为空）时，
            // 放开来源单号/序号过滤，仅取该料号的库存数量，生成一个“库存”默认项置顶
            if (rows1.isEmpty() && rows2.isEmpty()) {
                Map<String, Object> p4 = new HashMap<>();
                p4.put("ent", ent);
                p4.put("site", site);
                p4.put("itemNo", itemNo);
                p4.put("planNo", planNo == null ? "" : planNo);
                p4.put("sourceOrderNo", "");
                p4.put("sourceOrderSeq", "");
                List<Map<String, Object>> fallback = sfaaMapper.defaultSupplyByPlan(p4);
                if (fallback != null && !fallback.isEmpty()) {
                    rows2 = fallback;
                }
            }

            // 收集默认供给：请购单号集合(供给类型=请购单) 与 库存标记
            Set<String> defaultDocNos = new HashSet<>();
            Map<String, Map<String, Object>> part2ByDocNo = new HashMap<>();
            boolean hasInventory = false;
            Map<String, Object> inventoryRow = null;
            for (Map<String, Object> r : rows2) {
                String type = stringValueIgnoreCase(r, "supplytype");
                type = (type == null) ? "" : type.trim();
                if ("库存".equals(type)) {
                    hasInventory = true;
                    inventoryRow = r;
                } else if ("请购单".equals(type)) {
                    String docno = stringValueIgnoreCase(r, "reqdocno");
                    docno = (docno == null) ? "" : docno.trim();
                    if (!docno.isEmpty()) {
                        defaultDocNos.add(docno);
                        part2ByDocNo.put(docno, r);
                    }
                }
            }

            // 组装统一行：Part1 候选，默认行置顶
            JSONArray front = new JSONArray();
            JSONArray others = new JSONArray();
            for (Map<String, Object> row : rows1) {
                JSONObject item = new JSONObject();
                for (Map.Entry<String, Object> e : row.entrySet()) {
                    item.set(e.getKey().toLowerCase(), e.getValue());
                }
                String docno = stringValueIgnoreCase(row, "pmdbdocno");
                docno = (docno == null) ? "" : docno.trim();
                boolean isDefault = defaultDocNos.contains(docno);
                item.set("supplytype", "请购单");
                item.set("isdefault", isDefault ? 1 : 0);
                if (isDefault) {
                    Map<String, Object> p2r = part2ByDocNo.get(docno);
                    if (p2r != null) {
                        item.set("availqty", getValueIgnoreCase(p2r, "availqty"));
                        item.set("supplydate", getValueIgnoreCase(p2r, "supplydate"));
                    }
                    front.add(item);
                } else {
                    others.add(item);
                }
            }

            // 库存默认：ERP 推荐用库存，置顶（在请购单默认之前）
            if (hasInventory) {
                JSONObject inv = new JSONObject();
                inv.set("pmdastus", "");
                inv.set("pmdbdocno", "库存");
                inv.set("pmdbseq", "");
                inv.set("来源单号", nvl(sourceOrderNo));
                inv.set("来源序号", nvl(sourceOrderSeq));
                inv.set("pmdb030", "");
                inv.set("pmdb006", "");
                inv.set("pmdb046", "");
                inv.set("pmdp025", "");
                inv.set("pmdp026", "");
                inv.set("pmdb050", "");
                inv.set("supplytype", "库存");
                inv.set("isdefault", 1);
                if (inventoryRow != null) {
                    inv.set("availqty", getValueIgnoreCase(inventoryRow, "availqty"));
                    inv.set("supplydate", getValueIgnoreCase(inventoryRow, "supplydate"));
                }
                // 默认库存行的「请购单数量」写「当时实际库存」：
                // inag_t 账面数量(inag008>0) 合计，仅统计纳入 MRP 计算(inaa009='Y')、
                // 且仓库状态有效(inaastus='Y')的库位。
                // 注意：availqty(可供给数量) 来自计划档 psph026，与 inag008 实际库存是两个不同的量，
                //      这里只写 pmdb006/stockqty，绝不覆盖 availqty。
                Map<String, Object> stockParams = new HashMap<>();
                stockParams.put("ent", ent);
                stockParams.put("site", site);
                stockParams.put("itemNo", itemNo);
                boolean stockOk = false;
                BigDecimal mrpStock = null;
                try {
                    mrpStock = sfaaMapper.queryMrpStock(stockParams);
                    stockOk = true;
                } catch (Exception ex) {
                    System.out.println("[queryScheduleRequisition] 实际库存查询失败: " + ex.getMessage());
                }
                if (stockOk) {
                    BigDecimal qty = (mrpStock == null) ? BigDecimal.ZERO : mrpStock;
                    inv.set("pmdb006", qty);    // 请购单数量（下拉项显示 / 返回值）= 实际库存 SUM(inag008)
                    inv.set("stockqty", qty);   // 单独留一个语义明确的「当时实际库存」字段
                    // availqty 保持上面 inventoryRow 写入的计划档可供给数量 SUM(psph026)
                }
                front.add(0, inv);
            }

            data.addAll(front);
            data.addAll(others);
            result.set("success", true);
            // 调试用：返回接口实际使用的最新 MRP 计划编号与 Part1/Part2 行数，便于排查“PL/SQL 有数据、接口为空”
            result.set("planNo", planNo == null ? "" : planNo);
            result.set("part1Count", rows1.size());
            result.set("part2Count", rows2.size());
            result.set("data", data);
            result.set("total", data.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 递归展开 BOM，生成树形节点并同时输出扁平明细
     *
     * @param rootItem        订单根品号
     * @param parentItem      当前主件（bmba001）
     * @param parentActualQty 父件卷算后的实际用量
     * @param orderQty        订单数量
     * @param children        当前层 children 数组
     * @param flat            扁平明细结果集
     * @param level           当前层级（根为 1，向下递增）
     * @param path            当前递归路径，防止循环引用
     * @param sfaaIndex       工单索引（key = 生产料号 sfaa010），用于给节点附加工单信息
     * @param qgdIndex        采购件请购/采购关联索引（key = 请购品号 pmdb004），仅采购件(imaf013='1')使用
     * @param xFlag           是否展示虚拟件：'N' = 不展示（虚拟件的下阶子件向上提升到最近的非虚拟件父级下）
     * @param inh019          继承的预计开工日：最近一个「有关联工单的非采购上阶」工单的 sfaa019（最早）
     * @param inh020          继承的预计完工日：同上（最晚）。虚拟件透传；非采购件有自己的工单时刷新；采购件节点直接采用
     * @param inhDocno        继承的工单号串（同上阶，多张空格分隔）：采购件节点写入 sfaadocno
     * @param bomStats       性能打点累计器：[0]=queryBomChildren 实际DB调用次数, [1]=累计纳秒, [2]=递归节点数（可为 null）
     * @param bomCache       子件结果缓存：品号 -> queryBomChildren 结果。同一品号在树中重复出现时只查一次库
     *                       （ent/site/imaf013/lang 在同一次请求内恒定，故按品号缓存即可；可为 null=不缓存）
     */
    private void expandBomTree(String ent, String site, String docNo, String seq, String shipDate,
                               String rootItem, String parentItem,
                               BigDecimal parentActualQty, BigDecimal orderQty,
                               JSONArray children, JSONArray flat, int level, Set<String> path,
                               Map<String, List<Map<String, Object>>> sfaaIndex,
                               Map<String, List<Map<String, Object>>> qgdIndex,
                               Map<String, BigDecimal> ypgdsByItem, String imaf013, String xFlag, String lang,
                               String inh019, String inh020, String inhDocno,
                               // 2026-12-06 用户口径：采购件成本中心取上阶品号的 imae035。
                               // 递归携带「当前父件的有效成本中心」，虚拟件隐藏提升时继续向上追溯最近非空值；
                               // 不额外查库，沿用递归参数传递（与日期/工单号继承同款）。
                               String inhCc, String inhCcName, long[] bomStats,
                               Map<String, List<Map<String, Object>>> bomCache) {
        if (path.contains(parentItem)) return;
        path.add(parentItem);
        if (bomStats != null) bomStats[2]++;      // 递归节点数（含被缓存命中的节点）

        // 子件查询：优先命中缓存（同一品号重复出现时不再查库），未命中才查并回填
        List<Map<String, Object>> childRows = (bomCache == null) ? null : bomCache.get(parentItem);
        if (childRows == null) {
            long _tq = System.nanoTime();
            childRows = dsdataMapper.queryBomChildren(ent, site, parentItem, imaf013, lang);
            if (bomStats != null) {
                bomStats[0]++;                             // 实际 DB 调用次数（缓存未命中才计数）
                bomStats[1] += System.nanoTime() - _tq;    // 累计纳秒
            }
            if (bomCache != null) {
                bomCache.put(parentItem, (childRows == null) ? new ArrayList<>() : childRows);
            }
        }
        if (childRows == null || childRows.isEmpty()) {
            path.remove(parentItem);
            return;
        }
        // x_flag='N'：虚拟件（imaa004='X'）不生成节点，其下阶子件向上提升一级；
        // 若提升上来的子件仍是虚拟件，递归时会继续向上提升，直到遇到非虚拟件为止
        boolean hideVirtual = "N".equalsIgnoreCase(String.valueOf(xFlag).trim());

        for (Map<String, Object> child : childRows) {
            String childItem = stringValueIgnoreCase(child, "bmba003");
            String childUnit = stringValueIgnoreCase(child, "bmba010");
            // 2026-12-07：右表「单位」列取品号主档 imaa006（queryBomChildren 以 unit 别名带出），
            // 与 BOM 用量单位 bmba010 是两个不同字段，不要混用
            String childUnitImaa = stringValueIgnoreCase(child, "unit");
            String childSeq = stringValueIgnoreCase(child, "bmba009");
            String parentNo = stringValueIgnoreCase(child, "bmba001");
            // 2026-12-06：采购件自身 imae035 通常为空，右表成本中心要显示「上阶品号」的成本中心
            String childIm013 = stringValueIgnoreCase(child, "imaf013");
            String childCc = stringValueIgnoreCase(child, "imae035");
            String childCcName = stringValueIgnoreCase(child, "imae035Name");
            boolean purchaseChild = "1".equals(childIm013);
            // 采购件直接取递归传入的父件成本中心；自制/委外取自身，自身为空时向上兜底
            String nodeCc = purchaseChild ? inhCc : (isBlank(childCc) ? inhCc : childCc);
            String nodeCcName = purchaseChild ? inhCcName : (isBlank(childCcName) ? inhCcName : childCcName);
            // 下传用「子件自身成本中心优先、为空则继续继承」，虚拟件隐藏提升时也能追溯最近非空上阶
            String nextCc = isBlank(childCc) ? inhCc : childCc;
            String nextCcName = isBlank(childCcName) ? inhCcName : childCcName;
            BigDecimal bmba011 = toBigDecimal(getValueIgnoreCase(child, "bmba011"));
            BigDecimal bmba012 = toBigDecimal(getValueIgnoreCase(child, "bmba012"));
            BigDecimal bmbb011 = toBigDecimal(getValueIgnoreCase(child, "bmbb011"));

            if (bmba012.compareTo(BigDecimal.ZERO) == 0) {
                bmba012 = BigDecimal.ONE;
            }

            // 损耗率 bmbb011 为百分比值（如 5 表示 5%），需除以 100 才是真实损耗率
            BigDecimal lossRate = bmbb011.divide(BigDecimal.valueOf(100), 10, RoundingMode.HALF_UP);
            // BOM用量 = bmba011 * (1 + 损耗率) / bmba012，保留6位小数并去掉尾随无效0
            BigDecimal bomQty = bmba011.multiply(BigDecimal.ONE.add(lossRate))
                    .divide(bmba012, 10, RoundingMode.HALF_UP)
                    .setScale(6, RoundingMode.HALF_UP)
                    .stripTrailingZeros();
            // 实际用量 = 父件实际用量 * BOM用量，保留6位小数并去掉尾随无效0
            BigDecimal actualQty = parentActualQty.multiply(bomQty)
                    .setScale(6, RoundingMode.HALF_UP)
                    .stripTrailingZeros();
            // 订单需求用量 = 实际用量 * 订单数量，四舍五入取整
            BigDecimal demandQty = actualQty.multiply(orderQty)
                    .setScale(0, RoundingMode.HALF_UP);

            // 虚拟件处理：imaa004='X' 表示该料号仅为一个编号、无实物。
            // x_flag='N' 时不返回该节点，直接把它的下阶子件提升到当前层（即最近的非虚拟件父级之下）：
            // 以「虚拟件的实际用量」作为父件用量、以「当前层 level/children」继续递归下展，
            // 这样子件层级与虚拟件原层级一致，且实际用量仍按真实乘数链累计（A用量 × B用量 × C用量）。
            // 若子件本身还是虚拟件，递归中会再次命中此分支，实现逐级向上提升。
            // trim()：imaa004 若为定长字符型，Oracle 会补尾空格（'X '），不 trim 会导致虚拟件判定失败、
            // 虚拟件节点被当成普通件返回 —— 即「勾选了不展示虚拟件却仍展示」
            String imaa004 = stringValueIgnoreCase(child, "imaa004").trim();
            boolean virtualChild = "X".equalsIgnoreCase(imaa004);
            if (virtualChild && hideVirtual) {
                // 虚拟件不生成节点：继承日期原样透传（虚拟件只是编号，日期继续追溯到其上阶）
                expandBomTree(ent, site, docNo, seq, shipDate, rootItem, childItem, actualQty, orderQty,
                        children, flat, level, path, sfaaIndex, qgdIndex, ypgdsByItem, imaf013, xFlag, lang,
                        inh019, inh020, inhDocno, nextCc, nextCcName, bomStats, bomCache);
                continue;
            }

            JSONObject node = new JSONObject();
            node.set("订单号", docNo);
            node.set("订单序号", seq);
            node.set("订单品号", rootItem);
            // 2026-12-06 右表「最上层品号」列：与 xmdduc009 同口径，取 BOM 根品号（预测表料号）
            node.set("xmdduc009", rootItem);
            node.set("bmba001", parentNo);
            node.set("bmba009", childSeq);
            node.set("bmba003", childItem);
            node.set("BOM用量", bomQty);
            node.set("bmba010", childUnit);
            node.set("实际用量", actualQty);
            node.set("订单需求用量", demandQty);
            // 2026-12-07：右表「单位」列 = 品号主档 imaa006（由 queryBomChildren 带出）
            node.set("unit", childUnitImaa);
            node.set("level", level);
            // 补货策略（自制件/采购件等）
            node.set("imaf013", stringValueIgnoreCase(child, "imaf013"));
            // 品名 / 规格
            node.set("imaal003", stringValueIgnoreCase(child, "imaal003"));
            node.set("imaal004", stringValueIgnoreCase(child, "imaal004"));
            node.set("xmdd011", shipDate);
            // 2026-12-06：采购件成本中心取上阶品号（递归传入的父件有效成本中心），解决右表采购件该列空白
            node.set("imae035", nodeCc);
            node.set("imae035Name", nodeCcName);
            // 虚拟件标志（'X' = 虚拟件）
            node.set("imaa004", imaa004);
            // 关联工单（按生产料号 sfaa010 = 元件品号 bmba003 匹配）；采购件优先取请购/采购关联
            attachSfaaInfo(node, sfaaIndex, qgdIndex, childItem);
            // 2026-12-06 用户口径：右表「成本中心」列是 sfaa068（工单成本中心），采购件本身没有工单→空白。
            // 为空时用上阶品号的默认成本中心 imae035（递归继承值）兜底；已有请购/工单带出的成本中心不覆盖。
            // 例：30101002(采购件) 上阶 22105300902 的 imae035=A10，右表该行显示 A10。
            if (purchaseChild && isBlank(node.getStr("sfaa068"))) {
                node.set("sfaa068", nodeCc);
                node.set("ooefl003", nodeCcName);
            }
            // 采购件的 sfaa019/sfaa020 改为继承「最近非采购上阶」的工单日期：
            // 采购件由直接上阶自制件展开得到，其需求期间即上阶工单的开完工期间；
            // 上阶为虚拟件时由递归参数向上追溯；上阶无工单时继承值不变继续向上找；
            // 整条链都无工单时继承值为空，保留原请购需求日(pmdb030)不变
            // 额外：覆盖前 sfaa019 暂存的是请购单身需求日(最早)，单独落 pmdb030 字段带回（采购件的「请购单需求日期」）
            if ("1".equals(childIm013)) {
                node.set("pmdbdocno", node.getStr("sfaadocno"));  // 请购单号（覆盖前暂存的 qgd 请购单号）
                node.set("pmdb030", node.getStr("sfaa019"));
                if (inh019 != null && !inh019.isEmpty()) {
                    node.set("sfaa019", inh019);
                    node.set("sfaa020", inh020);
                }
                // 采购件的 sfaadocno 同样继承上阶工单号（原请购单号已落到 pmdbdocno）
                if (inhDocno != null && !inhDocno.isEmpty()) {
                    node.set("sfaadocno", inhDocno);
                }
            }
            // 订单可排数量 ddkpsj = 订单需求用量 - 已排工单量(ypgds)，均取整数
            attachDdkpsj(node, demandQty, ypgdsByItem, childItem);
            JSONArray subChildren = new JSONArray();
            node.set("children", subChildren);
            children.add(node);

            // 扁平明细副本（不含 children，便于表格/导出）
            JSONObject flatNode = buildFlatNode(docNo, seq, rootItem, parentNo, childSeq, childItem,
                    bomQty, childUnit, actualQty, demandQty, level, shipDate);
            // 关键：imaf013 必须先写入 —— attachSfaaInfo 靠它判断「采购件走请购/采购关联」，
            // 若在其之后才 set，attachSfaaInfo 读到 null 会退回工单关联，采购件就取不到请购数据
            flatNode.set("imaf013", childIm013);
            attachSfaaInfo(flatNode, sfaaIndex, qgdIndex, childItem);
            // 2026-12-06 与树节点同口径：采购件成本中心列(sfaa068)为空时取上阶品号 imae035
            if (purchaseChild && isBlank(flatNode.getStr("sfaa068"))) {
                flatNode.set("sfaa068", nodeCc);
                flatNode.set("ooefl003", nodeCcName);
            }
            if ("1".equals(childIm013)) {
                flatNode.set("pmdbdocno", flatNode.getStr("sfaadocno"));  // 请购单号（覆盖前暂存值）
                flatNode.set("pmdb030", flatNode.getStr("sfaa019"));  // 请购单需求日期（覆盖前暂存值）
                if (inh019 != null && !inh019.isEmpty()) {
                    flatNode.set("sfaa019", inh019);
                    flatNode.set("sfaa020", inh020);
                }
                if (inhDocno != null && !inhDocno.isEmpty()) {
                    flatNode.set("sfaadocno", inhDocno);
                }
            }
            attachDdkpsj(flatNode, demandQty, ypgdsByItem, childItem);
            flatNode.set("imaal003", stringValueIgnoreCase(child, "imaal003"));
            flatNode.set("imaal004", stringValueIgnoreCase(child, "imaal004"));
            // 2026-12-07：与树节点同口径，平铺行「单位」列取品号主档 imaa006
            flatNode.set("unit", childUnitImaa);
            // 2026-12-06：与树节点同口径，采购件成本中心取上阶品号的 imae035
            flatNode.set("imae035", nodeCc);
            flatNode.set("imae035Name", nodeCcName);
            flatNode.set("imaa004", imaa004);
            flat.add(flatNode);

            // 采购件（imaf013='1'）不再往下展开：不递归其子阶，该节点作为叶子，
            // 从数据源头去掉下阶（自制件/委外件仍继续展开）。
            // 注：主计划排程传 imaf013='2' 时 BOM 本就不会出现采购件，此逻辑对其无副作用。
            if (!"1".equals(childIm013)) {
                // 下传继承日期/工单号：非采购件若自身有关联工单 → 用自己的工单日期与工单号刷新继承值；
                // 无工单（或为虚拟件节点）→ 原样透传上阶继承值，实现向上追溯
                String next019 = inh019, next020 = inh020, nextDocno = inhDocno;
                String[] own = mergedSfaaDates(sfaaIndex, childItem);
                if (own != null) {
                    next019 = own[0];
                    next020 = own[1];
                    nextDocno = own[2];
                }
                expandBomTree(ent, site, docNo, seq, shipDate, rootItem, childItem, actualQty, orderQty,
                        subChildren, flat, level + 1, path, sfaaIndex, qgdIndex, ypgdsByItem, imaf013, xFlag, lang,
                        next019, next020, nextDocno, nextCc, nextCcName, bomStats, bomCache);
            }
        }

        path.remove(parentItem);
    }

    /**
     * 计算并设置订单可排数量 ddkpsj：
     *   ddkpsj = round(订单需求用量, 0) - round(ypgds, 0)，两者均取整数
     * ypgds 为该品号(sfahuc002)在完工申报档 sfahuc_t 中已排工单数量合计；未排过时取 0。
     * ddkpsj <= 0 表示该品号订单行已排完（或已超额排产）。
     */
    private void attachDdkpsj(JSONObject node, BigDecimal demandQty,
                              Map<String, BigDecimal> ypgdsByItem, String item) {
        BigDecimal demand = (demandQty == null ? BigDecimal.ZERO : demandQty);
        BigDecimal ypgds = ypgdsByItem.getOrDefault(item, BigDecimal.ZERO);
        BigDecimal ddkpsj = demand.setScale(0, RoundingMode.HALF_UP)
                .subtract(ypgds.setScale(0, RoundingMode.HALF_UP));
        node.set("ddkpsj", ddkpsj.longValue());
    }

    /**
     * 新增或更新 sfaguc_t 的「需求总数」sfaguc003（按 账套+据点+订单号+序号 定位）
     * 记录不存在则新增（供给总数落 0），存在则只更新 sfaguc003，不触碰 sfaguc004
     */
    private void upsertSfagucDemand(String ent, String site, String docNo, String docSeq, BigDecimal demandTotal) {
        upsertSfagucDemand(ent, site, docNo, docSeq, "", demandTotal);
    }

    /**
     * 新增或更新 sfaguc_t 的「需求总数」sfaguc003（按 5 列主键定位：账套+据点+订单号+序号+品号）。
     * 2026-11-25 主键扩品号：旧 4 参数版本保留兼容，品号为空时用占位空格匹配旧行（旧库 DDL 未改前仍按 4 列唯一）。
     */
    private void upsertSfagucDemand(String ent, String site, String docNo, String docSeq, String itemNo, BigDecimal demandTotal) {
        if (isBlank(ent) || isBlank(site) || isBlank(docNo)) return;
        // sfaguc005 是主键列(NOT NULL)：为空时既定位不到也插不进，直接跳过并留日志
        if (isBlank(docSeq)) {
            System.out.println("[sfaguc] 跳过需求总数回写：订单号[" + docNo + "]的订单序号为空（sfaguc005 为主键列，不可为空）");
            return;
        }
        sfaguc exist = sfagucMapper.findByKey(ent, site, docNo, docSeq, itemNo);
        sfaguc r = new sfaguc();
        r.setSfagucent(ent);
        r.setSfagucsite(site);
        r.setSfaguc002(docNo);
        r.setSfaguc005(docSeq);
        r.setSfaguc006(itemNo);
        r.setSfaguc003((demandTotal == null ? BigDecimal.ZERO : demandTotal).toPlainString());
        if (exist == null) {
            r.setSfaguc004("0");
            sfagucMapper.insert(r);
        } else {
            sfagucMapper.updateDemand(r);
        }
    }

    /**
     * 新增或更新 sfaguc_t 的「供给总数」sfaguc004（按 账套+据点+订单号+序号 定位）
     * 记录不存在则新增（需求总数落 0），存在则只更新 sfaguc004，不触碰 sfaguc003
     */
    private void upsertSfagucSupply(String ent, String site, String docNo, String docSeq, BigDecimal supplyTotal) {
        upsertSfagucSupply(ent, site, docNo, docSeq, "", supplyTotal);
    }

    /**
     * 新增或更新 sfaguc_t 的「供给总数」sfaguc004（按 5 列主键定位：账套+据点+订单号+序号+品号）。
     * 2026-11-25 主键扩品号：旧 4 参数版本保留兼容，品号为空时用占位空格匹配旧行。
     */
    private void upsertSfagucSupply(String ent, String site, String docNo, String docSeq, String itemNo, BigDecimal supplyTotal) {
        if (isBlank(ent) || isBlank(site) || isBlank(docNo)) return;
        if (isBlank(docSeq)) {
            System.out.println("[sfaguc] 跳过供给总数回写：订单号[" + docNo + "]的订单序号为空（sfaguc005 为主键列，不可为空）");
            return;
        }
        sfaguc exist = sfagucMapper.findByKey(ent, site, docNo, docSeq, itemNo);
        sfaguc r = new sfaguc();
        r.setSfagucent(ent);
        r.setSfagucsite(site);
        r.setSfaguc002(docNo);
        r.setSfaguc005(docSeq);
        r.setSfaguc006(itemNo);
        r.setSfaguc004((supplyTotal == null ? BigDecimal.ZERO : supplyTotal).toPlainString());
        if (exist == null) {
            r.setSfaguc003("0");
            sfagucMapper.insert(r);
        } else {
            sfagucMapper.updateSupply(r);
        }
    }

    /** 构建扁平明细节点 */
    private JSONObject buildFlatNode(String docNo, String seq, String rootItem, String parentNo,
                                     String bomSeq, String item, BigDecimal bomQty, String unit,
                                     BigDecimal actualQty, BigDecimal demandQty, int level, String shipDate) {
        JSONObject row = new JSONObject();
        row.set("订单号", docNo);
        row.set("订单序号", seq);
        row.set("订单品号", rootItem);
        // 2026-12-06：右表「最上层品号」列（对应预算结果档 xmdduc_t.xmdduc009）。
        // 口径与计算写入一致：取根节点品号 = 预测表对应料号 xmdcuc001，不是本行品号。
        row.set("xmdduc009", rootItem);
        row.set("bmba001", parentNo);
        row.set("bmba009", bomSeq);
        row.set("bmba003", item);
        row.set("BOM用量", bomQty);
        row.set("bmba010", unit);
        row.set("实际用量", actualQty);
        row.set("订单需求用量", demandQty);
        row.set("level", level);
        row.set("xmdd011", shipDate);
        return row;
    }

    /**
     * 给 BOM 节点附加工单信息（按生产料号 sfaa010 = 品号匹配）
     * 关联条件已在查询工单时限定：sfaaent=ent and sfaasite=site
     *   and sfaa022=订单号 and sfaa023=订单序号
     *
     * 同一品号命中多张工单（一对多）时按以下规则合并：
     *   A sfaadocno  多个工单号以空格分隔
     *   B sfaa019    预计开工日取最早
     *   C sfaa020    预计完工日取最晚
     *   D sfaa012    生产数量求和
     *   E sfaa050    入库数量求和
     *   sfaa068 / sfaastus / ooefl003 取排序后第一条（SQL 已按 sfaadocno 排序，结果确定）
     * 未匹配到工单时这些字段置为空串
     */
    /**
     * 判断节点是否为虚拟件（imaa004='X'）。定长字段可能带尾空格，统一 trim 后比较。
     */
    private boolean isVirtualNode(JSONObject node) {
        Object v = (node == null) ? null : node.get("imaa004");
        return v != null && "X".equalsIgnoreCase(String.valueOf(v).trim());
    }

    /**
     * 剔除虚拟件节点：命中则该节点不上抛，其子节点（若有）上提到原位置。
     * 用于 x_flag='N'（不展示虚拟件）时的兜底清理 —— 正常流程中虚拟件在递归阶段就已跳过、
     * 其下阶子件已向上提升，此处仅防止因字段空格 / 数据源差异导致的漏网，
     * 保证「勾选不展示虚拟件 → 无论补货策略是什么，虚拟件都不展示」。
     */
    private JSONArray stripVirtual(JSONArray nodes) {
        JSONArray out = new JSONArray();
        if (nodes == null) return out;
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject n = nodes.getJSONObject(i);
            if (n == null) continue;
            Object kidsObj = n.get("children");
            JSONArray kids = (kidsObj instanceof JSONArray) ? (JSONArray) kidsObj : null;
            if (isVirtualNode(n)) {
                if (kids != null && !kids.isEmpty()) {
                    JSONArray promoted = stripVirtual(kids);
                    for (int k = 0; k < promoted.size(); k++) out.add(promoted.get(k));
                }
                continue;
            }
            if (kids != null && !kids.isEmpty()) n.set("children", stripVirtual(kids));
            out.add(n);
        }
        return out;
    }

    /**
     * 给 BOM 节点附加「工单 / 请购采购」关联信息，写入复用字段：
     *   sfaadocno(单号) / sfaa068(成本中心) / sfaa019(预计开工) / sfaa020(预计完工)
     *   / sfaa012(生产数量) / sfaa050(入库数量) / sfaa049(已发料套数) / sfaastus / ooefl003(成本中心名)
     *
     * 关联来源选择：
     *   采购件(imaf013='1')优先取「请购单/采购单」关联(qgdIndex)；其余取「工单」关联(sfaaIndex)。
     * 一对多合并规则（与用户 A/B/C/D 一致）：单号空格分隔；预计开工取最早需求日、预计完工取最晚需求日；
     *   生产数量=请购数量求和、入库数量=收货数量求和。一对一时开工/完工为同一需求日。
     */
    private void attachSfaaInfo(JSONObject node, Map<String, List<Map<String, Object>>> sfaaIndex,
                                Map<String, List<Map<String, Object>>> qgdIndex, String itemNo) {
        String im013 = node.getStr("imaf013");
        List<Map<String, Object>> list = null;
        // 采购件优先用请购/采购关联
        if ("1".equals(im013) && qgdIndex != null) {
            list = qgdIndex.get(itemNo);
        }
        // 其余（自制/委外）用工单关联；采购件若无请购记录则退回（list 仍可能为 null）
        if (list == null && sfaaIndex != null) {
            list = sfaaIndex.get(itemNo);
        }
        if (list == null || list.isEmpty()) {
            node.set("sfaadocno", "");
            node.set("sfaa068", "");
            node.set("sfaa019", "");
            node.set("sfaa020", "");
            node.set("sfaa012", "");
            node.set("sfaa050", "");
            node.set("sfaa049", "");
            node.set("sfaastus", "");
            node.set("ooefl003", "");
            return;
        }
        StringBuilder docNos = new StringBuilder();
        String min019 = null;
        String max020 = null;
        BigDecimal sum012 = BigDecimal.ZERO;
        BigDecimal sum050 = BigDecimal.ZERO;
        BigDecimal sum049 = BigDecimal.ZERO;
        String first068 = "", firstStus = "", firstOoefl = "";
        for (int i = 0; i < list.size(); i++) {
            Map<String, Object> r = list.get(i);
            // A 多个工单号以空格分隔
            String doc = stringValueIgnoreCase(r, "sfaadocno");
            if (!doc.isEmpty()) {
                if (docNos.length() > 0) docNos.append(' ');
                docNos.append(doc);
            }
            // B 预计开工日取最早（日期为 YYYY-MM-DD，字符串比较即可）
            String s019 = stringValueIgnoreCase(r, "sfaa019");
            if (!s019.isEmpty() && (min019 == null || s019.compareTo(min019) < 0)) {
                min019 = s019;
            }
            // C 预计完工日取最晚
            String s020 = stringValueIgnoreCase(r, "sfaa020");
            if (!s020.isEmpty() && (max020 == null || s020.compareTo(max020) > 0)) {
                max020 = s020;
            }
            // D 生产数量求和、E 入库数量求和、F 已发料套数求和
            sum012 = sum012.add(toBigDecimal(getValueIgnoreCase(r, "sfaa012")));
            sum050 = sum050.add(toBigDecimal(getValueIgnoreCase(r, "sfaa050")));
            sum049 = sum049.add(toBigDecimal(getValueIgnoreCase(r, "sfaa049")));
            if (i == 0) {
                first068 = stringValueIgnoreCase(r, "sfaa068");
                firstStus = stringValueIgnoreCase(r, "sfaastus");
                firstOoefl = stringValueIgnoreCase(r, "ooefl003");
            }
        }
        node.set("sfaadocno", docNos.toString());
        node.set("sfaa068", first068);
        node.set("sfaa019", min019 == null ? "" : min019);
        node.set("sfaa020", max020 == null ? "" : max020);
        // 合计结果去掉多余小数 0，避免科学计数法（如 400.00 → 400）
        node.set("sfaa012", sum012.stripTrailingZeros().toPlainString());
        node.set("sfaa050", sum050.stripTrailingZeros().toPlainString());
        node.set("sfaa049", sum049.stripTrailingZeros().toPlainString());
        node.set("sfaastus", firstStus);
        node.set("ooefl003", firstOoefl);
    }

    /**
     * 取某品号在工单索引中合并后的 [最早预计开工 sfaa019, 最晚预计完工 sfaa020, 工单号串 sfaadocno]。
     * 合并规则与 attachSfaaInfo 一致（一对多：开工取最早、完工取最晚、单号空格分隔）。
     * 无工单关联或三值均为空时返回 null（调用方据此透传上阶继承值）。
     * 供采购件继承「最近非采购上阶」的工单日期与工单号使用。
     */
    private String[] mergedSfaaDates(Map<String, List<Map<String, Object>>> sfaaIndex, String itemNo) {
        List<Map<String, Object>> list = (sfaaIndex == null || itemNo == null) ? null : sfaaIndex.get(itemNo);
        if (list == null || list.isEmpty()) return null;
        String min019 = null, max020 = null;
        StringBuilder docnos = new StringBuilder();
        for (Map<String, Object> r : list) {
            String doc = stringValueIgnoreCase(r, "sfaadocno");
            if (!doc.isEmpty()) {
                if (docnos.length() > 0) docnos.append(' ');
                docnos.append(doc);
            }
            String s019 = stringValueIgnoreCase(r, "sfaa019");
            if (!s019.isEmpty() && (min019 == null || s019.compareTo(min019) < 0)) min019 = s019;
            String s020 = stringValueIgnoreCase(r, "sfaa020");
            if (!s020.isEmpty() && (max020 == null || s020.compareTo(max020) > 0)) max020 = s020;
        }
        if (min019 == null && max020 == null && docnos.length() == 0) return null;
        return new String[]{min019 == null ? "" : min019, max020 == null ? "" : max020, docnos.toString()};
    }

    /**
     * 产成品外购物料价格穿透：按前端给的产品料号(主件品号)递归展开 BOM，返回树形 + 扁平明细。
     * 不关联工单 sfaa_t、不关联请购单 pmdb_t；额外带出上阶成本中心(imae035)/产品分类码(imaa009)等扩展字段。
     * 前端 POST /queryProductBom
     * 请求体：{ ent, site, lang(默认zh_CN), itemNo(主件品号,必填), nianyue(整型,预留),
     *         cpSeries(产品系列), workshop(生产车间), imaf013(补货策略:1采购件/2自制件/3委外件,空=全部) }
     * 过滤：cpSeries→产品分类名(包含匹配)、workshop→成本中心名称(包含匹配)、imaf013→补货策略(精确匹配)，根节点(成品本身)始终保留；
     *      nianyue 用于「采购入库数量/价格」汇总（非 BOM 过滤）：仅当录入年月时，按元件料号+过账年月
     *      汇总 pmdt_t/pmds_t 已过账(pmdsstus='S')入库，附加到每个元件行（采购入库数量/含税金额/单价/最高最低单价）。
     * 返回：{ success, tree:[根节点(含children, level)], flat:[扁平明细], total }
     * 扁平明细字段：13 列基础 + （录入年月的）5 列采购入库统计
     *   主件品号(bmba001) 主件品名 主件规格 项序(bmba009) 元件品号(bmba003) 元件品名 元件规格 bmba003(=元件品号)
     *   BOM用量(bmba011) 所在成本中心(imae035) 成本中心名称(ooefl003) 产品分类码(imaa009) 产品分类名(rtaxl003) imaf013
     *   + 采购入库数量(SUM(pmdt020)) 入库含税金额(SUM(pmdt039)) 入库含税单价 当期最高入库含税单价 当期最低入库含税单价
     * 说明：采购件(imaf013='1')作为外购物料叶子不再下展；其余逐层下展。BOM 展开本身只由主件品号驱动。
     */
    @PostMapping("/queryProductBom")
    public JSONObject queryProductBom(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            String lang = getString(request, "lang");
            if (isBlank(lang)) lang = "zh_CN";
            String itemNo = getString(request, "itemNo");
            if (isBlank(itemNo)) {
                result.set("success", false);
                result.set("message", "参数不全：itemNo(主件品号) 必填");
                return result;
            }
            String nianyue = getString(request, "nianyue");
            if (isBlank(nianyue)) {
                result.set("success", false);
                result.set("message", "参数不全：nianyue(年月) 必填");
                return result;
            }
            Map<String, Object> rootInfo = dsdataMapper.queryProductItemInfo(ent, site, itemNo, lang);
            if (rootInfo == null) rootInfo = new HashMap<>();

            JSONArray tree = new JSONArray();
            JSONArray flat = new JSONArray();

            // 根节点（主件品号本身）：BOM用量记 1，下阶子件需求按 1:1 派生
            JSONObject root = buildProductBomNode(itemNo, itemNo, "", itemNo, BigDecimal.ONE, rootInfo, 1);
            JSONArray rootChildren = new JSONArray();
            root.set("children", rootChildren);
            tree.add(root);
            flat.add(buildProductBomNode(itemNo, itemNo, "", itemNo, BigDecimal.ONE, rootInfo, 1));

            Map<String, List<Map<String, Object>>> bomCache = new HashMap<>();
            Set<String> path = new HashSet<>();
            expandProductBom(ent, site, lang, itemNo, itemNo, rootChildren, flat, 2, path, bomCache);

            // 过滤条件（对明细行生效，包含匹配，空=不过滤）：
            //   产品系列 cpSeries → 产品分类名(rtaxl003)   生产车间 workshop → 成本中心名称(ooefl003)
            //   补货策略 imaf013 → imaf013（精确匹配：1采购件/2自制件/3委外件，空=全部）
            //   年月 nianyue 本阶段不参与过滤（后续价格查询阶段启用）
            // 根节点（成品本身，level=1）始终保留，保证明细里始终能看出是哪个成品展开的
            String cpSeries = getString(request, "cpSeries");
            String workshop = getString(request, "workshop");
            String imaf013Filter = getString(request, "imaf013");
            boolean fSeries = !isBlank(cpSeries);
            boolean fShop = !isBlank(workshop);
            boolean fIm = !isBlank(imaf013Filter);
            if (fSeries || fShop || fIm) {
                JSONArray kept = new JSONArray();
                for (Object o : flat) {
                    JSONObject row = (JSONObject) o;
                    Object lv = row.get("level");
                    if (lv != null && "1".equals(String.valueOf(lv))) {
                        kept.add(row);
                        continue;
                    }
                    if (fSeries) {
                        Object v = row.get("产品分类名");
                        if (v == null || !String.valueOf(v).contains(cpSeries)) continue;
                    }
                    if (fShop) {
                        Object v = row.get("成本中心名称");
                        if (v == null || !String.valueOf(v).contains(workshop)) continue;
                    }
                    if (fIm) {
                        Object v = row.get("imaf013");
                        if (v == null || !imaf013Filter.equals(String.valueOf(v).trim())) continue;
                    }
                    kept.add(row);
                }
                flat = kept;
            }

            // 采购入库数量/价格：仅当录入年月时，按元件料号 + 过账年月 汇总 pmdt_t/pmds_t(已过账)，
            // 附加到每个元件行(level>1)；根节点(成品本身)不附加。未匹配到入库记录的项置 null(前端显示空白)。
            String nianyueStr = getString(request, "nianyue");
            if (!isBlank(nianyueStr) && flat.size() > 1) {
                String ny = nianyueStr.trim();
                String y = null, mo = null;
                if (ny.length() >= 6) { y = ny.substring(0, 4); mo = ny.substring(4, 6); }
                else if (ny.length() == 5) { y = ny.substring(0, 4); mo = ny.substring(4, 5); }
                if (y != null && mo != null) {
                    Set<String> itemSet = new HashSet<>();
                    for (Object o : flat) {
                        JSONObject row = (JSONObject) o;
                        Object lv = row.get("level");
                        if (lv != null && "1".equals(String.valueOf(lv))) continue;
                        Object it = row.get("元件品号");
                        if (it != null && !String.valueOf(it).trim().isEmpty()) itemSet.add(String.valueOf(it).trim());
                    }
                    if (!itemSet.isEmpty()) {
                        List<String> itemNos = new ArrayList<>(itemSet);
                        List<Map<String, Object>> inbound = dsdataMapper.queryPurchaseInbound(ent, site, y, mo, itemNos);
                        Map<String, Map<String, Object>> ibMap = new HashMap<>();
                        for (Map<String, Object> r : inbound) {
                            ibMap.put(stringValueIgnoreCase(r, "itemNo"), r);
                        }
                        // 上年度平均采购单价（含税）：查询年度的前一年全年
                        String prevYear = String.valueOf(Integer.parseInt(y) - 1);
                        List<Map<String, Object>> lastYearRows = dsdataMapper.queryLastYearPurchasePrice(ent, site, prevYear, itemNos);
                        Map<String, Map<String, Object>> lyMap = new HashMap<>();
                        for (Map<String, Object> r : lastYearRows) {
                            lyMap.put(stringValueIgnoreCase(r, "itemNo"), r);
                        }
                        // 当期对账单均价（发票单价）：查询年 + 查询月
                        List<Map<String, Object>> stmtRows = dsdataMapper.queryStatementInvoicePrice(ent, site, y, mo, itemNos);
                        Map<String, Map<String, Object>> stmtMap = new HashMap<>();
                        for (Map<String, Object> r : stmtRows) {
                            stmtMap.put(stringValueIgnoreCase(r, "itemNo"), r);
                        }
                        for (Object o : flat) {
                            JSONObject row = (JSONObject) o;
                            Object lv = row.get("level");
                            if (lv != null && "1".equals(String.valueOf(lv))) continue;
                            String it = String.valueOf(row.get("元件品号"));
                            Map<String, Object> ib = ibMap.get(it);
                            row.set("采购入库数量", ib == null ? null : toBigDecimal(getValueIgnoreCase(ib, "inboundQty")));
                            row.set("入库含税金额", ib == null ? null : toBigDecimal(getValueIgnoreCase(ib, "inboundAmount")));
                            row.set("入库含税单价", ib == null ? null : toBigDecimal(getValueIgnoreCase(ib, "inboundPrice")));
                            row.set("当期最高入库含税单价", ib == null ? null : toBigDecimal(getValueIgnoreCase(ib, "maxPrice")));
                            row.set("当期最低入库含税单价", ib == null ? null : toBigDecimal(getValueIgnoreCase(ib, "minPrice")));
                            // 上年平均采购单价（含税）
                            Map<String, Object> ly = lyMap.get(it);
                            BigDecimal lyPrice = null;
                            if (ly != null) {
                                Object v = getValueIgnoreCase(ly, "lastYearAvgPrice");
                                lyPrice = v == null ? null : toBigDecimal(v);
                            }
                            row.set("上年平均采购单价", lyPrice);
                            // 当期对账单发票单价
                            Map<String, Object> st = stmtMap.get(it);
                            BigDecimal invPrice = null;
                            if (st != null) {
                                Object v = getValueIgnoreCase(st, "invoicePrice");
                                invPrice = v == null ? null : toBigDecimal(v);
                            }
                            // 采购价格变动率 = (发票单价 - 上年平均) / 上年平均
                            BigDecimal rate = null;
                            if (lyPrice != null && lyPrice.compareTo(BigDecimal.ZERO) != 0 && invPrice != null) {
                                rate = invPrice.subtract(lyPrice).divide(lyPrice, 4, RoundingMode.HALF_UP);
                            }
                            row.set("采购价格变动率", rate);
                        }
                    }
                }
            }

            result.set("success", true);
            result.set("tree", tree);
            result.set("flat", flat);
            result.set("total", flat.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", "展开 BOM 失败: " + e.getMessage());
            System.out.println("[queryProductBom] 异常: " + e.getMessage());
        }
        return result;
    }

    /**
     * 递归展开 BOM（纯 BOM，不关联工单/请购单）。结果写入 tree 的 children 与 flat 列表。
     * bomCache 按品号缓存子件查询结果，避免同品号重复查库（整棵树共用）。path 防止环。
     */
    private void expandProductBom(String ent, String site, String lang, String rootItem, String parentItem,
                                  JSONArray children, JSONArray flat, int level,
                                  Set<String> path, Map<String, List<Map<String, Object>>> bomCache) {
        if (path.contains(parentItem)) return;
        path.add(parentItem);
        List<Map<String, Object>> childRows = bomCache.get(parentItem);
        if (childRows == null) {
            childRows = dsdataMapper.queryProductBomChildren(ent, site, parentItem, lang);
            bomCache.put(parentItem, childRows == null ? new ArrayList<>() : childRows);
        }
        if (childRows == null || childRows.isEmpty()) {
            path.remove(parentItem);
            return;
        }
        for (Map<String, Object> child : childRows) {
            String childItem = stringValueIgnoreCase(child, "bmba003");
            String childSeq = stringValueIgnoreCase(child, "bmba009");
            String parentNo = stringValueIgnoreCase(child, "bmba001");
            BigDecimal bmba011 = toBigDecimal(getValueIgnoreCase(child, "bmba011"));
            BigDecimal bmba012 = toBigDecimal(getValueIgnoreCase(child, "bmba012"));
            if (bmba012.compareTo(BigDecimal.ZERO) == 0) bmba012 = BigDecimal.ONE;
            BigDecimal bmbb011 = toBigDecimal(getValueIgnoreCase(child, "bmbb011"));
            // BOM用量 = bmba011 * (1 + 损耗率) / bmba012（损耗率 bmbb011 为百分比值，同 queryOrderBom）
            BigDecimal lossRate = bmbb011.divide(BigDecimal.valueOf(100), 10, RoundingMode.HALF_UP);
            BigDecimal bomQty = bmba011.multiply(BigDecimal.ONE.add(lossRate))
                    .divide(bmba012, 10, RoundingMode.HALF_UP)
                    .setScale(6, RoundingMode.HALF_UP).stripTrailingZeros();

            JSONObject node = buildProductBomNode(parentNo, childItem, childSeq, childItem, bomQty, child, level);
            JSONArray sub = new JSONArray();
            node.set("children", sub);
            children.add(node);
            flat.add(buildProductBomNode(parentNo, childItem, childSeq, childItem, bomQty, child, level));

            // 采购件(imaf013='1')作为外购物料叶子，不再下展；其余继续下展
            String imaf013 = stringValueIgnoreCase(child, "imaf013");
            if (!"1".equals(imaf013)) {
                expandProductBom(ent, site, lang, rootItem, childItem, sub, flat, level + 1, path, bomCache);
            }
        }
        path.remove(parentItem);
    }

    /** 构建 BOM 节点（13 列扩展字段 + level）。tree/flat 共用，tree 节点另设 children。 */
    private JSONObject buildProductBomNode(String parentNo, String itemNo, String seq, String childItem,
                                          BigDecimal bomQty, Map<String, Object> src, int level) {
        JSONObject n = new JSONObject();
        n.set("主件品号", parentNo);
        n.set("主件品名", stringValueIgnoreCase(src, "parentName"));
        n.set("主件规格", stringValueIgnoreCase(src, "parentSpec"));
        n.set("项序", seq);
        n.set("元件品号", itemNo);
        n.set("元件品名", stringValueIgnoreCase(src, "childName"));
        n.set("元件规格", stringValueIgnoreCase(src, "childSpec"));
        n.set("bmba003", childItem);             // 第 8 项：元件品号原始列（与「元件品号」同值）
        n.set("BOM用量", bomQty);
        n.set("所在成本中心", stringValueIgnoreCase(src, "imae035"));
        n.set("成本中心名称", stringValueIgnoreCase(src, "costCenterName"));
        n.set("产品分类码", stringValueIgnoreCase(src, "imaa009"));
        n.set("产品分类名", stringValueIgnoreCase(src, "productClassName"));
        n.set("imaf013", stringValueIgnoreCase(src, "imaf013"));
        n.set("level", level);
        return n;
    }

    /**
     * 查询管理系统菜单目录树（gzweuc_t）
     * 参数：ent 默认 60；site
     */
    @PostMapping("/queryMenuTree")
    public JSONObject queryMenuTree(@RequestBody Map<String, Object> params) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> p = new HashMap<>();
            p.put("gzweucent", getString(params, "ent") == null ? "60" : getString(params, "ent"));

            List<Map<String, Object>> rows = dsdataMapper.queryMenuTree(p);
            if (rows == null || rows.isEmpty()) {
                result.set("success", true);
                result.set("tree", new JSONArray());
                result.set("total", 0);
                return result;
            }

            // 收集所有目录编号，用于判断根节点
            Set<String> idSet = new HashSet<>();
            for (Map<String, Object> row : rows) {
                idSet.add(stringValueIgnoreCase(row, "gzweuc002"));
            }

            // 按父节点分组
            Map<String, List<Map<String, Object>>> childrenMap = new HashMap<>();
            List<Map<String, Object>> roots = new ArrayList<>();
            for (Map<String, Object> row : rows) {
                String parent = stringValueIgnoreCase(row, "gzweuc001");
                String ownId = stringValueIgnoreCase(row, "gzweuc002");
                // 根节点判定：上阶目录为空，或上阶目录不存在于结果集中，或上阶目录等于自身编号（如顶层自引用 000）
                if (isBlank(parent) || !idSet.contains(parent) || parent.equals(ownId)) {
                    roots.add(row);
                } else {
                    childrenMap.computeIfAbsent(parent, k -> new ArrayList<>()).add(row);
                }
            }

            // 按显示顺序排序
            Comparator<Map<String, Object>> orderComparator = (a, b) -> {
                BigDecimal aa = toBigDecimal(getValueIgnoreCase(a, "gzweuc003"));
                BigDecimal bb = toBigDecimal(getValueIgnoreCase(b, "gzweuc003"));
                return aa.compareTo(bb);
            };
            roots.sort(orderComparator);

            JSONArray tree = new JSONArray();
            for (Map<String, Object> root : roots) {
                tree.add(buildMenuNode(root, childrenMap, orderComparator, new HashSet<>()));
            }

            result.set("success", true);
            result.set("tree", tree);
            result.set("total", rows.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("error", e.getMessage());
        }
        return result;
    }

    private JSONObject buildMenuNode(Map<String, Object> row,
                                     Map<String, List<Map<String, Object>>> childrenMap,
                                     Comparator<Map<String, Object>> orderComparator,
                                     Set<String> visited) {
        String id = stringValueIgnoreCase(row, "gzweuc002");
        JSONObject node = new JSONObject();
        node.set("gzweuc001", stringValueIgnoreCase(row, "gzweuc001"));
        node.set("gzweuc002", id);
        node.set("gzweuc003", getValueIgnoreCase(row, "gzweuc003"));
        node.set("gzweuc004", stringValueIgnoreCase(row, "gzweuc004"));

        JSONArray children = new JSONArray();
        if (!visited.contains(id)) {
            visited.add(id);
            List<Map<String, Object>> childRows = childrenMap.get(id);
            if (childRows != null) {
                childRows.sort(orderComparator);
                for (Map<String, Object> child : childRows) {
                    children.add(buildMenuNode(child, childrenMap, orderComparator, visited));
                }
            }
            visited.remove(id);
        }
        node.set("children", children);
        return node;
    }

    private String stringValueIgnoreCase(Map<String, Object> map, String key) {
        Object val = getValueIgnoreCase(map, key);
        return val == null ? "" : String.valueOf(val);
    }

    /**
     * 菜单维护（gzweuc_t）- 列表查询
     * 前端 POST /queryGzweuc
     * 请求体：{ token, ent(默认60), parentCode(可选), keyword(目录编号/菜单名称模糊) }
     * 返回：{ success, list:[{ent, parentCode, menuCode, seq, name, stus, crtId, crtDt, modId, modDt}], total }
     * 注意：gzweuc_t 只有 ent、没有 site，所有 SQL 只带账套条件。
     */
    @PostMapping("/queryGzweuc")
    public JSONObject queryGzweuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> p = new HashMap<>();
            p.put("ent", defaultIfBlank(getString(request, "ent"), "60"));
            p.put("parentCode", getString(request, "parentCode"));
            p.put("keyword", getString(request, "keyword"));

            List<Map<String, Object>> rows = dsdataMapper.queryGzweuc(p);
            JSONArray list = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    item.set("ent", nvl(getValueIgnoreCase(row, "gzweucent")));
                    item.set("parentCode", nvl(getValueIgnoreCase(row, "gzweuc001")));
                    item.set("menuCode", nvl(getValueIgnoreCase(row, "gzweuc002")));
                    item.set("seq", nvl(getValueIgnoreCase(row, "gzweuc003")));
                    item.set("name", nvl(getValueIgnoreCase(row, "gzweuc004")));
                    item.set("stus", nvl(getValueIgnoreCase(row, "gzweucstus")));
                    item.set("crtId", nvl(getValueIgnoreCase(row, "gzweuccrtid")));
                    item.set("crtDt", nvl(getValueIgnoreCase(row, "gzweuccrtdt")));
                    item.set("modId", nvl(getValueIgnoreCase(row, "gzweucmodid")));
                    item.set("modDt", nvl(getValueIgnoreCase(row, "gzweucmoddt")));
                    list.add(item);
                }
            }
            result.set("success", true);
            result.set("list", list);
            result.set("total", list.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /** 菜单维护：只取业务主键三列（ent+上阶+自身）与审计字段，供删除/查重共用 */
    private Map<String, Object> buildGzweucKeyParams(Map<String, Object> request) {
        String ent = defaultIfBlank(getString(request, "ent"), "60");
        String parentCode = getString(request, "parentCode");
        String menuCode = getString(request, "menuCode");
        if (isBlank(parentCode) || isBlank(menuCode)) {
            throw new IllegalArgumentException("parentCode(上阶目录编号)与 menuCode(目录编号)不能为空");
        }
        parentCode = parentCode.trim();
        menuCode = menuCode.trim();
        // 与表结构 VARCHAR2(40)/VARCHAR2(20)/VARCHAR2(10) 对齐，超长直接拒绝而不是让 Oracle 报错
        if (parentCode.length() > 40 || menuCode.length() > 40) {
            throw new IllegalArgumentException("上阶目录编号/目录编号超过 40 字符");
        }
        Map<String, Object> p = new HashMap<>();
        p.put("ent", ent);
        p.put("parentCode", parentCode);
        p.put("menuCode", menuCode);
        p.put("operator", trimToLen(getString(request, "operator"), 20));
        p.put("deptNo", trimToLen(getString(request, "deptNo"), 10));
        return p;
    }

    /** 菜单维护：新增/编辑的完整参数校验（显示顺序是 NUMBER(5,0)，必须先转数字避免 ORA-01722） */
    private Map<String, Object> buildGzweucParams(Map<String, Object> request, boolean needOld) {
        Map<String, Object> p = buildGzweucKeyParams(request);
        String name = getString(request, "name");
        if (isBlank(name) || name.trim().length() > 40) {
            throw new IllegalArgumentException("菜单名称不能为空且不超过 40 字符");
        }
        p.put("name", name.trim());

        Object seqObj = request.get("seq");
        String seqText = seqObj == null || isBlank(seqObj) ? "0" : String.valueOf(seqObj).trim();
        if (!isNumeric(seqText)) {
            throw new IllegalArgumentException("显示顺序必须为数字");
        }
        BigDecimal seq = new BigDecimal(seqText);
        if (seq.abs().compareTo(new BigDecimal("99999")) > 0) {
            throw new IllegalArgumentException("显示顺序超出 NUMBER(5,0) 范围");
        }
        p.put("seq", seq.intValue());

        String stus = defaultIfBlank(getString(request, "stus"), "Y");
        if (stus.length() > 10) {
            throw new IllegalArgumentException("状态码不能超过 10 字符");
        }
        p.put("stus", stus);

        if (needOld) {
            String oldParentCode = getString(request, "oldParentCode");
            // 自身编号不允许改（权限档与子菜单都引用它），只带旧上阶定位原行
            if (isBlank(oldParentCode)) {
                throw new IllegalArgumentException("编辑时必须传 oldParentCode 定位原记录");
            }
            p.put("oldParentCode", oldParentCode.trim());
        }
        return p;
    }

    /** 把前端传入的操作人/部门截到字段长度内；空值返回 null，SQL 侧不写审计列 */
    private String trimToLen(String val, int maxLen) {
        if (isBlank(val)) return null;
        String t = val.trim();
        return t.length() > maxLen ? t.substring(0, maxLen) : t;
    }

    /** 从已查出的父子关系中校验：上阶必须存在，且不能把菜单挂到自己或自己的下级下面 */
    private void validateGzweucParent(Map<String, Object> p, List<Map<String, Object>> links) {
        String menuCode = String.valueOf(p.get("menuCode"));
        String parentCode = String.valueOf(p.get("parentCode"));
        Map<String, String> parentOf = new HashMap<>();
        for (Map<String, Object> link : links == null ? new ArrayList<Map<String, Object>>() : links) {
            parentOf.put(stringValueIgnoreCase(link, "gzweuc002"), stringValueIgnoreCase(link, "gzweuc001"));
        }
        if (!parentOf.containsKey(parentCode)) {
            throw new IllegalArgumentException("上阶目录不存在：" + parentCode);
        }
        // 根节点 000 的 gzweuc001=gzweuc002='000' 是历史自引用，现有菜单树按根节点处理，予以放行
        if (parentCode.equals(menuCode)) {
            if ("000".equals(menuCode)) return;
            throw new IllegalArgumentException("上阶目录不能是自身");
        }
        // 从新上阶一路向上找：若遇到自身，说明新上阶在自身子树内，会形成环
        Set<String> visited = new HashSet<>();
        String cur = parentCode;
        while (!isBlank(cur) && visited.add(cur)) {
            if (cur.equals(menuCode)) {
                throw new IllegalArgumentException("上阶目录不能选择自身或其下级菜单");
            }
            cur = parentOf.get(cur);
        }
    }

    /** ORA-00001 友好提示：菜单主键是 ent+上阶+自身 */
    private String gzweucDuplicateMessage(Exception e) {
        Throwable t = e;
        while (t != null) {
            String msg = String.valueOf(t.getMessage());
            if (msg.contains("ORA-00001") || t instanceof org.springframework.dao.DuplicateKeyException) {
                return "该上阶下已存在相同目录编号";
            }
            t = t.getCause();
        }
        return null;
    }

    /**
     * 菜单维护 - 新增
     * 前端 POST /insertGzweuc
     * 请求体：{ token, ent, parentCode, menuCode, seq, name, stus, operator, deptNo }
     */
    @PostMapping("/insertGzweuc")
    @Transactional("secondTransactionManager")
    public JSONObject insertGzweuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> p = buildGzweucParams(request, false);
            List<Map<String, Object>> links = dsdataMapper.queryGzweucParentLinks(p);
            // 菜单编号被权限档 gzypuc_t 与前端菜单 key 全局引用，不允许在不同上阶下重复
            for (Map<String, Object> link : links == null ? new ArrayList<Map<String, Object>>() : links) {
                if (p.get("menuCode").equals(stringValueIgnoreCase(link, "gzweuc002"))) {
                    result.set("success", false);
                    result.set("message", "目录编号已存在，请换一个编号");
                    return result;
                }
            }
            validateGzweucParent(p, links);
            if (dsdataMapper.countGzweucByPk(p) > 0) {
                result.set("success", false);
                result.set("message", "该上阶下已存在相同目录编号");
                return result;
            }
            result.set("success", dsdataMapper.insertGzweuc(p) == 1);
        } catch (Exception e) {
            result.set("success", false);
            String dup = gzweucDuplicateMessage(e);
            result.set("message", dup != null ? dup : e.getMessage());
        }
        return result;
    }

    /**
     * 菜单维护 - 编辑（自身编号不可改，按旧上阶+自身定位）
     * 前端 POST /updateGzweuc
     * 请求体：{ token, ent, oldParentCode, parentCode, menuCode, seq, name, stus, operator, deptNo }
     */
    @PostMapping("/updateGzweuc")
    @Transactional("secondTransactionManager")
    public JSONObject updateGzweuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> p = buildGzweucParams(request, true);
            if (!p.get("parentCode").equals(p.get("oldParentCode"))) {
                // 改上阶等于改主键：新主键查重 + 上阶存在性/成环校验
                if (dsdataMapper.countGzweucByPk(p) > 0) {
                    result.set("success", false);
                    result.set("message", "该上阶下已存在相同目录编号");
                    return result;
                }
                validateGzweucParent(p, dsdataMapper.queryGzweucParentLinks(p));
            }
            int updated = dsdataMapper.updateGzweuc(p);
            result.set("success", updated == 1);
            if (updated == 0) result.set("message", "原记录不存在或已被其他账号修改");
        } catch (Exception e) {
            result.set("success", false);
            String dup = gzweucDuplicateMessage(e);
            result.set("message", dup != null ? dup : e.getMessage());
        }
        return result;
    }

    /**
     * 菜单维护 - 删除
     * 前端 POST /deleteGzweuc
     * 请求体：{ token, ent, parentCode, menuCode }
     * 有子菜单或权限档引用时拒绝删除，避免产生孤儿菜单/孤立授权。
     */
    @PostMapping("/deleteGzweuc")
    @Transactional("secondTransactionManager")
    public JSONObject deleteGzweuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> p = buildGzweucKeyParams(request);
            int children = dsdataMapper.countGzweucChildren(p);
            if (children > 0) {
                result.set("success", false);
                result.set("message", "该菜单下还有 " + children + " 个子菜单，请先删除子菜单");
                return result;
            }
            int refs = dsdataMapper.countGzweucPermissionRef(p);
            if (refs > 0) {
                result.set("success", false);
                result.set("message", "该菜单已被权限档引用（" + refs + " 条），请先清理授权");
                return result;
            }
            int deleted = dsdataMapper.deleteGzweucByPk(p);
            result.set("success", true);
            result.set("deleteCount", deleted);
            if (deleted == 0) result.set("message", "记录不存在或已被其他账号删除");
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
        }
        return result;
    }

    /**
     * 保存/更新 sfajuc_t 日计划表
     * 前端 POST /saveSfajucDailyPlan
     * 请求体 JSON 示例：
     * {
     *     "list": [
     *         {
     *             "sfajucent": "60",        // 企业代码，默认 60
     *             "sfajucsite": "NBYL",       // 营运据点，默认 NBYL
     *             "sfajuc001": "WO-001",      // 工单号
     *             "sfajuc004": "LINE-A",      // 产线
     *             "sfajuc007": "2026-08-31",  // 排产日期（YYYY-MM-DD）
     *             "sfajuc003": "100.00"       // 数量
     *         },
     *         ...
     *     ]
     * }
     * 逻辑：按 账套+据点+工单号+产线+日期 作为关键字；
     *      不存在则插入，存在但数量不同则更新，数量相同则跳过。
     * 返回: { "success": true, "insertCount": x, "updateCount": y, "skipCount": z }
     */
    @PostMapping("/saveSfajucDailyPlan")
    public JSONObject saveSfajucDailyPlan(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        int insertCount = 0;
        int updateCount = 0;
        int skipCount = 0;

        try {
            System.out.println("[saveSfajucDailyPlan] ==== 收到请求 ====");
            System.out.println("[saveSfajucDailyPlan] 顶层keys=" + request.keySet());
            System.out.println("[saveSfajucDailyPlan] 完整请求体=" + new JSONObject(request).toString());

            List<Map<String, Object>> list;
            if (request.containsKey("list")) {
                list = (List<Map<String, Object>>) request.get("list");
            } else if (request.containsKey("data")) {
                list = new ArrayList<>();
                list.add((Map<String, Object>) request.get("data"));
            } else {
                list = new ArrayList<>();
                list.add(request);
            }

            int receivedCount = (list == null) ? 0 : list.size();
            System.out.println("[saveSfajucDailyPlan] list条数=" + receivedCount);

            if (list != null) {
                for (Map<String, Object> item : list) {
                    System.out.println("[saveSfajucDailyPlan] 本条keys=" + item.keySet());
                    String sfajucent = getString(item, "sfajucent");
                    if (isBlank(sfajucent)) sfajucent = "60";
                    String sfajucsite = getString(item, "sfajucsite");
                    if (isBlank(sfajucsite)) sfajucsite = "NBYL";
                    String sfajuc001 = getString(item, "sfajuc001");
                    // 产线：主读 sfajuc004，兼容旧键名 sfajuc008
                    String sfajuc004 = getStringAny(item, "sfajuc004", "sfajuc008");
                    String sfajuc007 = getString(item, "sfajuc007");
                    String sfajuc003 = getString(item, "sfajuc003");

                    if (isBlank(sfajuc001) || isBlank(sfajuc004) || isBlank(sfajuc007)) {
                        System.out.println("[saveSfajucDailyPlan] !!!跳过本条,必填字段为空. ent=" + sfajucent
                                + ", site=" + sfajucsite + ", sfajuc001=" + sfajuc001
                                + ", sfajuc004=" + sfajuc004 + ", sfajuc007=" + sfajuc007);
                        continue;
                    }

                    List<sfajuc> existingList = sfajucMapper.findByKey(
                            sfajucent, sfajucsite, sfajuc001, sfajuc004, sfajuc007);
                    System.out.println("[saveSfajucDailyPlan] 查重结果条数=" + (existingList == null ? 0 : existingList.size()));

                    sfajuc record = new sfajuc();
                    record.setSfajucent(sfajucent);
                    record.setSfajucsite(sfajucsite);
                    record.setSfajuc001(sfajuc001);
                    record.setSfajuc004(sfajuc004);
                    record.setSfajuc007(sfajuc007);
                    record.setSfajuc003(isBlank(sfajuc003) ? "0" : sfajuc003);

                    if (existingList == null || existingList.isEmpty()) {
                        sfajucMapper.insert(record);
                        insertCount++;
                        System.out.println("[saveSfajucDailyPlan] inserted. key="
                                + sfajucent + "|" + sfajucsite + "|" + sfajuc001 + "|" + sfajuc004 + "|" + sfajuc007);
                    } else {
                        sfajuc existing = existingList.get(0);
                        BigDecimal newQty = toBigDecimal(record.getSfajuc003());
                        BigDecimal oldQty = toBigDecimal(existing.getSfajuc003());
                        if (newQty.compareTo(oldQty) != 0) {
                            sfajucMapper.update(record);
                            updateCount++;
                            System.out.println("[saveSfajucDailyPlan] updated. oldQty=" + oldQty + ", newQty=" + newQty);
                        } else {
                            skipCount++;
                            System.out.println("[saveSfajucDailyPlan] skipped. qty=" + newQty);
                        }
                    }
                }
            }

            result.set("success", true);
            result.set("receivedCount", receivedCount);
            result.set("insertCount", insertCount);
            result.set("updateCount", updateCount);
            result.set("skipCount", skipCount);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 查询 sfajuc_t 日计划数量
     * 前端 POST /querySfajucDailyPlan
     * 请求体 JSON 示例：
     * {
     *     "sfajucent": "60",        // 可选，默认 60
     *     "sfajucsite": "NBYL",       // 可选，默认 NBYL
     *     "sfajuc001": "WO-001",      // 工单号
     *     "sfajuc004": "LINE-A",      // 产线
     *     "sfajuc007": "2026-08-31"   // 排产日期（YYYY-MM-DD）
     * }
     * 返回: { "success": true, "master": [{ sfajucent, sfajucsite, sfajuc001, sfajuc004, sfajuc007, sfajuc003, 数量 }], "total": n }
     */
    @PostMapping("/querySfajucDailyPlan")
    public JSONObject querySfajucDailyPlan(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String sfajucent = getString(request, "sfajucent");
            if (isBlank(sfajucent)) sfajucent = "60";
            String sfajucsite = getString(request, "sfajucsite");
            if (isBlank(sfajucsite)) sfajucsite = "NBYL";
            String sfajuc001 = getString(request, "sfajuc001");
            String sfajuc004 = getString(request, "sfajuc004");
            String sfajuc007 = getString(request, "sfajuc007");

            if (isBlank(sfajuc001) || isBlank(sfajuc004) || isBlank(sfajuc007)) {
                result.set("success", false);
                result.set("message", "工单号、产线、日期不能为空");
                return result;
            }

            List<sfajuc> list = sfajucMapper.findByKey(
                    sfajucent, sfajucsite, sfajuc001, sfajuc004, sfajuc007);

            JSONArray master = new JSONArray();
            if (list != null) {
                for (sfajuc row : list) {
                    JSONObject item = new JSONObject();
                    item.set("sfajucent", row.getSfajucent());
                    item.set("sfajucsite", row.getSfajucsite());
                    item.set("sfajuc001", row.getSfajuc001());
                    item.set("sfajuc004", row.getSfajuc004());
                    item.set("sfajuc007", row.getSfajuc007());
                    item.set("sfajuc003", row.getSfajuc003());
                    // 数量：与 sfajuc003 同值，空则补 0，方便前端直接绑定
                    item.set("数量", row.getSfajuc003() == null ? BigDecimal.ZERO : toBigDecimal(row.getSfajuc003()));
                    master.add(item);
                }
            }

            result.set("success", true);
            result.set("master", master);
            result.set("total", master.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    private String getString(Map<String, Object> map, String key) {
        Object val = map.get(key);
        return val == null ? null : String.valueOf(val);
    }

    /** 依次尝试多个键名，返回第一个非空值（用于兼容新旧字段名） */
    private String getStringAny(Map<String, Object> map, String... keys) {
        for (String key : keys) {
            String val = getString(map, key);
            if (!isBlank(val)) {
                return val;
            }
        }
        return null;
    }

    /** 仅当源 Map 中该键有有效值（非 null / 非空串 / 非纯空白）时，才放入目标 Map */
    private void putIfNotBlank(Map<String, Object> target, Map<String, Object> source, String key) {
        Object val = source.get(key);
        if (isBlank(val)) {
            return;
        }
        target.put(key, val instanceof String ? ((String) val).trim() : val);
    }

    /**
     * 模糊查询参数：把 source 中的 key 转成 "%关键字%"（键名为 key + "Like"）。
     * 用户输入里的 % _ \ 会被转义，配合 SQL 中的 ESCAPE '\' 使用，避免被当成通配符。
     */
    private void putLike(Map<String, Object> target, Map<String, Object> source, String key) {
        Object val = source.get(key);
        if (isBlank(val)) {
            return;
        }
        String raw = String.valueOf(val).trim();
        if (raw.isEmpty()) {
            return;
        }
        String escaped = raw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        target.put(key + "Like", "%" + escaped + "%");
    }

    /**
     * 查询品号基础信息（imae_t）
     * 前端 POST /queryItemBasicInfo
     * 请求体 JSON 示例：
     * {
     *     "token": "xxx",
     *     "imaeent": "60",        // 可选，默认 60
     *     "imaesite": "NBYL",     // 可选，默认 NBYL
     *     "imae001": "品号"        // 必填
     * }
     * 返回字段：
     *   imae051 / 标准工时  - 标准工时
     *   UPPH               - 1小时产量 = 3600 / 标准工时（保留2位小数）
     *                        标准工时为 0 或 NULL 时 UPPH = 0
     * 返回: { "success": true, "data": [{ imae051, 标准工时, UPPH }], "total": n }
     */
    @PostMapping("/queryItemBasicInfo")
    public JSONObject queryItemBasicInfo(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String imaeent = getString(request, "imaeent");
            if (isBlank(imaeent)) imaeent = "60";
            String imaesite = getString(request, "imaesite");
            if (isBlank(imaesite)) imaesite = "NBYL";
            String imae001 = getString(request, "imae001");

            if (isBlank(imae001)) {
                result.set("success", false);
                result.set("message", "imae001(品号)不能为空");
                return result;
            }

            List<Map<String, Object>> rows = dsdataMapper.findImae051(imaeent, imaesite, imae001);

            JSONArray data = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    for (Map.Entry<String, Object> entry : row.entrySet()) {
                        item.set(entry.getKey().toLowerCase(), entry.getValue());
                    }
                    // 标准工时
                    Object stdHourObj = getValueIgnoreCase(row, "imae051");
                    item.set("标准工时", stdHourObj);

                    // UPPH = 3600 / 标准工时，标准工时为 0 或 NULL 时为 0，保留2位小数
                    BigDecimal stdHour = toBigDecimal(stdHourObj);
                    BigDecimal upph = BigDecimal.ZERO;
                    if (stdHour.compareTo(BigDecimal.ZERO) != 0) {
                        upph = new BigDecimal("3600")
                                .divide(stdHour, 2, RoundingMode.HALF_UP);
                    }
                    item.set("UPPH", upph);
                    item.set("upph", upph);

                    data.add(item);
                }
            }

            result.set("success", true);
            result.set("data", data);
            result.set("total", data.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 批量版品号基础信息查询：按多个品号 IN 一次查出所有标准工时（imae051）并算 UPPH。
     * 代替前端 fillUpph 串行/并发 N 次 /queryItemBasicInfo。
     * 请求体 JSON：
     * {
     *     "token": "...",
     *     "imaeent": "60",          // 可选，默认 60
     *     "imaesite": "NBYL",       // 可选，默认 NBYL
     *     "items": ["品号1", "品号2", ...]   // 必填，品号列表
     * }
     * 返回：{ "success": true, "data": [{ imae001, imae051, 标准工时, UPPH, upph }], "total": n }
     */
    @PostMapping("/queryItemBasicInfoBatch")
    public JSONObject queryItemBasicInfoBatch(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String imaeent = getString(request, "imaeent");
            if (isBlank(imaeent)) imaeent = "60";
            String imaesite = getString(request, "imaesite");
            if (isBlank(imaesite)) imaesite = "NBYL";

            Object rawItems = request.get("items");
            List<String> items = new ArrayList<>();
            if (rawItems instanceof List) {
                for (Object o : (List<?>) rawItems) {
                    items.add(String.valueOf(o));
                }
            }
            if (items.isEmpty()) {
                result.set("success", false);
                result.set("message", "items(品号列表)不能为空");
                return result;
            }

            Map<String, Object> params = new HashMap<>();
            params.put("imaeent", imaeent);
            params.put("imaesite", imaesite);
            params.put("items", items);

            List<Map<String, Object>> rows = dsdataMapper.findImae051Batch(params);

            JSONArray data = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    String imae001 = stringValueIgnoreCase(row, "imae001");
                    item.set("imae001", imae001);
                    Object stdHourObj = getValueIgnoreCase(row, "imae051");
                    item.set("imae051", stdHourObj);
                    item.set("标准工时", stdHourObj);
                    BigDecimal stdHour = toBigDecimal(stdHourObj);
                    BigDecimal upph = BigDecimal.ZERO;
                    if (stdHour.compareTo(BigDecimal.ZERO) != 0) {
                        upph = new BigDecimal("3600").divide(stdHour, 2, RoundingMode.HALF_UP);
                    }
                    item.set("UPPH", upph);
                    item.set("upph", upph);
                    data.add(item);
                }
            }

            result.set("success", true);
            result.set("data", data);
            result.set("total", data.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 查询「可排产」工单：去掉已排完的工单，已排未排完的返回剩余可排数量
     * 前端 POST /querySchedulableWorkOrders
     * 请求体 JSON 示例：
     * {
     *     "token": "xxx",
     *     "sfaaent": "60",          // 可选，默认 60
     *     "sfaasite": "NBYL",       // 可选，默认 NBYL
     *     "sfaa010": "18097818352", // 生产品号，必填
     *     "sfaastus": "M,F,N,C",    // 可选，逗号分隔；不传则不加该条件
     *     "sfaa022": "来源单号",     // 可选；与 sfaa023 同时传入时，查 ERP 计划档得到「推荐/默认工单号」排到最前
     *     "sfaa023": "来源序号",     // 可选；需与 sfaa022 同时传入才生效
     *     "sfaadocno": "工单号",      // 可选，精确匹配；不传则不拼接
     *     "includeNoSourceStock": "Y" // 可选；2026-11-27 最后一层兜底，额外返回不限制来源单号的库存行
     * }
     * 返回字段：sfaadocno(工单号)、sfaastus(工单状态码)、sfaa010(生产品号)、sfaa012(生产数量)、kpsl(可排数量)、
     *          sfaa050(入库数量)、sfaa068(成本中心)、sfaa019(预计开工日期)、sfaa020(预计完工日期)、
     *          sfaa022(来源单号)、sfaa023(来源序号)、xmdd005(订单数量)、row_flag(是否默认行:1=推荐/默认,0=普通)
     * 关联 xmdd_t（来源单号 sfaa022=订单号 xmdddocno、来源序号 sfaa023=订单序号 xmddseq）取订单数量；
     * 仅返回「工单生产数量(sfaa012) 与 订单数量(xmdd005) 不一致」的工单（数量一致即已一对一关联好，不返回）
     * 推荐逻辑：当同时传入 sfaa022+sfaa023 时，先取最新计划编号 max(pspc002)，再查计划档(pspa_t/psph_t)
     *          得到与该来源单号/序号匹配的工单号集合（记录集A）；主查询命中记录集A的工单排到最前(row_flag=1)
     * 不再限制返回条数（原 ROWNUM<=30 已移除），仅返回工单开立日期(sfaadocdt)在最近一年内的工单
     */
    @PostMapping("/querySchedulableWorkOrders")
    public JSONObject querySchedulableWorkOrders(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        JSONArray master = new JSONArray();
        try {
            String sfaaent = getString(request, "sfaaent");
            if (isBlank(sfaaent)) sfaaent = "60";
            String sfaasite = getString(request, "sfaasite");
            if (isBlank(sfaasite)) sfaasite = "NBYL";
            String sfaa010 = getString(request, "sfaa010");
            // 来源单号/来源序号：同时传入时用于「推荐/默认工单」逻辑（查 ERP 计划档）
            String sfaa022 = getString(request, "sfaa022");
            String sfaa023 = getString(request, "sfaa023");
            // 2026-11-27 最后一层兜底标识：只取库存时跳过主工单查询，避免无意义的全量工单扫描
            String includeNoSourceStock = getString(request, "includeNoSourceStock");
            boolean needNoSourceStock = "Y".equalsIgnoreCase(includeNoSourceStock)
                    || "1".equals(includeNoSourceStock)
                    || "true".equalsIgnoreCase(includeNoSourceStock);

            if (isBlank(sfaa010)) {
                result.set("success", false);
                result.set("message", "sfaa010(生产品号)不能为空");
                return result;
            }

            Map<String, Object> params = new HashMap<>();
            params.put("sfaaent", sfaaent);
            params.put("sfaasite", sfaasite);
            params.put("sfaa010", sfaa010);
            // 工单状态：可选，逗号分隔；空串/空白则不拼接
            putIfNotBlank(params, request, "sfaastus");
            // 工单号精确匹配（可选）
            putIfNotBlank(params, request, "sfaadocno");

            // 纯库存兜底请求（不带来源单号）不需要工单候选，直接跳过主查询
            List<Map<String, Object>> rows = (needNoSourceStock && isBlank(sfaa022) && isBlank(sfaa023))
                    ? Collections.<Map<String, Object>>emptyList()
                    : sfaaMapper.listSchedulableByItem(params);

            // 推荐工单号集合（记录集A）：仅当同时传入 sfaa022 与 sfaa023 才查计划档
            //   第二步：最新计划编号 max(pspc002)
            //   第三步：计划档 pspa_t/psph_t 中与该来源单号/序号匹配的工单号
            // 推荐工单号集合（记录集A）：仅当同时传入 sfaa022 与 sfaa023 才查计划档
            //   第二步：最新计划编号 max(pspc002)
            //   第三步：计划档 pspa_t/psph_t 中与该来源单号/序号匹配的工单号
            // 记录集A 中 工单号='库存'（库存供应，无对应工单）的行 -> 作为默认供应返回
            List<String> planWoOrder = new ArrayList<>();
            List<JSONObject> inventoryItems = new ArrayList<>();
            if (!isBlank(sfaa022) && !isBlank(sfaa023)) {
                Map<String, Object> p2 = new HashMap<>();
                p2.put("ent", sfaaent);
                p2.put("site", sfaasite);
                String planNo = sfaaMapper.latestPlanNo(p2);
                if (!isBlank(planNo)) {
                    Map<String, Object> p3 = new HashMap<>();
                    p3.put("ent", sfaaent);
                    p3.put("site", sfaasite);
                    p3.put("sfaa010", sfaa010);
                    p3.put("planNo", planNo);
                    p3.put("sfaa022", sfaa022);
                    p3.put("sfaa023", sfaa023);
                    List<Map<String, Object>> planRows = sfaaMapper.planWorkOrderNos(p3);
                    if (planRows != null) {
                        for (Map<String, Object> r : planRows) {
                            String wo = stringValueIgnoreCase(r, "工单号").trim();
                            if (wo.isEmpty()) {
                                continue;
                            }
                            if ("库存".equals(wo)) {
                                // 库存作为默认供应：sfaadocno="库存"，kpsl=可供给数量(psph026)，row_flag=1
                                JSONObject inv = new JSONObject();
                                inv.set("sfaadocno", "库存");
                                inv.set("sfaa010", nvl(sfaa010));
                                inv.set("sfaa012", "");
                                inv.set("kpsl", nvl(getValueIgnoreCase(r, "可供给数量")));
                                inv.set("sfaa050", "");
                                inv.set("sfaa068", "");
                                inv.set("sfaastus", "");
                                inv.set("sfaa019", "");
                                inv.set("sfaa020", "");
                                inv.set("sfaa022", nvl(sfaa022));
                                inv.set("sfaa023", nvl(sfaa023));
                                inv.set("xmdd005", "");
                                inv.set("row_flag", 1);
                                inventoryItems.add(inv);
                            } else if (!planWoOrder.contains(wo)) {
                                planWoOrder.add(wo);
                            }
                        }
                    }
                }
            }

            // 2026-11-27 自动适配最后一层兜底：includeNoSourceStock=Y 时，
            //   额外返回「不按来源单号/序号过滤」的计划档库存行（sfaa022/sfaa023 置空），
            //   供前端在 A→B→C 全部适配不到、且已去掉③②后仍无法排满时使用。
            //   这里只放宽库存来源限制，不改变前面的默认推荐行（上方 inventoryItems 仍按订单精确匹配）。
            if (needNoSourceStock) {
                Map<String, Object> p4 = new HashMap<>();
                p4.put("ent", sfaaent);
                p4.put("site", sfaasite);
                String planNo4 = sfaaMapper.latestPlanNo(p4);
                if (!isBlank(planNo4)) {
                    Map<String, Object> p5 = new HashMap<>();
                    p5.put("ent", sfaaent);
                    p5.put("site", sfaasite);
                    p5.put("sfaa010", sfaa010);
                    p5.put("planNo", planNo4);
                    List<Map<String, Object>> stockRows = sfaaMapper.planStockByItem(p5);
                    if (stockRows != null) {
                        // 去重：已按订单返回的库存行（相同可供给数量）不再重复追加
                        Set<String> existQty = new HashSet<>();
                        for (JSONObject inv : inventoryItems) {
                            existQty.add(nvl(getValueIgnoreCase(inv, "kpsl")));
                        }
                        for (Map<String, Object> r : stockRows) {
                            String qty = nvl(getValueIgnoreCase(r, "可供给数量"));
                            if (existQty.contains(qty)) continue;
                            existQty.add(qty);
                            JSONObject inv = new JSONObject();
                            inv.set("sfaadocno", "库存");
                            inv.set("sfaa010", nvl(sfaa010));
                            inv.set("sfaa012", "");
                            inv.set("kpsl", qty);
                            inv.set("sfaa050", "");
                            inv.set("sfaa068", "");
                            inv.set("sfaastus", "");
                            inv.set("sfaa019", "");
                            inv.set("sfaa020", "");
                            // 来源单号/序号留空：这就是最后一层兜底要去掉的限制
                            inv.set("sfaa022", "");
                            inv.set("sfaa023", "");
                            inv.set("xmdd005", "");
                            inv.set("row_flag", 0);
                            inventoryItems.add(inv);
                        }
                    }
                }
            }

            if (rows != null) {
                // 先按工单号建索引，全部默认 row_flag=0
                Map<String, JSONObject> itemByWo = new LinkedHashMap<>();
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    item.set("sfaadocno", getValueIgnoreCase(row, "sfaadocno"));
                    item.set("sfaa010", getValueIgnoreCase(row, "sfaa010"));
                    item.set("sfaa012", getValueIgnoreCase(row, "sfaa012"));
                    item.set("kpsl", getValueIgnoreCase(row, "kpsl"));
                    item.set("sfaa050", getValueIgnoreCase(row, "sfaa050"));
                    item.set("sfaa068", getValueIgnoreCase(row, "sfaa068"));
                    item.set("sfaastus", getValueIgnoreCase(row, "sfaastus"));
                    item.set("sfaa019", formatDate(getValueIgnoreCase(row, "sfaa019")));
                    item.set("sfaa020", formatDate(getValueIgnoreCase(row, "sfaa020")));
                    item.set("sfaa022", nvl(getValueIgnoreCase(row, "sfaa022")));
                    item.set("sfaa023", nvl(getValueIgnoreCase(row, "sfaa023")));
                    item.set("xmdd005", getValueIgnoreCase(row, "xmdd005"));
                    item.set("row_flag", 0);
                    String wo = stringValueIgnoreCase(row, "sfaadocno").trim();
                    itemByWo.put(wo, item);
                }
                // 命中记录集A的工单排到最前（保持计划档顺序），并标记 row_flag=1
                // 库存默认供应记录（sfaadocno='库存'）也作为默认记录排到最前
                List<JSONObject> front = new ArrayList<>();
                front.addAll(inventoryItems);
                for (String wo : planWoOrder) {
                    JSONObject it = itemByWo.remove(wo);
                    if (it != null) {
                        it.set("row_flag", 1);
                        front.add(it);
                    }
                }
                master.addAll(front);
                master.addAll(itemByWo.values());
            }

            result.set("success", true);
            result.set("master", master);
            result.set("total", master.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 根据「来源单号(sfaa022) + 来源序号(sfaa023) + 品号(sfaa010)」查询对应的工单信息
     * 用于前端按「订单 + 序号 + 品号」关联对应的工单
     * 前端 POST /queryWorkOrderBySource
     * 请求体 JSON 示例：
     * {
     *     "token": "xxx",
     *     "sfaaent": "60",          // 可选，默认 60
     *     "sfaasite": "NBYL",       // 可选，默认 NBYL
     *     "sfaa022": "来源单号",     // 必填
     *     "sfaa023": "来源序号",     // 必填
     *     "sfaa010": "品号",         // 必填
     *     "sfaastus": "M,F,N,C"     // 可选，工单状态逗号分隔；不传则不限制状态
     * }
     * 返回字段（master 数组）：sfaadocno(工单号)、sfaa010(生产品号)、sfaa012(生产数量)、kpsl(可排数量)、
     *          sfaa050(入库数量)、sfaa068(成本中心)、sfaastus(工单状态码)、sfaa019(预计开工日期)、
     *          sfaa020(预计完工日期)、sfaa022(来源单号)、sfaa023(来源序号)
     * 注意：与 querySchedulableWorkOrders 不同，本接口以来源单号/来源序号为主过滤条件，
     *       且不过滤已排完的工单、不限制工单开立日期，目的是把「已与该订单行关联」的工单都返回供前端关联
     */
    @PostMapping("/queryWorkOrderBySource")
    public JSONObject queryWorkOrderBySource(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        JSONArray master = new JSONArray();
        try {
            String sfaaent = getString(request, "sfaaent");
            if (isBlank(sfaaent)) sfaaent = "60";
            String sfaasite = getString(request, "sfaasite");
            if (isBlank(sfaasite)) sfaasite = "NBYL";
            String sfaa022 = getString(request, "sfaa022");
            String sfaa023 = getString(request, "sfaa023");
            String sfaa010 = getString(request, "sfaa010");

            if (isBlank(sfaa022)) {
                result.set("success", false);
                result.set("message", "sfaa022(来源单号)不能为空");
                return result;
            }
            if (isBlank(sfaa023)) {
                result.set("success", false);
                result.set("message", "sfaa023(来源序号)不能为空");
                return result;
            }
            if (isBlank(sfaa010)) {
                result.set("success", false);
                result.set("message", "sfaa010(品号)不能为空");
                return result;
            }

            Map<String, Object> params = new HashMap<>();
            params.put("sfaaent", sfaaent);
            params.put("sfaasite", sfaasite);
            params.put("sfaa010", sfaa010);
            params.put("sfaa022", sfaa022);
            params.put("sfaa023", sfaa023);
            // 工单状态：可选，逗号分隔；空串/空白则不拼接
            putIfNotBlank(params, request, "sfaastus");

            List<Map<String, Object>> rows = sfaaMapper.listBySourceOrderItem(params);

            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    item.set("sfaadocno", getValueIgnoreCase(row, "sfaadocno"));
                    item.set("sfaa010", getValueIgnoreCase(row, "sfaa010"));
                    item.set("sfaa012", getValueIgnoreCase(row, "sfaa012"));
                    item.set("kpsl", getValueIgnoreCase(row, "kpsl"));
                    item.set("sfaa050", getValueIgnoreCase(row, "sfaa050"));
                    item.set("sfaa068", getValueIgnoreCase(row, "sfaa068"));
                    item.set("sfaastus", getValueIgnoreCase(row, "sfaastus"));
                    item.set("sfaa019", formatDate(getValueIgnoreCase(row, "sfaa019")));
                    item.set("sfaa020", formatDate(getValueIgnoreCase(row, "sfaa020")));
                    item.set("sfaa022", nvl(getValueIgnoreCase(row, "sfaa022")));
                    item.set("sfaa023", nvl(getValueIgnoreCase(row, "sfaa023")));
                    master.add(item);
                }
            }

            result.set("success", true);
            result.set("master", master);
            result.set("total", master.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    // ========== 2026-12-01 P0-2 批量展开性能优化：批量查询关联工单 & 候选工单 ==========

    /**
     * 批量关联工单（2026-12-01 P0-2）：按多组 (sfaa010, sfaa022, sfaa023) 一次批量查询 sfaa_t，
     * 返回按 key 分组的关联工单列表。替代前端逐 key N 次串行调用 /queryWorkOrderBySource。
     * 请求体 JSON：
     * {
     *     "sfaaent": "60",
     *     "sfaasite": "NBYL",
     *     "sfaastus": "M,F,N,C",    // 可选，逗号分隔
     *     "keys": [                  // 每组 3 字段，建议 ≤200
     *         { "sfaa010": "品号", "sfaa022": "来源单号", "sfaa023": "来源序号" },
     *         ...
     *     ]
     * }
     * 返回：success、data [{ sfaa010, sfaa022, sfaa023, master: [...] }]
     */
    @PostMapping("/batchQueryWorkOrderBySource")
    public JSONObject batchQueryWorkOrderBySource(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String sfaaent = getString(request, "sfaaent");
            if (isBlank(sfaaent)) sfaaent = "60";
            String sfaasite = getString(request, "sfaasite");
            if (isBlank(sfaasite)) sfaasite = "NBYL";
            String sfaastus = getString(request, "sfaastus");

            // 解析 keys
            Object rawKeys = request.get("keys");
            List<Map<String, Object>> keys = new ArrayList<>();
            if (rawKeys instanceof List) {
                for (Object o : (List<?>) rawKeys) {
                    if (o instanceof Map) keys.add((Map<String, Object>) o);
                }
            }
            if (keys.isEmpty()) {
                result.set("success", true);
                result.set("data", new JSONArray());
                return result;
            }

            // 展开为 k0item/k0doc/k0seq... 占位符
            Map<String, Object> params = new HashMap<>();
            params.put("ent", sfaaent);
            params.put("site", sfaasite);
            if (!isBlank(sfaastus)) params.put("sfaastus", sfaastus);
            params.put("keyCount", keys.size());
            for (int i = 0; i < keys.size(); i++) {
                Map<String, Object> k = keys.get(i);
                params.put("k" + i + "item", stringValueIgnoreCase(k, "sfaa010"));
                params.put("k" + i + "doc", stringValueIgnoreCase(k, "sfaa022"));
                params.put("k" + i + "seq", stringValueIgnoreCase(k, "sfaa023"));
            }

            List<Map<String, Object>> rows = sfaaMapper.listBySourceOrderItemBatch(params);

            // 按 (sfaa010, sfaa022, sfaa023) 分组
            Map<String, List<Map<String, Object>>> bucket = new LinkedHashMap<>();
            // 先为每组 key 建一个空 bucket（即使没匹配到也要返回空数组，保持 key 结构一致）
            for (Map<String, Object> k : keys) {
                String bucketKey = stringValueIgnoreCase(k, "sfaa010") + "||"
                        + stringValueIgnoreCase(k, "sfaa022") + "||"
                        + stringValueIgnoreCase(k, "sfaa023");
                bucket.put(bucketKey, new ArrayList<>());
            }
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    String bk = stringValueIgnoreCase(row, "sfaa010") + "||"
                            + stringValueIgnoreCase(row, "sfaa022") + "||"
                            + stringValueIgnoreCase(row, "sfaa023");
                    bucket.computeIfAbsent(bk, k -> new ArrayList<>()).add(row);
                }
            }

            // 组装返回：保持 keys 原始顺序
            JSONArray out = new JSONArray();
            for (Map<String, Object> k : keys) {
                String sfaa010 = stringValueIgnoreCase(k, "sfaa010");
                String sfaa022 = stringValueIgnoreCase(k, "sfaa022");
                String sfaa023 = stringValueIgnoreCase(k, "sfaa023");
                String bucketKey = sfaa010 + "||" + sfaa022 + "||" + sfaa023;
                JSONArray masterArr = new JSONArray();
                List<Map<String, Object>> masterRows = bucket.getOrDefault(bucketKey, new ArrayList<>());
                for (Map<String, Object> row : masterRows) {
                    JSONObject item = new JSONObject();
                    item.set("sfaadocno", getValueIgnoreCase(row, "sfaadocno"));
                    item.set("sfaa010", getValueIgnoreCase(row, "sfaa010"));
                    item.set("sfaa012", getValueIgnoreCase(row, "sfaa012"));
                    item.set("kpsl", getValueIgnoreCase(row, "kpsl"));
                    item.set("sfaa050", getValueIgnoreCase(row, "sfaa050"));
                    item.set("sfaa068", getValueIgnoreCase(row, "sfaa068"));
                    item.set("sfaastus", getValueIgnoreCase(row, "sfaastus"));
                    item.set("sfaa019", formatDate(getValueIgnoreCase(row, "sfaa019")));
                    item.set("sfaa020", formatDate(getValueIgnoreCase(row, "sfaa020")));
                    item.set("sfaa022", nvl(getValueIgnoreCase(row, "sfaa022")));
                    item.set("sfaa023", nvl(getValueIgnoreCase(row, "sfaa023")));
                    masterArr.add(item);
                }
                JSONObject group = new JSONObject();
                group.set("sfaa010", sfaa010);
                group.set("sfaa022", sfaa022);
                group.set("sfaa023", sfaa023);
                group.set("master", masterArr);
                out.add(group);
            }

            result.set("success", true);
            result.set("data", out);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 批量候选工单（2026-12-01 P0-2）：按品号列表一次批量查询 sfaa_t 候选工单 + 计划档库存兜底，
     * 返回按品号分组的候选工单列表。替代前端逐品号 N 次串行调用 /querySchedulableWorkOrders。
     * 请求体 JSON：
     * {
     *     "sfaaent": "60",
     *     "sfaasite": "NBYL",
     *     "sfaastus": "F,N",       // 可选
     *     "items": ["品号A", "品号B", ...]   // 去重后的品号列表，建议 ≤200
     * }
     * 返回：success、data [{ sfaa010, master: [...] }]   —— 按品号分组
     */
    @PostMapping("/batchQuerySchedulableWorkOrders")
    public JSONObject batchQuerySchedulableWorkOrders(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String sfaaent = getString(request, "sfaaent");
            if (isBlank(sfaaent)) sfaaent = "60";
            String sfaasite = getString(request, "sfaasite");
            if (isBlank(sfaasite)) sfaasite = "NBYL";
            String sfaastus = getString(request, "sfaastus");

            // 解析 items
            Set<String> itemSet = new LinkedHashSet<>();
            Object rawItems = request.get("items");
            if (rawItems instanceof List) {
                for (Object o : (List<?>) rawItems) {
                    if (o != null) {
                        String s = String.valueOf(o).trim();
                        if (!s.isEmpty()) itemSet.add(s);
                    }
                }
            }
            List<String> items = new ArrayList<>(itemSet);
            if (items.isEmpty()) {
                result.set("success", true);
                result.set("data", new JSONArray());
                return result;
            }

            // 主查询：一次 SQL 拉回所有品号的候选工单
            Map<String, Object> params = new HashMap<>();
            params.put("ent", sfaaent);
            params.put("site", sfaasite);
            if (!isBlank(sfaastus)) params.put("sfaastus", sfaastus);
            params.put("keyCount", items.size());
            for (int i = 0; i < items.size(); i++) {
                params.put("k" + i + "item", items.get(i));
            }

            List<Map<String, Object>> rows = sfaaMapper.listSchedulableByItemBatch(params);

            // 2026-12-03 批量接口补「来源单号=订单号 && 来源序号=订单序号」的计划档库存行(psph026)。
            // 单笔接口已有该库存，但批量接口原只查 sfaa_t，导致批处理第3步拿不到来源库存；这里按品号+订单键补查。
            List<Map<String, Object>> sourceStockRows = new ArrayList<>();
            Object rawStockKeys = request.get("stockKeys");
            if (rawStockKeys instanceof List) {
                Set<String> seenKey = new HashSet<>();
                Set<String> seenStock = new HashSet<>();
                for (Object o : (List<?>) rawStockKeys) {
                    if (!(o instanceof Map)) continue;
                    Map<String, Object> k = (Map<String, Object>) o;
                    String item = getString(k, "itemNo");
                    if (isBlank(item)) item = getString(k, "sfaa010");
                    String orderNo = getString(k, "orderNo");
                    if (isBlank(orderNo)) orderNo = getString(k, "sfaa022");
                    String seq = getString(k, "seq");
                    if (isBlank(seq)) seq = getString(k, "sfaa023");
                    if (isBlank(item) || isBlank(orderNo) || sourceStockRows.size() >= 500) continue;
                    String pk = item + "||" + orderNo + "||" + seq;
                    if (!seenKey.add(pk)) continue;
                    Map<String, Object> pNo = new HashMap<>();
                    pNo.put("ent", sfaaent);
                    pNo.put("site", sfaasite);
                    String planNo = sfaaMapper.latestPlanNo(pNo);
                    if (isBlank(planNo)) continue;
                    Map<String, Object> pStock = new HashMap<>();
                    pStock.put("ent", sfaaent);
                    pStock.put("site", sfaasite);
                    pStock.put("sfaa010", item);
                    pStock.put("planNo", planNo);
                    pStock.put("sfaa022", orderNo);
                    pStock.put("sfaa023", seq);
                    for (Map<String, Object> r : sfaaMapper.planWorkOrderNos(pStock)) {
                        if (!"库存".equals(stringValueIgnoreCase(r, "工单号").trim())) continue;
                        String qty = nvl(getValueIgnoreCase(r, "可供给数量"));
                        if (!seenStock.add(pk + "||" + qty)) continue;
                        Map<String, Object> inv = new LinkedHashMap<>();
                        inv.put("sfaa010", item);
                        inv.put("sfaadocno", "库存");
                        inv.put("sfaa012", "");
                        inv.put("kpsl", qty);
                        inv.put("sfaa050", "");
                        inv.put("sfaa068", "");
                        inv.put("sfaastus", "");
                        inv.put("sfaa019", "");
                        inv.put("sfaa020", "");
                        inv.put("sfaa022", orderNo);
                        inv.put("sfaa023", seq);
                        inv.put("row_flag", 1);
                        sourceStockRows.add(inv);
                    }
                }
            }

            // 按品号分组
            Map<String, List<Map<String, Object>>> byItem = new LinkedHashMap<>();
            for (String it : items) byItem.put(it, new ArrayList<>());
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    String it = stringValueIgnoreCase(row, "sfaa010");
                    if (!isBlank(it)) byItem.computeIfAbsent(it, k -> new ArrayList<>()).add(row);
                }
            }
            // 来源匹配库存放在候选最前，后续按 row_flag + 来源一致性排序
            for (Map<String, Object> inv : sourceStockRows) {
                String it = stringValueIgnoreCase(inv, "sfaa010");
                if (!isBlank(it)) byItem.computeIfAbsent(it, k -> new ArrayList<>()).add(0, inv);
            }

            // 组装返回
            JSONArray out = new JSONArray();
            for (String it : items) {
                JSONArray masterArr = new JSONArray();
                List<Map<String, Object>> list = byItem.getOrDefault(it, new ArrayList<>());
                for (Map<String, Object> row : list) {
                    JSONObject item = new JSONObject();
                    item.set("sfaadocno", getValueIgnoreCase(row, "sfaadocno"));
                    item.set("sfaa010", getValueIgnoreCase(row, "sfaa010"));
                    item.set("sfaa012", getValueIgnoreCase(row, "sfaa012"));
                    item.set("kpsl", getValueIgnoreCase(row, "kpsl"));
                    item.set("sfaa050", getValueIgnoreCase(row, "sfaa050"));
                    item.set("sfaa068", getValueIgnoreCase(row, "sfaa068"));
                    item.set("sfaastus", getValueIgnoreCase(row, "sfaastus"));
                    item.set("sfaa019", formatDate(getValueIgnoreCase(row, "sfaa019")));
                    item.set("sfaa020", formatDate(getValueIgnoreCase(row, "sfaa020")));
                    item.set("sfaa022", nvl(getValueIgnoreCase(row, "sfaa022")));
                    item.set("sfaa023", nvl(getValueIgnoreCase(row, "sfaa023")));
                    item.set("xmdd005", getValueIgnoreCase(row, "xmdd005"));
                    item.set("row_flag", nvl(getValueIgnoreCase(row, "row_flag")));
                    masterArr.add(item);
                }
                JSONObject group = new JSONObject();
                group.set("sfaa010", it);
                group.set("master", masterArr);
                out.add(group);
            }

            result.set("success", true);
            result.set("data", out);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 前端 POST /queryOrderScheduledQty
     * 请求体 JSON 示例：
     * {
     *     "token": "xxx",
     *     "sfahucent": "60",      // 可选，默认 60
     *     "sfahucsite": "NBYL",   // 可选，默认 NBYL
     *     "sfahuc004": "来源单号", // 来源单号，必填
     *     "sfahuc005": "来源序号", // 来源序号，必填
     *     "sfahuc002": "品号"       // 可选，有值才作为过滤条件
     * }
     * 返回：success、sfahuc004、sfahuc005、ypgds(已排工单数)；未排过则 ypgds=0
     */
    @PostMapping("/queryOrderScheduledQty")
    public JSONObject queryOrderScheduledQty(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String sfahucent = getString(request, "sfahucent");
            if (isBlank(sfahucent)) sfahucent = "60";
            String sfahucsite = getString(request, "sfahucsite");
            if (isBlank(sfahucsite)) sfahucsite = "NBYL";
            String sfahuc004 = getString(request, "sfahuc004");
            String sfahuc005 = getString(request, "sfahuc005");
            String sfahuc002 = getString(request, "sfahuc002");

            if (isBlank(sfahuc004) || isBlank(sfahuc005)) {
                result.set("success", false);
                result.set("message", "sfahuc004(来源单号)与 sfahuc005(来源序号)不能为空");
                return result;
            }

            Map<String, Object> params = new HashMap<>();
            params.put("sfahucent", sfahucent);
            params.put("sfahucsite", sfahucsite);
            params.put("sfahuc004", sfahuc004);
            params.put("sfahuc005", sfahuc005);
            if (!isBlank(sfahuc002)) {
                params.put("sfahuc002", sfahuc002);
            }

            List<Map<String, Object>> rows = sfaaMapper.queryOrderScheduledQty(params);
            long ypgds = 0L;
            if (rows != null && !rows.isEmpty()) {
                Object v = getValueIgnoreCase(rows.get(0), "ypgds");
                if (v != null && !String.valueOf(v).trim().isEmpty()) {
                    ypgds = Math.round(Double.parseDouble(String.valueOf(v)));
                }
            }

            result.set("success", true);
            result.set("sfahuc004", sfahuc004);
            result.set("sfahuc005", sfahuc005);
            result.set("ypgds", ypgds);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 批量查询「订单行各品号已排工单数量」（/queryOrderScheduledQty 的批量版）。
     * 前端右表回显时一次补齐所有行的「订单可排数量」，替代逐行 N 次请求。
     * 请求体：{ sfahucent, sfahucsite, pairs: [{ no: 订单号, seq: 订单序号 }] }
     * 返回：{ success, list: [{ sfahuc004, sfahuc005, sfahuc002, ypgds }], total }
     */
    @PostMapping("/batchQueryOrderScheduledQty")
    public JSONObject batchQueryOrderScheduledQty(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        JSONArray list = new JSONArray();
        try {
            String sfahucent = getString(request, "sfahucent");
            if (isBlank(sfahucent)) sfahucent = "60";
            String sfahucsite = getString(request, "sfahucsite");
            if (isBlank(sfahucsite)) sfahucsite = "NBYL";
            List<Map<String, Object>> pairs = new ArrayList<>();
            if (request.get("pairs") instanceof List) {
                for (Object o : (List<?>) request.get("pairs")) {
                    if (!(o instanceof Map)) continue;
                    Map<String, Object> m = (Map<String, Object>) o;
                    String no = String.valueOf(m.getOrDefault("no", "")).trim();
                    String seq = String.valueOf(m.getOrDefault("seq", "")).trim();
                    if (isBlank(no) || "null".equals(no)) continue;
                    Map<String, Object> pm = new HashMap<>();
                    pm.put("no", no);
                    pm.put("seq", "null".equals(seq) ? "" : seq);
                    pairs.add(pm);
                }
            }
            if (!pairs.isEmpty()) {
                Map<String, Object> params = new HashMap<>();
                params.put("sfahucent", sfahucent);
                params.put("sfahucsite", sfahucsite);
                for (int i = 0; i < pairs.size(); i += 200) {
                    params.put("pairs", pairs.subList(i, Math.min(i + 200, pairs.size())));
                    List<Map<String, Object>> rows = sfaaMapper.queryOrderScheduledQtyByItemPairs(params);
                    if (rows != null) {
                        for (Map<String, Object> row : rows) {
                            JSONObject item = new JSONObject();
                            item.set("sfahuc004", getValueIgnoreCase(row, "sfahuc004"));
                            item.set("sfahuc005", getValueIgnoreCase(row, "sfahuc005"));
                            item.set("sfahuc002", getValueIgnoreCase(row, "sfahuc002"));
                            item.set("ypgds", getValueIgnoreCase(row, "ypgds"));
                            list.add(item);
                        }
                    }
                }
            }
            result.set("success", true);
            result.set("list", list);
            result.set("total", list.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 批量查询订单未排量：订单未排量 = 订单需求量(orderqty) - 已排程数量合计(SUM sfakuc016)
     * 请求体 JSON 示例：
     * {
     *     "sfahucent": "60",         // 可选，默认 60
     *     "sfahucsite": "NBYL",      // 可选，默认 NBYL
     *     "items": [
     *         { "sfahuc004": "订单号", "sfahuc005": "订单序号", "sfahuc002": "品号", "orderqty": "订单需求量" }
     *     ]
     * }
     * 已排程数量合计条件：sfakuc004=订单号 AND sfakuc005=订单序号 AND sfakuc002=品号，并加账套(sfahucent)/营运据点(sfahucsite)
     * 分组：sfahucent, sfakucsite, sfahuc004, sfahuc005, sfakuc002
     * 返回：success、list[{ sfahuc004, sfahuc005, sfahuc002, ypgds, orderUnscheduledQty }]；未排过则 ypgds=0
     */
    @PostMapping("/queryOrderUnscheduledQty")
    @SuppressWarnings("unchecked")
    public JSONObject queryOrderUnscheduledQty(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String sfahucent = getString(request, "sfahucent");
            if (isBlank(sfahucent)) sfahucent = "60";
            String sfahucsite = getString(request, "sfahucsite");
            if (isBlank(sfahucsite)) sfahucsite = "NBYL";
            Object itemsObj = request.get("items");
            List<Map<String, Object>> items = (itemsObj instanceof List) ? (List<Map<String, Object>>) itemsObj : new ArrayList<>();

            JSONArray list = new JSONArray();
            for (Map<String, Object> item : items) {
                String sfahuc004 = item == null ? null : getString(item, "sfahuc004");
                String sfahuc005 = item == null ? null : getString(item, "sfahuc005");
                String sfahuc002 = item == null ? null : getString(item, "sfahuc002");
                String orderqtyStr = item == null ? null : getString(item, "orderqty");
                double orderqty = 0;
                try { if (!isBlank(orderqtyStr)) orderqty = Double.parseDouble(orderqtyStr.trim()); } catch (Exception ignored) {}

                Map<String, Object> params = new HashMap<>();
                params.put("sfahucent", sfahucent);
                params.put("sfahucsite", sfahucsite);
                params.put("sfahuc004", sfahuc004);
                params.put("sfahuc005", sfahuc005);
                params.put("sfahuc002", sfahuc002);

                double ypgds = 0;
                if (!isBlank(sfahuc004) && !isBlank(sfahuc005) && !isBlank(sfahuc002)) {
                    List<Map<String, Object>> rows = sfaaMapper.queryOrderUnscheduledQty(params);
                    if (rows != null && !rows.isEmpty()) {
                        Object v = getValueIgnoreCase(rows.get(0), "ypgds");
                        if (v != null && !String.valueOf(v).trim().isEmpty()) {
                            ypgds = Double.parseDouble(String.valueOf(v));
                        }
                    }
                }
                double remain = orderqty - ypgds;
                if (remain < 0) remain = 0;   // 超额排程时未排量按 0 记
                JSONObject one = new JSONObject();
                one.set("sfahuc004", sfahuc004);
                one.set("sfahuc005", sfahuc005);
                one.set("sfahuc002", sfahuc002);
                one.set("ypgds", Math.round(ypgds));
                one.set("orderUnscheduledQty", Math.round(remain));
                list.add(one);
            }
            result.set("success", true);
            result.set("list", list);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 批量查询请购单可排数量：请购单可排数量 = 请购单数量(pmdb006) - 已排程数量合计(SUM sfakuc016)
     * 汇总条件：sfakuc001=请购单号 AND sfakuc0012=请购序号 AND sfakuc002=品号，并加账套(sfakucent)/营运据点(sfakucsite)
     * 分组：sfakucent, sfakucsite, sfakuc001, sfakuc0012, sfakuc002
     * 请求体 JSON 示例：
     * {
     *     "sfakucent": "60",        // 可选，默认 60
     *     "sfakucsite": "NBYL",     // 可选，默认 NBYL
     *     "items": [
     *         { "sfakuc001": "请购单号", "sfakuc0012": "请购序号", "sfakuc002": "品号" }
     *     ]
     * }
     * 返回：success、list[{ sfakuc001, sfakuc0012, sfakuc002, reqSchedulableQty }]
     */
    @PostMapping("/queryRequisitionSchedulableQty")
    @SuppressWarnings("unchecked")
    public JSONObject queryRequisitionSchedulableQty(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String sfakucent = getString(request, "sfakucent");
            if (isBlank(sfakucent)) sfakucent = "60";
            String sfakucsite = getString(request, "sfakucsite");
            if (isBlank(sfakucsite)) sfakucsite = "NBYL";
            Object itemsObj = request.get("items");
            List<Map<String, Object>> items = (itemsObj instanceof List) ? (List<Map<String, Object>>) itemsObj : new ArrayList<>();

            // 【性能】原实现逐条 for 循环查库：自动计算「未关联请购单」时前端一次传上万条，
            // 这里就会执行上万次 SQL，是计算卡住的主因。改为按品号分批，一次 SQL 查出所有候选。
            java.util.Set<String> wanted = new java.util.HashSet<>();
            java.util.List<String> itemNos = new java.util.ArrayList<>();
            java.util.Set<String> seenItem = new java.util.HashSet<>();
            for (Map<String, Object> item : items) {
                if (item == null) continue;
                String c1 = getString(item, "sfakuc001");
                String c2 = getString(item, "sfakuc0012");
                String c3 = getString(item, "sfakuc002");
                wanted.add(c1 + "||" + c2 + "||" + c3);
                if (!isBlank(c3) && seenItem.add(c3.trim())) itemNos.add(c3.trim());
            }
            Map<String, String> qtyMap = new HashMap<>();
            final int BATCH = 500;
            for (int i = 0; i < itemNos.size(); i += BATCH) {
                Map<String, Object> params = new HashMap<>();
                params.put("sfakucent", sfakucent);
                params.put("sfakucsite", sfakucsite);
                params.put("itemList", itemNos.subList(i, Math.min(i + BATCH, itemNos.size())));
                List<Map<String, Object>> rows = dsdataMapper.queryRequisitionSchedulableQtyBatch(params);
                if (rows == null) continue;
                for (Map<String, Object> row : rows) {
                    String key = getString(row, "sfakuc001") + "||" + getString(row, "sfakuc0012") + "||" + getString(row, "sfakuc002");
                    if (!wanted.contains(key)) continue;
                    Object v = getValueIgnoreCase(row, "reqSchedulableQty");
                    qtyMap.put(key, (v == null || String.valueOf(v).trim().isEmpty())
                            ? "" : String.valueOf(Math.round(Double.parseDouble(String.valueOf(v)))));
                }
            }
            JSONArray list = new JSONArray();
            for (Map<String, Object> item : items) {
                String c1 = item == null ? null : getString(item, "sfakuc001");
                String c2 = item == null ? null : getString(item, "sfakuc0012");
                String c3 = item == null ? null : getString(item, "sfakuc002");
                JSONObject one = new JSONObject();
                one.set("sfakuc001", c1);
                one.set("sfakuc0012", c2);
                one.set("sfakuc002", c3);
                one.set("reqSchedulableQty", qtyMap.getOrDefault(c1 + "||" + c2 + "||" + c3, ""));
                list.add(one);
            }
            result.set("success", true);
            result.set("list", list);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 查询物料品名/规格：品号精确 + 品名/规格 模糊匹配
     * 前端 POST /searchItemDesc
     * 请求体 JSON 示例：
     * {
     *     "token": "xxx",
     *     "imaalent": "60",          // 可选，默认 60
     *     "imaal002": "zh_CN",       // 可选，默认 zh_CN
     *     "imaal001": "品号",         // 可选，精确匹配
     *     "imaal003": "品名关键字",   // 可选，like 模糊
     *     "imaal004": "规格关键字"    // 可选，like 模糊
     * }
     * 三个查询条件(imaal001/imaal003/imaal004)都为空时报错，避免全表扫描；最多返回 20 条
     * 返回：list[{imaal001, imaal003, imaal004}]、total
     */
    @PostMapping("/searchItemDesc")
    public JSONObject searchItemDesc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String imaalent = getString(request, "imaalent");
            if (isBlank(imaalent)) imaalent = "60";
            String imaal002 = getString(request, "imaal002");
            if (isBlank(imaal002)) imaal002 = "zh_CN";
            String imaal001 = getString(request, "imaal001");
            String imaal003 = getString(request, "imaal003");
            String imaal004 = getString(request, "imaal004");

            // 至少提供一个查询条件，避免全表扫描
            if (isBlank(imaal001) && isBlank(imaal003) && isBlank(imaal004)) {
                result.set("success", false);
                result.set("message", "请至少提供一项查询条件：imaal001(品号)/imaal003(品名)/imaal004(规格)");
                return result;
            }

            Map<String, Object> params = new HashMap<>();
            params.put("imaalent", imaalent);
            params.put("imaal002", imaal002);
            if (!isBlank(imaal001)) params.put("imaal001", imaal001);
            if (!isBlank(imaal003)) params.put("imaal003", imaal003);
            if (!isBlank(imaal004)) params.put("imaal004", imaal004);

            List<Map<String, Object>> rows = dsdataMapper.searchItemDesc(params);
            JSONArray list = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    item.set("imaal001", getValueIgnoreCase(row, "imaal001"));
                    item.set("imaal003", getValueIgnoreCase(row, "imaal003"));
                    item.set("imaal004", getValueIgnoreCase(row, "imaal004"));
                    list.add(item);
                }
            }

            result.set("success", true);
            result.set("list", list);
            result.set("total", list.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 批量按品号查品名/规格（/searchItemDesc 的批量版）。
     * 前端右表回显时一次补齐所有行的品名，替代逐行 N 次请求。
     * 请求体：{ imaalent, imaal002, items: ["品号1", ...] }
     * 返回：{ success, list: [{imaal001, imaal003, imaal004}], total }
     */
    @PostMapping("/batchSearchItemDesc")
    public JSONObject batchSearchItemDesc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        JSONArray list = new JSONArray();
        try {
            String imaalent = getString(request, "imaalent");
            if (isBlank(imaalent)) imaalent = "60";
            String imaal002 = getString(request, "imaal002");
            if (isBlank(imaal002)) imaal002 = "zh_CN";
            List<String> items = new ArrayList<>();
            if (request.get("items") instanceof List) {
                for (Object o : (List<?>) request.get("items")) {
                    String v = o == null ? "" : String.valueOf(o).trim();
                    if (!v.isEmpty() && !"null".equals(v)) items.add(v);
                }
            }
            if (!items.isEmpty()) {
                Map<String, Object> params = new HashMap<>();
                params.put("ent", imaalent);
                params.put("lang", imaal002);
                for (int i = 0; i < items.size(); i += 200) {
                    params.put("items", items.subList(i, Math.min(i + 200, items.size())));
                    List<Map<String, Object>> rows = dsdataMapper.queryItemDescBatch(params);
                    if (rows != null) {
                        for (Map<String, Object> row : rows) {
                            JSONObject item = new JSONObject();
                            item.set("imaal001", getValueIgnoreCase(row, "imaal001"));
                            item.set("imaal003", getValueIgnoreCase(row, "imaal003"));
                            item.set("imaal004", getValueIgnoreCase(row, "imaal004"));
                            list.add(item);
                        }
                    }
                }
            }
            result.set("success", true);
            result.set("list", list);
            result.set("total", list.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 查询物料主档 imaf_t 的补货策略(imaf013)：1=采购件 / 2=自制件 / 3=委外件
     * 前端 POST /queryItemIm
     * 请求体 JSON 示例：
     * {
     *     "token": "xxx",
     *     "ent": "60",            // 账套，默认 60
     *     "site": "NBYL",         // 据点，默认 NBYL
     *     "item": "40106166"      // 品号，即 imaf001（必填）
     * }
     * 返回：{ success, imaf013 }；品号不存在时 imaf013 为空串
     */
    @PostMapping("/queryItemIm")
    public JSONObject queryItemIm(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            String item = getString(request, "item");
            if (isBlank(item)) {
                result.set("success", false);
                result.set("message", "缺少必填参数 item(品号)");
                return result;
            }
            Map<String, Object> row = dsdataMapper.queryItemIm(ent, site, item);
            result.set("success", true);
            result.set("imaf013", row == null ? "" : stringValueIgnoreCase(row, "imaf013"));
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 批量补齐右表联动列：一次返回品名(imaal003)/规格(imaal004)/补货策略(imaf013)。
     * 自动计算补齐 1000+ 行时，原按单品号逐个调 /searchItemDesc + /queryItemIm 各上千次，
     * 这里按品号 IN 一次查回，再按 品号 合并返回。
     * 入参：{ ent, site, lang, items:[品号...] }；返回 { success, list:[{itemno,name,spec,imaf013}] }
     */
    @PostMapping("/batchQueryItemInfo")
    public JSONObject batchQueryItemInfo(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            String lang = getString(request, "lang");
            if (isBlank(lang)) lang = "zh_CN";
            Object raw = request.get("items");
            List<String> items = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            if (raw instanceof List) {
                for (Object o : (List<?>) raw) {
                    String s = o == null ? "" : String.valueOf(o).trim();
                    if (!s.isEmpty() && seen.add(s)) items.add(s);
                }
            }
            Map<String, JSONObject> info = new java.util.LinkedHashMap<>();
            final int BATCH = 500;
            for (int i = 0; i < items.size(); i += BATCH) {
                Map<String, Object> params = new HashMap<>();
                params.put("ent", ent);
                params.put("site", site);
                params.put("lang", lang);
                params.put("items", items.subList(i, Math.min(i + BATCH, items.size())));
                List<Map<String, Object>> descRows = dsdataMapper.queryItemDescBatch(params);
                if (descRows != null) {
                    for (Map<String, Object> row : descRows) {
                        String no = getString(row, "imaal001");
                        if (isBlank(no)) continue;
                        JSONObject one = info.computeIfAbsent(no.trim(), k -> new JSONObject());
                        one.set("itemno", no.trim());
                        one.set("name", getValueIgnoreCase(row, "imaal003"));
                        one.set("spec", getValueIgnoreCase(row, "imaal004"));
                    }
                }
                List<Map<String, Object>> imRows = dsdataMapper.queryItemImBatch(params);
                if (imRows != null) {
                    for (Map<String, Object> row : imRows) {
                        String no = getString(row, "imaf001");
                        if (isBlank(no)) continue;
                        JSONObject one = info.computeIfAbsent(no.trim(), k -> new JSONObject());
                        one.set("itemno", no.trim());
                        one.set("imaf013", getValueIgnoreCase(row, "imaf013"));
                    }
                }
            }
            JSONArray list = new JSONArray();
            list.addAll(info.values());
            result.set("success", true);
            result.set("list", list);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /** 增量计算：查询各工单的 sfahuc024 计算时间 / sfahucmoddt 修改时间 / sfaa019 开工日期 / 订单项次 */
    @PostMapping("/queryCalcScope")
    public JSONObject queryCalcScope(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            List<Map<String, Object>> rows = sfahucMapper.queryCalcScope(ent, site);
            JSONArray list = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject one = new JSONObject();
                    for (String k : new String[]{"wo", "calcDate", "modDate", "workDate", "orderNo", "orderSeq"}) {
                        Object v = getValueIgnoreCase(row, k);
                        one.set(k, v == null ? "" : String.valueOf(v).trim());
                    }
                    list.add(one);
                }
            }
            result.set("success", true);
            result.set("list", list);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
        }
        return result;
    }

    /** 增量计算：按订单号+订单序号整组删除旧的 sfakuc_t 展开记录（避免按工单号删除误伤共享行） */
    @PostMapping("/deleteSfakucByGroups")
    @SuppressWarnings("unchecked")
    public JSONObject deleteSfakucByGroups(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            Object raw = request.get("groups");
            List<Map<String, Object>> groups = (raw instanceof List) ? (List<Map<String, Object>>) raw : new ArrayList<>();
            int deleted = 0;
            final int BATCH = 100;
            for (int i = 0; i < groups.size(); i += BATCH) {
                deleted += sfahucMapper.deleteSfakucByOrderGroups(ent, site, groups.subList(i, Math.min(i + BATCH, groups.size())));
            }
            result.set("success", true);
            result.set("deleted", deleted);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
        }
        return result;
    }

    /**
     * 清理：按工单号精确删除物料计划档 sfakuc_t 行。
     * 用于每次自动计算前清理「已结案 / 已入完库(余量<=0)」工单的残留行；
     * 按工单号(sfakuc010)删而非按订单项次整组删，避免误删同组其他未完成工单。
     * 前端 POST /deleteSfakucByWorkOrders，入参 { ent, site, workOrders }，返回 { success, deleted }。
     */
    @PostMapping("/deleteSfakucByWorkOrders")
    public JSONObject deleteSfakucByWorkOrders(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            Object raw = request.get("workOrders");
            List<String> workOrders = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            if (raw instanceof List) {
                for (Object o : (List<?>) raw) {
                    String s = o == null ? "" : String.valueOf(o).trim();
                    if (!s.isEmpty() && seen.add(s)) workOrders.add(s);
                }
            }
            int deleted = 0;
            final int BATCH = 200;
            for (int i = 0; i < workOrders.size(); i += BATCH) {
                deleted += sfahucMapper.deleteSfakucByWorkOrders(ent, site, workOrders.subList(i, Math.min(i + BATCH, workOrders.size())));
            }
            result.set("success", true);
            result.set("deleted", deleted);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
        }
        return result;
    }

    /**
     * 库存行（工单号='库存' / '可供应库存'）齐套结果回写 sfahuc_t：
     * 入参 { ent, site, rows:[{ orderNo, orderSeq, itemNo, kitQty, kitFlag }] }
     * 按 订单号+订单序号+品号+工单号 IN 两类 定位，写 sfahuc018/019/020/021/024。
     * 两类都没有真实工单号，不能走 saveWorkOrderKits（那是按工单号回写 sfahuc017）。
     */
    @PostMapping("/updateStockRowKits")
    @Transactional("secondTransactionManager")
    public JSONObject updateStockRowKits(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            List<Map<String, Object>> src = (List<Map<String, Object>>) request.get("rows");
            List<Map<String, Object>> rows = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            if (src != null) {
                for (Map<String, Object> s : src) {
                    String o = getString(s, "orderNo"), q = getString(s, "orderSeq"), i = getString(s, "itemNo");
                    if (isBlank(o) || isBlank(q) || isBlank(i)) continue;
                    String k = o.trim() + "||" + q.trim() + "||" + i.trim();
                    if (!seen.add(k)) continue;
                    Map<String, Object> row = new HashMap<>();
                    row.put("orderNo", o.trim()); row.put("orderSeq", q.trim()); row.put("itemNo", i.trim());
                    row.put("kitQty", getString(s, "kitQty")); row.put("kitFlag", getString(s, "kitFlag"));
                    rows.add(row);
                }
            }
            // 逐行单条 UPDATE：Mapper 曾把多条 `UPDATE ...;` 拼成一条 SQL，Oracle 报 ORA-00933；
            // 库存行数量很少，逐行往返开销可忽略。
            int updated = 0;
            for (Map<String, Object> row : rows) {
                String o = row.get("orderNo").toString(), q = row.get("orderSeq").toString(), it = row.get("itemNo").toString();
                String kq = row.get("kitQty") == null ? "" : String.valueOf(row.get("kitQty"));
                String kf = row.get("kitFlag") == null ? "" : String.valueOf(row.get("kitFlag"));
                updated += sfahucMapper.updateStockRowKits(ent, site, o, q, it, kq, kf);
                // 同时补写物料计划档 sfakuc_t.sfakuc019：库存行不走 calculateKitFlags（按工单号回写），
                // 保存物料行时也不写该列，不补就会一直是 NULL（2026-11-23 实测问题）。
                sfahucMapper.updateStockSfakucKitFlag(ent, site, o, q, it, kf);
            }
            result.set("success", true);
            result.set("updated", updated);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /** 增量计算：回写本批工单的 sfahuc024（最后一次展开工单计算日期） */
    @PostMapping("/updateSfahucCalcDate")
    public JSONObject updateSfahucCalcDate(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            Object raw = request.get("workOrders");
            List<String> workOrders = new ArrayList<>();
            if (raw instanceof List) {
                java.util.Set<String> seen = new java.util.HashSet<>();
                for (Object o : (List<?>) raw) {
                    String s = o == null ? "" : String.valueOf(o).trim();
                    if (!s.isEmpty() && seen.add(s)) workOrders.add(s);
                }
            }
            int updated = 0;
            final int BATCH = 200;
            for (int i = 0; i < workOrders.size(); i += BATCH) {
                updated += sfahucMapper.updateSfahucCalcDate(ent, site, workOrders.subList(i, Math.min(i + BATCH, workOrders.size())));
            }
            result.set("success", true);
            result.set("updated", updated);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
        }
        return result;
    }

    /**
     * 按用户账号查询权限（gzypuc_t）
     * 前端 POST /queryUserPermission
     * 请求体 JSON 示例：
     * {
     *     "token": "e6338a4acxw502kmf5dwr316ss8u0ymb",
     *     "gzypucent": "60",        // 可选，默认 60
     *     "gzypucld": "NBYL",       // 可选，默认 NBYL
     *     "gzypuc001": "用户账号"    // 必填
     * }
     * 返回：{ success, list: [{ gzypuc002(功能菜单编号), gzypuc003(权限), gzypuc004(功能), gzypuc005(权限部门) }], total }
     */
    @PostMapping("/queryUserPermission")
    public JSONObject queryUserPermission(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String gzypucent = getString(request, "gzypucent");
            if (isBlank(gzypucent)) gzypucent = "60";
            String gzypucld = getString(request, "gzypucld");
            if (isBlank(gzypucld)) gzypucld = "NBYL";
            String gzypuc001 = getString(request, "gzypuc001");

            if (isBlank(gzypuc001)) {
                result.set("success", false);
                result.set("message", "gzypuc001(用户账号)不能为空");
                return result;
            }

            Map<String, Object> params = new HashMap<>();
            params.put("gzypucent", gzypucent);
            params.put("gzypucld", gzypucld);
            params.put("gzypuc001", gzypuc001);

            List<Map<String, Object>> rows = dsdataMapper.queryUserPermission(params);
            JSONArray list = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    // null 转为空串，确保 gzypuc005 等字段即使库中为 NULL 也始终出现在返回 JSON 中
                    item.set("gzypuc002", nvl(getValueIgnoreCase(row, "gzypuc002")));
                    item.set("gzypuc003", nvl(getValueIgnoreCase(row, "gzypuc003")));
                    item.set("gzypuc004", nvl(getValueIgnoreCase(row, "gzypuc004")));
                    item.set("gzypuc005", nvl(getValueIgnoreCase(row, "gzypuc005")));
                    list.add(item);
                }
            }

            result.set("success", true);
            result.set("list", list);
            result.set("total", list.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 权限设置 - 人员清单（ooag_t）
     * 前端 POST /queryPermissionStaff
     * 请求体：{ token, ent(默认60), keyword(账号/姓名模糊，可空) }
     * 返回：{ success, list: [{account, userName, deptNo, deptName, status}], total }
     */
    @PostMapping("/queryPermissionStaff")
    public JSONObject queryPermissionStaff(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            Map<String, Object> p = new HashMap<>();
            p.put("ent", ent);
            p.put("keyword", getString(request, "keyword"));

            List<Map<String, Object>> rows = dsdataMapper.queryPermissionStaff(p);
            JSONArray list = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    item.set("account", nvl(getValueIgnoreCase(row, "account")));
                    item.set("userName", nvl(getValueIgnoreCase(row, "userName")));
                    item.set("deptNo", nvl(getValueIgnoreCase(row, "deptNo")));
                    item.set("deptName", nvl(getValueIgnoreCase(row, "deptName")));
                    item.set("status", nvl(getValueIgnoreCase(row, "status")));
                    list.add(item);
                }
            }
            result.set("success", true);
            result.set("list", list);
            result.set("total", list.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 权限设置 - 查询账号的菜单授权明细（管理用，返回完整业务键）
     * 前端 POST /queryUserPermissionManage
     * 请求体：{ token, gzypucent(默认60), gzypucld(默认NBYL), gzypuc001(账号，可空=查全部) }
     */
    @PostMapping("/queryUserPermissionManage")
    public JSONObject queryUserPermissionManage(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "gzypucent");
            if (isBlank(ent)) ent = "60";
            String ld = getString(request, "gzypucld");
            if (isBlank(ld)) ld = "NBYL";

            Map<String, Object> p = new HashMap<>();
            p.put("gzypucent", ent);
            p.put("gzypucld", ld);
            p.put("gzypuc001", getString(request, "gzypuc001"));

            List<Map<String, Object>> rows = dsdataMapper.queryGzypuc(p);
            JSONArray list = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    item.set("gzypucld", nvl(getValueIgnoreCase(row, "gzypucld")));
                    item.set("gzypuc001", nvl(getValueIgnoreCase(row, "gzypuc001")));
                    item.set("gzypucent", nvl(getValueIgnoreCase(row, "gzypucent")));
                    item.set("gzypuc002", nvl(getValueIgnoreCase(row, "gzypuc002")));
                    item.set("gzypuc003", nvl(getValueIgnoreCase(row, "gzypuc003")));
                    item.set("gzypuc004", nvl(getValueIgnoreCase(row, "gzypuc004")));
                    item.set("gzypuc005", nvl(getValueIgnoreCase(row, "gzypuc005")));
                    list.add(item);
                }
            }
            result.set("success", true);
            result.set("list", list);
            result.set("total", list.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /** gzypuc_t 业务唯一键，用于前端提交行与库中已有行的差异比对 */
    private String gzypucRowKey(Map<String, Object> row) {
        return nvl(getValueIgnoreCase(row, "gzypucld")) + "|" + nvl(getValueIgnoreCase(row, "gzypuc001"))
                + "|" + nvl(getValueIgnoreCase(row, "gzypucent")) + "|" + nvl(getValueIgnoreCase(row, "gzypuc002"))
                + "|" + nvl(getValueIgnoreCase(row, "gzypuc003"));
    }

    /**
     * 权限设置 - 保存账号菜单授权（差异同步：新增 / 更新 004,005 / 删除勾选外旧行）
     * 前端 POST /saveUserPermission
     * 请求体：{ token, gzypucent, gzypucld, gzypuc001,
     *           list:[{gzypuc002, gzypuc003, gzypuc004, gzypuc005}] }
     * 返回：{ success, insertCount, updateCount, deleteCount, message }
     */
    @PostMapping("/saveUserPermission")
    @Transactional("secondTransactionManager")
    public JSONObject saveUserPermission(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        int insertCount = 0, updateCount = 0, deleteCount = 0;
        try {
            String ent = getString(request, "gzypucent");
            if (isBlank(ent)) ent = "60";
            String ld = getString(request, "gzypucld");
            if (isBlank(ld)) ld = "NBYL";
            String account = getString(request, "gzypuc001");
            if (isBlank(account)) {
                result.set("success", false);
                result.set("message", "gzypuc001(用户账号)不能为空");
                return result;
            }
            account = account.trim();
            Object listObj = request.get("list");
            if (!(listObj instanceof List)) {
                result.set("success", false);
                result.set("message", "list 必须为数组");
                return result;
            }

            Map<String, Object> base = new HashMap<>();
            base.put("gzypucent", ent);
            base.put("gzypucld", ld);
            base.put("gzypuc001", account);
            List<Map<String, Object>> dbRows = dsdataMapper.queryGzypuc(base);
            Map<String, Map<String, Object>> dbByKey = new LinkedHashMap<>();
            if (dbRows != null) {
                for (Map<String, Object> row : dbRows) dbByKey.put(gzypucRowKey(row), row);
            }

            Set<String> keep = new HashSet<>();
            List<String> errors = new ArrayList<>();
            List<?> incoming = (List<?>) listObj;
            for (Object obj : incoming) {
                if (!(obj instanceof Map)) continue;
                Map<String, Object> src = (Map<String, Object>) obj;
                String menu = nvl(getValueIgnoreCase(src, "gzypuc002")).trim();
                String func = nvl(getValueIgnoreCase(src, "gzypuc003")).trim();
                String flag = nvl(getValueIgnoreCase(src, "gzypuc004")).trim();
                String dept = nvl(getValueIgnoreCase(src, "gzypuc005")).trim();
                if (menu.isEmpty()) {
                    errors.add("存在未选择菜单的授权行，已跳过");
                    continue;
                }
                if (func.isEmpty()) func = "all";
                if (menu.length() > 40 || func.length() > 40 || flag.length() > 1 || dept.length() > 40) {
                    errors.add("菜单编号/权限值/功能标记/权限部门超出字段长度：" + menu);
                    continue;
                }

                Map<String, Object> row = new HashMap<>();
                row.put("gzypucent", ent);
                row.put("gzypucld", ld);
                row.put("gzypuc001", account);
                row.put("gzypuc002", menu);
                row.put("gzypuc003", func);
                row.put("gzypuc004", flag);
                row.put("gzypuc005", dept);
                String key = gzypucRowKey(row);
                if (!keep.add(key)) continue; // 前端重复行只写一次

                Map<String, Object> old = dbByKey.get(key);
                if (old == null) {
                    insertCount += dsdataMapper.insertGzypuc(row);
                } else {
                    String oldFlag = nvl(getValueIgnoreCase(old, "gzypuc004")).trim();
                    String oldDept = nvl(getValueIgnoreCase(old, "gzypuc005")).trim();
                    if (!oldFlag.equals(flag) || !oldDept.equals(dept)) {
                        updateCount += dsdataMapper.updateGzypuc(row);
                    }
                }
            }
            for (Map.Entry<String, Map<String, Object>> e : dbByKey.entrySet()) {
                if (!keep.contains(e.getKey())) {
                    // Oracle 查回的 Map 键是大写（GZPYPUCLD 等），而 deleteByPk 的占位符是小写；
                    // 必须重新拼小写键，否则 5 个条件都绑定 null，WHERE ... = NULL 永远删不到行。
                    Map<String, Object> pk = new HashMap<>();
                    for (String col : new String[]{"gzypucld", "gzypuc001", "gzypucent", "gzypuc002", "gzypuc003"}) {
                        pk.put(col, getValueIgnoreCase(e.getValue(), col));
                    }
                    deleteCount += dsdataMapper.deleteGzypucByPk(pk);
                }
            }

            result.set("success", errors.isEmpty());
            result.set("insertCount", insertCount);
            result.set("updateCount", updateCount);
            result.set("deleteCount", deleteCount);
            if (!errors.isEmpty()) result.set("message", String.join("；", errors));
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 权限设置 - 删除授权：带 gzypuc002+gzypuc003 删除单条；仅带账号则清空该账号全部授权
     * 前端 POST /deleteUserPermission
     */
    @PostMapping("/deleteUserPermission")
    @Transactional("secondTransactionManager")
    public JSONObject deleteUserPermission(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "gzypucent");
            if (isBlank(ent)) ent = "60";
            String ld = getString(request, "gzypucld");
            if (isBlank(ld)) ld = "NBYL";
            String account = getString(request, "gzypuc001");
            if (isBlank(account)) {
                result.set("success", false);
                result.set("message", "gzypuc001(用户账号)不能为空");
                return result;
            }
            account = account.trim();
            String menu = getString(request, "gzypuc002");
            String func = getString(request, "gzypuc003");

            int deleted;
            if (isBlank(menu)) {
                Map<String, Object> p = new HashMap<>();
                p.put("gzypucent", ent);
                p.put("gzypucld", ld);
                p.put("gzypuc001", account);
                deleted = dsdataMapper.deleteGzypucByAccount(p);
            } else {
                if (isBlank(func)) {
                    result.set("success", false);
                    result.set("message", "删除单条授权时 gzypuc003 不能为空");
                    return result;
                }
                Map<String, Object> p = new HashMap<>();
                p.put("gzypucent", ent);
                p.put("gzypucld", ld);
                p.put("gzypuc001", account);
                p.put("gzypuc002", menu.trim());
                p.put("gzypuc003", func.trim());
                deleted = dsdataMapper.deleteGzypucByPk(p);
            }
            result.set("success", true);
            result.set("deleteCount", deleted);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 计划员成本中心维护 - 成本中心下拉
     * 前端 POST /queryPlannerCostCenters
     * 口径：编码取组织主档 ooeg_t.ooeg001，名称取 ooefl_t.ooefl003（默认 ooefl002='zh_CN'），
     *       按 ent + 组织编号关联，限定 ooeg009=据点、ooegstus='Y'。
     * 返回固定小写键 { code, name }，避免 Oracle 大写列名导致前端取值失败。
     */
    @PostMapping("/queryPlannerCostCenters")
    public JSONObject queryPlannerCostCenters(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> p = new HashMap<>();
            p.put("ent", defaultIfBlank(getString(request, "ent"), "60"));
            p.put("site", defaultIfBlank(getString(request, "site"), "NBYL"));

            JSONArray list = new JSONArray();
            List<Map<String, Object>> rows = dsdataMapper.queryPlannerCostCenters(p);
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    item.set("code", nvl(getValueIgnoreCase(row, "code")));
                    item.set("name", nvl(getValueIgnoreCase(row, "name")));
                    list.add(item);
                }
            }
            result.set("success", true);
            result.set("list", list);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 计划员成本中心维护 - 列表（oolfuc_t + 员工姓名 + 成本中心名称）
     * 前端 POST /queryOolfuc
     * 请求体：{ token, ent(默认60), site(默认NBYL), keyword(账号/姓名模糊，可空), costCenter(编码精确，可空) }
     * 返回：{ success, list:[{ent, site, account, costCenter, staffName, costCenterName}], total }
     */
    @PostMapping("/queryOolfuc")
    public JSONObject queryOolfuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> p = new HashMap<>();
            p.put("ent", defaultIfBlank(getString(request, "ent"), "60"));
            p.put("site", defaultIfBlank(getString(request, "site"), "NBYL"));
            p.put("keyword", getString(request, "keyword"));
            p.put("costCenter", getString(request, "costCenter"));
            // 2026-11-28 新增：按员工账号精确过滤（主计划页「生产部门」下拉按当前账号配置限定用）
            p.put("account", getString(request, "account"));

            List<Map<String, Object>> rows = dsdataMapper.queryOolfuc(p);
            JSONArray list = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    item.set("ent", nvl(getValueIgnoreCase(row, "oolfucent")));
                    item.set("site", nvl(getValueIgnoreCase(row, "oolfucsite")));
                    item.set("account", nvl(getValueIgnoreCase(row, "oolfuc001")));
                    item.set("costCenter", nvl(getValueIgnoreCase(row, "oolfuc002")));
                    item.set("staffName", nvl(getValueIgnoreCase(row, "staffName")));
                    item.set("costCenterName", nvl(getValueIgnoreCase(row, "costCenterName")));
                    list.add(item);
                }
            }
            result.set("success", true);
            result.set("list", list);
            result.set("total", list.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /** 计划员成本中心维护：统一校验 ent/site/账号/成本中心，返回 Map 供 Mapper 使用 */
    private Map<String, Object> buildOolfucParams(Map<String, Object> request, boolean needOld) {
        String ent = defaultIfBlank(getString(request, "ent"), "60");
        String site = defaultIfBlank(getString(request, "site"), "NBYL");
        String account = getString(request, "account");
        String costCenter = getString(request, "costCenter");
        if (isBlank(account) || isBlank(costCenter)) {
            throw new IllegalArgumentException("account(员工账号)与 costCenter(成本中心)不能为空");
        }
        account = account.trim();
        costCenter = costCenter.trim();
        if (account.length() > 20 || costCenter.length() > 10 || site.trim().length() > 10) {
            throw new IllegalArgumentException("员工账号/成本中心/据点超出字段长度");
        }
        Map<String, Object> p = new HashMap<>();
        p.put("ent", ent);
        p.put("site", site.trim());
        p.put("account", account);
        p.put("costCenter", costCenter);
        if (needOld) {
            String oldAccount = getString(request, "oldAccount");
            String oldCostCenter = getString(request, "oldCostCenter");
            if (isBlank(oldAccount) || isBlank(oldCostCenter)) {
                throw new IllegalArgumentException("编辑时必须传 oldAccount 与 oldCostCenter 定位原记录");
            }
            p.put("oldAccount", oldAccount.trim());
            p.put("oldCostCenter", oldCostCenter.trim());
        }
        return p;
    }

    /** 计划员成本中心维护：唯一键冲突友好提示（4 列主键，重复 insert/update 会撞 ORA-00001） */
    private String oolfucDuplicateMessage(Exception e) {
        Throwable t = e;
        while (t != null) {
            String msg = String.valueOf(t.getMessage());
            if (msg.contains("ORA-00001") || t instanceof org.springframework.dao.DuplicateKeyException) {
                return "该员工与成本中心的组合已存在";
            }
            t = t.getCause();
        }
        return null;
    }

    /**
     * 计划员成本中心维护 - 新增
     * 前端 POST /insertOolfuc，请求体：{ token, ent, site, account, costCenter }
     */
    @PostMapping("/insertOolfuc")
    @Transactional("secondTransactionManager")
    public JSONObject insertOolfuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> p = buildOolfucParams(request, false);
            if (dsdataMapper.countOolfucByPk(p) > 0) {
                result.set("success", false);
                result.set("message", "该员工与成本中心的组合已存在");
                return result;
            }
            result.set("success", dsdataMapper.insertOolfuc(p) == 1);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", oolfucDuplicateMessage(e) != null ? oolfucDuplicateMessage(e) : e.getMessage());
        }
        return result;
    }

    /**
     * 计划员成本中心维护 - 编辑（4 列都是主键，按旧键定位后改账号/成本中心）
     * 前端 POST /updateOolfuc，请求体：{ token, ent, site, oldAccount, oldCostCenter, account, costCenter }
     */
    @PostMapping("/updateOolfuc")
    @Transactional("secondTransactionManager")
    public JSONObject updateOolfuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> p = buildOolfucParams(request, true);
            if (p.get("account").equals(p.get("oldAccount")) && p.get("costCenter").equals(p.get("oldCostCenter"))) {
                result.set("success", true);
                result.set("message", "内容未变化，无需保存");
                return result;
            }
            p.put("newAccount", p.get("account"));
            p.put("newCostCenter", p.get("costCenter"));
            if (dsdataMapper.countOolfucByPk(p) > 0) {
                result.set("success", false);
                result.set("message", "该员工与成本中心的组合已存在");
                return result;
            }
            int updated = dsdataMapper.updateOolfuc(p);
            result.set("success", updated == 1);
            if (updated == 0) result.set("message", "原记录不存在或已被其他账号修改");
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", oolfucDuplicateMessage(e) != null ? oolfucDuplicateMessage(e) : e.getMessage());
        }
        return result;
    }

    /**
     * 计划员成本中心维护 - 删除
     * 前端 POST /deleteOolfuc，请求体：{ token, ent, site, account, costCenter }
     */
    @PostMapping("/deleteOolfuc")
    @Transactional("secondTransactionManager")
    public JSONObject deleteOolfuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> p = buildOolfucParams(request, false);
            int deleted = dsdataMapper.deleteOolfucByPk(p);
            result.set("success", true);
            result.set("deleteCount", deleted);
            if (deleted == 0) result.set("message", "记录不存在或已被其他账号删除");
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
        }
        return result;
    }

    // ==================== 系统设置 > 成本中心前置日期设置（ooemuc_t） ====================

    /**
     * 成本中心前置日期设置 - 列表
     * 前端 POST /queryOoemuc
     * 请求：{ token, ent(默认60), site(默认NBYL), keyword(成本中心/名称/策略模糊), costCenter, strategy }
     * 返回：{ success, list:[{ent,site,costCenter,costCenterName,leadDays,strategy,reserveDays,seq}], total }
     * 列表按项次(seq=ooemuc005)数值升序，空项次排最后。
     */
    @PostMapping("/queryOoemuc")
    public JSONObject queryOoemuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> p = new HashMap<>();
            p.put("ent", defaultIfBlank(getString(request, "ent"), "60"));
            p.put("site", defaultIfBlank(getString(request, "site"), "NBYL"));
            p.put("keyword", getString(request, "keyword"));
            p.put("costCenter", getString(request, "costCenter"));
            p.put("strategy", getString(request, "strategy"));

            List<Map<String, Object>> rows = dsdataMapper.queryOoemuc(p);
            JSONArray list = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    item.set("ent", nvl(getValueIgnoreCase(row, "ent")));
                    item.set("site", nvl(getValueIgnoreCase(row, "site")));
                    item.set("costCenter", nvl(getValueIgnoreCase(row, "costCenter")));
                    item.set("costCenterName", nvl(getValueIgnoreCase(row, "costCenterName")));
                    Object days = getValueIgnoreCase(row, "leadDays");
                    item.set("leadDays", days == null ? 0 : days);
                    item.set("strategy", nvl(getValueIgnoreCase(row, "strategy")));
                    Object reserve = getValueIgnoreCase(row, "reserveDays");
                    item.set("reserveDays", reserve == null ? 0 : reserve);
                    Object seq = getValueIgnoreCase(row, "seq");
                    item.set("seq", seq == null ? 0 : seq);
                    list.add(item);
                }
            }
            result.set("success", true);
            result.set("list", list);
            result.set("total", list.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /** 成本中心前置日期设置：校验 ent/site/成本中心/前置天数/补货策略/预留天数/项次，needOld=编辑时带旧键 */
    private Map<String, Object> buildOoemucParams(Map<String, Object> request, boolean needOld) {
        String ent = defaultIfBlank(getString(request, "ent"), "60");
        String site = defaultIfBlank(getString(request, "site"), "NBYL");
        String costCenter = getString(request, "costCenter");
        String strategy = getString(request, "strategy");
        Object leadObj = getValueIgnoreCase(request, "leadDays");
        if (isBlank(costCenter) || isBlank(strategy) || leadObj == null || isBlank(leadObj)) {
            throw new IllegalArgumentException("成本中心、前置天数与补货策略都不能为空");
        }
        costCenter = costCenter.trim();
        strategy = strategy.trim();
        if (costCenter.length() > 10 || strategy.length() > 10 || site.trim().length() > 10) {
            throw new IllegalArgumentException("成本中心/补货策略/据点超出字段长度");
        }
        int leadDays;
        try {
            leadDays = Integer.parseInt(String.valueOf(leadObj).trim());
        } catch (Exception e) {
            throw new IllegalArgumentException("前置天数必须是整数");
        }
        if (leadDays < 0 || leadDays > 99999) {
            throw new IllegalArgumentException("前置天数必须在 0 ~ 99999 之间");
        }
        // 预留天数(ooemuc004)在库里可空，未传时按 0 处理，兼容已有数据
        int reserveDays = 0;
        Object reserveObj = getValueIgnoreCase(request, "reserveDays");
        if (!isBlank(reserveObj)) {
            try {
                reserveDays = Integer.parseInt(String.valueOf(reserveObj).trim());
            } catch (Exception e) {
                throw new IllegalArgumentException("预留天数必须是整数");
            }
            if (reserveDays < 0 || reserveDays > 99999) {
                throw new IllegalArgumentException("预留天数必须在 0 ~ 99999 之间");
            }
        }
        // 项次(ooemuc005)是 NUMBER(10) 数值型，未传按 0；用 long 承接 10 位整数
        long seq = 0L;
        Object seqObj = getValueIgnoreCase(request, "seq");
        if (!isBlank(seqObj)) {
            try {
                seq = Long.parseLong(String.valueOf(seqObj).trim());
            } catch (Exception e) {
                throw new IllegalArgumentException("项次必须是整数");
            }
            if (seq < 0 || seq > 9999999999L) {
                throw new IllegalArgumentException("项次必须在 0 ~ 9999999999 之间");
            }
        }
        Map<String, Object> p = new HashMap<>();
        p.put("ent", ent);
        p.put("site", site.trim());
        p.put("costCenter", costCenter);
        p.put("strategy", strategy);
        p.put("leadDays", leadDays);
        p.put("reserveDays", reserveDays);
        p.put("seq", seq);
        if (needOld) {
            String oldCostCenter = getString(request, "oldCostCenter");
            String oldStrategy = getString(request, "oldStrategy");
            if (isBlank(oldCostCenter) || isBlank(oldStrategy)) {
                throw new IllegalArgumentException("编辑时必须传 oldCostCenter 与 oldStrategy 定位原记录");
            }
            p.put("oldCostCenter", oldCostCenter.trim());
            p.put("oldStrategy", oldStrategy.trim());
        }
        return p;
    }

    /** 成本中心前置日期设置：唯一键冲突友好提示 */
    private String ooemucDuplicateMessage(Exception e) {
        Throwable t = e;
        while (t != null) {
            String msg = String.valueOf(t.getMessage());
            if (msg.contains("ORA-00001") || t instanceof org.springframework.dao.DuplicateKeyException) {
                return "该成本中心与补货策略的组合已存在";
            }
            t = t.getCause();
        }
        return null;
    }

    /**
     * 成本中心前置日期设置 - 新增
     * 前端 POST /insertOoemuc，{ token, ent, site, costCenter, leadDays, strategy, reserveDays, seq }
     */
    @PostMapping("/insertOoemuc")
    @Transactional("secondTransactionManager")
    public JSONObject insertOoemuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> p = buildOoemucParams(request, false);
            if (dsdataMapper.countOoemucByPk(p) > 0) {
                result.set("success", false);
                result.set("message", "该成本中心与补货策略的组合已存在");
                return result;
            }
            result.set("success", dsdataMapper.insertOoemuc(p) == 1);
        } catch (Exception e) {
            String dup = ooemucDuplicateMessage(e);
            result.set("success", false);
            result.set("message", dup != null ? dup : e.getMessage());
        }
        return result;
    }

    /**
     * 成本中心前置日期设置 - 编辑（成本中心/补货策略是主键，按旧键定位）
     * 前端 POST /updateOoemuc，{ token, ent, site, oldCostCenter, oldStrategy, costCenter, leadDays, strategy, reserveDays, seq }
     */
    @PostMapping("/updateOoemuc")
    @Transactional("secondTransactionManager")
    public JSONObject updateOoemuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> p = buildOoemucParams(request, true);
            p.put("newCostCenter", p.get("costCenter"));
            p.put("newStrategy", p.get("strategy"));
            if (p.get("costCenter").equals(p.get("oldCostCenter")) && p.get("strategy").equals(p.get("oldStrategy"))) {
                result.set("success", dsdataMapper.updateOoemuc(p) == 1);
                return result;
            }
            if (dsdataMapper.countOoemucByPk(p) > 0) {
                result.set("success", false);
                result.set("message", "该成本中心与补货策略的组合已存在");
                return result;
            }
            int updated = dsdataMapper.updateOoemuc(p);
            result.set("success", updated == 1);
            if (updated == 0) result.set("message", "原记录不存在或已被其他账号修改");
        } catch (Exception e) {
            String dup = ooemucDuplicateMessage(e);
            result.set("success", false);
            result.set("message", dup != null ? dup : e.getMessage());
        }
        return result;
    }

    /**
     * 成本中心前置日期设置 - 删除
     * 前端 POST /deleteOoemuc，{ token, ent, site, costCenter, strategy }
     */
    @PostMapping("/deleteOoemuc")
    @Transactional("secondTransactionManager")
    public JSONObject deleteOoemuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> p = buildOoemucParams(request, false);
            int deleted = dsdataMapper.deleteOoemucByPk(p);
            result.set("success", true);
            result.set("deleteCount", deleted);
            if (deleted == 0) result.set("message", "记录不存在或已被其他账号删除");
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
        }
        return result;
    }

    // ==================== 系统设置 > 计划排程逻辑（ooenuc_t） ====================

    /**
     * 计划排程逻辑 - 列表
     * 前端 POST /queryOoenuc
     * 请求：{ token, ent(默认60), site(默认NBYL), keyword(逻辑编号/逻辑名/节点排序/节点名称模糊) }
     * 返回：{ success, list:[{ent,site,logicNo,logicName,nodeOrder,nodeName,productionCycle,remark}], total }
     * 列表按逻辑编号 → 逻辑名 → 节点排序(数值)升序。
     */
    @PostMapping("/queryOoenuc")
    public JSONObject queryOoenuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> p = new HashMap<>();
            p.put("ent", defaultIfBlank(getString(request, "ent"), "60"));
            p.put("site", defaultIfBlank(getString(request, "site"), "NBYL"));
            p.put("keyword", getString(request, "keyword"));

            List<Map<String, Object>> rows = dsdataMapper.queryOoenuc(p);
            JSONArray list = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    item.set("ent", nvl(getValueIgnoreCase(row, "ent")));
                    item.set("site", nvl(getValueIgnoreCase(row, "site")));
                    item.set("logicNo", nvl(getValueIgnoreCase(row, "logicNo")));
                    item.set("logicName", nvl(getValueIgnoreCase(row, "logicName")));
                    // 节点排序/生产周期是 number(5,0)，空值兜底 0
                    Object nodeOrder = getValueIgnoreCase(row, "nodeOrder");
                    item.set("nodeOrder", nodeOrder == null ? 0 : nodeOrder);
                    item.set("nodeName", nvl(getValueIgnoreCase(row, "nodeName")));
                    Object productionCycle = getValueIgnoreCase(row, "productionCycle");
                    item.set("productionCycle", productionCycle == null ? 0 : productionCycle);
                    item.set("remark", nvl(getValueIgnoreCase(row, "remark")));
                    list.add(item);
                }
            }
            result.set("success", true);
            result.set("list", list);
            result.set("total", list.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /** 计划排程逻辑：解析 number(5,0) 字段，空值按 0 处理，超范围直接拒绝（避免 ORA-01438） */
    private int parseOoenucNumber(Map<String, Object> request, String key, String label) {
        Object val = getValueIgnoreCase(request, key);
        if (isBlank(val)) return 0;
        int num;
        try {
            num = Integer.parseInt(String.valueOf(val).trim());
        } catch (Exception e) {
            throw new IllegalArgumentException(label + "必须是整数");
        }
        if (num < 0 || num > 99999) {
            throw new IllegalArgumentException(label + "必须在 0 ~ 99999 之间");
        }
        return num;
    }

    /**
     * 计划排程逻辑：校验 ent/site/三列业务主键/节点属性，needOld=编辑时带旧三列主键定位原记录。
     * 长度上限按 2026-12-10 调整后的 T100 字段规格：001 逻辑编号 ≤10、002 逻辑名 ≤80、
     * 003 节点排序 number(5,0)、004 节点名称 ≤80、005 生产周期 number(5,0)、006 备注 ≤80。
     */
    private Map<String, Object> buildOoenucParams(Map<String, Object> request, boolean needOld) {
        String ent = defaultIfBlank(getString(request, "ent"), "60");
        String site = defaultIfBlank(getString(request, "site"), "NBYL");
        String logicNo = getString(request, "logicNo");
        String logicName = getString(request, "logicName");
        if (isBlank(logicNo) || isBlank(logicName)) {
            throw new IllegalArgumentException("逻辑编号与逻辑名都不能为空");
        }
        logicNo = logicNo.trim();
        logicName = logicName.trim();
        if (logicNo.length() > 10 || logicName.length() > 80 || site.trim().length() > 10) {
            throw new IllegalArgumentException("逻辑编号不能超过 10 个字符、逻辑名不能超过 80 个字符");
        }
        String nodeName = getString(request, "nodeName");
        String remark = getString(request, "remark");
        if (nodeName.length() > 80 || remark.length() > 80) {
            throw new IllegalArgumentException("节点名称/备注不能超过 80 个字符");
        }
        Map<String, Object> p = new HashMap<>();
        p.put("ent", ent);
        p.put("site", site.trim());
        p.put("logicNo", logicNo);
        p.put("logicName", logicName);
        p.put("nodeOrder", parseOoenucNumber(request, "nodeOrder", "节点排序"));
        p.put("nodeName", nodeName);
        p.put("productionCycle", parseOoenucNumber(request, "productionCycle", "生产周期"));
        p.put("remark", remark);
        if (needOld) {
            String oldLogicNo = getString(request, "oldLogicNo");
            String oldLogicName = getString(request, "oldLogicName");
            Object oldNodeOrder = getValueIgnoreCase(request, "oldNodeOrder");
            if (isBlank(oldLogicNo) || isBlank(oldLogicName) || isBlank(oldNodeOrder)) {
                throw new IllegalArgumentException("编辑时必须传 oldLogicNo / oldLogicName / oldNodeOrder 定位原记录");
            }
            p.put("oldLogicNo", oldLogicNo.trim());
            p.put("oldLogicName", oldLogicName.trim());
            // 旧节点排序是数值列，按整数定位，避免字符串比较导致更新/删除找不到行
            p.put("oldNodeOrder", parseOoenucNumber(request, "oldNodeOrder", "原节点排序"));
        }
        return p;
    }

    /** 计划排程逻辑：唯一键冲突友好提示（ORA-00001 或 Spring DuplicateKeyException） */
    private String ooenucDuplicateMessage(Exception e) {
        Throwable t = e;
        while (t != null) {
            String msg = String.valueOf(t.getMessage());
            if (msg.contains("ORA-00001") || t instanceof org.springframework.dao.DuplicateKeyException) {
                return "该账套+据点下，逻辑编号/逻辑名/节点排序的组合已存在";
            }
            t = t.getCause();
        }
        return null;
    }

    /**
     * 计划排程逻辑 - 新增
     * 前端 POST /insertOoenuc，{ token, ent, site, logicNo, logicName, nodeOrder, nodeName, productionCycle, remark }
     */
    @PostMapping("/insertOoenuc")
    @Transactional("secondTransactionManager")
    public JSONObject insertOoenuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> p = buildOoenucParams(request, false);
            if (dsdataMapper.countOoenucByPk(p) > 0) {
                result.set("success", false);
                result.set("message", "该账套+据点下，逻辑编号/逻辑名/节点排序的组合已存在");
                return result;
            }
            result.set("success", dsdataMapper.insertOoenuc(p) == 1);
        } catch (Exception e) {
            String dup = ooenucDuplicateMessage(e);
            result.set("success", false);
            result.set("message", dup != null ? dup : e.getMessage());
        }
        return result;
    }

    /**
     * 计划排程逻辑 - 编辑（三列业务主键可改，按旧键定位）
     * 前端 POST /updateOoenuc，{ token, ent, site, oldLogicNo, oldLogicName, oldNodeOrder, logicNo, ... }
     */
    @PostMapping("/updateOoenuc")
    @Transactional("secondTransactionManager")
    public JSONObject updateOoenuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> p = buildOoenucParams(request, true);
            p.put("newLogicNo", p.get("logicNo"));
            p.put("newLogicName", p.get("logicName"));
            p.put("newNodeOrder", p.get("nodeOrder"));
            // 主键未变时无需查重（自己不能和自己撞）
            if (p.get("logicNo").equals(p.get("oldLogicNo"))
                    && p.get("logicName").equals(p.get("oldLogicName"))
                    && p.get("nodeOrder").equals(p.get("oldNodeOrder"))) {
                result.set("success", dsdataMapper.updateOoenuc(p) == 1);
                return result;
            }
            if (dsdataMapper.countOoenucByPk(p) > 0) {
                result.set("success", false);
                result.set("message", "该账套+据点下，逻辑编号/逻辑名/节点排序的组合已存在");
                return result;
            }
            int updated = dsdataMapper.updateOoenuc(p);
            result.set("success", updated == 1);
            if (updated == 0) result.set("message", "原记录不存在或已被其他账号修改");
        } catch (Exception e) {
            String dup = ooenucDuplicateMessage(e);
            result.set("success", false);
            result.set("message", dup != null ? dup : e.getMessage());
        }
        return result;
    }

    /**
     * 计划排程逻辑 - 删除
     * 前端 POST /deleteOoenuc，{ token, ent, site, logicNo, logicName, nodeOrder }
     */
    @PostMapping("/deleteOoenuc")
    @Transactional("secondTransactionManager")
    public JSONObject deleteOoenuc(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> p = buildOoenucParams(request, false);
            int deleted = dsdataMapper.deleteOoenucByPk(p);
            result.set("success", true);
            result.set("deleteCount", deleted);
            if (deleted == 0) result.set("message", "记录不存在或已被其他账号删除");
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
        }
        return result;
    }

    /**
     * 查询未完成订单：订单量 > 已出货量（即尚未出完货）
     * 前端 POST /queryUnfinishedOrders
     * 请求体 JSON 示例：
     * {
     *     "token": "xxx",
     *     "xmddent": "60",                 // 可选，默认 60
     *     "xmddsite": "NBYL",              // 可选，默认 NBYL
     *     "xmdd011_start": "2026-01-01",   // 可选，订单交期 起始(YYYY-MM-DD)
     *     "xmdd011_end": "2026-12-31",     // 可选，订单交期 结束
     *     "xmdadocdt_start": "2026-01-01", // 可选，开单日期 起始
     *     "xmdadocdt_end": "2026-12-31",   // 可选，开单日期 结束
     *     "xmdddocno": "订单号",            // 可选，精确匹配
     *     "xmddseq": "订单序号",            // 可选，精确匹配
     *     "xmdd001": "品号",                // 可选，精确匹配
     *     "imaal003": "品名",               // 可选，模糊匹配(按品名 imaal003)
     *     "ooag011": "业务员",              // 可选，模糊匹配
     *     "imaf013": "补货策略",             // 可选，精确匹配
     *     "xmdastus": "Y"                   // 可选，订单状态码，默认 'Y' 已审核；需求评审传 'W' 已送签
     * }
     * 固定过滤：(xmdd006 - xmdd014) > 0 且 xmdastus=请求传入值(默认 'Y') 且 xmdc045='1'
     * 硬上限：最多返回最近的 300 条
     * 返回：{ success, list: [{ xmdddocno(订单号), xmddseq(订单序号), xmdd001(品号),
     *          xmdd006(订单量), xmdd014(已出货量), undqty(未交量), xmdd011(订单交期),
     *          pmaal004(customerName 客户名称), imaal003(品名), ooag011(业务员), salesempno(业务员工号),
     *          gzcbl004(补货策略), wpsl(订单未排数量 = sfaguc003 - sfaguc004) }], total }
     */
    @PostMapping("/queryUnfinishedOrders")
    public JSONObject queryUnfinishedOrders(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        // 性能打点（用户 2026-11-25 要求）：索引建好后仍需确认「主查询 / 工单补值 / JSON组装」的真实耗时分布。
        // 结果随响应 timing 返回并打印到后端日志，部署后直接读数字即可定位瓶颈，不必再猜。
        Map<String, Object> __timing = new LinkedHashMap<>();
        long __t0 = System.currentTimeMillis();
        long __mark = __t0;
        try {
            String xmddent = getString(request, "xmddent");
            if (isBlank(xmddent)) xmddent = "60";
            String xmddsite = getString(request, "xmddsite");
            if (isBlank(xmddsite)) xmddsite = "NBYL";
            String xmdd011Start = getString(request, "xmdd011_start");
            String xmdd011End = getString(request, "xmdd011_end");
            String xmdadocdtStart = getString(request, "xmdadocdt_start");
            String xmdadocdtEnd = getString(request, "xmdadocdt_end");
            String xmdddocno = getString(request, "xmdddocno");   // 订单号
            String xmddseq = getString(request, "xmddseq");       // 订单序号
            String xmdd001 = getString(request, "xmdd001");       // 品号
            String imaal003Cond = getString(request, "imaal003"); // 品名(like)
            String ooag011 = getString(request, "ooag011");       // 业务员
            String imaf013 = getString(request, "imaf013");       // 补货策略
            String xmdastus = getString(request, "xmdastus");     // 订单状态码（默认 Y 已审核，需求评审传 W 已送签）
            if (isBlank(xmdastus)) xmdastus = "Y";

            Map<String, Object> params = new HashMap<>();
            params.put("xmddent", xmddent);
            params.put("xmddsite", xmddsite);
            params.put("xmdastus", xmdastus);
            if (!isBlank(xmdd011Start)) params.put("xmdd011_start", xmdd011Start);
            if (!isBlank(xmdd011End)) params.put("xmdd011_end", xmdd011End);
            if (!isBlank(xmdadocdtStart)) params.put("xmdadocdt_start", xmdadocdtStart);
            if (!isBlank(xmdadocdtEnd)) params.put("xmdadocdt_end", xmdadocdtEnd);
            if (!isBlank(xmdddocno)) params.put("xmdddocno", xmdddocno);
            if (!isBlank(xmddseq)) params.put("xmddseq", xmddseq);
            if (!isBlank(xmdd001)) params.put("xmdd001", xmdd001);
            if (!isBlank(imaal003Cond)) params.put("imaal003", imaal003Cond);
            if (!isBlank(ooag011)) params.put("ooag011", ooag011);
            if (!isBlank(imaf013)) params.put("imaf013", imaf013);
            if (!isBlank(getString(request, "prodDept"))) params.put("prodDept", getString(request, "prodDept"));

            List<Map<String, Object>> rows = orderMapper.queryUnfinishedOrders(params);
            long __t1 = System.currentTimeMillis();
            __timing.put("①订单主查询ms", __t1 - __mark); __mark = __t1;

            // 两段式第二步（用户 2026-11-25 确认的 C 方案）：只按主查询返回的这 300 条订单键去 sfaa_t 聚合，
            // 不再「先 GROUP BY 全表 76 万行再 JOIN」。每批 200 键，缺数据的键按 0 处理（与原 LEFT JOIN + NVL 口径一致）。
            // 键按 订单号||序号||品号 去重，与主查询关联 sfaa022/023/010 的口径完全相同。
            Map<String, Object> wgrMap = new HashMap<>();
            List<String> docs = new ArrayList<>();
            List<String> seqs = new ArrayList<>();
            List<String> itemNos = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    String doc = trimToEmpty(valueIgnoreCase(row, "xmdddocno"));
                    String seq = trimToEmpty(valueIgnoreCase(row, "xmddseq"));
                    String itemNo = trimToEmpty(valueIgnoreCase(row, "xmdd001"));
                    if (doc.isEmpty() || itemNo.isEmpty()) continue;
                    if (seen.add(doc + "||" + seq + "||" + itemNo)) {
                        docs.add(doc);
                        seqs.add(seq);
                        itemNos.add(itemNo);
                    }
                }
            }
            final int BATCH = 200;
            for (int from = 0; from < docs.size(); from += BATCH) {
                int to = Math.min(from + BATCH, docs.size());
                Map<String, Object> p = new HashMap<>();
                p.put("ent", xmddent);
                p.put("site", xmddsite);
                p.put("keyCount", to - from);
                for (int i = from; i < to; i++) {
                    int j = i - from;
                    p.put("k" + j + "doc", docs.get(i));
                    p.put("k" + j + "seq", seqs.get(i));
                    p.put("k" + j + "item", itemNos.get(i));
                }
                try {
                    List<Map<String, Object>> aggRows = orderMapper.querySfaaWgrkqtyByKeys(p);
                    if (aggRows != null) {
                        for (Map<String, Object> r : aggRows) {
                            String k = trimToEmpty(valueIgnoreCase(r, "docno")) + "||"
                                     + trimToEmpty(valueIgnoreCase(r, "seq")) + "||"
                                     + trimToEmpty(valueIgnoreCase(r, "item"));
                            wgrMap.put(k, valueIgnoreCase(r, "wgrkqty"));
                        }
                    }
                } catch (Exception ex) {
                    // 补值失败不影响主数据展示（与原 LEFT JOIN 口径一致：入库量按 0 处理）
                    System.out.println("[queryUnfinishedOrders] 工单入库量补值失败: " + ex.getMessage());
                }
            }
            long __t2 = System.currentTimeMillis();
            __timing.put("②工单聚合补值ms", __t2 - __mark); __mark = __t2;
            __timing.put("聚合键数", docs.size());

            JSONArray list = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    // 用与主查询一致的键取回填值；未命中工单时按 0（等价原 NVL(g.wgrkqty,0)）
                    Object wgrRaw = wgrMap.get(trimToEmpty(valueIgnoreCase(row, "xmdddocno")) + "||"
                            + trimToEmpty(valueIgnoreCase(row, "xmddseq")) + "||"
                            + trimToEmpty(valueIgnoreCase(row, "xmdd001")));
                    BigDecimal wgrBd = toBigDecimal(wgrRaw);
                    BigDecimal orderBd = toBigDecimal(getValueIgnoreCase(row, "xmdd006"));
                    JSONObject item = new JSONObject();
                    item.set("xmdddocno", nvl(getValueIgnoreCase(row, "xmdddocno")));
                    item.set("xmddseq", nvl(getValueIgnoreCase(row, "xmddseq")));
                    item.set("xmdd001", nvl(getValueIgnoreCase(row, "xmdd001")));
                    item.set("xmdd006", nvl(getValueIgnoreCase(row, "xmdd006")));
                    item.set("xmdd014", nvl(getValueIgnoreCase(row, "xmdd014")));
                    item.set("undqty", nvl(getValueIgnoreCase(row, "undqty")));
                    item.set("xmdd011", nvl(getValueIgnoreCase(row, "xmdd011")));
                    item.set("customerName", nvl(getValueIgnoreCase(row, "pmaal004")));
                    item.set("imaal003", nvl(getValueIgnoreCase(row, "imaal003")));
                    item.set("ooag011", nvl(getValueIgnoreCase(row, "ooag011")));
                    item.set("salesempno", nvl(getValueIgnoreCase(row, "salesempno")));
                    item.set("gzcbl004", nvl(getValueIgnoreCase(row, "gzcbl004")));
                    item.set("proddept", nvl(getValueIgnoreCase(row, "proddept"))); // 成本中心（imae035 → ooefl_t.ooefl003）
                    item.set("wgrkqty", wgrRaw == null ? "0" : nvl(wgrRaw));   // 工单入库量 = SUM(sfaa050)，两段式回填
                    item.set("wwrkqty", nvl(orderBd.subtract(wgrBd).toPlainString())); // 工单未入量 = 订单量 - 工单入库量
                    item.set("xmdadocdt", nvl(getValueIgnoreCase(row, "xmdadocdt")));   // 开单日期
                    item.set("xmdaud002", nvl(getValueIgnoreCase(row, "xmdaud002")));   // 送签日期（YYYY-MM-DD）
                    item.set("xmdacnfdt", nvl(getValueIgnoreCase(row, "xmdacnfdt")));   // 审核日期
                    item.set("wpsl", nvl(getValueIgnoreCase(row, "wpsl")));   // 订单未排数量 = sfaguc003 - sfaguc004
                    list.add(item);
                }
            }

            long __t3 = System.currentTimeMillis();
            __timing.put("③JSON组装ms", __t3 - __mark);
            __timing.put("返回行数", list.size());
            __timing.put("总耗时ms", System.currentTimeMillis() - __t0);

            result.set("success", true);
            result.set("list", list);
            result.set("total", list.size());
            result.set("timing", __timing);
            System.out.println("[queryUnfinishedOrders][timing] " + __timing);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
            __timing.put("总耗时ms", System.currentTimeMillis() - __t0);
            result.set("timing", __timing);
            System.out.println("[queryUnfinishedOrders][timing-异常] " + __timing);
        }
        return result;
    }

    // ==================== 主计划排程档（sfaguc_t）CRUD ====================
    // 2026-11-25 新增：主计划排程表位于「未交订单」与「BOM 展开表」之间，
    // 直接维护 sfaguc_t 全字段。主键 = 账套+据点+订单号+序号+品号（DDL 见 sql/sfaguc_pk_alter.sql）。

    /** 数值字段规范化：null/""/0 都视为空字符串，便于「优先计算值、回退库值」判断 */
    private static String trimNumber(Object v) {
        if (v == null) return "";
        String s = String.valueOf(v).trim();
        if (s.isEmpty() || "0".equals(s) || "0.0".equals(s) || "0.000000".equals(s)) return "";
        return s;
    }

    /** Oracle DATE 字段返回可能带时间部分，统一截取 YYYY-MM-DD 前 10 位；空值留空 */
    private static String trimDate10(Object v) {
        if (v == null) return "";
        String s = String.valueOf(v).trim();
        return s.length() >= 10 ? s.substring(0, 10) : s;
    }

    /** 查询主计划排程档列表：POST /querySfagucMain { ent, site, docNo?, docSeq?, itemNo?, workOrderNo? }
     *  2026-11-25 换表：底层读 sfamuc_t，但返回 JSON key 仍用 sfaguc002 等，前端零改动。 */
    @PostMapping("/querySfagucMain")
    public JSONObject querySfagucMain(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            // 2026-11-25 主计划表上方「查询」按钮：可选条件精确过滤 sfamuc_t
            String docNo = getString(request, "docNo");
            String docSeq = getString(request, "docSeq");
            String itemNo = getString(request, "itemNo");
            String workOrderNo = getString(request, "workOrderNo");
            // 2026-11-27 新增：排程日期起止(默认今天~今天+7由前端给)、成本中心、生产部门(含下级)
            String planDateStart = getString(request, "planDateStart");
            String planDateEnd = getString(request, "planDateEnd");
            String costCenter = getString(request, "costCenter");
            String prodDept = getString(request, "prodDept");
            Map<String, Object> qp = new HashMap<>();
            qp.put("sfamucent", ent); qp.put("sfamucsite", site);
            qp.put("docNo", docNo); qp.put("docSeq", docSeq);
            qp.put("itemNo", itemNo); qp.put("workOrderNo", workOrderNo);
            qp.put("planDateStart", planDateStart); qp.put("planDateEnd", planDateEnd);
            qp.put("costCenter", costCenter); qp.put("prodDept", prodDept);
            // 2026-11-27 性能打点：区分 SQL 耗时与 JSON 组装耗时，便于确认慢点
            long __t0 = System.currentTimeMillis();
            List<sfamuc> rows = sfamucMapper.queryMainListByCond(qp);
            long __tSql = System.currentTimeMillis() - __t0;
            JSONArray list = new JSONArray();
            if (rows != null) {
                for (sfamuc r : rows) {
                    JSONObject item = new JSONObject();
                    // 保持 sfaguc* JSON key 兼容前端（实际数据来自 sfamuc_t）
                    item.set("sfagucent", nvl(r.getSfamucent()));
                    item.set("sfagucsite", nvl(r.getSfamucsite()));
                    // 2026-11-27 新增序号列：DB 字段 sfamucseq，前端 JSON key 仍保持 sfaguc* 兼容
                    item.set("sfagucseq", nvl(r.getSfamucseq()));
                    item.set("sfaguc002", nvl(r.getSfamuc002()));   // 订单号
                    item.set("sfaguc003", nvl(r.getSfamuc003()));   // 需求总数
                    item.set("sfaguc004", nvl(r.getSfamuc004()));   // 供给总数
                    item.set("sfaguc005", nvl(r.getSfamuc005()));   // 订单序号
                    item.set("sfaguc006", nvl(r.getSfamuc006()));   // 品号
                    // 2026-11-27 主计划 UPPH：优先用 ecba_t.ecbaua050(ecba001=品号、ecba002='01') 算出的值；
                    // 无工艺标准工时/计算值为空时，回退库里已有 sfamuc007。BOM 展开 UPPH 仍用 imae051，不受影响。
                    // UPPH 保留 2 位小数（SQL 已 ROUND，这里再补齐两位小数展示）
                    String pphCalc = trimNumber(r.getPphCalc());
                    if (!pphCalc.isEmpty()) {
                        item.set("sfaguc007", toBigDecimal(pphCalc).setScale(2, RoundingMode.HALF_UP).toPlainString());
                    } else {
                        item.set("sfaguc007", nvl(r.getSfamuc007()));
                    }
                    item.set("sfaguc008", nvl(r.getSfamuc008()));   // 工单号
                    item.set("sfaguc009", trimDate10(r.getSfamuc009())); // 开工日期
                    item.set("sfaguc010", trimDate10(r.getSfamuc010())); // 完工日期
                    item.set("sfaguc011", trimDate10(r.getSfamuc011())); // 订单交期
                    item.set("sfaguc012", nvl(r.getSfamuc012()));        // 计划员（工号/账号）
                    item.set("sfaguc013", trimDate10(r.getSfamuc013())); // 计划日期
                    item.set("sfaguc014", nvl(r.getSfamuc014()));        // 阶数（BOM 展开节点总行数）
                    // 2026-11-26 线体/成本中心编号：新增两列，前端字段仍用 sfaguc015/016
                    item.set("sfaguc015", trimToEmpty(r.getSfamuc015())); // 线体（ooeluc003）
                    item.set("sfaguc016", trimToEmpty(r.getSfamuc016())); // 成本中心编号（默认取工单 sfaa068）
                    item.set("sfaguc017", trimToEmpty(r.getSfamuc017())); // 人数配置（产线按排人数）
                    item.set("planUserName", nvl(r.getPlanUserName()));  // 计划员姓名（ooag_t.ooag011，只显示不落库）
                    item.set("itemName", nvl(r.getItemName()));          // 品名（imaal003，只显示不落库）
                    item.set("itemSpec", nvl(r.getItemSpec()));          // 规格（imaal004，只显示不落库）
                    // 2026-11-27 主计划表新增「业务员/客户」两列：与左表同口径，只显示不落库
                    item.set("ooag011", nvl(r.getOoag011()));            // 业务员（ooag_t.ooag011）
                    item.set("customerName", nvl(r.getCustomerName()));  // 客户（pmaal_t.pmaal004）
                    list.add(item);
                }
            }
            result.set("success", true);
            result.set("list", list);
            result.set("total", list.size());
            JSONObject __timing = new JSONObject();
            __timing.set("sqlMs", __tSql);
            __timing.set("rowCount", list.size());
            __timing.set("totalMs", System.currentTimeMillis() - __t0);
            result.set("timing", __timing);
            System.out.println("[querySfagucMain][timing] " + __timing);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 保存主计划排程档：POST /saveSfagucMain { ent, site, list:[{...}] }。
     * 2026-11-25 换表：底层写 sfamuc_t（请求字段仍用 sfaguc* 兼容前端）。
     * 按 5 列主键判断存在：存在走 updateFull，不存在走 insertFull。
     * sfamuc006(品号) 是 NOT NULL 主键列，品号为空的行直接跳过（否则 ORA-01400）。
     * 2026-11-27 新增 seq：请求 sfagucseq → DB sfamucseq（数字序号，前端首列展示）。
     */
    @PostMapping("/saveSfagucMain")
    public JSONObject saveSfagucMain(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            Object listObj = request.get("list");
            List<Map<String, Object>> list = new ArrayList<>();
            if (listObj instanceof List) {
                for (Object o : (List<?>) listObj) {
                    if (o instanceof Map) list.add((Map<String, Object>) o);
                }
            }
            int inserted = 0, updated = 0;
            StringBuilder err = new StringBuilder();
            for (Map<String, Object> m : list) {
                String docNo = getString(m, "sfaguc002");
                String seq = getString(m, "sfaguc005");
                String itemNo = getString(m, "sfaguc006");
                if (isBlank(docNo) || isBlank(seq) || isBlank(itemNo)) {
                    err.append("订单号/序号/品号为空的行已跳过(sfamuc006为主键NOT NULL); ");
                    continue;
                }
                sfamuc r = new sfamuc();
                r.setSfamucent(ent);
                r.setSfamucsite(site);
                // 2026-11-27 新增序号列落库：前端 sfagucseq → DB sfamucseq（数字型，空值由 SQL 落 0）
                r.setSfamucseq(getString(m, "sfagucseq"));
                r.setSfamuc002(docNo);
                r.setSfamuc005(seq);
                r.setSfamuc006(itemNo);
                r.setSfamuc003(getString(m, "sfaguc003"));
                r.setSfamuc004(getString(m, "sfaguc004"));
                r.setSfamuc007(getString(m, "sfaguc007"));
                r.setSfamuc008(getString(m, "sfaguc008"));
                r.setSfamuc009(getString(m, "sfaguc009"));
                r.setSfamuc010(getString(m, "sfaguc010"));
                r.setSfamuc011(getString(m, "sfaguc011"));
                // 计划员/计划日期落库（planUserName 是查询带出的显示字段，不写库）
                r.setSfamuc012(getString(m, "sfaguc012"));
                r.setSfamuc013(getString(m, "sfaguc013"));
                r.setSfamuc014(getString(m, "sfaguc014"));
                // 2026-11-26 线体/成本中心编号落库
                r.setSfamuc015(getString(m, "sfaguc015"));
                r.setSfamuc016(getString(m, "sfaguc016"));
                r.setSfamuc017(getString(m, "sfaguc017"));
                try {
                    sfamuc exist = sfamucMapper.findByKey(ent, site, docNo, seq, itemNo);
                    // 2026-11-25：开工/完工日期有修改过时，同步回写 sfaa_t 的 sfaa019/sfaa020。
                    // 用库里旧值(exist)与本次新值比较（后端判重比前端脏标记可靠）；新增行旧值为空，
                    // 若新增时带了日期也同步。工单号可能是多张空格串，逐张更新。
                    String newSd = trimDate10(r.getSfamuc009());
                    String newEd = trimDate10(r.getSfamuc010());
                    String oldSd = exist == null ? "" : trimDate10(exist.getSfamuc009());
                    String oldEd = exist == null ? "" : trimDate10(exist.getSfamuc010());
                    boolean sdChanged = !newSd.isEmpty() && !newSd.equals(oldSd);
                    boolean edChanged = !newEd.isEmpty() && !newEd.equals(oldEd);

                    if (exist == null) { inserted += sfamucMapper.insertFull(r); }
                    else { updated += sfamucMapper.updateFull(r); }

                    if (sdChanged || edChanged) {
                        String workOrders = getString(m, "sfaguc008");
                        if (!isBlank(workOrders)) {
                            for (String wo : workOrders.trim().split("\\s+")) {
                                if (wo.isEmpty()) continue;
                                Map<String, Object> sp = new HashMap<>();
                                sp.put("ent", ent);
                                sp.put("site", site);
                                sp.put("docno", wo);
                                sp.put("sd", sdChanged ? newSd : "");
                                sp.put("ed", edChanged ? newEd : "");
                                try {
                                    sfaaMapper.updateEstimatedDates(sp);
                                } catch (Exception ex2) {
                                    err.append("工单[").append(wo).append("]同步日期失败:")
                                       .append(ex2.getMessage()).append("; ");
                                }
                            }
                        }
                    }
                } catch (Exception ex) {
                    err.append("订单[").append(docNo).append("]序号[").append(seq).append("]品号[")
                       .append(itemNo).append("]保存失败:").append(ex.getMessage()).append("; ");
                }
            }
            result.set("success", true);
            result.set("inserted", inserted);
            result.set("updated", updated);
            if (err.length() > 0) result.set("message", err.toString());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 「从订单获取」时批量关联工单：POST /linkWorkOrdersForPlan { ent, site, items:[{docNo,docSeq,itemNo}] }
     * 口径（用户 2026-11-25 确认）：sfaa_t 按 sfaa022=订单号 + sfaa023=序号 + sfaa010=品号 精确关联；
     * 多工单时工单号空格拼接、开工日期取最早 sfaa019、完工日期取最晚 sfaa020、
     * 供给数量取 SUM(sfaa012) 工单生产数量合计（sfaa010 是品号不是数量，按 sfaa012 实现）。
     * 2026-11-27：主计划 UPPH 改为独立按品号从 ecba_t.ecbaua050(ecba002='01') 计算，不再依赖 imae_t.imae051，
     * 因此无工单的订单行也能带出 UPPH。
     */
    @PostMapping("/linkWorkOrdersForPlan")
    public JSONObject linkWorkOrdersForPlan(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            Object itemsObj = request.get("items");
            List<Map<String, Object>> items = new ArrayList<>();
            if (itemsObj instanceof List) {
                for (Object o : (List<?>) itemsObj) {
                    if (o instanceof Map) {
                        Map<String, Object> m = (Map<String, Object>) o;
                        String docNo = getString(m, "docNo");
                        String docSeq = getString(m, "docSeq");
                        String itemNo = getString(m, "itemNo");
                        if (isBlank(docNo) || isBlank(docSeq) || isBlank(itemNo)) continue;
                        items.add(m);
                    }
                }
            }
            JSONArray rows = new JSONArray();
            final int BATCH = 200;
            // 2026-11-26：改为按请求 items 逐行组装返回（原来只返回有工单的行）。
            // 这样无工单的订单行也能带回 deliveryDate(xmdd011)，供 Excel 导入后自动补订单交期；
            // 工单信息仍按 订单号+序号+品号 精确匹配，交期按 订单号+序号 匹配。
            for (int from = 0; from < items.size(); from += BATCH) {
                int to = Math.min(from + BATCH, items.size());
                Map<String, Object> p = new HashMap<>();
                p.put("ent", ent);
                p.put("site", site);
                p.put("keyCount", to - from);
                for (int i = from; i < to; i++) {
                    int j = i - from;
                    Map<String, Object> m = items.get(i);
                    p.put("k" + j + "doc", getString(m, "docNo"));
                    p.put("k" + j + "seq", getString(m, "docSeq"));
                    p.put("k" + j + "item", getString(m, "itemNo"));
                }
                Map<String, Map<String, Object>> aggMap = new HashMap<>();
                Map<String, String> deliveryMap = new HashMap<>();
                Map<String, String> upphMap = new HashMap<>();
                // 2026-11-27 主计划 UPPH：按品号批量从 ecba_t.ecbaua050(ecba002='01') 取标准工时并计算，
                // 与工单是否关联成功无关；失败只打日志，不影响工单字段返回
                try {
                    List<Map<String, Object>> upphRows = sfaaMapper.queryEcbaUpphByItems(p);
                    if (upphRows != null) {
                        for (Map<String, Object> u : upphRows) {
                            upphMap.put(trimToEmpty(u.get("ITEM")), trimNumber(u.get("UPPH")));
                        }
                    }
                } catch (Exception ex) {
                    System.out.println("[linkWorkOrdersForPlan] 查询 ecba_t 标准工时失败: " + ex.getMessage());
                }
                try {
                    List<Map<String, Object>> agg = sfaaMapper.aggWorkOrderBySourceItems(p);
                    if (agg != null) {
                        for (Map<String, Object> a : agg) {
                            String k = trimToEmpty(a.get("DOCNO")) + "||" + trimToEmpty(a.get("SEQ")) + "||" + trimToEmpty(a.get("ITEM"));
                            aggMap.put(k, a);
                        }
                    }
                } catch (Exception ex) {
                    System.out.println("[linkWorkOrdersForPlan] 关联工单失败: " + ex.getMessage());
                }
                // 订单交期独立于工单查询，失败只打日志不影响工单字段返回
                try {
                    List<Map<String, Object>> dl = sfaaMapper.queryDeliveryDatesByOrders(p);
                    if (dl != null) {
                        for (Map<String, Object> d : dl) {
                            deliveryMap.put(trimToEmpty(d.get("DOCNO")) + "||" + trimToEmpty(d.get("SEQ")),
                                            trimDate10(d.get("DELIVERYDATE")));
                        }
                    }
                } catch (Exception ex) {
                    System.out.println("[linkWorkOrdersForPlan] 查询订单交期失败: " + ex.getMessage());
                }
                for (int i = from; i < to; i++) {
                    Map<String, Object> m = items.get(i);
                    String docNo = getString(m, "docNo");
                    String docSeq = getString(m, "docSeq");
                    String itemNo = getString(m, "itemNo");
                    JSONObject r = new JSONObject();
                    r.set("docNo", docNo);
                    r.set("docSeq", docSeq);
                    r.set("itemNo", itemNo);
                    Map<String, Object> a = aggMap.get(docNo + "||" + docSeq + "||" + itemNo);
                    r.set("workOrders", a == null ? "" : trimToEmpty(a.get("DOCNOS")));
                    r.set("startDate", a == null ? "" : trimDate10(a.get("STARTDATE")));
                    r.set("endDate", a == null ? "" : trimDate10(a.get("ENDDATE")));
                    r.set("supplyQty", a == null ? "0" : nvl(a.get("SUPPLYQTY")));
                    // 2026-11-27 UPPH 保留 2 位小数：SQL 已 ROUND，这里再补齐两位小数
                    String pphVal = trimToEmpty(upphMap.get(itemNo));
                    r.set("pph", pphVal.isEmpty() ? "" : toBigDecimal(pphVal).setScale(2, RoundingMode.HALF_UP).toPlainString());
                    // 2026-11-26 工单成本中心：主计划「成本中心编号」默认值
                    r.set("costCenter", a == null ? "" : trimToEmpty(a.get("COSTCENTER")));
                    r.set("deliveryDate", trimToEmpty(deliveryMap.get(docNo + "||" + docSeq)));
                    rows.add(r);
                }
            }
            result.set("success", true);
            result.set("list", rows);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 2026-12-03 主计划 Excel 导入自动适配工单：POST /matchPlanWorkOrdersByOrderItem
     * 使用场景：Excel「工单号」和「订单序号」两列都留空时，不能走 /linkWorkOrdersForPlan（它必须有 sfaa023）。
     * 口径：sfaa_t 按 sfaa022=订单号 + sfaa010=品号 查，返回每张工单的 sfaadocno(工单号)、
     *       sfaa023(订单序号)、sfaa012(生产数量)。前端按 sfaa023 拆行；sfaa010 是品号不是数量，
     *       需求/供给数量一律取 sfaa012，不可把品号当数量写入。
     * 请求：{ ent, site, items:[{docNo,itemNo}] }；返回：{ success, list:[{docNo,itemNo,docSeq,workOrder,qty}] }
     * 坑点：同订单+品号可能多张工单，SQL 不聚合、一张工单一行；空 sfaa023 直接跳过（主计划主键不能为空）。
     */
    @PostMapping("/matchPlanWorkOrdersByOrderItem")
    public JSONObject matchPlanWorkOrdersByOrderItem(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";

            Object itemsObj = request.get("items");
            // 同订单+品号只查一次：Excel 可能有多行需要同样的适配，去重后再分批，避免重复往返
            Map<String, Map<String, Object>> unique = new LinkedHashMap<>();
            if (itemsObj instanceof List) {
                for (Object o : (List<?>) itemsObj) {
                    if (!(o instanceof Map)) continue;
                    Map<String, Object> m = (Map<String, Object>) o;
                    String docNo = getString(m, "docNo");
                    String itemNo = getString(m, "itemNo");
                    if (isBlank(docNo) || isBlank(itemNo)) continue;
                    String k = docNo + "||" + itemNo;
                    if (!unique.containsKey(k)) {
                        Map<String, Object> item = new HashMap<>();
                        item.put("docNo", docNo);
                        item.put("itemNo", itemNo);
                        unique.put(k, item);
                    }
                }
            }

            JSONArray rows = new JSONArray();
            final int BATCH = 200;
            List<Map<String, Object>> keys = new ArrayList<>(unique.values());
            for (int from = 0; from < keys.size(); from += BATCH) {
                int to = Math.min(from + BATCH, keys.size());
                Map<String, Object> p = new HashMap<>();
                p.put("ent", ent);
                p.put("site", site);
                p.put("keyCount", to - from);
                for (int i = from; i < to; i++) {
                    int j = i - from;
                    p.put("k" + j + "doc", getString(keys.get(i), "docNo"));
                    p.put("k" + j + "item", getString(keys.get(i), "itemNo"));
                }
                List<Map<String, Object>> matches = sfaaMapper.listWorkOrdersForPlanImportByOrderItem(p);
                if (matches == null) continue;
                for (Map<String, Object> a : matches) {
                    JSONObject r = new JSONObject();
                    r.set("docNo", trimToEmpty(a.get("DOCNO")));
                    r.set("itemNo", trimToEmpty(a.get("ITEM")));
                    r.set("docSeq", trimToEmpty(a.get("SEQ")));
                    r.set("workOrder", trimToEmpty(a.get("WORKORDER")));
                    String qty = trimToEmpty(a.get("QTY"));
                    r.set("qty", qty.isEmpty() ? "0" : qty);
                    rows.add(r);
                }
            }
            result.set("success", true);
            result.set("list", rows);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /** 删除主计划排程档行：POST /deleteSfagucMain { ent, site, docNo, docSeq, itemNo }（2026-11-25 换表 sfamuc_t） */
    @PostMapping("/deleteSfagucMain")
    public JSONObject deleteSfagucMain(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            String docNo = getString(request, "docNo");
            String docSeq = getString(request, "docSeq");
            String itemNo = getString(request, "itemNo");
            if (isBlank(docNo) || isBlank(docSeq) || isBlank(itemNo)) {
                result.set("success", false);
                result.set("message", "订单号/序号/品号不能为空");
                return result;
            }
            int deleted = sfamucMapper.deleteByKey(ent, site, docNo, docSeq, itemNo.trim());
            result.set("success", true);
            result.set("deleted", deleted);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 查询备单来源（主计划排程页左表「备单」页签）：psab_t（备单单身）+ psaa_t（备单主表）
     * 前端 POST /queryBackupOrders
     * 请求体 JSON 示例：
     * {
     *     "token": "xxx",
     *     "psabent": "60",                // 可选，默认 60
     *     "psabsite": "NBYL",             // 可选，默认 NBYL
     *     "psabdocno": "备单号",           // 可选，精确匹配
     *     "psabseq": "备单序号",           // 可选，精确匹配
     *     "psab001": "品号",              // 可选，精确匹配
     *     "psab003_start": "2026-01-01", // 可选，订单交期(psab003) 起始
     *     "psab003_end": "2026-12-31",   // 可选，订单交期(psab003) 结束
     *     "imaal003": "品名"              // 可选，模糊匹配
     * }
     * 固定过滤：psab008='N'(未结案) 且 psaastus='Y'(主表有效) 且 (psab005 - psab006) > 0(有未交量)
     * 硬上限：最多返回 300 条
     * 返回键名与 /queryUnfinishedOrders 对齐，前端左表列与点击联动逻辑无需区分来源即可复用：
     *   xmdddocno←psabdocno(备单号,对应订单号)、xmddseq←psabseq(对应订单序号)、
     *   xmdd001←psab001(品号)、xmdd006←psab005(订单量)、xmdd014←psab006(已出货量)、
     *   undqty(未交量=psab005-psab006)、xmdd011←psab003(订单交期)、imaal003(品名)
     */
    /**
     * 查询期初数据（主计划排程左表「期初」来源）：表 K，A=订单号、B=订单序号、C=品号、D=数量。
     * 返回键名与 /queryUnfinishedOrders 对齐（xmdddocno←A、xmddseq←B、xmdd001←C、xmdd006/undqty←D）
     */
    @PostMapping("/queryOpeningData")
    public JSONObject queryOpeningData(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> params = new HashMap<>();
            params.put("kent", isBlank(getString(request, "kent")) ? "60" : getString(request, "kent"));
            params.put("ksite", isBlank(getString(request, "ksite")) ? "NBYL" : getString(request, "ksite"));
            if (!isBlank(getString(request, "kdocno"))) params.put("kdocno", getString(request, "kdocno"));
            if (!isBlank(getString(request, "kseq"))) params.put("kseq", getString(request, "kseq"));
            if (!isBlank(getString(request, "kitem"))) params.put("kitem", getString(request, "kitem"));
            if (!isBlank(getString(request, "prodDept"))) params.put("prodDept", getString(request, "prodDept"));
            List<Map<String, Object>> rows = orderMapper.queryOpeningData(params);
            JSONArray list = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    item.set("xmdddocno", nvl(getValueIgnoreCase(row, "xmdddocno")));
                    item.set("xmddseq", nvl(getValueIgnoreCase(row, "xmddseq")));
                    item.set("xmdd001", nvl(getValueIgnoreCase(row, "xmdd001")));
                    item.set("xmdd006", nvl(getValueIgnoreCase(row, "xmdd006")));
                    item.set("undqty", nvl(getValueIgnoreCase(row, "undqty")));
                    item.set("xmdd011", nvl(getValueIgnoreCase(row, "xmdd011")));
                    item.set("proddept", nvl(getValueIgnoreCase(row, "proddept"))); // 成本中心（imae035 → ooefl_t.ooefl003）
                    list.add(item);
                }
            }
            result.set("success", true);
            result.set("list", list);
            result.set("total", list.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * Excel 导入期初数据（前端解析 Excel 后提交 JSON rows）：批量 INSERT 表 K (A,B,C,D)。
     * 请求体：{ rows: [{ orderNo, orderSeq, itemNo, qty }] }
     */
    @PostMapping("/importOpeningData")
    @Transactional("secondTransactionManager")
    public JSONObject importOpeningData(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        Object rowsObj = request.get("rows");
        if (!(rowsObj instanceof List) || ((List<?>) rowsObj).isEmpty()) {
            result.set("success", false);
            result.set("message", "没有可导入的数据行");
            return result;
        }
        List<Map<String, Object>> valid = new ArrayList<>();
        StringBuilder err = new StringBuilder();
        int rowNo = 0;
        for (Object o : (List<?>) rowsObj) {
            rowNo++;
            if (!(o instanceof Map)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> r = (Map<String, Object>) o;
            String orderNo = getString(r, "orderNo");
            String orderSeq = getString(r, "orderSeq");
            String itemNo = getString(r, "itemNo");
            String qty = getString(r, "qty");
            if (isBlank(orderNo) || isBlank(itemNo) || isBlank(qty) || !isNumeric(qty)) {
                err.append("第").append(rowNo).append("行数据不完整或数量不是数字；");
                continue;
            }
            Map<String, Object> one = new HashMap<>();
            one.put("orderNo", orderNo);
            one.put("orderSeq", orderSeq);
            one.put("itemNo", itemNo);
            one.put("qty", qty);
            valid.add(one);
        }
        if (valid.isEmpty()) {
            result.set("success", false);
            result.set("message", err.length() > 0 ? err.toString() : "没有有效数据行");
            return result;
        }
        try {
            Map<String, Object> params = new HashMap<>();
            params.put("rows", valid);
            int inserted = orderMapper.batchInsertOpeningData(params);
            result.set("success", true);
            result.set("inserted", inserted);
            result.set("skipped", rowNo - valid.size());
            if (err.length() > 0) result.set("message", err.toString());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 销售预测模块左表（2026-12-06 新增）：查询预测数据表 xmdcuc_t。
     *
     * 与 /queryUnfinishedOrders 返回结构对齐（键名 xmdd*），前端复制版页面无需改列定义：
     *   单号 xmdddocno  = 'YL' || xmdcuc003(YYYY/MM/DD)（派生，不依赖新增单号列）
     *   序号 xmddseq    = xmdcucseq（项次）
     *   品号 xmdd001    = xmdcuc001；预测数量 xmdd006/undqty = xmdcuc004
     *   交期 xmdd011    = xmdcuc002（预计交货日，也是主键第 4 列，同项次不同交货日必须分别保留）；开单日 xmdadocdt = xmdcuc003
     * 预测数据没有出货/工单概念：xmdd014、wgrkqty 固定 0；不做 /queryUnfinishedOrders
     * 那种「按 300 条键批量查 sfaa_t 工单入库量」的两段式补值（预测本来就没有工单）。
     */
    @PostMapping("/queryForecastOrders")
    public JSONObject queryForecastOrders(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "xmddent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "xmddsite");
            if (isBlank(site)) site = "NBYL";

            Map<String, Object> params = new HashMap<>();
            params.put("xmddent", ent);
            params.put("xmddsite", site);
            // 单头条件空值不传，与 /queryUnfinishedOrders /queryBackupOrders 口径一致
            String[] keys = {"xmdddocno", "xmddseq", "xmdd001", "xmdd011_start", "xmdd011_end",
                    "xmdadocdt_start", "xmdadocdt_end", "imaal003", "ooag011", "imaf013", "prodDept",
                    "limit"}; // 2026-12-07：左表查询上限可配（默认5000），修复导入313行只显示300行
            for (String k : keys) {
                if (!isBlank(getString(request, k))) params.put(k, getString(request, k));
            }

            // 展开行数列(xmdcuc005)未同步前 SQL 不引用，探测一次并缓存；同步后自动带回 expandedRows
            detectXmdcucExpandedRows();
            List<Map<String, Object>> rows = orderMapper.queryForecastOrders(params);
            JSONArray list = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    item.set("xmdddocno", nvl(getValueIgnoreCase(row, "xmdddocno")));
                    item.set("xmdcucdocno", nvl(getValueIgnoreCase(row, "xmdcucdocno")));
                    item.set("xmddseq", nvl(getValueIgnoreCase(row, "xmddseq")));
                    item.set("xmdd001", nvl(getValueIgnoreCase(row, "xmdd001")));
                    item.set("xmdd006", nvl(getValueIgnoreCase(row, "xmdd006")));
                    item.set("xmdd014", nvl(getValueIgnoreCase(row, "xmdd014")));
                    item.set("undqty", nvl(getValueIgnoreCase(row, "undqty")));
                    item.set("xmdd011", nvl(getValueIgnoreCase(row, "xmdd011")));
                    item.set("xmdadocdt", nvl(getValueIgnoreCase(row, "xmdadocdt")));
                    item.set("imaal003", nvl(getValueIgnoreCase(row, "imaal003")));
                    item.set("gzcbl004", nvl(getValueIgnoreCase(row, "gzcbl004")));
                    item.set("proddept", nvl(getValueIgnoreCase(row, "proddept")));
                    // 2026-12-06：xmdcuc005 已改存计算后展开行数，SQL 别名 expandedRows；
                    // 主件品号不再从预测表读取（避免把 NUMBER 列当料号字符串），采购件成本中心只用计算请求里传入的 parentItem。
                    item.set("expandedRows", nvl(getValueIgnoreCase(row, "expandedRows")));
                    item.set("parentItem", "");
                    // 预测单没有客户/业务员/工单入库量，填空值保持前端列结构不变
                    item.set("customerName", "");
                    item.set("ooag011", "");
                    item.set("salesempno", "");
                    item.set("wgrkqty", "0");
                    item.set("wwrkqty", nvl(getValueIgnoreCase(row, "xmdd006")));
                    // wpsl 留空：左表 row-class 以 wpsl<=0 判「新增行」灰底，
                    // 预测单没有未排数量概念，传 0 会让所有行误标灰底；已计算行仍由 calculated-row 标色
                    item.set("wpsl", "");
                    item.set("source", "forecast");
                    list.add(item);
                }
            }
            result.set("success", true);
            result.set("list", list);
            result.set("total", list.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 2026-12-07 左表勾选删除：前端点「删除」只标记待删，点「保存」才调用本接口物理删除。
     * 按主键 (ent, site, seq, 预计交货日, 单号) 删 xmdcuc_t 预测行；
     * 同时删对应的 xmdduc_t 计算结果（按 015/016 或 docno/seq 定位），避免残留孤儿结果。
     * 参数：ent + rows[i].site / rows[i].seq / rows[i].deliveryDate / rows[i].docno。
     */
    @PostMapping("/deleteForecastRows")
    @Transactional("secondTransactionManager")
    public JSONObject deleteForecastRows(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        String ent = getString(request, "ent");
        if (isBlank(ent)) ent = "60";
        Object rowsObj = request.get("rows");
        if (!(rowsObj instanceof List) || ((List<?>) rowsObj).isEmpty()) {
            result.set("success", false);
            result.set("message", "没有要删除的行");
            return result;
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rowsObj;
        int deletedForecast = 0;
        int deletedCalc = 0;
        for (int from = 0; from < rows.size(); from += 200) {
            int to = Math.min(from + 200, rows.size());
            Map<String, Object> p = new HashMap<>();
            p.put("ent", ent);
            p.put("rows", rows.subList(from, to));
            deletedForecast += orderMapper.deleteForecastByKeys(p);
            for (Map<String, Object> r : rows.subList(from, to)) {
                Map<String, Object> d = new HashMap<>();
                d.put("ent", ent);
                d.put("site", strVal(r, "site"));
                d.put("docno", strVal(r, "docno"));
                d.put("seq", strVal(r, "seq"));
                deletedCalc += orderMapper.deleteXmdducBySeq(d);
            }
        }
        result.set("success", true);
        result.set("deleted", deletedForecast);
        result.set("deletedCalc", deletedCalc);
        System.out.println("[deleteForecastRows] 删除预测行=" + deletedForecast + " 计算结果行=" + deletedCalc);
        return result;
    }

    /**
     * 销售预测 Excel 导入（2026-12-06）：前端解析 Excel 后提交 JSON rows，批量写入 xmdcuc_t。
     *
     * 请求体：{ ent, site, rows: [{ seq, itemNo, qty, deliveryDate, orderDate, site }] }
     * 字段口径（用户确认）：
     *   seq=xmdcucseq（项次）、itemNo=xmdcuc001、qty=xmdcuc004；
     *   deliveryDate=xmdcuc002（预计交货日）、orderDate=xmdcuc003（开单日，可空，默认导入当天）；
     *   2026-12-07 单号新口径：docno = 'YL' + 当前日期(yyyyMMdd) + 3 位流水，每次导入取当日最大流水 +1，
     *   单号已加入主键（现主键含 ent/site/seq/预计交货日/单号），不同批次导入互不覆盖。
     *   2026-12-06：xmdcuc005 已改存「计算后展开行数」(NUMBER(5,0))，导入不再写该列；
     *   Excel 里的「主件品号」只作为请求级 parentItem 供采购件成本中心使用，不落库。
     * 重复处理：按主键 (ent, site, seq, 预计交货日, 单号) 相同的旧行先删再插；
     *           文件内部同主键只保留最后一行，前面的计入 skipped。
     */
    @PostMapping("/importForecastExcel")
    @Transactional("secondTransactionManager")
    public JSONObject importForecastExcel(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        Object rowsObj = request.get("rows");
        if (!(rowsObj instanceof List) || ((List<?>) rowsObj).isEmpty()) {
            result.set("success", false);
            result.set("message", "没有可导入的数据行");
            return result;
        }
        String ent = getString(request, "ent");
        if (isBlank(ent)) ent = "60";
        // 2026-12-06 口径：Excel「营运据点」可空，空则固定 NBYL；行级 site 也按此兜底，不让空据点进 xmdcuc_t
        String defaultSite = getString(request, "site");
        if (isBlank(defaultSite)) defaultSite = "NBYL";

        // 2026-12-07 单号：'YL' + 当前日期(yyyyMMdd) + 3 位流水；每次导入取当日最大流水 +1。
        // 单号加进主键后，不同批次导入各自独立，不会互相覆盖；开单日期仍单独写入 xmdcuc003。
        String docPrefix = "YL" + java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
        Map<String, Object> maxParam = new HashMap<>();
        maxParam.put("ent", ent);
        maxParam.put("prefix", docPrefix);
        maxParam.put("prefixLen", docPrefix.length());
        String maxNo = orderMapper.queryMaxForecastDocNo(maxParam);
        int serial = 0;
        if (!isBlank(maxNo)) {
            try { serial = Integer.parseInt(maxNo.trim()); } catch (NumberFormatException ignore) { serial = 0; }
        }
        String docno = docPrefix + String.format("%03d", serial + 1);
        System.out.println("[xmdcuc_t] 本次导入单号=" + docno + "（当日最大流水=" + maxNo + "）");

        // 业务键去重：按主键 (site, seq, 预计交货日, 单号) 只留最后一行，避免同一批 INSERT 撞主键
        Map<String, Map<String, Object>> valid = new LinkedHashMap<>();
        // 2026-12-07：保存结果逐行明细——clientId 由前端导入时生成，用于把成功/跳过结果精确匹配回暂存行
        Map<String, String> clientIdByKey = new HashMap<>();
        StringBuilder err = new StringBuilder();
        // 2026-12-07 诊断：区分「格式错误跳过」和「主键重复跳过」，用户反馈导入272条只显示211条时需定位
        StringBuilder dupDetail = new StringBuilder();
        int dupCount = 0;
        int rowNo = 0, skipped = 0;
        // 2026-12-07：逐行记录不能保存的原因，前端保存后回填到左表备注列（只显示不落库）
        JSONArray skippedDetails = new JSONArray();
        for (Object o : (List<?>) rowsObj) {
            rowNo++;
            if (!(o instanceof Map)) {
                skipped++;
                addSkippedDetail(skippedDetails, "", "", "", "第" + rowNo + "行：数据格式错误，非数据行");
                continue;
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> r = (Map<String, Object>) o;
            Object clientIdObj = r.get("clientId");
            String clientId = clientIdObj == null ? "" : String.valueOf(clientIdObj).trim();
            String seq = getStringAny(r, "seq", "orderSeq");
            String itemNo = getString(r, "itemNo");
            // 2026-12-06：Excel 的「主件品号」不再写 xmdcuc005（该列已改存展开行数），
            // 只在计算请求中透传给采购件成本中心口径；导入这里直接忽略，避免误写数字列 ORA-01722。
            String qty = getString(r, "qty");
            String deliveryDate = getStringAny(r, "deliveryDate", "xmdd011");
            String orderDate = getStringAny(r, "orderDate", "xmdadocdt");
            // 2026-12-06：开单日期可留空，按导入当天补全（前端已做同样兜底，这里防直接调接口/老版本前端）
            if (isBlank(orderDate)) orderDate = java.time.LocalDate.now().toString();
            String site = getString(r, "site");
            if (isBlank(site)) site = defaultSite;
            if (isBlank(seq) || !isNumeric(seq) || isBlank(itemNo) || isBlank(qty)
                    || !isNumeric(qty) || new java.math.BigDecimal(qty).compareTo(java.math.BigDecimal.ZERO) <= 0
                    || !isYyyyMmDd(deliveryDate) || !isYyyyMmDd(orderDate)) {
                String reason = "第" + rowNo + "行：项次/品号/数量/日期不完整或格式错误";
                err.append(reason).append("；");
                skipped++;
                addSkippedDetail(skippedDetails, clientId, seq, deliveryDate, reason);
                continue;
            }
            // 2026-12-07：单号为本次导入统一生成的 YL+yyyyMMdd+3位流水（已加入主键），
            // 按主键去重：同项次+同交货日+同单号保留最后一行；不同交货日/不同批次互不覆盖。
            String key = site.trim() + "|" + seq.trim() + "|" + deliveryDate.trim() + "|" + docno;
            if (valid.containsKey(key)) {
                skipped++;
                dupCount++;
                if (dupCount <= 10) dupDetail.append("项次").append(seq).append("/交货日").append(deliveryDate).append("；");
                // 2026-12-07：被覆盖的行也要把原因返回给前端，保存后标黄+备注，不再静默丢弃
                addSkippedDetail(skippedDetails, clientId, seq, deliveryDate,
                        "第" + rowNo + "行：同项次+交货日+单号重复，仅保留最后一行，本行未保存");
                continue;
            }
            clientIdByKey.put(key, clientId);
            Map<String, Object> one = new HashMap<>();
            one.put("ent", ent);
            one.put("site", site);
            one.put("seq", seq.trim());
            one.put("itemNo", itemNo.trim());
            one.put("qty", qty.trim());
            one.put("deliveryDate", deliveryDate);
            one.put("orderDate", orderDate);
            one.put("docno", docno);
            valid.put(key, one);
        }
        if (valid.isEmpty()) {
            result.set("success", false);
            result.set("message", err.length() > 0 ? err.toString() : "没有有效数据行");
            // 2026-12-07：即使全部行都不能保存，也要返回逐行原因，前端保留并标黄、备注显示原因
            result.set("inserted", 0);
            result.set("skipped", skipped);
            result.set("duplicateSkipped", dupCount);
            result.set("skippedDetails", skippedDetails);
            result.set("savedClientIds", new JSONArray());
            return result;
        }
        try {
            // 2026-12-06：xmdcuc005 是计算回写的展开行数(NUMBER)，导入不再按主件品号探测/写入；
            // 这里只写 001~004 + docno，列存在与否都不影响导入，避免字符串写数字列 ORA-01722。
            List<Map<String, Object>> rows = new ArrayList<>(valid.values());
            final int BATCH = 200;
            int[] removed = {0};
            for (int from = 0; from < rows.size(); from += BATCH) {
                int to = Math.min(from + BATCH, rows.size());
                Map<String, Object> p = new HashMap<>();
                p.put("ent", ent);
                p.put("rows", rows.subList(from, to));
                removed[0] += orderMapper.deleteForecastByKeys(p);
                orderMapper.batchInsertForecast(p);
            }
            result.set("success", true);
            result.set("inserted", rows.size());
            result.set("replaced", removed[0]);
            result.set("skipped", skipped);
            result.set("duplicateSkipped", dupCount); // 2026-12-07：拆分「主键重复」与「格式错误」跳过数
            // 2026-12-07：逐行返回保存结果——成功 clientId 列表 + 跳过原因明细，
            // 前端据此移除成功行、把不能保存的行标黄并在备注列显示原因（备注只显示不落库）。
            result.set("skippedDetails", skippedDetails);
            JSONArray savedClientIds = new JSONArray();
            for (Map<String, Object> savedRow : rows) {
                String savedKey = String.valueOf(savedRow.get("site")).trim() + "|"
                        + String.valueOf(savedRow.get("seq")).trim() + "|"
                        + String.valueOf(savedRow.get("deliveryDate")).trim() + "|" + docno;
                String savedClientId = clientIdByKey.get(savedKey);
                if (savedClientId != null && !savedClientId.isEmpty()) savedClientIds.add(savedClientId);
            }
            result.set("savedClientIds", savedClientIds);
            if (dupCount > 0) {
                System.out.println("[importForecastExcel] 主键重复跳过 " + dupCount + " 行：" + dupDetail
                        + (dupCount > 10 ? "…" : ""));
            }
            if (err.length() > 0) result.set("message", err.toString());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /** 2026-12-07：构造单条跳过明细，clientId 用于前端匹配本次导入的暂存行并回填备注 */
    private void addSkippedDetail(JSONArray arr, String clientId, String seq, String deliveryDate, String reason) {
        JSONObject d = new JSONObject();
        d.set("clientId", clientId == null ? "" : clientId);
        d.set("seq", seq == null ? "" : seq);
        d.set("deliveryDate", deliveryDate == null ? "" : deliveryDate);
        d.set("reason", reason);
        arr.add(d);
    }

    /** 校验 YYYY-MM-DD 文本（Excel 导入用；只做格式与基本日期合法性校验） */
    private boolean isYyyyMmDd(String s) {
        if (isBlank(s)) return false;
        String v = s.trim();
        if (!v.matches("\\d{4}-\\d{2}-\\d{2}")) return false;
        try {
            java.time.LocalDate.parse(v);
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    @PostMapping("/queryBackupOrders")
    public JSONObject queryBackupOrders(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String psabent = getString(request, "psabent");
            if (isBlank(psabent)) psabent = "60";
            String psabsite = getString(request, "psabsite");
            if (isBlank(psabsite)) psabsite = "NBYL";

            Map<String, Object> params = new HashMap<>();
            params.put("psabent", psabent);
            params.put("psabsite", psabsite);
            if (!isBlank(getString(request, "psabdocno"))) params.put("psabdocno", getString(request, "psabdocno"));
            if (!isBlank(getString(request, "psabseq"))) params.put("psabseq", getString(request, "psabseq"));
            if (!isBlank(getString(request, "psab001"))) params.put("psab001", getString(request, "psab001"));
            if (!isBlank(getString(request, "psab003_start"))) params.put("psab003_start", getString(request, "psab003_start"));
            if (!isBlank(getString(request, "psab003_end"))) params.put("psab003_end", getString(request, "psab003_end"));
            if (!isBlank(getString(request, "imaal003"))) params.put("imaal003", getString(request, "imaal003"));
            if (!isBlank(getString(request, "prodDept"))) params.put("prodDept", getString(request, "prodDept"));

            List<Map<String, Object>> rows = orderMapper.queryBackupOrders(params);
            JSONArray list = new JSONArray();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    JSONObject item = new JSONObject();
                    // 键名与订单来源对齐，复用左表列定义与点击联动（onUnfinishedRowClick）
                    item.set("xmdddocno", nvl(getValueIgnoreCase(row, "psabdocno")));  // 备单号（对应订单号）
                    item.set("xmddseq", nvl(getValueIgnoreCase(row, "psabseq")));      // 备单序号（对应订单序号）
                    item.set("xmdd001", nvl(getValueIgnoreCase(row, "psab001")));      // 品号
                    item.set("xmdd006", nvl(getValueIgnoreCase(row, "psab005")));      // 订单量(psab005)
                    item.set("xmdd014", nvl(getValueIgnoreCase(row, "psab006")));      // 已出货量(psab006)
                    item.set("undqty", nvl(getValueIgnoreCase(row, "undqty")));        // 未交量 = psab005 - psab006
                    item.set("xmdd011", nvl(getValueIgnoreCase(row, "psab003")));      // 订单交期(psab003)
                    item.set("imaal003", nvl(getValueIgnoreCase(row, "imaal003")));    // 品名
                    item.set("ooag011", nvl(getValueIgnoreCase(row, "ooag011")));      // 业务员（psaa_t.psaa001 → ooag_t.ooag011）
                    item.set("proddept", nvl(getValueIgnoreCase(row, "proddept")));    // 成本中心（imae035 → ooefl_t.ooefl003）
                    list.add(item);
                }
            }

            result.set("success", true);
            result.set("list", list);
            result.set("total", list.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 物料请购追踪：查询请购单身及采购/收货明细，并基于 需求日期 / 收货数量(pmdt020) / 最后一次收货日期(pmdsdocdt)
     * 计算每行（请购单号+请购序号）的到货延期状态与延误天数。
     * 前端 POST /queryMaterialRequisitionTracking
     * 请求体：{ token, ent(默认60), site(默认NBYL), lang(默认zh_CN),
     *          reqNo, itemNo, poNo, buyerName, supplierCode, supplierName, itemName, spec,
     *          purchaseDateStart, purchaseDateEnd(采购日期起止区间),
     *          warningDays(默认7), onlyOpenQty(只看未交>0,默认true) }
     * 返回：{ success, data:[...], total }
     * 字段（Part 一 全部列 + 计算列 状态/延误天数）：
     *   来源单号/审核日期/请购单备注(pmda022,委外为空)/请购单号/请购号/请购物料/品名/规格/计划员/需求日期/行状态/
     *   采购单号/采购日期/采购序号/采购项序/采购员/供应商/供应商名称/
     *   请购需求数量/采购数量/分批采购数/已收货数量(pmdo015)/验退数量/
     *   已入库数量(pmdo019)/已收货未入库数量(stockin_n=已收货-已入库)/
     *   收货数量(pmdt020)/最后一次收货日期(pmdsdocdt)/已请未转量/采购未交量/结案类型(pmdn045)/状态/延误天数
     * 数据来源两分支 UNION：①请购单 pmdb→pmdp；②委外工单 sfaa_t(sfaa057='2',pmdp003=工单号,
     *   采购类别 pmdl005=2/5)——请购单号列=工单号、请购号=空、审核日期=sfaa019、需求日期=sfaa020、
     *   请购需求数量=sfaa012、来源单号=sfaa022||'-'||sfaa023
     * 延期状态规则（按 采购单+采购序号 统计收货：收货数量=pmdt020 聚合、最后收货日=pmdsdocdt）：
     *   已交付(收货数量>=请购需求数量):
     *     最后一次收货日期>需求日期 → 延期(延误天数=最后收货日-需求日)，否则 按期
     *   未交付(收货数量<请购需求数量):
     *     最后一次收货日期>需求日期 → 延期(延误天数=最后收货日-需求日)
     *     或 当前日期>需求日期(已逾期且无合格收货) → 延期(延误天数=当前日-需求日)
     *     或 (需求日期-当前日期)<预警天数 → 即将到期
     *     否则 执行中
     *     否则 → 执行中
     */
    @PostMapping("/queryMaterialRequisitionTracking")
    public JSONObject queryMaterialRequisitionTracking(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";
            String lang = getString(request, "lang");
            if (isBlank(lang)) lang = "zh_CN";

            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            params.put("lang", lang);
            // 最多返回记录条数：前端可手动录入，默认 5000，上限 10000（防止全量返回拖垮浏览器）
            int rowLimit = 5000;
            Object rlObj = request.get("rowLimit");
            if (rlObj != null && !String.valueOf(rlObj).trim().isEmpty()) {
                try {
                    int v = Integer.parseInt(String.valueOf(rlObj).trim());
                    if (v > 0) rowLimit = Math.min(v, 10000);
                } catch (Exception ignore) {}
            }
            params.put("rowLimit", rowLimit);
            putIfNotBlank(params, request, "reqNo");
            putIfNotBlank(params, request, "itemNo");
            putIfNotBlank(params, request, "poNo");
            putIfNotBlank(params, request, "buyerName");
            putIfNotBlank(params, request, "supplierCode");
            putIfNotBlank(params, request, "supplierName");
            putIfNotBlank(params, request, "itemName");
            putIfNotBlank(params, request, "spec");
            putIfNotBlank(params, request, "purchaseDateStart");
            putIfNotBlank(params, request, "purchaseDateEnd");
            putIfNotBlank(params, request, "reqDateStart");
            putIfNotBlank(params, request, "reqDateEnd");
            putIfNotBlank(params, request, "needDateStart");
            putIfNotBlank(params, request, "needDateEnd");
            putIfNotBlank(params, request, "sourceNo");
            // 品名/规格为模糊查询：预拼 %关键字%（转义用户输入里的 % _ \，配合 SQL 的 ESCAPE '\'）
            putLike(params, request, "itemName");
            putLike(params, request, "spec");
            // 执行计划选择（实测各场景最优）：
            //   nl    = 有 料号/请购单号 筛选，或无任何筛选 → 请购单身索引驱动（0.2~8s，否则 hash 10~20s）
            //   buyer = 只按采购员筛（无料号/单号）→ 采购员驱动，从 ooag 姓名反查(需 pmdl002 索引)，实测最优
            //   auto  = 其他筛选（供应商/品名/日期等）→ 交给优化器
            boolean hasItem = !isBlank(getString(request, "itemNo"));
            boolean hasReq = !isBlank(getString(request, "reqNo"));
            boolean hasBuyer = !isBlank(getString(request, "buyerName"));
            boolean hasOther = !isBlank(getString(request, "poNo"))
                || !isBlank(getString(request, "supplierCode"))
                || !isBlank(getString(request, "supplierName")) || !isBlank(getString(request, "itemName"))
                || !isBlank(getString(request, "spec")) || !isBlank(getString(request, "purchaseDateStart"))
                || !isBlank(getString(request, "purchaseDateEnd")) || !isBlank(getString(request, "reqDateStart"))
                || !isBlank(getString(request, "reqDateEnd")) || !isBlank(getString(request, "sourceNo"));
            // 品名/规格是模糊匹配(imaal LIKE)，同样适合 NL 索引驱动（逐行探测 + 凑满 500 即停）
            boolean hasName = !isBlank(getString(request, "itemName")) || !isBlank(getString(request, "spec"));
            // 不看未转采购的请购单（默认 true）：请购单身 pmdb049>0；委外工单须有对应采购单
            String exclNotTrans = getString(request, "excludeNotTransferred");
            boolean excludeNotTransferred = isBlank(exclNotTrans)
                || "true".equalsIgnoreCase(exclNotTrans) || "1".equals(exclNotTrans) || "Y".equalsIgnoreCase(exclNotTrans);
            params.put("excludeNotTransferred", excludeNotTransferred);
            String planMode;
            if (hasItem || hasReq || hasName) planMode = "nl";
            else if (hasBuyer) planMode = "buyer";
            // 无筛选 + 不看未转采：pmdb049>0 让正序扫描需跳过大量历史未转采行（实测 10.5s），
            // 改用倒序索引扫描（nlDesc），从最新单号开始凑满 rowLimit
            else if (!hasOther) planMode = excludeNotTransferred ? "nlDesc" : "nl";
            else planMode = "auto";
            params.put("planMode", planMode);
            // 委外分支计划：nl 模式（无条件/料号/单号/品名/规格）下从委外采购单(pmdl005 2/5)驱动，
            // 走 PMDL_N 索引，避免对 sfaa(76万)/pmdp(156万)/pmdt(294万聚合) 全量 hash join（实测 2.5s → 30ms）
            // 委外分支：nl 模式统一走 pmdl 驱动（稳定 5~220ms；默认计划在 70ms~2.5s 间抖动，属 hash 计划偶发）
            boolean noFilter = !hasItem && !hasReq && !hasBuyer && !hasOther;
            params.put("subPlan", ("nl".equals(planMode) || "nlDesc".equals(planMode) || noFilter) ? "pmdl" : "");
            // 只看未交数量>0（默认 true）：只看 采购未交量>0 的行，
            // 即 分批采购数-已收货数量+验退+在途 <= 0（分批采购数<=已收货数量）的行不查看，
            // 不再由「已请未转量>0」单独把已收完的请购行带出来
            String onlyOpen = getString(request, "onlyOpenQty");
            boolean onlyOpenQty = isBlank(onlyOpen)
                || "true".equalsIgnoreCase(onlyOpen) || "1".equals(onlyOpen) || "Y".equalsIgnoreCase(onlyOpen);
            params.put("onlyOpenQty", onlyOpenQty);
            // 不看已结案请购单（默认 true）：行状态 pmdb032 结案码 2=正常结案 3=长结 4=短结。
            // 此前控制器漏读该开关，导致前端取消勾选也恒过滤结案行（如 pmdb032='4' 的 YLP404-210800002 查不到）
            String exclClosed = getString(request, "excludeClosed");
            boolean excludeClosed = isBlank(exclClosed)
                || "true".equalsIgnoreCase(exclClosed) || "1".equals(exclClosed) || "Y".equalsIgnoreCase(exclClosed);
            params.put("excludeClosed", excludeClosed);

            // 未交筛选是否拆成 req/po 两个互斥 SQL（按已请未转量划分，两分支都要求 采购未交量>0）。
            // 2026-11-08 部署实测：拆分无收益且无筛选路径明显回退（buyer 0.39s→0.52s、无筛选 2.7s→10.3s，
            // 其中 po 分支因命中率低几乎全表扫描占 10.1s），故默认关闭，走单条 SQL。
            // 保留 openSplit=on/1/Y 开关，便于同一部署上做 A/B 复测，无需重新发版。
            String openSplit = getString(request, "openSplit");
            boolean splitOpen = "on".equalsIgnoreCase(openSplit) || "1".equals(openSplit) || "Y".equalsIgnoreCase(openSplit);

            int warningDays = 7;
            String wd = getString(request, "warningDays");
            if (!isBlank(wd)) {
                try { warningDays = Integer.parseInt(wd.trim()); } catch (Exception ignore) {}
            }

            // 各分支独立 SQL，Java 侧合并；仅当显式 openSplit=on 且只看未交时才拆成 req/po 两个互斥 SQL。
            long tStart = System.currentTimeMillis();
            List<Map<String, Object>> mainRows = new ArrayList<>();
            long mainReqMs = 0;
            long mainPoMs = 0;
            if (onlyOpenQty && splitOpen) {
                Map<String, Object> reqParams = new HashMap<>(params);
                reqParams.put("openBranch", "req");
                long tReq = System.currentTimeMillis();
                List<Map<String, Object>> reqRows = dsdataMapper.queryRequisitionTrackingMain(reqParams);
                mainReqMs = System.currentTimeMillis() - tReq;
                if (reqRows != null) mainRows.addAll(reqRows);

                Map<String, Object> poParams = new HashMap<>(params);
                poParams.put("openBranch", "po");
                long tPo = System.currentTimeMillis();
                List<Map<String, Object>> poRows = dsdataMapper.queryRequisitionTrackingMain(poParams);
                mainPoMs = System.currentTimeMillis() - tPo;
                if (poRows != null) mainRows.addAll(poRows);
            } else {
                long tReq = System.currentTimeMillis();
                List<Map<String, Object>> allMainRows = dsdataMapper.queryRequisitionTrackingMain(params);
                mainReqMs = System.currentTimeMillis() - tReq;
                if (allMainRows != null) mainRows.addAll(allMainRows);
            }
            long tMain = System.currentTimeMillis();
            List<Map<String, Object>> subRows = dsdataMapper.queryRequisitionTrackingSub(params);
            long tSub = System.currentTimeMillis();
            System.out.println("[tracking] planMode=" + planMode
                + " splitOpen=" + splitOpen
                + " main=" + (tMain - tStart) + "ms(" + mainRows.size() + "行)"
                + " req=" + mainReqMs + "ms po=" + mainPoMs + "ms"
                + " sub=" + (tSub - tMain) + "ms(" + (subRows == null ? 0 : subRows.size()) + "行)"
                + " 筛选=" + buildFilterDesc(request));
            if (subRows == null) subRows = new ArrayList<>();
            List<Map<String, Object>> rows = new ArrayList<>(mainRows);
            rows.addAll(subRows);
            boolean truncated = rows.size() >= rowLimit;
            // 按单号合并排序后再截断，保证请购来源与委外工单来源都能在页面上露出（前端还会按状态重排）
            if (rows.size() > rowLimit) {
                rows.sort((a, b) -> {
                    for (String k : new String[]{"请购单号", "请购号", "采购单号", "采购序号", "采购项序"}) {
                        int c = compareCell(a.get(k), b.get(k));
                        if (c != 0) return c;
                    }
                    return 0;
                });
                rows = new ArrayList<>(rows.subList(0, rowLimit));
            }

            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
            Date today = new Date();
            // 按 (请购单号|请购序号) 聚合计算 状态/延误天数，避免逐行重复计算
            Map<String, JSONObject> lineAgg = new LinkedHashMap<>();
            for (Map<String, Object> r : rows) {
                String key = lineKey(r);
                if (lineAgg.containsKey(key)) continue;
                lineAgg.put(key, computeDelayStatus(r, warningDays, sdf, today));
            }
            for (Map<String, Object> r : rows) {
                JSONObject agg = lineAgg.get(lineKey(r));
                r.put("状态", agg == null ? "" : (agg.get("status") == null ? "" : agg.get("status").toString()));
                r.put("延误天数", agg == null ? null : agg.get("delayDays"));
            }

            // 排序：延期 > 即将到期 > 执行中 > 按期，同状态按延误天数降序、需求日期升序，便于追踪预警
            final Map<String, Integer> statusPriority = new LinkedHashMap<>();
            statusPriority.put("延期", 0);
            statusPriority.put("即将到期", 1);
            statusPriority.put("执行中", 2);
            statusPriority.put("按期", 3);
            rows.sort((a, b) -> {
                int pa = statusPriority.getOrDefault(String.valueOf(a.get("状态")), 9);
                int pb = statusPriority.getOrDefault(String.valueOf(b.get("状态")), 9);
                if (pa != pb) return Integer.compare(pa, pb);
                long da = toLong(a.get("延误天数"));
                long db = toLong(b.get("延误天数"));
                if (da != db) return Long.compare(db, da);
                String ra = String.valueOf(a.get("需求日期") == null ? "" : a.get("需求日期"));
                String rb = String.valueOf(b.get("需求日期") == null ? "" : b.get("需求日期"));
                return ra.compareTo(rb);
            });

            result.set("success", true);
            result.set("data", rows);
            result.set("total", rows.size());
            result.set("truncated", truncated);
            // 返回分支耗时，便于优化前后用同一请求做 A/B 复测（前端不使用也不受影响）
            JSONObject timing = new JSONObject();
            timing.set("mainReqMs", mainReqMs);
            timing.set("mainPoMs", mainPoMs);
            timing.set("subMs", tSub - tMain);
            timing.set("splitOpen", splitOpen);
            timing.set("totalMs", System.currentTimeMillis() - tStart);
            result.set("timing", timing);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", "查询物料请购追踪失败: " + e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            System.out.println("[queryMaterialRequisitionTracking] 异常: " + e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /** 性能日志用：拼出本次请求的筛选条件描述 */
    private static String buildFilterDesc(Map<String, Object> request) {
        StringBuilder sb = new StringBuilder();
        for (String k : new String[]{"reqNo", "itemNo", "poNo", "buyerName", "supplierCode", "supplierName",
                "itemName", "spec", "purchaseDateStart", "purchaseDateEnd", "reqDateStart", "reqDateEnd",
                "needDateStart", "needDateEnd",
                "sourceNo", "rowLimit", "onlyOpenQty", "excludeClosed", "excludeNotTransferred"}) {
            Object v = request.get(k);
            if (v != null && !String.valueOf(v).trim().isEmpty()) {
                sb.append(k).append('=').append(v).append(' ');
            }
        }
        return sb.toString().trim();
    }

    /** 合并排序用：空值排最后；数值(含字符串型数字)按数值比较，否则按字符串比较 */
    private static int compareCell(Object a, Object b) {
        if (a == null && b == null) return 0;
        if (a == null) return 1;
        if (b == null) return -1;
        String sa = String.valueOf(a).trim();
        String sb = String.valueOf(b).trim();
        try {
            java.math.BigDecimal da = new java.math.BigDecimal(sa);
            java.math.BigDecimal db2 = new java.math.BigDecimal(sb);
            return da.compareTo(db2);
        } catch (Exception notNum) {
            return sa.compareTo(sb);
        }
    }

    /**
     * 前端 POST /updateRequisitionReply
     * 保存「采购回复备注」：更新采购单 pmdn_t 的自定义字段 pmdnud002。
     * 请求体：{ token, ent(默认60), poNo(采购单号,必填), poSeq(采购序号,必填), reply(备注内容,可为空串) }
     * 返回：{ success, updated(影响行数) }
     */
    @PostMapping("/updateRequisitionReply")
    @Transactional("secondTransactionManager")
    public JSONObject updateRequisitionReply(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String poNo = getString(request, "poNo");
            String poSeq = getString(request, "poSeq");
            String reply = getString(request, "reply");
            String operatorName = getString(request, "operatorName");
            if (isBlank(poNo) || isBlank(poSeq)) {
                result.set("success", false);
                result.set("message", "采购单号/采购序号不能为空");
                return result;
            }
            // 权限已放开：所有 tiptop 用户均可修改全部记录的「采购回复备注」。
            // operatorName 不再与采购员比对拦截，仅记录操作日志。
            if (!isBlank(operatorName)) {
                System.out.println("[updateRequisitionReply] 操作人=" + operatorName + " 采购单=" + poNo.trim() + "-" + poSeq.trim());
            }
            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("poNo", poNo.trim());
            params.put("poSeq", poSeq.trim());
            params.put("reply", reply == null ? "" : reply);
            int n = dsdataMapper.updateRequisitionReply(params);
            result.set("success", n > 0);
            result.set("updated", n);
            if (n == 0) result.set("message", "未找到对应的采购单行(pmdn_t)，未更新");
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", "保存采购回复备注失败: " + e.getMessage());
            System.out.println("[updateRequisitionReply] 异常: " + e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 前端 POST /importRequisitionReply
     * 批量导入 Excel 更新「采购回复备注」：按 ent+采购单号+采购序号 定位 pmdn_t.pmdnud002。
     * 请求体：{ token, ent(默认60), operatorName(当前账号中文名), rows:[{poNo,poSeq,reply}] }
     * 返回：{ success, updated, skipped:[{poNo,poSeq,reason}] }
     */
    @PostMapping("/importRequisitionReply")
    @Transactional("secondTransactionManager")
    public JSONObject importRequisitionReply(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            Object rowsObj = request.get("rows");
            List<Map<String, Object>> rows = rowsObj instanceof List ? (List<Map<String, Object>>) rowsObj : new ArrayList<>();
            int updated = 0;
            List<Map<String, Object>> skipped = new ArrayList<>();
            for (Map<String, Object> r : rows) {
                String poNo = String.valueOf(r.get("poNo") == null ? "" : r.get("poNo")).trim();
                String poSeq = String.valueOf(r.get("poSeq") == null ? "" : r.get("poSeq")).trim();
                String reply = r.get("reply") == null ? "" : String.valueOf(r.get("reply"));
                if (poNo.isEmpty() || poSeq.isEmpty()) {
                    skipped.add(buildSkip(poNo, poSeq, "采购单号/采购序号为空"));
                    continue;
                }
                // 权限已放开：所有 tiptop 用户均可更新（与页面手动保存口径一致），不再按采购员跳过
                Map<String, Object> params = new HashMap<>();
                params.put("ent", ent);
                params.put("poNo", poNo);
                params.put("poSeq", poSeq);
                params.put("reply", reply);
                int n = dsdataMapper.updateRequisitionReply(params);
                if (n > 0) updated++;
                else skipped.add(buildSkip(poNo, poSeq, "未找到对应采购单行"));
            }
            result.set("success", true);
            result.set("updated", updated);
            result.set("skipped", skipped);
            result.set("message", "成功更新 " + updated + " 行，跳过 " + skipped.size() + " 行");
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", "导入失败: " + e.getMessage());
            System.out.println("[importRequisitionReply] 异常: " + e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    private Map<String, Object> buildSkip(String poNo, String poSeq, String reason) {
        Map<String, Object> m = new HashMap<>();
        m.put("poNo", poNo);
        m.put("poSeq", poSeq);
        m.put("reason", reason);
        return m;
    }

    /**
     * 前端 POST /diagTrackingDb（性能诊断用，只读）
     * 返回请购追踪相关表（pmdb/pmdp/pmdo/pmdn/pmdt/pmda/pmdl/sfaa）的索引列与行数统计，
     * 用于分析主查询执行计划劣化原因（如 pmdp003 缺索引、统计信息陈旧）。
     */
    @PostMapping("/diagTrackingDb")
    public JSONObject diagTrackingDb(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            result.set("indexes", dsdataMapper.diagIndexes());
            result.set("tables", dsdataMapper.diagTables());
            result.set("session", dsdataMapper.diagSession());
            result.set("privs", dsdataMapper.diagPrivs());
            result.set("synonyms", dsdataMapper.diagSynonyms());
            result.set("indexTablespaces", dsdataMapper.diagIndexTablespaces());
            String dEnt = getString(request, "ent");
            String dSite = getString(request, "site");
            result.set("outsourceDates", dsdataMapper.diagOutsourceDates(isBlank(dEnt) ? "60" : dEnt.trim(), isBlank(dSite) ? "NBYL" : dSite.trim()));
            result.set("notTransferredReqs", dsdataMapper.diagNotTransferredReqs(isBlank(dEnt) ? "60" : dEnt.trim(), isBlank(dSite) ? "NBYL" : dSite.trim()));
            result.set("sfaaDateComments", dsdataMapper.diagSfaaDateComments());
            result.set("success", true);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
        }
        return result;
    }

    /**
     * 诊断：验证「收货数量 vs 已收货数量」差 2 倍是否因 pmdt 漏加采购项序(pmdt003)过滤。
     * 返回两种口径汇总不一致的采购行样本，可传 poNo/poSeq 进一步看明细。
     */
    @PostMapping("/diagReceiveCompare")
    public JSONObject diagReceiveCompare(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            result.set("mismatch", dsdataMapper.diagReceiveCompare(ent));
            String poNo = getString(request, "poNo");
            String poSeq = getString(request, "poSeq");
            if (!isBlank(poNo) && !isBlank(poSeq)) {
                result.set("detail", dsdataMapper.diagReceiveDetail(ent, poNo.trim(), poSeq.trim()));
            }
            if (!isBlank(poNo)) {
                result.set("pmdpRows", dsdataMapper.diagPmdpRows(ent, poNo.trim()));
                result.set("pmdoRows", dsdataMapper.diagPmdoRows(ent, poNo.trim()));
                result.set("pmdlRow", dsdataMapper.diagPmdlRows(ent, poNo.trim()));
                // 顺带反查请购单身（pmdp003 是请购单号）
                Object reqNoObj = null;
                List<Map<String, Object>> pmdpRows = dsdataMapper.diagPmdpRows(ent, poNo.trim());
                if (!pmdpRows.isEmpty()) reqNoObj = pmdpRows.get(0).get("REQ_NO");
                if (reqNoObj != null && !String.valueOf(reqNoObj).trim().isEmpty()) {
                    result.set("pmdbRows", dsdataMapper.diagPmdbRows(ent, String.valueOf(reqNoObj).trim()));
                }
                result.set("reqFuzzy", dsdataMapper.diagReqFuzzy());
                result.set("pmdbPrefix", dsdataMapper.diagPmdbPrefix());
                Object reqNoChain = reqNoObj;
                if (reqNoChain != null && !String.valueOf(reqNoChain).trim().isEmpty()) {
                    String siteChain = getString(request, "site") == null ? "NBYL" : getString(request, "site").trim();
                    result.set("joinChain", dsdataMapper.diagJoinChain(ent, siteChain, String.valueOf(reqNoChain).trim()));
                    String langChain = getString(request, "lang");
                    result.set("mainReplica", dsdataMapper.diagMainReplica(ent, siteChain, String.valueOf(reqNoChain).trim(), isBlank(langChain) ? "zh_CN" : langChain.trim()));
                }
            }
            result.set("success", true);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
        }
        return result;
    }

    @PostMapping("/queryRequisitionReceiveDetail")
    public JSONObject queryRequisitionReceiveDetail(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String ent = getString(request, "ent");
            if (isBlank(ent)) ent = "60";
            String site = getString(request, "site");
            if (isBlank(site)) site = "NBYL";

            String poNo = getString(request, "poNo");
            String poSeq = getString(request, "poSeq");
            if (isBlank(poNo) || isBlank(poSeq)) {
                result.set("success", true);
                result.set("data", new ArrayList<>());
                result.set("total", 0);
                return result;
            }

            Map<String, Object> params = new HashMap<>();
            params.put("ent", ent);
            params.put("site", site);
            params.put("poNo", poNo);
            params.put("poSeq", poSeq);
            String poSeq1 = getString(request, "poSeq1");
            if (!isBlank(poSeq1)) params.put("poSeq1", poSeq1.trim());

            List<Map<String, Object>> rows = dsdataMapper.queryReceiveDetail(params);
            if (rows == null) rows = new ArrayList<>();
            result.set("success", true);
            result.set("data", rows);
            result.set("total", rows.size());
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", "查询收货/检验明细失败: " + e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
            System.out.println("[queryRequisitionReceiveDetail] 异常: " + e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    private String lineKey(Map<String, Object> r) {
        Object d = getValueIgnoreCase(r, "请购单号");
        Object s = getValueIgnoreCase(r, "请购号");
        return (d == null ? "" : String.valueOf(d)) + "|" + (s == null ? "" : String.valueOf(s));
    }

    private JSONObject computeDelayStatus(Map<String, Object> r, int warningDays, SimpleDateFormat sdf, Date today) {
        JSONObject agg = new JSONObject();
        BigDecimal reqQty = toBigDecimal(getValueIgnoreCase(r, "请购需求数量"));
        BigDecimal recvQty = toBigDecimal(getValueIgnoreCase(r, "pmdt020"));
        Object rd = getValueIgnoreCase(r, "需求日期");
        Object lr = getValueIgnoreCase(r, "最后一次收货日期");
        String reqDateStr = rd == null ? null : String.valueOf(rd).trim();
        String lastRecvStr = lr == null ? null : String.valueOf(lr).trim();
        boolean delivered = reqQty != null && recvQty != null && recvQty.compareTo(reqQty) >= 0;

        Long lastRecvDays = null;   // 最后收货日 - 需求日（>0 表示晚于需求日）
        Long todayMinusReq = null;  // 当前日 - 需求日（>0 表示已过需求日）
        try {
            if (reqDateStr != null && !reqDateStr.isEmpty()) {
                Date reqDate = sdf.parse(reqDateStr);
                if (lastRecvStr != null && !lastRecvStr.isEmpty()) {
                    lastRecvDays = dayDiff(reqDate, sdf.parse(lastRecvStr));
                }
                todayMinusReq = dayDiff(reqDate, today);
            }
        } catch (Exception ignore) {}

        String status;
        int delayDays = 0;
        if (delivered) {
            if (lastRecvDays != null && lastRecvDays > 0) {
                status = "延期"; delayDays = lastRecvDays.intValue();
            } else {
                status = "按期"; delayDays = 0;
            }
        } else {
            if (lastRecvDays != null && lastRecvDays > 0) {
                status = "延期"; delayDays = lastRecvDays.intValue();
            } else if (todayMinusReq != null && todayMinusReq > 0) {
                // 已逾期但无合格收货记录 → 延期
                status = "延期"; delayDays = todayMinusReq.intValue();
            } else if (todayMinusReq != null && todayMinusReq < warningDays) {
                // 距离需求日进入预警窗口（含未到期但临近）
                status = "即将到期"; delayDays = 0;
            } else {
                status = "执行中"; delayDays = 0;
            }
        }
        agg.set("status", status);
        agg.set("delayDays", delayDays);
        return agg;
    }

    private long dayDiff(Date a, Date b) {
        return (b.getTime() - a.getTime()) / 86400000L;
    }

    private long toLong(Object v) {
        BigDecimal b = toBigDecimal(v);
        return b == null ? 0L : b.longValue();
    }

    /** 将日期对象格式化为 yyyy-MM-dd；null 或非日期返回空串 */
    private String formatDate(Object val) {
        if (val == null) {
            return "";
        }
        if (val instanceof java.util.Date) {
            return new SimpleDateFormat("yyyy-MM-dd").format((java.util.Date) val);
        }
        return String.valueOf(val);
    }

    /**
     * 临时诊断端点：Oracle 版本 & 行比较语法兼容性。
     * GET /diag/oracleInfo  —— 用完即删，不进生产。
     */
    @GetMapping("/diag/oracleInfo")
    public JSONObject diagOracleInfo() {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> ver = dsdataMapper.diagOracleVersion();
            Map<String, Object> inst = dsdataMapper.diagOracleInstanceVersion();
            Map<String, Object> rowcmp = dsdataMapper.diagRowCompareSyntax();
            result.set("banner", ver);
            result.set("instanceVersion", inst);
            result.set("rowCompareSyntax", rowcmp);
            result.set("success", true);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /**
     * 临时诊断端点：查 sfakuc_t 的触发器/约束/索引/统计，用于判断 APPEND 直路径插入是否会被 Oracle 忽略。
     * GET /diag/sfakucMeta  —— 用完即删，不进生产。
     */
    @GetMapping("/diag/sfakucMeta")
    public JSON diagSfakucMeta() {
        JSONObject result = new JSONObject();
        try {
            org.springframework.jdbc.core.JdbcTemplate jt = new org.springframework.jdbc.core.JdbcTemplate(secondDataSource);
            result.set("triggers", jt.queryForList(
                    "SELECT owner, trigger_name, status, triggering_event FROM all_triggers WHERE table_name = 'SFAKUC_T' ORDER BY owner, trigger_name"));
            result.set("constraints", jt.queryForList(
                    "SELECT owner, constraint_name, constraint_type, status FROM all_constraints WHERE table_name = 'SFAKUC_T' ORDER BY constraint_type, owner, constraint_name"));
            result.set("indexes", jt.queryForList(
                    "SELECT owner, index_name, uniqueness FROM all_indexes WHERE table_name = 'SFAKUC_T' ORDER BY owner, index_name"));
            result.set("tableStats", jt.queryForList(
                    "SELECT owner, table_name, num_rows, partitioned, blocks, pct_free FROM all_tables WHERE table_name = 'SFAKUC_T' ORDER BY owner"));
            result.set("pkColumns", jt.queryForList(
                    "SELECT cc.owner, cc.constraint_name, cc.column_name, cc.position "
                    + "FROM all_cons_columns cc JOIN all_constraints c ON cc.owner=c.owner AND cc.constraint_name=c.constraint_name "
                    + "WHERE cc.table_name = 'SFAKUC_T' AND c.constraint_type = 'P' ORDER BY cc.position"));
            result.set("fkReferencing", jt.queryForList(
                    "SELECT owner, table_name, constraint_name FROM all_constraints "
                    + "WHERE r_constraint_name = 'SFAKUC_PK' ORDER BY owner, table_name"));
            result.set("dupByNewPk", jt.queryForList(
                    "SELECT * FROM (SELECT sfakucent, sfakucsite, sfakuc001, sfakuc002, sfakuc004, sfakuc005, "
                    + "sfakuc010, sfakuc0012, COUNT(*) AS cnt FROM sfakuc_t "
                    + "GROUP BY sfakucent, sfakucsite, sfakuc001, sfakuc002, sfakuc004, sfakuc005, sfakuc010, sfakuc0012 "
                    + "HAVING COUNT(*) > 1 ORDER BY cnt DESC) WHERE ROWNUM <= 20"));
            result.set("success", true);
        } catch (Exception e) {
            result.set("success", false);
            result.set("message", e.getMessage());
            result.set("cause", e.getCause() != null ? e.getCause().getMessage() : "");
        }
        return result;
    }

}
