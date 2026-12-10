package com.itheima.interceptor;

import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.ParameterMapping;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 2026-11-30 新增：sfahuc_t / sfamuc_t 变更日志(logjuc_t)自动审计拦截器。
 *
 * 需求口径（用户给的表结构）：
 *   - 只对 UPDATE、DELETE 写日志；INSERT 不写。
 *   - 每个「发生变化的字段」写一行 logjuc_t：
 *       logjuc004=变更前值、logjuc006=变更后值（DELETE 时为空串）、
 *       logjucud004=变更字段编号（列名）、logjucud005=变更字段名称（中文名）、
 *       logjuc005='update'/'delete'、logjuc007='2'/'1'（1删除 2更新）、
 *       logjuc008=变更前主键拼接值、logjuc001=操作人账号、logjuc002=表名、
 *       logjuc003=SYSTIMESTAMP、logjucent=账套、logjuc009=SESSIONID。
 *
 * 为什么用拦截器而不是在每个 Controller/Mapper 里手写：
 *   这两张表的 UPDATE/DELETE 分散在 10+ 个 Mapper 方法（含批量 IN、动态 Provider），
 *   逐处手写极易漏掉新增的写入口；拦截器挂在 second(ERP) 数据源上，一次覆盖全部入口。
 *
 * 实现要点/坑点：
 *   1. 旧值取自「把原 UPDATE/DELETE 的 WHERE 改写成 SELECT」的结果集，
 *      因此能正确覆盖按工单号批量更新、动态 Provider 拼 SQL 等场景；
 *      改写时必须丢弃 SET 部分的参数绑定，只保留 WHERE 对应的 ParameterMapping，
 *      否则 ? 与绑定值错位会报 ORA-00932/ORA-01722。
 *   2. 新值在业务 SQL 执行完后按「变更前行的主键」回查，逐列与旧值比较，只记真正变化的列。
 *   3. 审计失败绝不影响业务：任何异常只打印到后端日志并跳过本次审计。
 *      但审计 SQL 与业务 SQL 共用同一连接/事务，未显式加事务的接口日志与业务不保证原子。
 *   4. 操作人优先从 Mapper 入参（userid/sfahucmodid 等）取，取不到时退化为 Oracle 当前会话账号；
 *      前端目前只在部分接口传 userid，这是已知限制。
 */
@Intercepts({
        @Signature(type = Executor.class, method = "update", args = {MappedStatement.class, Object.class})
})
public class TableChangeLogInterceptor implements Interceptor {

    /** 只审计用户指定的两张表；图片中 logjuc002 说明写的是 sfakuc_t，本次按用户文字需求实现 sfahuc_t */
    private static final Map<String, TableMeta> TABLES = new HashMap<>();

