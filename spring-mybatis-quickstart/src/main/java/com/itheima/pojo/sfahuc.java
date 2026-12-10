package com.itheima.pojo;

public class sfahuc {
    private String sfahucent;
    private String sfahucsite;
    private String sfahucdocno;
    private String sfahucseq;
    private String sfahuc001;
    private String sfahuc002;
    private String sfahuc003;
    private String sfahuc004;
    private String sfahuc005;
    private String sfahuc006;
    private String sfahuc007;
    private String sfahuc008;
    private String sfahuc009;
    private String sfahuc010;   // 产线（字符型）
    private String sfahuc011;   // 订单需求数量（NUMBER）

    private String sfaastus;    // 工单结案状态（取自 sfaa_t，LEFT JOIN 工单主表）
    private String sfaa050;     // 入库数量（取自 sfaa_t）
    private String sfaa049;     // 已发料套数（取自 sfaa_t）
    private String yuLiang;     // 余量 = sfaa012 - sfaa050（取自 sfaa_t）
    private String sfahuc012;   // 人数
    private String sfahuc013;   // 工作时长
    private String sfahuc014;   // UPPH值
    private String sfahuc015;   // 日产量 = sfahuc012 * sfahuc013 * sfahuc014
    private String sfahuc016;   // 排程数量（前端传入）
    private String sfahuc017;   // 齐套数（自动计算物料齐套性回写）
    private String sfahuc019;   // 是否齐套（自动计算物料齐套性回写 Y/N）
    private String sfahuc020;   // 采购件齐套数（该工单所有采购件 imaf013='1' 的最小成套数 sfakuc018）
    private String sfahuc021;   // 采购件是否齐套（该工单所有采购件 sfakuc019 均为 Y 则 Y，否则 N）
    private String sfahuc022;   // 需求日期（直接上阶工单的开工日期；上阶无开工日期则逐级向上追溯，最终兜底出货日期）
    private String sfahuc023;   // 是否计划排程自动匹配（Y/N）：命中库存/自由工单自动适配的行写 Y（用户 2026-11-20 口径）
    private String sfahuc025;   // 上级工单号：直接上阶的完整工单号串（多张空格分隔），2026-12-04 口径，需 VARCHAR2(200)
    private String sfahuc026;   // BOM层级：加入右表时从左侧 BOM 树的 level 带入，2026-11-26 新增（NUMBER(22)）
    private String sfahuc027;   // 计划日期：2026-12-01 新列，取自主计划档 sfamuc_t.sfamuc013（YYYY-MM-DD）
    private String sfahuc028;   // 需求数量：2026-12-04 新列，写入工单展开逐阶计算出的可排数量（NUMBER，仅供右表展示核对）
    private String sfahuc029;   // 上阶品号：直接上阶 BOM 节点的品号，2026-12-09 新列
    private String costCenterName; // 成本中心名称（ooefl_t.ooefl003，查询时关联返回，不落库）
    // 2026-11-28 仅查询返回、不落库：左表行背景色状态（'new'=sfahuc024 空 / 'modified'=sfahuc024<sfahucmoddt / ''）
    private String calcStatus;
    private String calcDateStr;    // sfahuc024 格式化字符串（YYYY-MM-DD HH24:MI:SS，仅排查用）
    private String modDateStr;     // sfahucmoddt 格式化字符串（同上）

    private String sfahucstus;  // 状态码
    private String sfahuccrtdt; // 创建日期时间
    private String sfahuccrtid; // 创建人（userid）
    private String sfahucmoddt; // 修改日期时间
    private String sfahucmodid; // 修改人（userid）

    private String xmdc012;     // 出货日期（取自订单单身档 xmdc_t，LEFT JOIN 取得）
    private String pmaal004;    // 客户简称（取自客户基本档 pmaal_t，经 xmda_t 关联取得）
    private String ooag011;     // 业务员（取自作业人员档 ooag_t，经 xmda_t 关联取得）

    public String getSfahucent() { return sfahucent; }
    public void setSfahucent(String sfahucent) { this.sfahucent = sfahucent; }

    public String getSfahucsite() { return sfahucsite; }
    public void setSfahucsite(String sfahucsite) { this.sfahucsite = sfahucsite; }

    public String getSfahucdocno() { return sfahucdocno; }
    public void setSfahucdocno(String sfahucdocno) { this.sfahucdocno = sfahucdocno; }

    public String getSfahucseq() { return sfahucseq; }
    public void setSfahucseq(String sfahucseq) { this.sfahucseq = sfahucseq; }

    public String getSfahuc001() { return sfahuc001; }
    public void setSfahuc001(String sfahuc001) { this.sfahuc001 = sfahuc001; }

    public String getSfahuc002() { return sfahuc002; }
    public void setSfahuc002(String sfahuc002) { this.sfahuc002 = sfahuc002; }

    public String getSfahuc003() { return sfahuc003; }
    public void setSfahuc003(String sfahuc003) { this.sfahuc003 = sfahuc003; }

    public String getSfahuc004() { return sfahuc004; }
    public void setSfahuc004(String sfahuc004) { this.sfahuc004 = sfahuc004; }

    public String getSfahuc005() { return sfahuc005; }
    public void setSfahuc005(String sfahuc005) { this.sfahuc005 = sfahuc005; }

    public String getSfahuc006() { return sfahuc006; }
    public void setSfahuc006(String sfahuc006) { this.sfahuc006 = sfahuc006; }

    public String getSfahuc007() { return sfahuc007; }
    public void setSfahuc007(String sfahuc007) { this.sfahuc007 = sfahuc007; }

