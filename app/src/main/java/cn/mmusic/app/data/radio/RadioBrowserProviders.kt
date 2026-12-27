package cn.mmusic.app.data.radio

/** 一个 Radio Browser 数据源/订阅地址（R-514）。priority 越小越先用。 */
data class RadioProvider(
    val name: String,
    val baseUrl: String,
    val type: String = "radio-browser",
    val priority: Int = 1,
)

/**
 * 用户指定的 7 个数据源（2026-12-19）：
 * tony 的 raapi.6deng.cn:3443 为 priority 0，是默认首选；其余六个沿用 global-radio 的原有地址。
 */
object RadioBrowserProviders {
    val all: List<RadioProvider> = listOf(
        RadioProvider("Radio Browser tony", "https://raapi.6deng.cn:3443", priority = 0),
        RadioProvider("Radio Browser US1", "https://us1.api.radio-browser.info", priority = 1),
        RadioProvider("Radio Browser DE1", "https://de1.api.radio-browser.info", priority = 1),
        RadioProvider("Radio Browser NL1", "https://nl1.api.radio-browser.info", priority = 1),
        RadioProvider("Radio Browser FR1", "https://fr1.api.radio-browser.info", priority = 1),
        RadioProvider("Radio Browser AT1", "https://at1.api.radio-browser.info", priority = 1),
        RadioProvider("Radio Browser ALL", "https://all.api.radio-browser.info", priority = 1),
    )

    /** 稳定按 priority、再按声明顺序排。 */
    val ordered: List<RadioProvider> = all.withIndex()
        .sortedWith(compareBy<IndexedValue<RadioProvider>> { it.value.priority }.thenBy { it.index })
        .map { it.value }
}
