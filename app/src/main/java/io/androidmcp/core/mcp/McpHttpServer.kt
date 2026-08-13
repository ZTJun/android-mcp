package io.androidmcp.core.mcp

import kotlinx.coroutines.flow.MutableStateFlow

class McpHttpServer {
    val running = MutableStateFlow(false)
}
