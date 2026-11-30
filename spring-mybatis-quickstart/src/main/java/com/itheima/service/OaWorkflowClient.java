package com.itheima.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 泛微 ecology 9.0 工作流 WebService 客户端（不引入 CXF/Axis，直接拼 SOAP 1.1 报文）。
 *
 * 同一台 OA 上开放了两种服务，二者 in0 的类型不同，用 oa.workflow.mode 切换：
 *   xml     -> /services/WorkflowServiceXml   in0 = XML 字符串（XStream 风格，需再转义一次）
 *              targetNamespace = http://webservices.workflow.weaver，SOAPAction 为空
 *   object  -> /services/WorkflowService      in0 = WorkflowRequestInfo 复杂对象
 *              targetNamespace = webservices.services.weaver.com.cn，类型在
 *              http://webservices.workflow.weaver，SOAPAction = urn:...
 * 两者的 complexType 字段顺序/数组元素名以服务端 WSDL 为准，已在 192.168.0.85 上实测可解析。
 *
 * 发起流程只需 doCreateWorkflowRequest(wri, creatorId)：返回 requestid（负数为失败码）。
 * 实测 94021「计划取消锁定审批流程」：该接口在创建时就已自动执行「提交」并把流程从
 * 创建节点流转到审批节点（流程日志 operateType=提交、审批人已收到待办），因此不需要
 * 也不应该再调 submitWorkflowRequest —— 申请人此时已不是当前节点操作人，第二次调用
 * 只会返回 "error"，造成误报。
 *
 * submitWorkflowRequest 是给「已有流程的当前节点操作人」做流转/退回用的（审批人批准等），
 * 不是给发起人用的。本类保留该能力供后续审批环节复用，由 oa.workflow.autoSubmit 控制，
 * 默认关闭。
 */
@Service
public class OaWorkflowClient {

    private static final String SOAP_ENV_NS = "http://schemas.xmlsoap.org/soap/envelope/";
    private static final String XML_SVC_NS = "http://webservices.workflow.weaver";
    private static final String OBJ_SVC_NS = "webservices.services.weaver.com.cn";
    private static final String OBJ_TYPE_NS = "http://webservices.workflow.weaver";
    private static final String XSI_NS = "http://www.w3.org/2001/XMLSchema-instance";

    private static final Pattern OUT_PATTERN = Pattern.compile(
            "<(?:[A-Za-z0-9_]+:)?out\\b[^>]*>([\\s\\S]*?)</(?:[A-Za-z0-9_]+:)?out>");
    private static final Pattern FAULT_PATTERN = Pattern.compile(
            "<(?:[A-Za-z0-9_]+:)?faultstring\\b[^>]*>([\\s\\S]*?)</(?:[A-Za-z0-9_]+:)?faultstring>");
    private static final Pattern XML_CTRL_PATTERN = Pattern.compile("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]");

    @Value("${oa.workflow.mode:xml}")
    private String mode;

    @Value("${oa.workflow.endpoint:http://192.168.0.85:8088/services/WorkflowServiceXml}")
    private String endpoint;

    @Value("${oa.workflow.timeoutMs:30000}")
    private int timeoutMs;

    /** 创建接口已自动流转，默认不再二次提交；仅当某流程创建后停在草稿节点时才需要打开 */
    @Value("${oa.workflow.autoSubmit:false}")
    private boolean autoSubmit;

    @Value("${oa.workflow.submitType:submit}")
    private String submitType;

    /**
     * 字段的可见/可编辑/必填标签名。WorkflowServiceXml 用 isView/isEdit/isMand，
     * WorkflowService 对象版 WSDL 用 view/edit/mand；若 OA 字段未写入可切 plain 试。
     */
    @Value("${oa.workflow.boolTagStyle:is}")
    private String boolTagStyle;

    /** 中文默认值放在 Java 源码里，避免 application.properties 的编码差异导致乱码 */
    @Value("${oa.workflow.remark:车间计划排程取消审核，请审批}")
    private String remark;

