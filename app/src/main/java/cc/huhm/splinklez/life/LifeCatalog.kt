package cc.huhm.splinklez.life

/** v1.5.0 生活工具目錄。與網站 /life 的 slug 一致。 */
data class LifeItem(
    val slug: String,
    val title: String,
    val summary: String,
    val group: String,
    val needLogin: Boolean,
    val native: Boolean = false,
)

object LifeCatalog {
    val items: List<LifeItem> = listOf(
        LifeItem("aqi", "空氣品質預報", "未來四天空品區預報，以及給敏感族群的建議。", "天氣", false),
        LifeItem("sea", "海水浴場與海況", "沿岸潮汐、海象，以及海水浴場水質。", "天氣", false),
        LifeItem("mountain", "登山天氣", "常見登山步道與高山測站的氣溫、風與預報。", "天氣", false),
        LifeItem("radar", "雷達回波與衛星雲圖", "最新雷達整合回波與衛星雲圖。", "天氣", false),
        LifeItem("uv", "紫外線防曬建議", "所在縣市的紫外線指數，以及對應的防曬建議。", "天氣", false),
        LifeItem("trip", "出遊天氣比較", "比較兩個縣市未來 36 小時的天氣。", "天氣", false),
        LifeItem("metro", "捷運到站", "北中高桃捷運列車預估到站時間。", "交通", false),
        LifeItem("fuel", "加油站與充電站", "附近的中油加油站，以及有充電或換電的站點。", "交通", false),
        LifeItem("construction", "道路施工", "國道與主要縣市即時道路施工、交通管制。", "交通", false),
        LifeItem("er", "急診壅塞", "急救責任醫院急診等候人數。", "防災", false),
        LifeItem("gobag", "防災包清單", "家庭防災包檢查表，到期會提醒。", "防災", true),
        LifeItem("ice", "家庭緊急聯絡卡", "血型、過敏與緊急聯絡人。", "防災", true),
        LifeItem("trash-alert", "垃圾車到達提醒", "記下常去的清運點，接近時通知你。", "生活", true),
        LifeItem("ledger", "記帳本", "隨手記下支出，看今天和這個月花了多少。", "生活", true),
        LifeItem("idiom", "每日成語", "每天一則成語，附意思和例句。", "生活", false),
        LifeItem("countdown", "節日倒數", "下一個放假日還有幾天。", "生活", false),
        LifeItem("invoice", "發票對獎掃描", "掃描或輸入發票號碼，對最新一期中獎號碼。", "工具", false),
        LifeItem("fx", "匯率換算器", "用臺灣銀行牌告匯率快速換算。", "工具", false),
        LifeItem("utility", "水電費試算", "依公開費率估算住宅用電與自來水費用。", "工具", false),
        LifeItem("pomodoro", "番茄鐘", "專注 25 分鐘、休息 5 分鐘。可離線使用。", "工具", false, native = true),
    )

    val groups: List<String> = listOf("天氣", "交通", "防災", "生活", "工具")

    fun get(slug: String): LifeItem? = items.find { it.slug == slug }
}
