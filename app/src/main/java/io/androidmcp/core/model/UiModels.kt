package io.androidmcp.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Bounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    fun centerX(): Int = left + width / 2
    fun centerY(): Int = top + height / 2
}

@Serializable
data class UiNode(
    val id: Long,
    val role: String,
    val text: String? = null,
    val contentDesc: String? = null,
    val resourceId: String? = null,
    val clickable: Boolean = false,
    val focused: Boolean = false,
    val selected: Boolean = false,
    val enabled: Boolean = true,
    val visible: Boolean = true,
    val bounds: Bounds,
    val children: List<UiNode> = emptyList(),
)

@Serializable
data class ScreenInfo(
    val width: Int,
    val height: Int,
    val density: Float,
)

@Serializable
data class Snapshot(
    val packageName: String? = null,
    val activity: String? = null,
    val screen: ScreenInfo,
    val timestamp: Long,
    val root: UiNode? = null,
)
