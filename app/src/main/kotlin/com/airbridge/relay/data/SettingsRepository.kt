package com.airbridge.relay.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class ChannelConfig(
    val id: String,
    val enabled: Boolean = false,
    val params: Map<String, String> = emptyMap()
)

/** 外观模式：跟随系统 / 强制浅色 / 强制深色。 */
@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

class SettingsRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _revision = MutableStateFlow(0L)

    /** 每次设置变更都会自增，界面据此重新读取。 */
    val revision: StateFlow<Long> = _revision

    @Volatile
    var forwarding: ForwardingPreferences = migrateForwardingPreferences(
        json, prefs.getString(KEY_FORWARDING, null), prefs.getString(LEGACY_FORWARDING_KEY, null)
    )
        private set

    var themeMode: ThemeMode = read(KEY_THEME_MODE, ThemeMode.LIGHT)
        private set

    private var protectedChannels: List<ChannelConfig> = read<List<ChannelConfig>>(KEY_CHANNELS, emptyList()).filter { it.id == "bark" }

    @Volatile
    var channels: List<ChannelConfig> = protectedChannels.map { channel ->
        mapContentKey(channel) { restoreSecret(channel.id, it) }
    }
        private set

    var recentPackages: List<String> = read(KEY_RECENT_PACKAGES, emptyList())
        private set

    @Volatile
    var historyLimit = prefs.getInt("history_limit", 100).coerceIn(0, 200)
        private set

    fun updateHistoryLimit(limit: Int) {
        historyLimit = limit.coerceIn(0, 200)
        prefs.edit().putInt("history_limit", historyLimit).apply()
        bump()
    }

    val barkReady: Boolean get() = channels.any { it.enabled && !it.params["device_key"].isNullOrBlank() }

    private val wasReceiver = prefs.getBoolean("receiver_role", !prefs.getString("receiver", null).isNullOrEmpty())

    /** 总监听开关：关闭后停止前台服务、不再采集和转发，重新打开 App 或重启手机后保持关闭。 */
    @Volatile
    var listening: Boolean = prefs.getBoolean(KEY_LISTENING, channels.isNotEmpty()) &&
        !wasReceiver && !forwarding.requiresReview && barkReady
        private set

    /** 隐藏后台：开启后 App 不出现在最近任务列表，避免随手一键清理时误删。 */
    var hideFromRecents: Boolean = prefs.getBoolean(KEY_HIDE_FROM_RECENTS, false)
        private set

    init {
        if (wasReceiver) {
            prefs.edit().putBoolean(KEY_LISTENING, false).putBoolean("receiver_role", false).apply()
        }
        val migratedChannels = protectedChannels.map { channel ->
            mapContentKey(channel) { migrateSecret(channel.id, it) }
        }
        if (migratedChannels != protectedChannels && prefs.edit()
                .putString(KEY_CHANNELS, json.encodeToString(migratedChannels)).commit()) {
            protectedChannels = migratedChannels
            channels = migratedChannels.map { channel -> mapContentKey(channel) { restoreSecret(channel.id, it) } }
        }
        if (!prefs.contains(KEY_FORWARDING) || prefs.contains(LEGACY_FORWARDING_KEY) || forwarding.requiresReview) {
            prefs.edit()
                .putString(KEY_FORWARDING, json.encodeToString(forwarding))
                .remove(LEGACY_FORWARDING_KEY)
                .putBoolean(KEY_LISTENING, listening)
                .apply()
        }
    }

    fun setHideFromRecents(enabled: Boolean) {
        if (hideFromRecents == enabled) return
        hideFromRecents = enabled
        prefs.edit().putBoolean(KEY_HIDE_FROM_RECENTS, enabled).apply()
        bump()
    }

    fun setListening(enabled: Boolean) {
        if (enabled && (!barkReady || forwarding.requiresReview)) return
        if (listening == enabled) return
        listening = enabled
        prefs.edit().putBoolean(KEY_LISTENING, enabled).apply()
        bump()
    }

    fun updateForwarding(block: (ForwardingPreferences) -> ForwardingPreferences) {
        val next = block(forwarding)
        forwarding = next.copy(
            notificationPackages = next.notificationPackages - ForwardingPreferences.EXCLUDED_PACKAGES,
            requiresReview = forwarding.requiresReview
        )
        write(KEY_FORWARDING, forwarding)
    }

    fun confirmForwardingScope() {
        if (!forwarding.requiresReview) return
        forwarding = forwarding.copy(requiresReview = false)
        write(KEY_FORWARDING, forwarding)
    }

    fun updateThemeMode(mode: ThemeMode) {
        if (themeMode == mode && prefs.contains(KEY_THEME_MODE)) return
        themeMode = mode
        write(KEY_THEME_MODE, mode)
    }

    fun channel(id: String): ChannelConfig = channels.firstOrNull { it.id == id } ?: ChannelConfig(id)

    @Synchronized
    fun updateChannel(config: ChannelConfig): Boolean {
        if (config.id != "bark") return false
        val keyName = ChannelSecretStore.contentKeyName(config.id)
        val previous = channel(config.id)
        val previousStored = protectedChannels.firstOrNull { it.id == config.id }
        val protected = if (keyName == null || keyName !in config.params) config else {
            val value = config.params[keyName].orEmpty()
            val wrapped = if (value == previous.params[keyName]) previousStored?.params?.get(keyName).orEmpty()
                else ChannelSecretStore.protect(config.id, value) ?: return false
            config.copy(params = config.params + (keyName to wrapped))
        }
        val next = protectedChannels.filterNot { it.id == config.id } + protected
        if (!prefs.edit().putString(KEY_CHANNELS, json.encodeToString(next)).commit()) return false
        protectedChannels = next
        channels = channels.filterNot { it.id == config.id } + config
        bump()
        return true
    }

    private fun mapContentKey(config: ChannelConfig, transform: (String) -> String): ChannelConfig {
        val name = ChannelSecretStore.contentKeyName(config.id) ?: return config
        val value = config.params[name] ?: return config
        return config.copy(params = config.params + (name to transform(value)))
    }

    private fun restoreSecret(label: String, stored: String): String =
        ChannelSecretStore.reveal(label, stored) ?: ChannelSecretStore.UNAVAILABLE

    private fun migrateSecret(label: String, stored: String): String =
        if (stored.isBlank() || ChannelSecretStore.isProtected(stored)) stored
        else ChannelSecretStore.protect(label, stored) ?: stored

    fun noteRecentPackage(pkg: String) {
        if (pkg in recentPackages) return
        recentPackages = (listOf(pkg) + recentPackages).take(MAX_RECENT_PACKAGES)
        write(KEY_RECENT_PACKAGES, recentPackages)
    }

    private inline fun <reified T> read(key: String, default: T): T =
        prefs.getString(key, null)
            ?.let { raw -> runCatching { json.decodeFromString<T>(raw) }.getOrNull() }
            ?: default

    private inline fun <reified T> write(key: String, value: T) {
        prefs.edit().putString(key, json.encodeToString(value)).apply()
        bump()
    }

    private fun bump() {
        _revision.update { it + 1 }
    }

    private companion object {
        const val PREFS = "airbridge"
        const val KEY_FORWARDING = "forwarding"
        const val LEGACY_FORWARDING_KEY = "rules"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_CHANNELS = "channels"
        const val KEY_RECENT_PACKAGES = "recent_packages"
        const val KEY_LISTENING = "listening_enabled"
        const val KEY_HIDE_FROM_RECENTS = "hide_from_recents"
        const val MAX_RECENT_PACKAGES = 60
    }
}
