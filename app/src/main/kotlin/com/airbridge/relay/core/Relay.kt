package com.airbridge.relay.core

import android.content.Context
import com.airbridge.relay.work.FlushScheduler
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 采集层的统一入口：过滤 → 去重 → 入队 → 立即发送（失败由 WorkManager 兜底重试）。 */
object Relay {

    /** 返回发送任务的 Job；未开启对应转发类型或去重时返回 null。 */
    fun submit(context: Context, event: RelayEvent, onQueued: ((Boolean) -> Unit)? = null): Job? {
        val app = context.applicationContext
        // 关闭监听后不再处理采集事件；手动测试推送仍放行
        if (!AppGraph.settings.listening && event.type != EventType.TEST) return null
        if (!AppGraph.settings.forwarding.accepts(event)) return null
        if (event.type != EventType.TEST && Dedupe.isDuplicate(event)) return null

        return AppGraph.scope.launch {
            val settings = AppGraph.settings
            if ((!settings.listening && event.type != EventType.TEST) ||
                !settings.forwarding.accepts(event)) return@launch
            val id = try {
                MessageQueue.enqueue(app, event)
            } catch (e: android.database.sqlite.SQLiteException) {
                if (onQueued == null) throw e
                onQueued(false)
                return@launch
            }
            onQueued?.invoke(true)
            // 关闭监听后，仅这次手动测试可以发送，不顺带补发存量消息。
            if (settings.forwarding.paused) return@launch
            if (settings.listening) FlushScheduler.backup(app)
            MessageQueue.flush(app, testId = id.takeIf { event.type == EventType.TEST }, onlyMessageId = id)
        }
    }
}
