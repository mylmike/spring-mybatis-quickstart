package com.itheima.mapper.second;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.SelectProvider;

import java.util.Map;

/**
 * 泛微 OA 流程推送所需的 ERP 组织主档查询（走 dsdata / second 数据源）
 */
@Mapper
public interface OaWorkflowMapper {

    /**
     * 按登录账号取 OA 人员ID(ooag014) 与 OA 部门ID(ooefl005)
     */
    @SelectProvider(type = OaWorkflowSqlProvider.class, method = "queryOaUserDept")
    Map<String, Object> queryOaUserDept(Map<String, Object> params);
}
