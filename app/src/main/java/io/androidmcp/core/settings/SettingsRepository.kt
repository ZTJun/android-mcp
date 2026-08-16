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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "android_mcp")

class SettingsRepository(private val context: Context) : SettingsRepositoryDelegate {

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

    val onboardingComplete: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.ONBOARDING] ?: false }

    val accessToken: Flow<String> =
        context.dataStore.data.map { it[Keys.TOKEN] ?: "" }

    val bindHost: Flow<String> =
        context.dataStore.data.map { it[Keys.BIND_HOST] ?: "127.0.0.1" }.distinctUntilChanged()

    val serverPort: Flow<Int> =
        context.dataStore.data.map { it[Keys.PORT] ?: 8080 }.distinctUntilChanged()

    /** server 期望开关状态（持久化；进程被杀后据此恢复或保持停止） */
    val serverEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.SERVER_ENABLED] ?: false }.distinctUntilChanged()

    val logServerEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.LOG_SERVER_ENABLED] ?: false }

    val featureMatrix: Flow<Map<Operation, Set<Channel>>> =
        context.dataStore.data.map { prefs ->
            val raw = prefs[Keys.MATRIX]
            if (raw.isNullOrBlank()) defaultMatrix() else raw.toMatrix().ifEmpty { defaultMatrix() }
        }.distinctUntilChanged()

    val benchmarkResults: Flow<Map<Operation, Map<Channel, Long>>> =
        context.dataStore.data.map { prefs ->
            prefs[Keys.BENCHMARK]?.toBenchmark() ?: emptyMap()
        }

    val debugMode: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.DEBUG_MODE] ?: false }.distinctUntilChanged()

    val debugNoTokenMCP: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.DEBUG_NO_TOKEN_MCP] ?: false }.distinctUntilChanged()

    val debugNoTokenLogs: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.DEBUG_NO_TOKEN_LOGS] ?: false }.distinctUntilChanged()

    val debugBind: Flow<String> =
        context.dataStore.data.map { it[Keys.DEBUG_BIND] ?: BIND_LOCALHOST }.distinctUntilChanged()

    // 监听地址档位（0=仅本地 1=局域网 2=公共网络）：局域网/公共网络绑定值同为 "::"，
    // 必须单独记档位；老数据无 label 时按 bind 值回退（"::" → 1）
    val debugBindLabel: Flow<Int> = combine(
        context.dataStore.data.map { it[Keys.DEBUG_BIND_LABEL] },
        context.dataStore.data.map { it[Keys.DEBUG_BIND] ?: BIND_LOCALHOST },
    ) { label, bind -> label ?: if (bind == BIND_DUAL_STACK) 1 else 0 }
        .distinctUntilChanged()

    val tickerLogsIntervalMs: Flow<Int> =
        context.dataStore.data.map { it[Keys.TICKER_LOGS_INTERVAL_MS] ?: DEFAULT_LOGS_INTERVAL_MS }
            .distinctUntilChanged()

    val tickerDeviceIntervalMs: Flow<Int> =
        context.dataStore.data.map { it[Keys.TICKER_DEVICE_INTERVAL_MS] ?: DEFAULT_DEVICE_INTERVAL_MS }
            .distinctUntilChanged()

    val tickerLogsSuccessLog: Flow<String> =
        context.dataStore.data.map { it[Keys.TICKER_LOGS_SUCCESS_LOG] ?: "off" }.distinctUntilChanged()

    val tickerLogsSkipLog: Flow<String> =
        context.dataStore.data.map { it[Keys.TICKER_LOGS_SKIP_LOG] ?: "off" }.distinctUntilChanged()

    val tickerDeviceSuccessLog: Flow<String> =
        context.dataStore.data.map { it[Keys.TICKER_DEVICE_SUCCESS_LOG] ?: "off" }.distinctUntilChanged()

    val tickerDeviceSkipLog: Flow<String> =
        context.dataStore.data.map { it[Keys.TICKER_DEVICE_SKIP_LOG] ?: "off" }.distinctUntilChanged()

    val lanTlsEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.LAN_TLS] ?: true }.distinctUntilChanged()

    val tlsPort: Flow<Int> =
        context.dataStore.data.map { it[Keys.TLS_PORT] ?: DEFAULT_TLS_PORT }.distinctUntilChanged()

    val useDynamicColor: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.USE_DYNAMIC_COLOR] ?: true }.distinctUntilChanged()

    val uiAnimations: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.UI_ANIMATIONS] ?: false }.distinctUntilChanged()

    val maxSessions: Flow<Int> =
        context.dataStore.data
            .map { (it[Keys.MAX_SESSIONS] ?: DEFAULT_MAX_SESSIONS).coerceIn(MIN_MAX_SESSIONS, MAX_MAX_SESSIONS) }
            .distinctUntilChanged()

    val watchdogRestart: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.WATCHDOG_RESTART] ?: false }.distinctUntilChanged()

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

    fun defaultMatrix(): Map<Operation, Set<Channel>> =
        Operation.entries.associateWith { it.supportedChannels }

    fun generateToken(): String {
        val chars = "0123456789abcdef"
        val random = java.security.SecureRandom()
        return buildString {
            repeat(32) { append(chars[random.nextInt(chars.length)]) }
        }
    }
}