    static {
        Map<String, String> hucNames = new HashMap<>();
        hucNames.put("sfahucent", "账套");
        hucNames.put("sfahucsite", "营运据点");
        hucNames.put("sfahucdocno", "单号");
        hucNames.put("sfahucseq", "项次");
        hucNames.put("sfahuc001", "工单号");
        hucNames.put("sfahuc002", "品号");
        hucNames.put("sfahuc003", "数量");
        hucNames.put("sfahuc004", "订单号");
        hucNames.put("sfahuc005", "订单序号");
        hucNames.put("sfahuc006", "预计开工日期");
        hucNames.put("sfahuc007", "预计完工日期");
        hucNames.put("sfahuc008", "成本中心");
        hucNames.put("sfahuc009", "已入库数量");
        hucNames.put("sfahuc010", "产线");
        hucNames.put("sfahuc011", "订单需求数量");
        hucNames.put("sfahuc012", "人数");
        hucNames.put("sfahuc013", "工作时长");
        hucNames.put("sfahuc014", "UPPH值");
        hucNames.put("sfahuc015", "日产量");
        hucNames.put("sfahuc016", "排程数量");
        hucNames.put("sfahuc017", "齐套数");
        hucNames.put("sfahuc018", "库存成套数");
        hucNames.put("sfahuc019", "是否齐套");
        hucNames.put("sfahuc020", "采购件齐套数");
        hucNames.put("sfahuc021", "采购件是否齐套");
        hucNames.put("sfahuc022", "需求日期");
        hucNames.put("sfahuc023", "自动匹配标志");
        hucNames.put("sfahuc024", "计算日期");
        hucNames.put("sfahuc025", "上级工单号");
        hucNames.put("sfahuc029", "上阶品号"); // 2026-12-09 新列：与上级工单号同时计算写入，变更日志显示中文名
        hucNames.put("sfahuc026", "BOM层级");
        hucNames.put("sfahucstus", "状态码");
        hucNames.put("sfahuccrtdt", "创建日期");
        hucNames.put("sfahuccrtid", "创建人");
        hucNames.put("sfahucmoddt", "修改日期");
        hucNames.put("sfahucmodid", "修改人");
        // 主键 4 列：账套+据点+工单号+品号（与 updateByPk/deleteByKey 一致）
        TABLES.put("SFAHUC_T", new TableMeta("sfahuc_t",
                new String[]{"sfahucent", "sfahucsite", "sfahuc001", "sfahuc002"}, hucNames));

        Map<String, String> mucNames = new HashMap<>();
        mucNames.put("sfamucent", "账套");
        mucNames.put("sfamucsite", "营运据点");
        mucNames.put("sfamucseq", "序号");
        mucNames.put("sfamuc002", "订单号");
        mucNames.put("sfamuc003", "需求总数");
        mucNames.put("sfamuc004", "供给总数");
        mucNames.put("sfamuc005", "订单序号");
        mucNames.put("sfamuc006", "品号");
        mucNames.put("sfamuc007", "PPH");
        mucNames.put("sfamuc008", "工单号");
        mucNames.put("sfamuc009", "开工日期");
        mucNames.put("sfamuc010", "完工日期");
        mucNames.put("sfamuc011", "订单交期");
        mucNames.put("sfamuc012", "计划员");
        mucNames.put("sfamuc013", "计划日期");
        mucNames.put("sfamuc014", "阶数");
        mucNames.put("sfamuc015", "线体");
        mucNames.put("sfamuc016", "成本中心编号");
        mucNames.put("sfamuc017", "人数配置");
        // 主键 5 列（只读实测，天然主键）
        TABLES.put("SFAMUC_T", new TableMeta("sfamuc_t",
                new String[]{"sfamucent", "sfamucsite", "sfamuc002", "sfamuc005", "sfamuc006"}, mucNames));
    }

    /**
     * 自动计算齐套性等「系统批量写入」的方法名白名单（只写名称，不含包名）。
     * 这些写入单次可能更新上千行，逐字段记日志既非人工编辑、也无审计价值，还会把 logjuc_t 灌满并拖慢计算，
     * 因此整条语句跳过审计；人工编辑入口（updateByPk / deleteByKey / update）仍照常记录。
     */
    private static final Set<String> SYSTEM_BATCH_WRITES = new HashSet<>(Arrays.asList(
            "updateSfahucKits", "updateSfahucKitsBatch", "updateSfahucKitFlag",
            "updateSfahucPurchaseKits", "markKitFlagsY", "updateStockRowKits",
            "updateStockSfakucKitFlag", "updateSfahucCalcDate"));

    /** 按 MappedStatement id（形如 com.xx.SfahucMapper.updateSfahucKits）判断是否为系统批量写入 */
    private static boolean isSystemBatchWrite(String statementId) {
        if (statementId == null) return false;
        int dot = statementId.lastIndexOf('.');
        if (dot < 0 || dot == statementId.length() - 1) return false;
        return SYSTEM_BATCH_WRITES.contains(statementId.substring(dot + 1));
    }

    /** 匹配 SQL 开头的 UPDATE/DELETE 表名，兼容 `UPDATE t h SET` 与 `DELETE FROM t WHERE` */
    private static final Pattern SQL_HEAD = Pattern.compile(
            "(?is)^\\s*(update|delete)\\s+(?:from\\s+)?([a-z][a-z0-9_]*)");

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        Object[] args = invocation.getArgs();
        MappedStatement ms = (MappedStatement) args[0];
        Object param = args[1];

