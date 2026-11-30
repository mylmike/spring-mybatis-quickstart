package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.Map;

/**
 * sfaguc_t 主计划排程档动态 SQL。
 * queryMainList：按账套+据点查询，支持订单号/序号/品号/工单号可选精确过滤。
 * 2026-11-25 新增，配合主计划表上方「查询」按钮。
 */
public class SfagucSqlProvider {

    public String queryMainList(final Map<String, Object> params) {
        final String docNo = str(params.get("docNo"));
        final String seq = str(params.get("docSeq"));
        final String itemNo = str(params.get("itemNo"));
        final String workOrderNo = str(params.get("workOrderNo"));
        return new SQL() {{
            SELECT("*");
            FROM("sfaguc_t");
            WHERE("sfagucent = TO_NUMBER(#{sfagucent})");
            WHERE("sfagucsite = #{sfagucsite}");
            if (!docNo.isEmpty()) WHERE("sfaguc002 = #{docNo}");
            // sfaguc005 是 NUMBER：仅当输入是纯数字时才加条件，避免 TO_NUMBER('ABC') 报错
            if (isDigits(seq)) WHERE("sfaguc005 = TO_NUMBER(#{docSeq})");
            if (!itemNo.isEmpty()) WHERE("sfaguc006 = #{itemNo}");
            if (!workOrderNo.isEmpty()) WHERE("sfaguc008 = #{workOrderNo}");
            ORDER_BY("sfaguc006, sfaguc002, sfaguc005");
        }}.toString();
    }

    private static String str(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    private static boolean isDigits(String s) {
        if (s == null || s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) return false;
        }
        return true;
    }
}
