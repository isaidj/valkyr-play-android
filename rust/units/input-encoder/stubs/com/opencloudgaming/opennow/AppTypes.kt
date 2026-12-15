package com.opencloudgaming.opennow
// Test stubs: copies of the app declarations StreamInputEncoder.kt references (from
// StreamInteraction.kt and Models.kt). They are not under test.
internal const val TOUCH_COORDINATE_MAX = 65535
internal const val MAX_TOUCH_RECORDS_PER_BATCH = 40
internal data class TouchRecord(
    val slot: Int,
    val phase: Int,
    val x: Int,
    val y: Int,
    val radiusX: Int = 0,
    val radiusY: Int = 0,
    val timestampUs: Long = 0L,
)
enum class MicrophoneMode { Disabled, PushToTalk, VoiceActivity }
enum class VideoCodec { H264, H265, AV1 }