    /** OA 表单字段（fieldName / fieldValue） */
    public static class Field {
        public final String name;
        public final String value;

        public Field(String name, Object value) {
            this.name = name;
            this.value = value == null ? "" : String.valueOf(value).trim();
        }
    }

    /** 一次调用的结果 */
    public static class Result {
        public boolean success;
        public String requestid = "";
        public boolean submitted;
        public String submitResult = "";
        public String message = "";
    }

    /**
     * 创建流程（创建接口本身已自动提交并流转到审批节点）；可选地再做一次二次提交。
     *
     * @param creatorId  OA 人员ID（ooag014）
     * @param requestName 流程标题
     * @param workflowId  OA 流程ID（94021）
     * @param mainFields  主表字段（申请人/申请部门/申请日期）
     * @param detailRows  明细表1，每个元素是一行勾选数据
     */
    public Result createAndSubmit(String creatorId, String requestName, String workflowId,
                                  List<Field> mainFields, List<List<Field>> detailRows) {
        Result result = new Result();
        try {
            boolean objectMode = "object".equalsIgnoreCase(mode);

            String createSoap = buildEnvelope(objectMode, "doCreateWorkflowRequest",
                    buildCreateBody(objectMode, creatorId, requestName, workflowId, mainFields, detailRows));
            String createResp = post(soapAction(objectMode, "doCreateWorkflowRequest"), createSoap);
            if (isFault(createResp)) {
                result.message = "泛微 OA 返回 SOAP 异常：" + faultText(createResp);
                return result;
            }

            String out = extractOut(createResp);
            result.requestid = out;
            if (!out.matches("\\d+") || Long.parseLong(out) <= 0) {
                result.message = "OA 创建流程失败：" + createErrorText(out);
                return result;
            }

            // doCreateWorkflowRequest 已创建并自动流转，返回正数 requestid 即整体成功
            result.success = true;
            if (!autoSubmit) {
                result.message = "OA 审批流程已发起（requestid=" + out + "）";
                return result;
            }

            // 仅极少数「创建后停在草稿节点」的流程才需要这一步；失败不影响已发起的流程
            try {
                int userId = parseInt(creatorId);
                String submitSoap = buildEnvelope(objectMode, "submitWorkflowRequest",
                        buildSubmitBody(out, userId, submitType, remark));
                String submitResp = post(soapAction(objectMode, "submitWorkflowRequest"), submitSoap);
                if (isFault(submitResp)) {
                    result.submitResult = "fault";
                    result.message = "OA 审批流程已发起（requestid=" + out + "）；二次提交异常：" + faultText(submitResp);
                    return result;
                }
                String submitOut = extractOut(submitResp);
                result.submitResult = submitOut;
                result.submitted = "true".equalsIgnoreCase(submitOut);
                result.message = "OA 审批流程已发起（requestid=" + out + "）；二次提交返回 " + submitOut;
            } catch (Exception submitEx) {
                result.submitResult = "error";
                result.message = "OA 审批流程已发起（requestid=" + out + "）；二次提交异常：" + submitEx.getMessage();
            }
        } catch (Exception e) {
            result.success = false;
            result.message = "调用泛微 OA 失败：" + e.getMessage();
        }
        return result;
    }

    // ------------------------------------------------------------------ SOAP 报文

    private String buildEnvelope(boolean objectMode, String operation, String body) {
        String serviceNs = objectMode ? OBJ_SVC_NS : XML_SVC_NS;
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<soapenv:Envelope xmlns:soapenv=\"" + SOAP_ENV_NS + "\""
                + " xmlns:web=\"" + serviceNs + "\""
                + " xmlns:web1=\"" + OBJ_TYPE_NS + "\""
                + " xmlns:xsi=\"" + XSI_NS + "\">"
                + "<soapenv:Header/><soapenv:Body>"
                + "<web:" + operation + ">" + body + "</web:" + operation + ">"
                + "</soapenv:Body></soapenv:Envelope>";
    }

