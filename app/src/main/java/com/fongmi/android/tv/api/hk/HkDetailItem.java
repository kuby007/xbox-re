package com.fongmi.android.tv.api.hk;

/**
 * 详情解析出的原始条目（M3）。
 * 选择器：detail_find_rule 6 段 = 列表;标题;图片;描述;链接;样式。
 * JS：setResult 项的 title/url/pic_url/desc + 可选 line（线路名）/col_type。
 */
public class HkDetailItem {

    private String title = "";
    private String url = "";
    private String pic = "";
    private String desc = "";
    private String line = "";
    private String colType = "";
    /**
     * 条目 extra（功能补全批新增，星辰同弱项的补齐）：JS 详情 setResult 项可携带
     * extra（播放上下文 JSON），此前在 fromJsDetail 转 HkDetailItem 时被丢弃，
     * 详情页切集只能裸 URL 重解析。toVod 组装选集时逐集登记进 HkDetailBridge
     * 的 extra 注册表，与直达路（playHkDirect）同口径。选择器路无 extra 段，恒空。
     */
    private String extra = "";
    /** 干跑分类结论（HkRouter.detail 收编时由 HkEpisodeDryClassifier 写入；null=未分类）。 */
    private HkEpisodeDryClassifier.Verdict dryVerdict;

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title == null ? "" : title;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url == null ? "" : url;
    }

    public String getPic() {
        return pic;
    }

    public void setPic(String pic) {
        this.pic = pic == null ? "" : pic;
    }

    public String getDesc() {
        return desc;
    }

    public void setDesc(String desc) {
        this.desc = desc == null ? "" : desc;
    }

    public String getLine() {
        return line;
    }

    public void setLine(String line) {
        this.line = line == null ? "" : line;
    }

    public String getColType() {
        return colType;
    }

    public void setColType(String colType) {
        this.colType = colType == null ? "" : colType;
    }

    public String getExtra() {
        return extra;
    }

    public void setExtra(String extra) {
        this.extra = extra == null ? "" : extra;
    }

    public HkEpisodeDryClassifier.Verdict getDryVerdict() {
        return dryVerdict;
    }

    public void setDryVerdict(HkEpisodeDryClassifier.Verdict dryVerdict) {
        this.dryVerdict = dryVerdict;
    }

    /** 海报卡/纯展示项：无可播链接。 */
    public boolean isDisplayOnly() {
        String u = url.trim();
        return u.isEmpty() || "javascript:;".equalsIgnoreCase(u) || "javascript:void(0)".equalsIgnoreCase(u);
    }
}
