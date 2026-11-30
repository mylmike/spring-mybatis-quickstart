package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.Map;

/**
 * 权限设置模块：人员清单（ooag_t + ooefl_t）。
 *
 * ooag_t 是企业级主档，只有账套(ooagent)、没有营运据点，
 * 关联 ooefl_t 时只需按 ent 对齐（无需 site），语言固定 zh_CN。
 */
public class PermissionStaffSqlProvider {

    /**
     * 入参：ent(账套，默认60)、keyword(账号或姓名模糊)
     * 固定条件：只取在职人员 ooagstus = 'Y'
     * 返回：account=账号(ooag001)、userName=姓名(ooag011)、
     *       deptNo=部门编号(ooag003)、deptName=部门名称、status=在职状态(ooagstus)
     * 不再截断条数：之前 FETCH FIRST 200 ROWS ONLY 会把在职排名第 201 以后的员工
     * （如 26202 陈潮浩）排除在计划员成本中心维护的员工下拉之外，明明在职却搜不到。
     */
    public String query(final Map<String, Object> params) {
        Object kwObj = params.get("keyword");
        String kw = kwObj == null ? "" : kwObj.toString().trim();
        if (!kw.isEmpty()) {
            params.put("_keywordLike", "%" + kw + "%");
        }

        return new SQL() {{
            SELECT("a.ooag001 \"account\"");
            SELECT("a.ooag011 \"userName\"");
            SELECT("a.ooag003 \"deptNo\"");
            SELECT("NVL(b.ooefl003, '') \"deptName\"");
            SELECT("a.ooagstus \"status\"");
            FROM("ooag_t a");
            LEFT_OUTER_JOIN("ooefl_t b ON b.ooeflent = a.ooagent"
                    + " AND b.ooefl001 = a.ooag003"
                    + " AND b.ooefl002 = 'zh_CN'");
            WHERE("a.ooagent = #{ent}");
            WHERE("a.ooagstus = 'Y'");
            if (params.containsKey("_keywordLike")) {
                WHERE("(a.ooag001 LIKE #{_keywordLike} OR a.ooag011 LIKE #{_keywordLike})");
            }
            ORDER_BY("a.ooag001");
        }}.toString();
    }
}