    private String buildCreateBody(boolean objectMode, String creatorId, String requestName,
                                   String workflowId, List<Field> mainFields, List<List<Field>> detailRows) {
        String infoXml = buildInfoXml(objectMode, creatorId, requestName, workflowId, mainFields, detailRows);
        String in0;
        if (objectMode) {
            // in0 就是 WorkflowRequestInfo 对象本身，其子元素直接铺开
            in0 = infoXml;
        } else {
            // in0 是「一段 XML 字符串」：先组成完整 XML 文档，再作为 SOAP 文本整体转义
            in0 = xmlEscape("<WorkflowRequestInfo>" + infoXml + "</WorkflowRequestInfo>");
        }
        return "<web:in0>" + in0 + "</web:in0>"
                + "<web:in1>" + xmlEscape(creatorId) + "</web:in1>";
    }

    private String buildSubmitBody(String requestid, int userid, String type, String remarkText) {
        // WSDL 中 in0 nillable=true；wri 传 null 表示不对表单做任何修改
        return "<web:in0 xsi:nil=\"true\"/>"
                + "<web:in1>" + xmlEscape(requestid) + "</web:in1>"
                + "<web:in2>" + userid + "</web:in2>"
                + "<web:in3>" + xmlEscape(type) + "</web:in3>"
                + "<web:in4>" + xmlEscape(remarkText) + "</web:in4>";
    }

    /**
     * 生成 WorkflowRequestInfo 的内部 XML。
     * objectMode 用 WSDL 定义的元素名（web1:WorkflowRequestTableRecord / view / edit / mand）；
     * xmlMode 用 XStream 的全限定类名元素（weaver.workflow.webservices.* / isView / isEdit / isMand）。
     */
    private String buildInfoXml(boolean objectMode, String creatorId, String requestName,
                                String workflowId, List<Field> mainFields, List<List<Field>> detailRows) {
        String p = objectMode ? "web1:" : "";
        String recTag = objectMode ? "web1:WorkflowRequestTableRecord"
                : "weaver.workflow.webservices.WorkflowRequestTableRecord";
        String fieldTag = objectMode ? "web1:WorkflowRequestTableField"
                : "weaver.workflow.webservices.WorkflowRequestTableField";
        String detailTag = objectMode ? "web1:WorkflowDetailTableInfo"
                : "weaver.workflow.webservices.WorkflowDetailTableInfo";
        boolean isStyle = !"plain".equalsIgnoreCase(boolTagStyle);
        String viewTag = objectMode ? "view" : (isStyle ? "isView" : "view");
        String editTag = objectMode ? "edit" : (isStyle ? "isEdit" : "edit");
        String mandTag = objectMode ? "mand" : (isStyle ? "isMand" : "mand");

        StringBuilder sb = new StringBuilder(1024);
        appendElem(sb, p + "creatorId", creatorId);
        appendElem(sb, p + "requestLevel", "0");            // 0 正常 / 1 重要 / 2 紧急
        appendElem(sb, p + "requestName", requestName);
        appendElem(sb, p + "canView", "true");
        appendElem(sb, p + "canEdit", "true");

        sb.append("<").append(p).append("workflowBaseInfo>");
        appendElem(sb, p + "workflowId", workflowId);
        sb.append("</").append(p).append("workflowBaseInfo>");

        // 主表：只有一行记录
        sb.append("<").append(p).append("workflowMainTableInfo>");
        sb.append("<").append(p).append("requestRecords>");
        appendRecord(sb, recTag, fieldTag, p, viewTag, editTag, mandTag, 0, mainFields);
        sb.append("</").append(p).append("requestRecords>");
        sb.append("</").append(p).append("workflowMainTableInfo>");

        // 明细表1：每个勾选行一条 record
        sb.append("<").append(p).append("workflowDetailTableInfos>");
        sb.append("<").append(detailTag).append(">");
        sb.append("<").append(p).append("workflowRequestTableRecords>");
        int order = 0;
        for (List<Field> row : detailRows) {
            appendRecord(sb, recTag, fieldTag, p, viewTag, editTag, mandTag, order++, row);
        }
        sb.append("</").append(p).append("workflowRequestTableRecords>");
        sb.append("</").append(detailTag).append(">");
        sb.append("</").append(p).append("workflowDetailTableInfos>");
        return sb.toString();
    }

