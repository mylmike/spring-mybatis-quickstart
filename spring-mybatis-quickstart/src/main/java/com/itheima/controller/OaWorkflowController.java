package com.itheima.controller;

import cn.hutool.json.JSONObject;
import com.itheima.mapper.second.OaWorkflowMapper;
import com.itheima.service.OaWorkflowClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 车间计划排程「审核 / 取消审核」-> 泛微 OA 审核流程（workflowId 94021）。
 *
 * 两个按钮共用同一条流程，只靠主表 lb(类别) 区分：
 *   审核     -> lb=0 锁定
 *   取消审核 -> lb=1 解锁
 * lb 是 OA 主表 formtable_main_179 的下拉字段(fieldId 309332)，选项 0=锁定 / 1=解锁。
 *
 * 不改动既有 /saveSfahuc 主流程；前端在原保存成功后调用本接口。
 * 申请人/申请部门取自 ERP 组织主档：ooag_t.ooag014(OA 人员ID)、ooefl_t.ooefl005(OA 部门ID)。
 *
 * OA 表单字段（与流程设计器一致，顺序按表单 fieldOrder）：
 *   主表   sqr 申请人 / sqbm 申请部门 / sqrq 申请日期 / lb 类别
 *   明细表1 lydh 来源单号 / lyxh 来源序号 / gdh 工单号 / ph 品号
 *           pm 品名 / gg 规格 / kgrq 开工日期 / wgrq 完工日期
 *           scsl 生产数量 / yrksl 已入库数量 / yl 余量（三者都是 number(38,2)）
 *
 * 流程标题按 lb 区分：审核「车间计划排程审核申请」/ 取消审核「车间计划排程取消审核申请」。
 */
@RestController
public class OaWorkflowController {

    @Autowired
    private OaWorkflowMapper oaWorkflowMapper;

    @Autowired
    private OaWorkflowClient oaWorkflowClient;

    @Value("${oa.workflow.workflowId:94021}")
    private String workflowId;

    @Value("${oa.workflow.defaultEnt:60}")
    private String defaultEnt;

    /** 中文默认值放在 Java 源码里，避免 application.properties 的编码差异导致乱码 */
    @Value("${oa.workflow.auditTitle:车间计划排程审核申请}")
    private String auditTitle;

    @Value("${oa.workflow.cancelTitle:车间计划排程取消审核申请}")
    private String cancelTitle;

