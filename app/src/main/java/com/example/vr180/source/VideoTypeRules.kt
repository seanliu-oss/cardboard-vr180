package com.example.vr180.source

import com.example.vr180.model.VideoLayout

/** 從檔頭取得、判斷影片類型用到的資訊（播放器開檔時 Media3 已經解析好，不另外讀檔）。 */
data class MediaInfo(
    val width: Int,
    val height: Int,
    val hasProjection: Boolean,      // 有球面投影標記（MP4 sv3d、MKV Projection）
)

/**
 * 自動判斷影片類型：只分 VR180 與 2D。3D 電影很少見，判斷錯會把 2D 影片切成兩半，所以只能手動設定。
 * 手動設定由呼叫端先處理；這裡的順序：檔頭投影標記 → 檔名 → 寬高比 → 2D。
 * 規則與關鍵字只寫在這裡，說明見 README「Video type and theater mode」。
 */
object VideoTypeRules {
    /** 單獨出現就代表 VR180 的字。 */
    private val VR_WORDS = setOf("vr", "vr180", "180x180", "3dh", "mkx200", "mkx220", "fisheye", "fisheye180", "fisheye190")

    /** 跟「180」一起出現才代表 VR180 的字（單獨的 180 可能是集數或片長）。 */
    private val WITH_180 = setOf("sbs", "lr", "3d")

    /** VR180 左右並排是兩個正方形：寬高比約 2，而且至少 4K 寬。 */
    private const val VR_ASPECT_MIN = 1.9f
    private const val VR_ASPECT_MAX = 2.1f
    private const val VR_MIN_WIDTH = 3840

    /** 檔名轉小寫，用英數以外的字元切開，整個字相同才算。 */
    private fun words(name: String): Set<String> =
        name.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.toSet()

    /** 只看檔名：有 VR 字回傳 VR180，否則 null（不知道）。清單上還沒播過的影片用這個。 */
    fun fromName(name: String): VideoLayout? {
        val w = words(name)
        val vr = w.any { it in VR_WORDS } || ("180" in w && w.any { it in WITH_180 })
        return if (vr) VideoLayout.VR180 else null
    }

    private fun isVrShape(info: MediaInfo): Boolean {
        if (info.height <= 0) return false
        val aspect = info.width.toFloat() / info.height
        return aspect in VR_ASPECT_MIN..VR_ASPECT_MAX && info.width >= VR_MIN_WIDTH
    }

    /** 完整判斷（拿到檔頭之後），回傳 VR180 或 FLAT。 */
    fun detect(name: String, info: MediaInfo): VideoLayout = when {
        info.hasProjection -> VideoLayout.VR180
        fromName(name) != null -> VideoLayout.VR180
        isVrShape(info) -> VideoLayout.VR180
        else -> VideoLayout.FLAT
    }
}
