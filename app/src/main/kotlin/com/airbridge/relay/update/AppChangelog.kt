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
            version = "0.15.18",
            date = "2026-12-26",
            notes = """
                ### 重要说明

                - 官网已启用新域名 https://airbridge.traesite.cn
                - 0.15.14 及更早版本内置的旧下载地址已停用，点检查更新或下载会失败，或打开空白页，无法自动更新。
                - 请用手机浏览器打开新域名 https://airbridge.traesite.cn 手动下载 0.15.18 覆盖安装一次，之后应用内更新即可正常使用。
                - 0.15.15 及以后版本可直接在 App 内更新到本版。
            """.trimIndent()
        ),
        ChangelogEntry(
            version = "0.15.17",
            date = "2026-12-26",
            notes = """
                ### 新增

                - Bark 通道支持 AES-GCM 加密推送：填写加密密钥后只发送密文，Bark 服务器看不到通知内容。
                - Bark 通道新增「保存到 Bark 历史记录」开关和「自动过期时间」，验证码等敏感消息可以不进历史或自动过期。
            """.trimIndent()
        ),
        ChangelogEntry(
            version = "0.15.16",
            date = "2026-12-26",
            notes = "修复链接与网络bug"
        )
    )
}
