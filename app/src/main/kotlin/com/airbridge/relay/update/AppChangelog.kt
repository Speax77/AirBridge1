package com.airbridge.relay.update

/** 应用内嵌的最近版本更新日志，设置页「历史更新日志」使用。 */
data class ChangelogEntry(
    val version: String,
    val date: String,
    val notes: String
)

object AppChangelog {

    /** 按时间倒序，只展示最近三个版本；手机端保持简短，详细内容放 GitHub Release。 */
    val recent: List<ChangelogEntry> = listOf(
        ChangelogEntry(
            version = "0.15.20",
            date = "2026-12-27",
            notes = """
                ### 新增

                - 免打扰可选法定工作日、休息日、周一至周五、周末或自选星期，已有设置仍每天生效。
                - 内置中国大陆 2025 至 2027 年放假和调休安排。跨午夜的时段按开始那天判断。

                ### 兼容性

                - 支持 Android 5.0 及以上，解决 Android 7 等旧系统无法安装的问题。
                - Android 5.0 至 7.1 设置呼叫转移时需在拨号界面确认，暂不支持定时自动切换。
            """.trimIndent()
        ),
        ChangelogEntry(
            version = "0.15.19",
            date = "2026-12-27",
            notes = """
                ### 重要说明

                - 之前域名已停用，请用手机浏览器打开新域名 https://airbridge.traesite.cn 下载 0.15.19 覆盖安装一次
                - 0.15.15 及以后版本可直接在 App 内更新

                ### 新增

                - 全新粒子界面，状态、连接与切换页面由同一组粒子形态变化呈现。
                - 设置 → 外观新增「极简模式」，打开可回到原版界面。
                - 默认启动为深色模式，可在设置 → 外观中切换。

                ### 改进

                - 应用图标重绘为更协调的蓝色线条信封。

                ### 其他

                - 电脑端同步发布 0.15.19，版本号保持一致。
            """.trimIndent()
        ),
        ChangelogEntry(
            version = "0.15.18",
            date = "2026-12-26",
            notes = """
                ### 重要说明

                - 官网新域名 https://airbridge.traesite.cn
                - 0.15.14 及更早版本点检查更新或下载会失败或打开空白页
                - 请用手机浏览器打开上面网址，手动下载 0.15.18 覆盖安装一次
                - 0.15.15 及以后版本可直接在 App 内更新
            """.trimIndent()
        )
    )
}
