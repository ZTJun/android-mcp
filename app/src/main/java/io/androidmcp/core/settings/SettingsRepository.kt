package io.androidmcp.core.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.androidmcp.core.router.Channel
import io.androidmcp.core.router.Operation
import io.androidmcp.core.router.SettingsRepositoryDelegate
import io.androidmcp.core.router.toBenchmark
import io.androidmcp.core.router.toCodec
import io.androidmcp.core.router.toMatrix
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val Context.dataStore by preferencesDataStore(name = "android_mcp")

class SettingsRepository(private val context: Context) : SettingsRepositoryDelegate {

    // 设置值缓存（app 级、进程内常驻）：页面销毁重建后重新收集时，首帧即当前值，
    // 消除"从默认值动画到当前值"的闪变（M3 Switch/Checkbox 自带切换动画会放大该问题）
    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun <T> Flow<T>.cached(initial: T): StateFlow<T> {
        val state = MutableStateFlow(initial)
        cacheScope.launch { collect { state.value = it } }
        return state.asStateFlow()
    }

    private object Keys {
        val ONBOARDING = booleanPreferencesKey("onboarding_complete")
        val TOKEN = stringPreferencesKey("access_token")
        val BIND_HOST = stringPreferencesKey("bind_host")
        val PORT = intPreferencesKey("server_port")
        val SERVER_ENABLED = booleanPreferencesKey("server_enabled")
        val LOG_SERVER_ENABLED = booleanPreferencesKey("log_server_enabled")
        val MATRIX = stringPreferencesKey("feature_matrix")
        val BENCHMARK = stringPreferencesKey("benchmark_results")
        val DEBUG_MODE = booleanPreferencesKey("debug_mode")
        val DEBUG_NO_TOKEN_MCP = booleanPreferencesKey("debug_no_token_mcp")
        val DEBUG_NO_TOKEN_LOGS = booleanPreferencesKey("debug_no_token_logs")
        val DEBUG_BIND = stringPreferencesKey("debug_bind")
        val DEBUG_BIND_LABEL = intPreferencesKey("debug_bind_label")
        val TICKER_LOGS_INTERVAL_MS = intPreferencesKey("ticker_logs_interval_ms")
        val TICKER_DEVICE_INTERVAL_MS = intPreferencesKey("ticker_device_interval_ms")
        val TICKER_LOGS_SUCCESS_LOG = stringPreferencesKey("ticker_logs_success_log")
        val TICKER_LOGS_SKIP_LOG = stringPreferencesKey("ticker_logs_skip_log")
        val TICKER_DEVICE_SUCCESS_LOG = stringPreferencesKey("ticker_device_success_log")
        val TICKER_DEVICE_SKIP_LOG = stringPreferencesKey("ticker_device_skip_log")
        val LAN_TLS = booleanPreferencesKey("lan_tls")
        val TLS_PORT = intPreferencesKey("tls_port")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        val UI_ANIMATIONS = booleanPreferencesKey("ui_animations")
        val MAX_SESSIONS = intPreferencesKey("max_sessions")
        val WATCHDOG_RESTART = booleanPreferencesKey("watchdog_restart")
    }

    companion object {
        const val BIND_LOCALHOST = "127.0.0.1"
        const val BIND_DUAL_STACK = "::"
        const val DEFAULT_LOGS_INTERVAL_MS = 5000
        const val DEFAULT_DEVICE_INTERVAL_MS = 2000
        const val DEFAULT_TLS_PORT = 8443
        const val DEFAULT_MAX_SESSIONS = 8
        const val MIN_MAX_SESSIONS = 1
        const val MAX_MAX_SESSIONS = 32
    }

    val onboardingComplete: StateFlow<Boolean> =
        context.dataStore.data.map { it[Keys.ONBOARDING] ?: false }.cached(false)

    val accessToken: StateFlow<String> =
        context.dataStore.data.map { it[Keys.TOKEN] ?: "" }.cached("")

