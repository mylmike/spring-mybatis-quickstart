package com.itheima.pojo;

/**
 * sfamuc_t 工单计划排程主档（dsdata/second）—— 主计划档明细表的实际数据表。
 * 2026-11-25 用户口径：主计划档从 sfaguc_t 换表到 sfamuc_t，字段一一对应（前缀 sfaguc→sfamuc）。
 *
 * 只读实测表结构：主键天然就是 5 列（sfamucent+sfamucsite+sfamuc002+sfamuc005+sfamuc006），
 * 无需像 sfaguc_t 那样做扩主键 DDL；sfamuc006(品号) NOT NULL，新增时必须填。
 * 类型：003/004/007 NUMBER(20,6)，005 NUMBER(10,0)，009/010/011 DATE，其余 VARCHAR2。
 */
public class sfamuc {
    private String sfamucent;
    private String sfamucsite;
    /** 序号（2026-11-27 新增 sfamucseq）：主计划行序号，数字型，前端首列展示并可编辑；落库字段 */
    private String sfamucseq;
    private String sfamuc002;   // 订单号
    private String sfamuc003;   // 需求总数
    private String sfamuc004;   // 供给总数
    private String sfamuc005;   // 订单序号
    private String sfamuc006;   // 品号
    private String sfamuc007;   // pph
    private String sfamuc008;   // 工单号
    private String sfamuc009;   // 开工日期
    private String sfamuc010;   // 完工日期
    private String sfamuc011;   // 订单交期
    private String sfamuc012;   // 计划员（工号/账号，落库；姓名另从 ooag_t.ooag011 带出显示，不落库）
    private String sfamuc013;   // 计划日期
    /** 阶数：BOM 展开后按 订单号+序号 的展开节点总行数（回写，用于判断是否全部发放） */
    private String sfamuc014;
    /** 线体（2026-11-26 新增）：ooeluc_t.ooeluc003 产线名称；按成本中心编号(sfamuc016)联动 */
    private String sfamuc015;
    /** 成本中心编号（2026-11-26 新增）：默认取工单成本中心 sfaa068；线体下拉按其联动过滤 */
    private String sfamuc016;
    /** 人数配置（2026-11-26 新增）：产线按排人数，NUMBER(22) */
    private String sfamuc017;
    /** 计划员姓名：查询时 LEFT JOIN ooag_t.ooag011 带出，只显示不落库 */
    private String planUserName;
    /** 品名/规格：查询时 LEFT JOIN imaal_t(imaal002='zh_CN') 带出 imaal003/imaal004，只显示不落库 */
    private String itemName;
    private String itemSpec;
    /** 主计划 UPPH 计算值（2026-11-27）：按 ecba_t.ecbaua050 算 ROUND(3600/ecbaua050, 2)，保留 2 位小数，
     *  ecba001=品号、ecba002='01'；BOM 展开 UPPH 仍用 imae_t.imae051，口径不同 */
    private String pphCalc;
    /** 业务员（2026-11-27 新增显示列）：查询时按订单单头 xmda_t.xmdaownid → ooag_t.ooag011 带出，与左表同口径，只显示不落库 */
    private String ooag011;
    /** 客户名称（2026-11-27 新增显示列）：查询时按订单单头 xmda_t.xmda004 → pmaal_t.pmaal004 带出，与左表同口径，只显示不落库 */
    private String customerName;

    public String getSfamucent() { return sfamucent; }
    public void setSfamucent(String sfamucent) { this.sfamucent = sfamucent; }

    public String getSfamucsite() { return sfamucsite; }
    public void setSfamucsite(String sfamucsite) { this.sfamucsite = sfamucsite; }

    public String getSfamucseq() { return sfamucseq; }
    public void setSfamucseq(String sfamucseq) { this.sfamucseq = sfamucseq; }

    public String getSfamuc002() { return sfamuc002; }
    public void setSfamuc002(String sfamuc002) { this.sfamuc002 = sfamuc002; }

    public String getSfamuc003() { return sfamuc003; }
    public void setSfamuc003(String sfamuc003) { this.sfamuc003 = sfamuc003; }

    public String getSfamuc004() { return sfamuc004; }
    public void setSfamuc004(String sfamuc004) { this.sfamuc004 = sfamuc004; }

    public String getSfamuc005() { return sfamuc005; }
    public void setSfamuc005(String sfamuc005) { this.sfamuc005 = sfamuc005; }

    public String getSfamuc006() { return sfamuc006; }
    public void setSfamuc006(String sfamuc006) { this.sfamuc006 = sfamuc006; }

    public String getSfamuc007() { return sfamuc007; }
    public void setSfamuc007(String sfamuc007) { this.sfamuc007 = sfamuc007; }

    public String getSfamuc008() { return sfamuc008; }
    public void setSfamuc008(String sfamuc008) { this.sfamuc008 = sfamuc008; }

    public String getSfamuc009() { return sfamuc009; }
    public void setSfamuc009(String sfamuc009) { this.sfamuc009 = sfamuc009; }

    public String getSfamuc010() { return sfamuc010; }
    public void setSfamuc010(String sfamuc010) { this.sfamuc010 = sfamuc010; }

    public String getSfamuc011() { return sfamuc011; }
    public void setSfamuc011(String sfamuc011) { this.sfamuc011 = sfamuc011; }

    public String getSfamuc012() { return sfamuc012; }
    public void setSfamuc012(String sfamuc012) { this.sfamuc012 = sfamuc012; }

    public String getSfamuc013() { return sfamuc013; }
    public void setSfamuc013(String sfamuc013) { this.sfamuc013 = sfamuc013; }

    public String getSfamuc014() { return sfamuc014; }
    public void setSfamuc014(String sfamuc014) { this.sfamuc014 = sfamuc014; }

    public String getSfamuc015() { return sfamuc015; }
    public void setSfamuc015(String sfamuc015) { this.sfamuc015 = sfamuc015; }

    public String getSfamuc016() { return sfamuc016; }
    public void setSfamuc016(String sfamuc016) { this.sfamuc016 = sfamuc016; }

    public String getSfamuc017() { return sfamuc017; }
    public void setSfamuc017(String sfamuc017) { this.sfamuc017 = sfamuc017; }

    public String getPlanUserName() { return planUserName; }
    public void setPlanUserName(String planUserName) { this.planUserName = planUserName; }

    public String getItemName() { return itemName; }
    public void setItemName(String itemName) { this.itemName = itemName; }

    public String getItemSpec() { return itemSpec; }
    public void setItemSpec(String itemSpec) { this.itemSpec = itemSpec; }

    public String getPphCalc() { return pphCalc; }
    public void setPphCalc(String pphCalc) { this.pphCalc = pphCalc; }

    public String getOoag011() { return ooag011; }
    public void setOoag011(String ooag011) { this.ooag011 = ooag011; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
}
