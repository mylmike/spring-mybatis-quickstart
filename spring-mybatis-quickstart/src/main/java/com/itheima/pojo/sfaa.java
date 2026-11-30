package com.itheima.pojo;

public class sfaa {
    private String sfaadocno;
    private String sfaa010;
    private String sfaa012;
    private String sfaa019;
    private String sfaa020;
    private String sfaa021;
    private String sfaa022;
    private String sfaa023;
    private String sfaa050;
    private String sfaastus;

    public String getSfaadocno() { return sfaadocno; }
    public void setSfaadocno(String sfaadocno) { this.sfaadocno = sfaadocno; }

    public String getSfaa010() { return sfaa010; }
    public void setSfaa010(String sfaa010) { this.sfaa010 = sfaa010; }

    public String getSfaa012() { return sfaa012; }
    public void setSfaa012(String sfaa012) { this.sfaa012 = sfaa012; }

    public String getSfaa019() { return sfaa019; }
    public void setSfaa019(String sfaa019) { this.sfaa019 = sfaa019; }

    public String getSfaa020() { return sfaa020; }
    public void setSfaa020(String sfaa020) { this.sfaa020 = sfaa020; }

    public String getSfaa021() { return sfaa021; }
    public void setSfaa021(String sfaa021) { this.sfaa021 = sfaa021; }

    public String getSfaa022() { return sfaa022; }
    public void setSfaa022(String sfaa022) { this.sfaa022 = sfaa022; }

    public String getSfaa023() { return sfaa023; }
    public void setSfaa023(String sfaa023) { this.sfaa023 = sfaa023; }

    public String getSfaa050() { return sfaa050; }
    public void setSfaa050(String sfaa050) { this.sfaa050 = sfaa050; }

    public String getSfaastus() { return sfaastus; }
    public void setSfaastus(String sfaastus) { this.sfaastus = sfaastus; }

    private String sfaa068;
    public String getSfaa068() { return sfaa068; }
    public void setSfaa068(String sfaa068) { this.sfaa068 = sfaa068; }

    private String ooefl003;
    public String getOoefl003() { return ooefl003; }
    public void setOoefl003(String ooefl003) { this.ooefl003 = ooefl003; }

    private String upph;        // UPPH = 3600 / imae051（标准工时）；imae051 为 0 或 NULL 时为 0
    public String getUpph() { return upph; }
    public void setUpph(String upph) { this.upph = upph; }

    private String pmaal004;    // 客户简称（经 xmda_t.xmda004 关联 pmaal_t，zh_CN）
    public String getPmaal004() { return pmaal004; }
    public void setPmaal004(String pmaal004) { this.pmaal004 = pmaal004; }

    private String ooag011;     // 业务员姓名（经 xmda_t.xmda002 关联 ooag_t）
    public String getOoag011() { return ooag011; }
    public void setOoag011(String ooag011) { this.ooag011 = ooag011; }

    private String xmdc012;     // 出货日期（经 xmdc_t 按 订单号+订单序号 关联）
    public String getXmdc012() { return xmdc012; }
    public void setXmdc012(String xmdc012) { this.xmdc012 = xmdc012; }

}
