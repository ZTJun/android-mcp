package io.androidmcp.core.model

import kotlinx.serialization.Serializable

@Serializable
data class FileEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long,
)

@Serializable
data class FileRead(
    val content: String,
    val truncated: Boolean,
    val totalBytes: Long,
)
