package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.Map;

/**
 * 「车间计划排程 - 取消审核」推泛微 OA 时，取申请人/申请部门在 OA 侧的 ID。
 *
 * 口径与 OoeflSqlProvider.queryAuthDept 保持一致：
 *   ooag_t / ooefl_t 都是企业级主档，只有账套(ent)、没有营运据点(site)，
 *   所以两表关联只需 ent 对齐；ooefl_t 是多语言档，固定取 zh_CN。
 * 显式列出所需列，不走 SELECT *。
 */
public class OaWorkflowSqlProvider {

    /**
     * 入参: username(=ooag001 登录账号)、ent(账套，默认 60)
     * 返回: ooag014(OA 人员ID)、ooefl005(OA 部门ID)、姓名与部门名称(便于排查)
     */
    public String queryOaUserDept(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("a.ooag014 \"oaUserId\"");
            SELECT("a.ooag011 \"userName\"");
            SELECT("a.ooag003 \"deptNo\"");
            SELECT("b.ooefl005 \"oaDeptId\"");
            SELECT("b.ooefl003 \"deptName\"");
            FROM("ooag_t a");
            LEFT_OUTER_JOIN("ooefl_t b ON b.ooeflent = a.ooagent"
                    + " AND b.ooefl001 = a.ooag003"
                    + " AND b.ooefl002 = 'zh_CN'");
            // TO_NUMBER 作用在绑定常量上，不给索引列套函数；ooagent 与 ooeflent 均为账套
            WHERE("a.ooagent = TO_NUMBER(#{ent})");
            WHERE("a.ooag001 = #{username}");
        }}.toString();
    }
}
