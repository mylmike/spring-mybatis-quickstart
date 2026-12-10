package com.itheima.mapper.second;

import java.util.List;
import java.util.Map;

/**
 * 自制件 / 委外件「对应生产工单」批量查询 SQL 构造器。
 *
 * 背景：单条版 querySubWorkOrder 按 (订单号, 订单序号, 品号) 逐个查 sfaa_t，自动计算时去重后
 *       仍有上千个 key，前端并发 10 也要上百轮 HTTP 往返，是「展开工单单身」1m28s 的主瓶颈。
 * 批量版：用 ROW_NUMBER() 窗口函数一次算出所有 key 各自「开单日期最新」的一张工单，
 *       等价单条版的 ORDER BY sfaadocdt DESC + ROWNUM <= 1；前端按 (orderno,orderseq,itemno)
 *       建 Map 回填 subMap，查不到的保持 null → 写「无对应工单」，结果与逐查完全一致。
 *
 * 参数：ent / site / keys(List&lt;Map&gt;，元素含 orderno / orderseq / itemno)。
 *       单批建议 keys ≤ 300（Oracle IN 列表上限 1000，留余量）；前端多分几批调用即可。
 * 返回列：sfaadocno / sfaa012(生产数量) / sfaa050(入库数量) / sfaa020(预计完工日) /
 *         orderno / orderseq / itemno（前端建 key 用）
 */
public class SubWorkOrderSqlProvider {

    @SuppressWarnings("unchecked")
    public String querySubWorkOrderBatch(final Map<String, Object> params) {
        Object raw = params.get("keys");
        List<?> keys = (raw instanceof List) ? (List<?>) raw : java.util.Collections.emptyList();

        StringBuilder sb = new StringBuilder();
        sb.append("SELECT sfaadocno, sfaa012, sfaa050, sfaa020, orderno, orderseq, itemno FROM (");
        sb.append("  SELECT sfaadocno, sfaa012, sfaa050, sfaa020,");
        sb.append("         TRIM(sfaa022) AS orderno, TRIM(sfaa023) AS orderseq, TRIM(sfaa010) AS itemno,");
        sb.append("         ROW_NUMBER() OVER (");
        // 【性能】分区/谓词不再包 TRIM：sfaa022/sfaa023/sfaa010/sfaasite 为 CHAR，
        // Oracle 对 CHAR 与 VARCHAR2 字面量比较会自动忽略尾部空格，结果与 TRIM 后比较一致；
        // 而函数包裹会让索引全部失效（实测每批 300 key 全表扫 5~6s）。输出列仍保留 TRIM。
        sb.append("           PARTITION BY sfaa022, sfaa023, sfaa010");
        sb.append("           ORDER BY sfaadocdt DESC) AS rn");
        sb.append("    FROM sfaa_t");
        sb.append("   WHERE sfaaent = TO_NUMBER(#{ent}) AND sfaasite = #{site}");
        if (keys.isEmpty()) {
            sb.append("     AND 1 = 0");
        } else {
            sb.append("     AND (sfaa022, sfaa023, sfaa010) IN (");
            for (int i = 0; i < keys.size(); i++) {
                if (i > 0) sb.append(",");
                sb.append("(#{keys[").append(i).append("].orderno},");
                sb.append(" #{keys[").append(i).append("].orderseq},");
                sb.append(" #{keys[").append(i).append("].itemno})");
            }
            sb.append(")");
        }
        sb.append(") WHERE rn = 1");
        return sb.toString();
    }
}