    /**
     * 入参: { token, userid, lb('0'审核 / '1'取消审核，缺省'1'), ent(可选，默认60), list:[勾选行] }
     * 每行: sourceOrderNo / sourceSeq / workOrderNo / itemNo / itemName / itemSpec / startDate / endDate
     *       / productionQty / stockInQty / balanceQty
     * 出参: { success, requestid, lb, requestName, message, ... }
     *
     * 保留旧路径 /cancelAuditToOa 以兼容尚未更新的前端。
     */
    @PostMapping({"/submitScheduleAuditToOa", "/cancelAuditToOa"})
    public JSONObject submitScheduleAuditToOa(@RequestBody Map<String, Object> request) {
        JSONObject result = new JSONObject();
        try {
            String userid = str(request.get("userid"));
            String ent = str(request.get("ent"));
            if (ent.isEmpty()) {
                ent = defaultEnt;
            }
            if (userid.isEmpty()) {
                fail(result, "缺少 userid（当前登录账号），无法定位 OA 申请人");
                return result;
            }
            // lb 类别：0=审核/锁定，1=取消审核/解锁；缺省按取消审核处理以兼容旧前端
            String lb = str(request.get("lb"));
            if (lb.isEmpty()) {
                lb = "1";
            }
            if (!"0".equals(lb) && !"1".equals(lb)) {
                fail(result, "lb(类别) 只能是 '0'(审核) 或 '1'(取消审核)，当前值：" + lb);
                return result;
            }
            Object listObj = request.get("list");
            if (!(listObj instanceof List) || ((List<?>) listObj).isEmpty()) {
                fail(result, "没有需要推送 OA 的勾选行");
                return result;
            }

            // 1) 取申请人/申请部门在 OA 侧的 ID
            Map<String, Object> params = new HashMap<>();
            params.put("username", userid);
            params.put("ent", ent);
            Map<String, Object> user = oaWorkflowMapper.queryOaUserDept(params);
            if (user == null) {
                fail(result, "账号 " + userid + " 在 ooag_t 未找到（ent=" + ent + "）");
                return result;
            }
            String oaUserId = any(user, "oaUserId");
            String oaDeptId = any(user, "oaDeptId");
            String userName = any(user, "userName");
            String deptName = any(user, "deptName");
            if (!oaUserId.matches("\\d+")) {
                fail(result, "账号 " + userid + " 的 ooag014（OA 人员ID）未维护或不是数字：'" + oaUserId + "'");
                return result;
            }
            if (!oaDeptId.matches("\\d+")) {
                fail(result, "账号 " + userid + " 所属部门的 ooefl005（OA 部门ID）未维护或不是数字：'" + oaDeptId + "'");
                return result;
            }

            // 2) 主表：申请人 / 申请部门 / 当前日期
            String today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE);
            List<OaWorkflowClient.Field> mainFields = new ArrayList<>();
            mainFields.add(new OaWorkflowClient.Field("sqr", oaUserId));
            mainFields.add(new OaWorkflowClient.Field("sqbm", oaDeptId));
            mainFields.add(new OaWorkflowClient.Field("sqrq", today));
            mainFields.add(new OaWorkflowClient.Field("lb", lb));

            // 3) 明细表1：每个勾选行一条
            List<List<OaWorkflowClient.Field>> detailRows = new ArrayList<>();
            for (Object item : (List<?>) listObj) {
                if (!(item instanceof Map)) {
                    continue;
                }
                Map<?, ?> row = (Map<?, ?>) item;
                List<OaWorkflowClient.Field> fields = new ArrayList<>();
                fields.add(new OaWorkflowClient.Field("lydh", str(row.get("sourceOrderNo"))));
                fields.add(new OaWorkflowClient.Field("lyxh", str(row.get("sourceSeq"))));
                fields.add(new OaWorkflowClient.Field("gdh", str(row.get("workOrderNo"))));
                fields.add(new OaWorkflowClient.Field("ph", str(row.get("itemNo"))));
                fields.add(new OaWorkflowClient.Field("pm", str(row.get("itemName"))));
                fields.add(new OaWorkflowClient.Field("gg", str(row.get("itemSpec"))));
                fields.add(new OaWorkflowClient.Field("kgrq", dateOnly(row.get("startDate"))));
                fields.add(new OaWorkflowClient.Field("wgrq", dateOnly(row.get("endDate"))));
                // 三个 number(38,2) 列：空值/非数字统一归零，避免 OA 建单时数值转换失败
                fields.add(new OaWorkflowClient.Field("scsl", numberOrZero(row.get("productionQty"))));
                fields.add(new OaWorkflowClient.Field("yrksl", numberOrZero(row.get("stockInQty"))));
                fields.add(new OaWorkflowClient.Field("yl", numberOrZero(row.get("balanceQty"))));
                detailRows.add(fields);
            }
            if (detailRows.isEmpty()) {
                fail(result, "勾选行数据格式不正确");
                return result;
            }

            // 4) 创建流程（创建接口会自动提交流转，无需二次 submit）
            String title = "0".equals(lb) ? auditTitle : cancelTitle;
            String requestName = title + "-" + userid + "-"
                    + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
            OaWorkflowClient.Result oa = oaWorkflowClient.createAndSubmit(
                    oaUserId, requestName, workflowId, mainFields, detailRows);

            result.set("success", oa.success);
            result.set("requestid", oa.requestid);
            result.set("submitted", oa.submitted);
            result.set("submitResult", oa.submitResult);
            result.set("message", oa.message);
            result.set("workflowId", workflowId);
            result.set("oaUserId", oaUserId);
            result.set("oaDeptId", oaDeptId);
            result.set("userName", userName);
            result.set("deptName", deptName);
            result.set("applyDate", today);
            result.set("lb", lb);
            result.set("requestName", requestName);
            result.set("detailCount", detailRows.size());
        } catch (Exception e) {
            fail(result, "推送泛微 OA 异常：" + e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    private static void fail(JSONObject result, String message) {
        result.set("success", false);
        result.set("message", message);
    }

    private static String str(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    /** Oracle 带双引号别名保留大小写，这里忽略大小写取值，兼容不同驱动的返回形式 */
    private static String any(Map<String, Object> map, String key) {
        for (Map.Entry<String, Object> e : map.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(key)) {
                return str(e.getValue());
            }
        }
        return "";
    }

    /** 日期列只取 YYYY-MM-DD，避免带时间导致 OA 日期字段解析失败 */
    private static String dateOnly(Object v) {
        String s = str(v);
        return s.length() >= 10 ? s.substring(0, 10) : s;
    }

    /**
     * OA 明细的 scsl / yrksl / yl 都是 number(38,2)，必须是合法数字串。
     * 空值、非数字、带千分位逗号的输入统一规整，避免泛微建单时数值转换失败。
     */
    private static String numberOrZero(Object v) {
        String s = str(v).replace(",", "");
        if (s.isEmpty()) {
            return "0";
        }
        try {
            return new BigDecimal(s).toPlainString();
        } catch (NumberFormatException e) {
            return "0";
        }
    }
}