    private void appendRecord(StringBuilder sb, String recTag, String fieldTag, String p,
                              String viewTag, String editTag, String mandTag,
                              int order, List<Field> fields) {
        sb.append("<").append(recTag).append(">");
        appendElem(sb, p + "recordOrder", String.valueOf(order));
        sb.append("<").append(p).append("workflowRequestTableFields>");
        if (fields != null) {
            for (Field f : fields) {
                sb.append("<").append(fieldTag).append(">");
                appendElem(sb, p + "fieldName", f.name);
                appendElem(sb, p + "fieldValue", f.value);
                appendElem(sb, p + viewTag, "true");
                appendElem(sb, p + editTag, "true");
                appendElem(sb, p + mandTag, "true");
                sb.append("</").append(fieldTag).append(">");
            }
        }
        sb.append("</").append(p).append("workflowRequestTableFields>");
        sb.append("</").append(recTag).append(">");
    }

    private void appendElem(StringBuilder sb, String tag, String value) {
        sb.append("<").append(tag).append(">")
                .append(xmlEscape(value))
                .append("</").append(tag).append(">");
    }

    // ------------------------------------------------------------------ HTTP / 解析

    private String soapAction(boolean objectMode, String operation) {
        return objectMode
                ? "\"urn:weaver.workflow.webservices.WorkflowService." + operation + "\""
                : "\"\"";
    }

    private String post(String action, String soapXml) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setRequestProperty("Content-Type", "text/xml; charset=UTF-8");
            conn.setRequestProperty("SOAPAction", action);
            conn.setRequestProperty("Accept", "text/xml");
            byte[] payload = soapXml.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(payload.length);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
            }
            int code = conn.getResponseCode();
            InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String response = is == null ? "" : new String(is.readAllBytes(), StandardCharsets.UTF_8);
            if (is != null) {
                is.close();
            }
            if (code >= 400) {
                throw new IllegalStateException("HTTP " + code + "：" + abbreviate(response));
            }
            return response;
        } finally {
            conn.disconnect();
        }
    }

    private boolean isFault(String xml) {
        return xml != null && xml.contains("faultstring");
    }

    private String faultText(String xml) {
        Matcher m = FAULT_PATTERN.matcher(xml == null ? "" : xml);
        return m.find() ? unescapeXml(m.group(1).trim()) : abbreviate(xml);
    }

    private String extractOut(String xml) {
        Matcher m = OUT_PATTERN.matcher(xml == null ? "" : xml);
        return m.find() ? unescapeXml(m.group(1).trim()) : "";
    }

    private String createErrorText(String out) {
        if (out == null || out.isEmpty()) {
            return "OA 未返回 requestid";
        }
        return switch (out) {
            case "-1" -> "创建流程失败(-1)";
            case "-2" -> "该 OA 账号没有创建流程的权限(-2)";
            case "-3" -> "创建流程失败(-3)";
            case "-4" -> "字段或表名不正确(-4)，请核对 OA 表单数据库字段名";
            case "-5" -> "更新流程级别失败(-5)";
            case "-6" -> "无法创建流程待办任务(-6)";
            case "-7" -> "流程下一节点出错(-7)，请在 OA 中手工发起流程测试";
            case "-8" -> "流程节点自动赋值操作错误(-8)";
            case "-9" -> "流程未设置附件上传目录(-9)";
            default -> "OA 返回：" + out;
        };
    }

    private String abbreviate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 500 ? s.substring(0, 500) + "..." : s;
    }

    private String unescapeXml(String s) {
        return s.replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&amp;", "&");
    }

    private String xmlEscape(String s) {
        if (s == null) {
            return "";
        }
        return XML_CTRL_PATTERN.matcher(s).replaceAll("")
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }

    private int parseInt(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return 0;
        }
    }
}