    val bindHost: StateFlow<String> =
        context.dataStore.data.map { it[Keys.BIND_HOST] ?: "127.0.0.1" }.distinctUntilChanged().cached("127.0.0.1")

    val serverPort: StateFlow<Int> =
        context.dataStore.data.map { it[Keys.PORT] ?: 8080 }.distinctUntilChanged().cached(8080)

    /** server 期望开关状态（持久化；进程被杀后据此恢复或保持停止） */
    val serverEnabled: StateFlow<Boolean> =
        context.dataStore.data.map { it[Keys.SERVER_ENABLED] ?: false }.distinctUntilChanged().cached(false)

    val logServerEnabled: StateFlow<Boolean> =
        context.dataStore.data.map { it[Keys.LOG_SERVER_ENABLED] ?: false }.cached(false)

    val featureMatrix: StateFlow<Map<Operation, Set<Channel>>> =
        context.dataStore.data.map { prefs ->
            val raw = prefs[Keys.MATRIX]
            if (raw.isNullOrBlank()) defaultMatrix() else raw.toMatrix().ifEmpty { defaultMatrix() }
        }.distinctUntilChanged().cached(defaultMatrix())

    val benchmarkResults: StateFlow<Map<Operation, Map<Channel, Long>>> =
        context.dataStore.data.map { prefs ->
            prefs[Keys.BENCHMARK]?.toBenchmark() ?: emptyMap()
        }.cached(emptyMap())

    val debugMode: StateFlow<Boolean> =
        context.dataStore.data.map { it[Keys.DEBUG_MODE] ?: false }.distinctUntilChanged().cached(false)

    val debugNoTokenMCP: StateFlow<Boolean> =
        context.dataStore.data.map { it[Keys.DEBUG_NO_TOKEN_MCP] ?: false }.distinctUntilChanged().cached(false)

    val debugNoTokenLogs: StateFlow<Boolean> =
        context.dataStore.data.map { it[Keys.DEBUG_NO_TOKEN_LOGS] ?: false }.distinctUntilChanged().cached(false)

    val debugBind: StateFlow<String> =
        context.dataStore.data.map { it[Keys.DEBUG_BIND] ?: BIND_LOCALHOST }.distinctUntilChanged().cached(BIND_LOCALHOST)

    // 监听地址档位（0=仅本地 1=局域网 2=公共网络）：局域网/公共网络绑定值同为 "::"，
    // 必须单独记档位；老数据无 label 时按 bind 值回退（"::" → 1）
    val debugBindLabel: StateFlow<Int> = combine(
        context.dataStore.data.map { it[Keys.DEBUG_BIND_LABEL] },
        context.dataStore.data.map { it[Keys.DEBUG_BIND] ?: BIND_LOCALHOST },
    ) { label, bind -> label ?: if (bind == BIND_DUAL_STACK) 1 else 0 }
        .distinctUntilChanged().cached(0)

    val tickerLogsIntervalMs: StateFlow<Int> =
        context.dataStore.data.map { it[Keys.TICKER_LOGS_INTERVAL_MS] ?: DEFAULT_LOGS_INTERVAL_MS }
            .distinctUntilChanged().cached(DEFAULT_LOGS_INTERVAL_MS)

    val tickerDeviceIntervalMs: StateFlow<Int> =
        context.dataStore.data.map { it[Keys.TICKER_DEVICE_INTERVAL_MS] ?: DEFAULT_DEVICE_INTERVAL_MS }
            .distinctUntilChanged().cached(DEFAULT_DEVICE_INTERVAL_MS)

    val tickerLogsSuccessLog: StateFlow<String> =
        context.dataStore.data.map { it[Keys.TICKER_LOGS_SUCCESS_LOG] ?: "off" }.distinctUntilChanged().cached("off")

