package com.airbridge.relay.core

import android.content.Context
import com.airbridge.relay.work.FlushScheduler
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 采集层的统一入口：过滤 → 去重 → 入队 → 立即发送（失败由 WorkManager 兜底重试）。 */
object Relay {

    /** 返回发送任务的 Job；被规则过滤或去重时返回 null。 */
    fun submit(context: Context, event: RelayEvent): Job? {
        val app = context.applicationContext
        // 接收端不转发本机消息，否则两台手机互收会绕成环
        if (AppGraph.settings.receiverRole) return null
        // 关闭监听后不再处理采集事件；手动测试推送仍放行
        if (!AppGraph.settings.listening && event.type != EventType.TEST) return null
        val rules = AppGraph.settings.rules
        val filtered = RuleEngine.evaluate(event, rules) ?: return null
        if (filtered.type != EventType.TEST && Dedupe.isDuplicate(filtered, rules.dedupeSeconds)) return null

        return AppGraph.scope.launch {
            val settings = AppGraph.settings
            if (settings.receiverRole || (!settings.listening && filtered.type != EventType.TEST) ||
                (settings.rules.paused && filtered.type == EventType.TEST)) return@launch
            val id = MessageQueue.enqueue(app, filtered)
            // 关闭监听后，仅这次手动测试可以发送，不顺带补发存量消息。
            if (settings.rules.paused) return@launch
            if (settings.listening) FlushScheduler.backup(app)
            MessageQueue.flush(app, testId = id.takeIf { filtered.type == EventType.TEST }, onlyMessageId = id)
        }
    }
}
