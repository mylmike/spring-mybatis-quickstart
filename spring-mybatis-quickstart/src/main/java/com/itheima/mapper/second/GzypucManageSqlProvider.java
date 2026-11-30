package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.Map;

/**
 * 权限设置模块：gzypuc_t（账号-菜单权限档）的读写 SQL 构造器。
 *
 * 库表字段：
 *   gzypucld  营运据点(菜单档此处按据点隔离)
 *   gzypuc001 人员账号(对应 ooag_t.ooag001)
 *   gzypucent 账套
 *   gzypuc002 菜单/模块编号(对应 gzweuc_t.gzweuc002)
 *   gzypuc003 权限值(all / 查询 / 保存 / 编辑)
 *   gzypuc004 功能标记(长度 1)
 *   gzypuc005 权限部门
 *
 * 业务唯一键：(gzypucld, gzypuc001, gzypucent, gzypuc002, gzypuc003)
 * 已只读核对：ent=60 下该组合无重复行。
 */
public class GzypucManageSqlProvider {

    private static final String TABLE = "gzypuc_t";
    private static final String[] COLUMNS = {
            "gzypucld", "gzypuc001", "gzypucent", "gzypuc002", "gzypuc003", "gzypuc004", "gzypuc005"
    };
    private static final String[] KEY_COLUMNS = {
            "gzypucld", "gzypuc001", "gzypucent", "gzypuc002", "gzypuc003"
    };

    /**
     * 按账套+据点查询，账号可选（为空则列出该账套/据点下全部授权）
     */
    public String query(final Map<String, Object> params) {
        return new SQL() {{
            SELECT(String.join(", ", COLUMNS));
            FROM(TABLE);
            WHERE("gzypucent = #{gzypucent}");
            WHERE("gzypucld = #{gzypucld}");
            if (hasText(params, "gzypuc001")) {
                WHERE("gzypuc001 = #{gzypuc001}");
            }
            ORDER_BY("gzypuc001, gzypuc002, gzypuc003");
        }}.toString();
    }

    /** 新增一条授权（只插入有值的列，避免把空串写进非空的 NUMBER/时间戳等列） */
    public String insert(final Map<String, Object> params) {
        return new SQL() {{
            INSERT_INTO(TABLE);
            for (String col : COLUMNS) {
                Object val = params.get(col);
                if (val != null && !(val instanceof String && ((String) val).trim().isEmpty())) {
                    VALUES(col, "#{" + col + "}");
                }
            }
        }}.toString();
    }

    /** 更新一条授权的可变字段（004/005）；定位键不允许修改 */
    public String update(final Map<String, Object> params) {
        return new SQL() {{
            UPDATE(TABLE);
            for (String col : new String[]{"gzypuc004", "gzypuc005"}) {
                if (params.containsKey(col)) {
                    SET(col + " = #{" + col + "}");
                }
            }
            for (String col : KEY_COLUMNS) {
                WHERE(col + " = #{" + col + "}");
            }
        }}.toString();
    }

    /** 按业务唯一键删除一条授权 */
    public String deleteByPk(final Map<String, Object> params) {
        return new SQL() {{
            DELETE_FROM(TABLE);
            for (String col : KEY_COLUMNS) {
                WHERE(col + " = #{" + col + "}");
            }
        }}.toString();
    }

    /** 清空某账号在指定账套+据点下的全部授权 */
    public String deleteByAccount(final Map<String, Object> params) {
        return new SQL() {{
            DELETE_FROM(TABLE);
            WHERE("gzypucent = #{gzypucent}");
            WHERE("gzypucld = #{gzypucld}");
            WHERE("gzypuc001 = #{gzypuc001}");
        }}.toString();
    }

    private static boolean hasText(Map<String, Object> params, String key) {
        Object val = params.get(key);
        return val != null && !val.toString().trim().isEmpty();
    }
}