    val tickerLogsSkipLog: StateFlow<String> =
        context.dataStore.data.map { it[Keys.TICKER_LOGS_SKIP_LOG] ?: "off" }.distinctUntilChanged().cached("off")

    val tickerDeviceSuccessLog: StateFlow<String> =
        context.dataStore.data.map { it[Keys.TICKER_DEVICE_SUCCESS_LOG] ?: "off" }.distinctUntilChanged().cached("off")

    val tickerDeviceSkipLog: StateFlow<String> =
        context.dataStore.data.map { it[Keys.TICKER_DEVICE_SKIP_LOG] ?: "off" }.distinctUntilChanged().cached("off")

    val lanTlsEnabled: StateFlow<Boolean> =
        context.dataStore.data.map { it[Keys.LAN_TLS] ?: true }.distinctUntilChanged().cached(true)

    val tlsPort: StateFlow<Int> =
        context.dataStore.data.map { it[Keys.TLS_PORT] ?: DEFAULT_TLS_PORT }.distinctUntilChanged().cached(DEFAULT_TLS_PORT)

    val useDynamicColor: StateFlow<Boolean> =
        context.dataStore.data.map { it[Keys.USE_DYNAMIC_COLOR] ?: true }.distinctUntilChanged().cached(true)

    val uiAnimations: StateFlow<Boolean> =
        context.dataStore.data.map { it[Keys.UI_ANIMATIONS] ?: false }.distinctUntilChanged().cached(false)

    val maxSessions: StateFlow<Int> =
        context.dataStore.data
            .map { (it[Keys.MAX_SESSIONS] ?: DEFAULT_MAX_SESSIONS).coerceIn(MIN_MAX_SESSIONS, MAX_MAX_SESSIONS) }
            .distinctUntilChanged().cached(DEFAULT_MAX_SESSIONS)

    val watchdogRestart: StateFlow<Boolean> =
        context.dataStore.data.map { it[Keys.WATCHDOG_RESTART] ?: false }.distinctUntilChanged().cached(false)

    suspend fun setOnboardingComplete() {
        context.dataStore.edit { it[Keys.ONBOARDING] = true }
    }

    suspend fun ensureToken(): String {
        val token = generateToken()
        context.dataStore.edit { prefs ->
            if (prefs[Keys.TOKEN].isNullOrBlank()) {
                prefs[Keys.TOKEN] = token
            }
        }
        return context.dataStore.data.map { it[Keys.TOKEN] }.first() ?: token
    }

    suspend fun setAccessToken(token: String) {
        context.dataStore.edit { it[Keys.TOKEN] = token }
    }

    suspend fun setBindHost(host: String) {
        context.dataStore.edit { it[Keys.BIND_HOST] = host }
    }

    suspend fun setServerPort(port: Int) {
        context.dataStore.edit { it[Keys.PORT] = port }
    }

