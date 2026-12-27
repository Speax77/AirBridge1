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
            version = "0.15.21",
            date = "2026-12-27",
            notes = """
                ### 新增

                - 主导航支持左右全屏横滑切换页面，页面、底部导航和粒子随手指跟手移动；点击标签仍有过渡动画。
                - 规则页直接显示已选应用名单，可展开查看全部；点开可按「全部 / 已选」切换、搜索应用名或包名并点按移除。

                ### 修复

                - Bark 通道粘贴 Bark 首页的示例命令、JSON 或「地址和密钥」时也能正确取出 Device Key。
                - Bark 提示 failed to get device token 时，会说明怎么重新复制正确的密钥。
            """.trimIndent()
        ),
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
        )
    )
}
