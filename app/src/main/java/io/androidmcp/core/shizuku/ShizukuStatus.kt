package io.androidmcp.core.shizuku

enum class ShizukuStatus {
    /** binder 不可达（daemon 未运行或服务失效） */
    NOT_RUNNING,

    /** daemon 运行中但本应用未获授权 */
    RUNNING_UNAUTHORIZED,

    /** 运行中且已授权，可执行 shell 命令 */
    READY,
}

fun deriveShizukuStatus(binderAlive: Boolean, permissionGranted: Boolean): ShizukuStatus = when {
    !binderAlive -> ShizukuStatus.NOT_RUNNING
    !permissionGranted -> ShizukuStatus.RUNNING_UNAUTHORIZED
    else -> ShizukuStatus.READY
}
