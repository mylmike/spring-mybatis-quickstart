package com.itheima.pojo;

/**
 * sfaguc_t 工单计划排程主档（dsdata/second）
 * 主键（2026-11-25 用户确认扩为 5 列，DDL 见 sql/sfaguc_pk_alter.sql）：
 *   sfagucent + sfagucsite + sfaguc002（订单号）+ sfaguc005（订单序号）+ sfaguc006（品号）
 * 原主键只有前 4 列，同一订单序号下的多个品号会被合并/撞主键；扩品号后主计划档按品号逐行管理。
 *
 * 字段口径：
 *   sfaguc003 需求总数 —— 原按 订单+序号 汇总 BOM 展开「订单需求用量」；扩主键后按 订单+序号+品号 汇总
 *   sfaguc004 供给总数 —— 原按 订单+序号 汇总 sfahuc_t.SUM(sfahuc016)；扩主键后按 订单+序号+品号 汇总
 *   sfaguc007 pph / sfaguc008 工单号 / sfaguc009 开工日期 / sfaguc010 完工日期 / sfaguc011 订单交期
 *   —— 截图中的 DB 字段，之前 Java 从未赋值；主计划档新增时从订单带出 006/011，其余留空由用户编辑
 */
public class sfaguc {
    private String sfagucent;
    private String sfagucsite;
    private String sfaguc002;   // 订单号
    private String sfaguc003;   // 需求总数
    private String sfaguc004;   // 供给总数（排程总数）
    private String sfaguc005;   // 序号（订单序号）
    private String sfaguc006;   // 品号（主键第 5 列）
    private String sfaguc007;   // pph
    private String sfaguc008;   // 工单号
    private String sfaguc009;   // 开工日期
    private String sfaguc010;   // 完工日期
    private String sfaguc011;   // 订单交期

    public String getSfagucent() { return sfagucent; }
    public void setSfagucent(String sfagucent) { this.sfagucent = sfagucent; }

    public String getSfagucsite() { return sfagucsite; }
    public void setSfagucsite(String sfagucsite) { this.sfagucsite = sfagucsite; }

    public String getSfaguc002() { return sfaguc002; }
    public void setSfaguc002(String sfaguc002) { this.sfaguc002 = sfaguc002; }

    public String getSfaguc003() { return sfaguc003; }
    public void setSfaguc003(String sfaguc003) { this.sfaguc003 = sfaguc003; }

    public String getSfaguc004() { return sfaguc004; }
    public void setSfaguc004(String sfaguc004) { this.sfaguc004 = sfaguc004; }

    public String getSfaguc005() { return sfaguc005; }
    public void setSfaguc005(String sfaguc005) { this.sfaguc005 = sfaguc005; }

    public String getSfaguc006() { return sfaguc006; }
    public void setSfaguc006(String sfaguc006) { this.sfaguc006 = sfaguc006; }

    public String getSfaguc007() { return sfaguc007; }
    public void setSfaguc007(String sfaguc007) { this.sfaguc007 = sfaguc007; }

    public String getSfaguc008() { return sfaguc008; }
    public void setSfaguc008(String sfaguc008) { this.sfaguc008 = sfaguc008; }

    public String getSfaguc009() { return sfaguc009; }
    public void setSfaguc009(String sfaguc009) { this.sfaguc009 = sfaguc009; }

    public String getSfaguc010() { return sfaguc010; }
    public void setSfaguc010(String sfaguc010) { this.sfaguc010 = sfaguc010; }

    public String getSfaguc011() { return sfaguc011; }
    public void setSfaguc011(String sfaguc011) { this.sfaguc011 = sfaguc011; }
}