        BoundSql boundSql = ms.getBoundSql(param);
        String sql = boundSql.getSql() == null ? "" : boundSql.getSql();
        Matcher head = SQL_HEAD.matcher(sql);
        if (!head.find()) {
            return invocation.proceed();
        }
        TableMeta meta = TABLES.get(head.group(2).toUpperCase());
        if (meta == null) {
            return invocation.proceed();
        }
        // 系统批量写入（自动计算齐套性等）不写审计：避免「上千行 x 每列变更」的日志风暴与全表回查开销
        if (isSystemBatchWrite(ms.getId())) {
            return invocation.proceed();
        }
        boolean delete = "delete".equalsIgnoreCase(head.group(1));

        // 变更前镜像在业务 SQL 执行「之前」取；取失败只跳过审计，不让业务失败
        BeforeResult beforeResult = null;
        try {
            beforeResult = selectBefore(invocation, ms, boundSql, sql, meta, head.end(2));
        } catch (Exception e) {
            System.err.println("[logjuc审计] 读取变更前记录失败，跳过本次审计(" + meta.name + "): " + e.getMessage());
            e.printStackTrace();
        }

        Object result = invocation.proceed();

        // 变更后镜像 + 写日志在业务 SQL 执行「之后」取；同样不允许影响业务
        try {
            if (beforeResult != null && !beforeResult.rows.isEmpty()) {
                Map<String, Map<String, Object>> afterMap = delete
                        ? Collections.emptyMap()
                        : selectAfter(invocation, beforeResult.rows, beforeResult.types, meta);
                writeLogs(invocation, meta, delete, beforeResult.rows, afterMap, param);
            }
        } catch (Exception e) {
            System.err.println("[logjuc审计] 写入变更日志失败（业务已执行）(" + meta.name + "): " + e.getMessage());
            e.printStackTrace();
        }
        return result;
    }

    /** 把 UPDATE/DELETE 的 WHERE 改写成 SELECT，取出所有将被更新/删除的行（变更前镜像） */
    private BeforeResult selectBefore(Invocation invocation, MappedStatement ms, BoundSql boundSql,
                                      String sql, TableMeta meta, int tableEnd) throws SQLException {
        int wherePos = findTopLevelKeyword(sql, "WHERE", tableEnd);
        if (wherePos < 0) {
            return new BeforeResult(Collections.emptyList(), Collections.emptyMap());
        }
        String alias = "";
        if (sql.trim().toUpperCase().startsWith("UPDATE")) {
            int setPos = findTopLevelKeyword(sql, "SET", tableEnd);
            if (setPos > 0) {
                String between = sql.substring(tableEnd, setPos).trim();
                if (between.matches("(?i)[a-z][a-z0-9_]*")) {
                    alias = between;
                }
            }
        }
        String wherePart = sql.substring(wherePos);
        String selectSql = "SELECT * FROM " + meta.name + (alias.isEmpty() ? "" : " " + alias) + " " + wherePart;

        // 关键：SET 里的 ? 对应的 ParameterMapping 必须丢掉，否则 WHERE 绑定错位。
        // 按 ? 在原 SQL 中的位置过滤：只保留 wherePos 之后的映射。
        List<Integer> qPos = questionMarkPositions(sql);
        int fromIndex = qPos.size();
        for (int i = 0; i < qPos.size(); i++) {
            if (qPos.get(i) >= wherePos) {
                fromIndex = i;
                break;
            }
        }
        List<ParameterMapping> mappings = boundSql.getParameterMappings();
        List<ParameterMapping> kept = new ArrayList<>(mappings.subList(Math.min(fromIndex, mappings.size()), mappings.size()));
        BoundSql selectBound = new BoundSql(ms.getConfiguration(), selectSql, kept, boundSql.getParameterObject());
        // foreach 生成的 __frch_xxx 临时变量存在 additionalParameters，必须一并带过去
        Map<String, Object> additional = boundSql.getAdditionalParameters();
        if (additional != null) {
            for (Map.Entry<String, Object> e : additional.entrySet()) {
                selectBound.setAdditionalParameter(e.getKey(), e.getValue());
            }
        }

        Connection conn = connection(invocation);
        List<Map<String, Object>> rows = new ArrayList<>();
        Map<String, Integer> types = new LinkedHashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(selectSql)) {
            ms.getConfiguration().newParameterHandler(ms, boundSql.getParameterObject(), selectBound).setParameters(ps);
            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData md = rs.getMetaData();
                int cols = md.getColumnCount();
                for (int i = 1; i <= cols; i++) {
                    // Oracle 列标签是大写，统一转小写才能和 TableMeta 里的小写列名/主键列对上
                    types.put(md.getColumnLabel(i).toLowerCase(), md.getColumnType(i));
                }
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= cols; i++) {
                        row.put(md.getColumnLabel(i).toLowerCase(), rs.getObject(i));
                    }
                    rows.add(row);
                }
            }
        }
        return new BeforeResult(rows, types);
    }

    /** 按变更前主键回查变更后记录；主键列用 TRIM 比较，兼容 CHAR 尾随空格 */
    private Map<String, Map<String, Object>> selectAfter(Invocation invocation,
                                                         List<Map<String, Object>> beforeRows,
                                                         Map<String, Integer> types,
                                                         TableMeta meta) throws SQLException {
        StringBuilder sql = new StringBuilder("SELECT * FROM ").append(meta.name).append(" WHERE ");
        List<Object> binds = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        boolean firstTuple = true;
        for (Map<String, Object> old : beforeRows) {
            String pk = pkKey(old, meta);
            if (pk == null || !seen.add(pk)) {
                continue;
            }
            if (!firstTuple) {
                sql.append(" OR ");
            }
            firstTuple = false;
            sql.append('(');
            for (int i = 0; i < meta.pk.length; i++) {
                if (i > 0) {
                    sql.append(" AND ");
                }
                String col = meta.pk[i];
                Object v = old.get(col);
                int type = types.getOrDefault(col, Types.VARCHAR);
                if (isStringType(type)) {
                    sql.append("TRIM(").append(col).append(") = TRIM(?)");
                    binds.add(v == null ? null : String.valueOf(v).trim());
                } else {
                    sql.append(col).append(" = ?");
                    if (isDateType(type)) {
                        binds.add(toTimestamp(v));
                    } else {
                        binds.add(toNumber(v));
                    }
                }
            }
            sql.append(')');
        }
        if (firstTuple) {
            return Collections.emptyMap();
        }

        Map<String, Map<String, Object>> result = new LinkedHashMap<>();
        Connection conn = connection(invocation);
        try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < binds.size(); i++) {
                Object v = binds.get(i);
                if (v == null) {
                    ps.setNull(i + 1, Types.VARCHAR);
                } else {
                    ps.setObject(i + 1, v);
                }
            }
            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData md = rs.getMetaData();
                int cols = md.getColumnCount();
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= cols; i++) {
                        row.put(md.getColumnLabel(i).toLowerCase(), rs.getObject(i));
                    }
                    String pk = pkKey(row, meta);
                    if (pk != null) {
                        result.put(pk, row);
                    }
                }
            }
        }
        return result;
    }

    /** 逐字段比较新旧值，写 logjuc_t（DELETE 的每个旧字段写一行，新值为空串） */
    private void writeLogs(Invocation invocation, TableMeta meta, boolean delete,
                           List<Map<String, Object>> beforeRows,
                           Map<String, Map<String, Object>> afterMap,
                           Object param) throws SQLException {
        // 2026-11-30 只读实测：DSDATA 下真实表名是 logjuc_t（T100 命名带 _t），不是 logjuc
        String sql = "INSERT INTO logjuc_t " +
                "(logjucent, logjuc001, logjuc002, logjuc003, logjuc004, logjuc005, logjuc006, " +
                " logjuc007, logjuc008, logjuc009, logjucud004, logjucud005) " +
                "VALUES (?, ?, ?, SYSTIMESTAMP, ?, ?, ?, ?, ?, SYS_CONTEXT('USERENV','SESSIONID'), ?, ?)";
        String user = resolveUser(invocation, param);
        String entCol = meta.pk[0];
        int count = 0;
        Connection conn = connection(invocation);
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (Map<String, Object> old : beforeRows) {
                Map<String, Object> now = afterMap.get(pkKey(old, meta));
                String oldKey = pkKey(old, meta);
                for (Map.Entry<String, Object> e : old.entrySet()) {
                    String col = e.getKey();
                    String oldVal = text(e.getValue());
                    String newVal = delete ? "" : (now == null ? "" : text(now.get(col)));
                    // UPDATE 只记真正变化的列；CHAR 尾随空格不算变化
                    if (!delete && Objects.equals(stripTrailing(oldVal), stripTrailing(newVal))) {
                        continue;
                    }
                    ps.setObject(1, toNumber(old.get(entCol)));   // logjucent NUMBER(5)
                    ps.setString(2, cut(user, 20));               // logjuc001 员工编号
                    ps.setString(3, cut(meta.name, 40));          // logjuc002 程序编号(表名)
                    ps.setString(4, cut(oldVal, 4000));           // logjuc004 旧值
                    ps.setString(5, delete ? "delete" : "update");// logjuc005 类别
                    ps.setString(6, cut(newVal, 4000));           // logjuc006 新值(删除为空)
                    ps.setString(7, delete ? "1" : "2");          // logjuc007 行为编号
                    ps.setString(8, cut(oldKey, 4000));           // logjuc008 key值旧值(主键拼接)
                    ps.setString(9, cut(col, 40));                // logjucud004 修改字段(列名)
                    ps.setString(10, cut(meta.fieldNames.getOrDefault(col, col), 40)); // logjucud005 字段名
                    ps.addBatch();
                    count++;
                }
            }
            if (count > 0) {
                ps.executeBatch();
            }
        }
    }

    /** 操作人：优先从 Mapper 入参取，取不到退化为 Oracle 会话账号（前端并非所有接口都传 userid） */
    private String resolveUser(Invocation invocation, Object param) {
        String[] names = {"userid", "userId", "sfahucmodid", "sfahuccrtid", "operator", "username", "USER"};
        if (param instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) param;
            for (String n : names) {
                // MyBatis 的 ParamMap 在键不存在时 get() 会抛 BindingException（"Parameter 'userid' not found"），
                // 必须先 containsKey 判断，否则每条 UPDATE 的审计都会在这里异常中断（日志写不进去）。
                if (!map.containsKey(n)) continue;
                Object v = map.get(n);
                if (v != null && !String.valueOf(v).trim().isEmpty()) {
                    return String.valueOf(v).trim();
                }
            }
        } else if (param != null) {
            for (String n : names) {
                String getter = "get" + Character.toUpperCase(n.charAt(0)) + n.substring(1);
                try {
                    Method m = param.getClass().getMethod(getter);
                    Object v = m.invoke(param);
                    if (v != null && !String.valueOf(v).trim().isEmpty()) {
                        return String.valueOf(v).trim();
                    }
                } catch (Exception ignored) {
                    // 入参没有该属性属于正常情况，继续试下一个
                }
            }
        }
        try (PreparedStatement ps = connection(invocation).prepareStatement("SELECT USER FROM DUAL");
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return rs.getString(1);
            }
        } catch (Exception ignored) {
            // 取不到账号时留空，不能因为日志影响业务
        }
        return "";
    }

    private Connection connection(Invocation invocation) throws SQLException {
        return ((Executor) invocation.getTarget()).getTransaction().getConnection();
    }

    private static boolean isStringType(int type) {
        return type == Types.CHAR || type == Types.VARCHAR || type == Types.LONGVARCHAR || type == Types.NCHAR || type == Types.NVARCHAR;
    }

    private static boolean isDateType(int type) {
        return type == Types.DATE || type == Types.TIMESTAMP || type == Types.TIMESTAMP_WITH_TIMEZONE;
    }

    private static Object toNumber(Object v) {
        if (v == null) return null;
        if (v instanceof Number) return v;
        String s = String.valueOf(v).trim();
        if (s.isEmpty()) return null;
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException e) {
            return s;
        }
    }

    private static Object toTimestamp(Object v) {
        if (v == null) return null;
        if (v instanceof Timestamp) return v;
        if (v instanceof java.util.Date) return new Timestamp(((java.util.Date) v).getTime());
        try {
            return Timestamp.valueOf(String.valueOf(v).trim());
        } catch (Exception e) {
            return String.valueOf(v).trim();
        }
    }

    private static String text(Object v) {
        if (v == null) return "";
        if (v instanceof byte[]) return "";
        return String.valueOf(v);
    }

    private static String stripTrailing(String s) {
        return s == null ? "" : s.stripTrailing();
    }

    private static String cut(String s, int len) {
        if (s == null) return "";
        return s.length() <= len ? s : s.substring(0, len);
    }

    /** 变更前主键拼接（logjuc008），用于定位同一行变更；列值统一 TRIM，避免 CHAR 尾空格干扰 */
    private static String pkKey(Map<String, Object> row, TableMeta meta) {
        StringBuilder sb = new StringBuilder();
        for (String col : meta.pk) {
            Object v = row.get(col);
            if (v == null) {
                return null;
            }
            if (sb.length() > 0) sb.append('|');
            sb.append(stripTrailing(String.valueOf(v)));
        }
        return sb.toString();
    }

    /**
     * 找顶层（不在括号内、不在字符串内）的关键字位置。
     * 坑点：自动齐套回写的 SET 里含子查询 WHERE，若用 sql.indexOf("WHERE") 会定位到子查询里，
     *       导致旧值查询条件错误，因此必须按括号深度扫描。
     */
    private static int findTopLevelKeyword(String sql, String keyword, int from) {
        int depth = 0;
        boolean inQuote = false;
        String upper = sql.toUpperCase();
        String kw = keyword.toUpperCase();
        for (int i = Math.max(0, from); i < sql.length(); i++) {
            char c = sql.charAt(i);
            if (c == '\'') {
                inQuote = !inQuote;
                continue;
            }
            if (inQuote) continue;
            if (c == '(') { depth++; continue; }
            if (c == ')') { depth--; continue; }
            if (depth == 0 && upper.startsWith(kw, i)
                    && (i == 0 || !Character.isLetterOrDigit(sql.charAt(i - 1)))
                    && (i + kw.length() >= sql.length() || !Character.isLetterOrDigit(sql.charAt(i + kw.length())))) {
                return i;
            }
        }
        return -1;
    }

    /** 列出 SQL 中所有 ? 的位置（忽略字符串字面量里的 ?），用于按 WHERE 位置裁剪 ParameterMapping */
    private static List<Integer> questionMarkPositions(String sql) {
        List<Integer> pos = new ArrayList<>();
        boolean inQuote = false;
        for (int i = 0; i < sql.length(); i++) {
            char c = sql.charAt(i);
            if (c == '\'') {
                inQuote = !inQuote;
            } else if (c == '?' && !inQuote) {
                pos.add(i);
            }
        }
        return pos;
    }

    private static class TableMeta {
        final String name;
        final String[] pk;
        final Map<String, String> fieldNames;

        TableMeta(String name, String[] pk, Map<String, String> fieldNames) {
            this.name = name;
            this.pk = pk;
            this.fieldNames = fieldNames;
        }
    }

    private static class BeforeResult {
        final List<Map<String, Object>> rows;
        final Map<String, Integer> types;

        BeforeResult(List<Map<String, Object>> rows, Map<String, Integer> types) {
            this.rows = rows;
            this.types = types;
        }
    }
}
