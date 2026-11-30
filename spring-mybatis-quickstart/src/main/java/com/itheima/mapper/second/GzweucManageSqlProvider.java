package com.itheima.mapper.second;

import org.apache.ibatis.jdbc.SQL;

import java.util.Map;

/**
 * 菜单维护模块：gzweuc_t（系统菜单目录档）读写 SQL 构造器。
 *
 * 2026-11-27 只读核对 DSDATA@TOPPRD 的表结构：
 *   gzweuc001 上阶目录编号  VARCHAR2(40) NOT NULL
 *   gzweuc002 目录编号      VARCHAR2(40) NOT NULL
 *   gzweucent 企业编号      NUMBER(5)    NOT NULL
 *   gzweuc003 显示顺序      NUMBER(5,0)  可空
 *   gzweuc004 菜单名称      VARCHAR2(40) 可空
 *   gzweucstus 状态码       VARCHAR2(10) 可空（库里既有 'Y' 也有 NULL）
 *   ownid/owndp/crtid/crtdp/crtdt/modid/moddt 均为可空的审计列
 *
 * 业务主键 = ent + 上阶编号 + 自身编号（截图勾选的 3 列）。
 * 根节点 000 的 gzweuc001 与 gzweuc002 都是 '000'（自引用），
 * 现有 /queryMenuTree 已把「上阶=自身」当根节点处理，本 Provider 保持一致。
 *
 * 注意：
 *  1. 菜单编号 gzweuc002 同时被 gzypuc_t.gzypuc002（权限档）引用、
 *     且是子菜单 gzweuc001 的指向目标，因此编辑时不允许改自身编号，只能改上阶/顺序/名称/状态；
 *  2. 上阶编号属于主键，编辑改上阶必须带旧上阶定位，并先查新主键是否冲突；
 *  3. gzweuc_t 只有 ent、没有 site，因此所有条件只带 ent，不要凭直觉加据点条件。
 */
public class GzweucManageSqlProvider {

    private static final String TABLE = "gzweuc_t";

    /**
     * 菜单维护列表：按账套过滤，上阶编号可选精确、关键字匹配目录编号或菜单名称。
     * 不做 stus 过滤：库里存在 stus 为 NULL 的在用菜单（如 007），过滤会漏数据。
     * 单次最多 500 行，菜单档数据量小，足够维护使用。
     */
    public String query(final Map<String, Object> params) {
        Object kwObj = params.get("keyword");
        String kw = kwObj == null ? "" : kwObj.toString().trim();
        if (!kw.isEmpty()) {
            params.put("_keywordLike", "%" + kw + "%");
        }
        return new SQL() {{
            SELECT("gzweucent, gzweuc001, gzweuc002, gzweuc003, gzweuc004, gzweucstus");
            SELECT("gzweuccrtid, gzweuccrtdt, gzweucmodid, gzweucmoddt");
            FROM(TABLE);
            WHERE("gzweucent = #{ent}");
            if (hasText(params, "parentCode")) {
                WHERE("gzweuc001 = #{parentCode}");
            }
            if (params.containsKey("_keywordLike")) {
                WHERE("(gzweuc002 LIKE #{_keywordLike} OR gzweuc004 LIKE #{_keywordLike})");
            }
            ORDER_BY("gzweuc001, gzweuc003, gzweuc002");
        }}.toString() + " FETCH FIRST 500 ROWS ONLY";
    }

    /** 供编辑时构造「自身编号 → 上阶编号」映射，校验上阶是否形成环 */
    public String queryParentLinks(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("gzweuc002, gzweuc001");
            FROM(TABLE);
            WHERE("gzweucent = #{ent}");
        }}.toString();
    }

    /** 按业务主键（ent + 上阶 + 自身）查重，避免 ORA-00001 */
    public String countByPk(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("COUNT(*) AS cnt");
            FROM(TABLE);
            WHERE("gzweucent = #{ent}");
            WHERE("gzweuc001 = #{parentCode}");
            WHERE("gzweuc002 = #{menuCode}");
        }}.toString();
    }

    /**
     * 统计某菜单的子菜单数：必须排除根节点 000 的自引用行，
     * 否则删除 000 会被自己挡住。
     */
    public String countChildren(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("COUNT(*) AS cnt");
            FROM(TABLE);
            WHERE("gzweucent = #{ent}");
            WHERE("gzweuc001 = #{menuCode}");
            WHERE("gzweuc002 <> gzweuc001");
        }}.toString();
    }

    /** 统计权限档 gzypuc_t 对菜单编号的引用，删除前防止留下孤立授权 */
    public String countPermissionRef(final Map<String, Object> params) {
        return new SQL() {{
            SELECT("COUNT(*) AS cnt");
            FROM("gzypuc_t");
            WHERE("gzypucent = #{ent}");
            WHERE("gzypuc002 = #{menuCode}");
        }}.toString();
    }

    /**
     * 新增菜单：业务必填列 + 状态码 + 审计列。
     * 日期取数据库 SYSTIMESTAMP；操作人/部门由前端带过来（非空时才写入，空值保持 NULL）。
     */
    public String insert(final Map<String, Object> params) {
        return new SQL() {{
            INSERT_INTO(TABLE);
            VALUES("gzweucent", "#{ent}");
            VALUES("gzweuc001", "#{parentCode}");
            VALUES("gzweuc002", "#{menuCode}");
            VALUES("gzweuc003", "#{seq}");
            VALUES("gzweuc004", "#{name}");
            VALUES("gzweucstus", "#{stus}");
            // 审计列均可空；前端没带登录人/部门时不拼进 INSERT，避免写入空串
            if (hasText(params, "operator")) {
                VALUES("gzweucownid", "#{operator}");
                VALUES("gzweuccrtid", "#{operator}");
                VALUES("gzweucmodid", "#{operator}");
            }
            if (hasText(params, "deptNo")) {
                VALUES("gzweucowndp", "#{deptNo}");
                VALUES("gzweuccrtdp", "#{deptNo}");
            }
            VALUES("gzweuccrtdt", "SYSTIMESTAMP");
            VALUES("gzweucmoddt", "SYSTIMESTAMP");
        }}.toString();
    }

    /**
     * 编辑菜单：自身编号是权限/子菜单引用的业务码，禁止修改；
     * 可改上阶（主键的一部分，故用旧上阶定位）、顺序、名称、状态。
     * 每次修改都刷新更改者与更改时间，便于追溯。
     */
    public String update(final Map<String, Object> params) {
        return new SQL() {{
            UPDATE(TABLE);
            SET("gzweuc001 = #{parentCode}");
            SET("gzweuc003 = #{seq}");
            SET("gzweuc004 = #{name}");
            SET("gzweucstus = #{stus}");
            if (hasText(params, "operator")) {
                SET("gzweucmodid = #{operator}");
            }
            SET("gzweucmoddt = SYSTIMESTAMP");
            WHERE("gzweucent = #{ent}");
            WHERE("gzweuc001 = #{oldParentCode}");
            WHERE("gzweuc002 = #{menuCode}");
        }}.toString();
    }

    /** 按业务主键删除一条菜单 */
    public String deleteByPk(final Map<String, Object> params) {
        return new SQL() {{
            DELETE_FROM(TABLE);
            WHERE("gzweucent = #{ent}");
            WHERE("gzweuc001 = #{parentCode}");
            WHERE("gzweuc002 = #{menuCode}");
        }}.toString();
    }

    private static boolean hasText(Map<String, Object> params, String key) {
        Object val = params.get(key);
        return val != null && !val.toString().trim().isEmpty();
    }
}