    public String getSfahuc008() { return sfahuc008; }
    public void setSfahuc008(String sfahuc008) { this.sfahuc008 = sfahuc008; }

    public String getSfahuc009() { return sfahuc009; }
    public void setSfahuc009(String sfahuc009) { this.sfahuc009 = sfahuc009; }

    public String getSfahuc010() { return sfahuc010; }
    public void setSfahuc010(String sfahuc010) { this.sfahuc010 = sfahuc010; }

    public String getSfahuc011() { return sfahuc011; }
    public void setSfahuc011(String sfahuc011) { this.sfahuc011 = sfahuc011; }

    public String getSfaastus() { return sfaastus; }
    public void setSfaastus(String sfaastus) { this.sfaastus = sfaastus; }

    public String getSfahuc012() { return sfahuc012; }
    public void setSfahuc012(String sfahuc012) { this.sfahuc012 = sfahuc012; }

    public String getSfahuc013() { return sfahuc013; }
    public void setSfahuc013(String sfahuc013) { this.sfahuc013 = sfahuc013; }

    public String getSfahuc014() { return sfahuc014; }
    public void setSfahuc014(String sfahuc014) { this.sfahuc014 = sfahuc014; }

    public String getSfahuc015() { return sfahuc015; }
    public void setSfahuc015(String sfahuc015) { this.sfahuc015 = sfahuc015; }

    public String getSfahuc016() { return sfahuc016; }
    public void setSfahuc016(String sfahuc016) { this.sfahuc016 = sfahuc016; }

    public String getSfahuc017() { return sfahuc017; }
    public void setSfahuc017(String sfahuc017) { this.sfahuc017 = sfahuc017; }

    public String getSfahuc019() { return sfahuc019; }
    public void setSfahuc019(String sfahuc019) { this.sfahuc019 = sfahuc019; }

    public String getSfahuc020() { return sfahuc020; }
    public void setSfahuc020(String sfahuc020) { this.sfahuc020 = sfahuc020; }

    public String getSfahuc021() { return sfahuc021; }
    public void setSfahuc021(String sfahuc021) { this.sfahuc021 = sfahuc021; }

    public String getSfahuc022() { return sfahuc022; }
    public void setSfahuc022(String sfahuc022) { this.sfahuc022 = sfahuc022; }

    public String getSfahuc023() { return sfahuc023; }
    public void setSfahuc023(String sfahuc023) { this.sfahuc023 = sfahuc023; }

    public String getSfahuc025() { return sfahuc025; }
    public void setSfahuc025(String sfahuc025) { this.sfahuc025 = sfahuc025; }

    public String getSfahuc026() { return sfahuc026; }
    public void setSfahuc026(String sfahuc026) { this.sfahuc026 = sfahuc026; }

    public String getSfahuc027() { return sfahuc027; }
    public void setSfahuc027(String sfahuc027) { this.sfahuc027 = sfahuc027; }

    public String getSfahuc028() { return sfahuc028; }
    public void setSfahuc028(String sfahuc028) { this.sfahuc028 = sfahuc028; }

    public String getSfahuc029() { return sfahuc029; }
    public void setSfahuc029(String sfahuc029) { this.sfahuc029 = sfahuc029; }

    public String getCostCenterName() { return costCenterName; }
    public void setCostCenterName(String costCenterName) { this.costCenterName = costCenterName; }

    // 2026-11-28 查询返回的计算状态（不落库，SQL 别名 CALCSTATUS / CALCDATESTR / MODDATESTR）
    public String getCalcStatus() { return calcStatus; }
    public void setCalcStatus(String calcStatus) { this.calcStatus = calcStatus; }
    public String getCalcDateStr() { return calcDateStr; }
    public void setCalcDateStr(String calcDateStr) { this.calcDateStr = calcDateStr; }
    public String getModDateStr() { return modDateStr; }
    public void setModDateStr(String modDateStr) { this.modDateStr = modDateStr; }

    public String getSfahucstus() { return sfahucstus; }
    public void setSfahucstus(String sfahucstus) { this.sfahucstus = sfahucstus; }
    public String getSfahuccrtdt() { return sfahuccrtdt; }
    public void setSfahuccrtdt(String sfahuccrtdt) { this.sfahuccrtdt = sfahuccrtdt; }
    public String getSfahuccrtid() { return sfahuccrtid; }
    public void setSfahuccrtid(String sfahuccrtid) { this.sfahuccrtid = sfahuccrtid; }
    public String getSfahucmoddt() { return sfahucmoddt; }
    public void setSfahucmoddt(String sfahucmoddt) { this.sfahucmoddt = sfahucmoddt; }
    public String getSfahucmodid() { return sfahucmodid; }
    public void setSfahucmodid(String sfahucmodid) { this.sfahucmodid = sfahucmodid; }

    public String getXmdc012() { return xmdc012; }
    public void setXmdc012(String xmdc012) { this.xmdc012 = xmdc012; }

    public String getPmaal004() { return pmaal004; }
    public void setPmaal004(String pmaal004) { this.pmaal004 = pmaal004; }

    public String getOoag011() { return ooag011; }
    public void setOoag011(String ooag011) { this.ooag011 = ooag011; }

    public String getSfaa050() { return sfaa050; }
    public void setSfaa050(String sfaa050) { this.sfaa050 = sfaa050; }

    public String getSfaa049() { return sfaa049; }
    public void setSfaa049(String sfaa049) { this.sfaa049 = sfaa049; }

    public String getYuLiang() { return yuLiang; }
    public void setYuLiang(String yuLiang) { this.yuLiang = yuLiang; }
}
