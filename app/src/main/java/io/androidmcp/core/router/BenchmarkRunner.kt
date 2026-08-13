package io.androidmcp.core.router

import io.androidmcp.core.settings.SettingsRepository
import kotlinx.coroutines.flow.first

class BenchmarkRunner(
    private val router: ChannelRouter,
    private val settings: SettingsRepository,
) {
    suspend fun run(): Map<Operation, Map<Channel, Long>> {
        // M5 完整实现：逐操作并行压测
        val empty = emptyMap<Operation, Map<Channel, Long>>()
        settings.setBenchmarkResults(empty)
        return empty
    }
}
