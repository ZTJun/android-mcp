package io.androidmcp.core.model

import kotlinx.serialization.Serializable

@Serializable
data class NetUsage(
    val granted: Boolean,
    val apps: List<AppNetUsage>,
)

@Serializable
data class AppNetUsage(
    val packageName: String,
    val rxBytes: Long,
    val txBytes: Long,
)

@Serializable
data class TcpConnection(
    val localAddr: String,
    val localPort: Int,
    val remoteAddr: String,
    val remotePort: Int,
    val state: String,
    val uid: Int,
)
