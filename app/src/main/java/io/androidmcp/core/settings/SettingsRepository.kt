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
        }

    val benchmarkResults: Flow<Map<Operation, Map<Channel, Long>>> =
        context.dataStore.data.map { prefs ->
            prefs[Keys.BENCHMARK]?.toBenchmark() ?: emptyMap()
        }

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

    override suspend fun enabledChannels(operation: Operation): Set<Channel> =
        featureMatrix.first()[operation] ?: emptySet()

    override suspend fun preferredChannel(operation: Operation): Channel? {
        val benchmark = benchmarkResults.first()[operation] ?: return null
        return benchmark.minByOrNull { it.value }?.key
    }

    suspend fun hasAnyChannel(operation: Operation): Boolean =
        enabledChannels(operation).isNotEmpty()

    fun defaultMatrix(): Map<Operation, Set<Channel>> =
        Operation.entries.associateWith { setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU) }

    fun generateToken(): String {
        val chars = "0123456789abcdef"
        val random = java.security.SecureRandom()
        return buildString {
            repeat(32) { append(chars[random.nextInt(chars.length)]) }
        }
    }
}