    suspend fun setServerEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SERVER_ENABLED] = enabled }
    }

    suspend fun setLogServerEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LOG_SERVER_ENABLED] = enabled }
    }

    suspend fun setEnabled(operation: Operation, channel: Channel, enabled: Boolean) {
        context.dataStore.edit { prefs ->
            val raw = prefs[Keys.MATRIX]
            val matrix = (if (raw.isNullOrBlank()) defaultMatrix() else raw.toMatrix().ifEmpty { defaultMatrix() }).toMutableMap()
            val channels = (matrix[operation] ?: emptySet()).toMutableSet()
            if (enabled) channels.add(channel) else channels.remove(channel)
            matrix[operation] = channels
            prefs[Keys.MATRIX] = matrix.toCodec()
        }
    }

    /** 按通道全选/全不选：仅影响 supportedChannels 含该通道的操作（单次事务；NLS 指示器不属于矩阵不受影响） */
    suspend fun setChannelEnabled(channel: Channel, enabled: Boolean) {
        context.dataStore.edit { prefs ->
            val raw = prefs[Keys.MATRIX]
            val matrix = (if (raw.isNullOrBlank()) defaultMatrix() else raw.toMatrix().ifEmpty { defaultMatrix() }).toMutableMap()
            for (op in Operation.entries) {
                if (channel in op.supportedChannels) {
                    val channels = (matrix[op] ?: emptySet()).toMutableSet()
                    if (enabled) channels.add(channel) else channels.remove(channel)
                    matrix[op] = channels
                }
            }
            prefs[Keys.MATRIX] = matrix.toCodec()
        }
    }

    suspend fun setBenchmarkResults(results: Map<Operation, Map<Channel, Long>>) {
        context.dataStore.edit { it[Keys.BENCHMARK] = results.toCodec() }
    }

    suspend fun setDebugMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DEBUG_MODE] = enabled }
    }

    suspend fun setDebugNoTokenMCP(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DEBUG_NO_TOKEN_MCP] = enabled }
    }

    suspend fun setDebugNoTokenLogs(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DEBUG_NO_TOKEN_LOGS] = enabled }
    }

    suspend fun setDebugBind(host: String) {
        context.dataStore.edit { it[Keys.DEBUG_BIND] = host }
    }

    suspend fun setDebugBindLabel(label: Int) {
        context.dataStore.edit { it[Keys.DEBUG_BIND_LABEL] = label }
    }

    suspend fun setTickerLogsIntervalMs(ms: Int) {
        context.dataStore.edit { it[Keys.TICKER_LOGS_INTERVAL_MS] = ms }
    }

    suspend fun setTickerDeviceIntervalMs(ms: Int) {
        context.dataStore.edit { it[Keys.TICKER_DEVICE_INTERVAL_MS] = ms }
    }

    suspend fun setTickerLogsSuccessLog(code: String) {
        context.dataStore.edit { it[Keys.TICKER_LOGS_SUCCESS_LOG] = code }
    }

    suspend fun setTickerLogsSkipLog(code: String) {
        context.dataStore.edit { it[Keys.TICKER_LOGS_SKIP_LOG] = code }
    }

    suspend fun setTickerDeviceSuccessLog(code: String) {
        context.dataStore.edit { it[Keys.TICKER_DEVICE_SUCCESS_LOG] = code }
    }

    suspend fun setTickerDeviceSkipLog(code: String) {
        context.dataStore.edit { it[Keys.TICKER_DEVICE_SKIP_LOG] = code }
    }

    suspend fun setLanTlsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LAN_TLS] = enabled }
    }

    suspend fun setTlsPort(port: Int) {
        context.dataStore.edit { it[Keys.TLS_PORT] = port }
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setUiAnimations(enabled: Boolean) {
        context.dataStore.edit { it[Keys.UI_ANIMATIONS] = enabled }
    }

    suspend fun setMaxSessions(v: Int) {
        context.dataStore.edit { it[Keys.MAX_SESSIONS] = v.coerceIn(MIN_MAX_SESSIONS, MAX_MAX_SESSIONS) }
    }

    suspend fun setWatchdogRestart(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WATCHDOG_RESTART] = enabled }
    }

    override suspend fun enabledChannels(operation: Operation): Set<Channel> =
        featureMatrix.first()[operation] ?: emptySet()

    override suspend fun preferredChannel(operation: Operation): Channel? {
        val benchmark = benchmarkResults.first()[operation] ?: return null
        return benchmark.minByOrNull { it.value }?.key
    }

    suspend fun hasAnyChannel(operation: Operation): Boolean =
        enabledChannels(operation).isNotEmpty()

    /** 默认不启用任何通道：授权未到位时不得显示为已启用（由用户显式勾选） */
    fun defaultMatrix(): Map<Operation, Set<Channel>> = emptyMap()

    fun generateToken(): String {
        val chars = "0123456789abcdef"
        val random = java.security.SecureRandom()
        return buildString {
            repeat(32) { append(chars[random.nextInt(chars.length)]) }
        }
    }
}
