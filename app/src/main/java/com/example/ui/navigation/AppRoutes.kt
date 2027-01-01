package com.example.ui.navigation

object AppRoutes {
    const val CHILD_A = "child_a"
    const val CHILD_B = "child_b"
    const val MERGED = "merged"
    const val SETTINGS = "settings"

    const val MEMORY_DETAIL = "memory_detail/{memoryId}"
    const val WATCH_RECORD = "watch_record/{memoryId}"
    const val PREVIEW_EDIT = "preview_edit/{sessionId}"
    const val MERGED_PLAYER = "merged_player/{sessionId}"
    const val CAMERA_TEST = "camera_test"

    fun memoryDetail(memoryId: String) = "memory_detail/$memoryId"
    fun watchRecord(memoryId: String) = "watch_record/$memoryId"
    fun previewEdit(sessionId: String) = "preview_edit/$sessionId"
    fun mergedPlayer(sessionId: String) = "merged_player/$sessionId"
}
