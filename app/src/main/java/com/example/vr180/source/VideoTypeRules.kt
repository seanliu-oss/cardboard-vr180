package com.example.vr180.source

import com.example.vr180.model.VideoLayout

/** 從檔頭取得、判斷影片類型用到的資訊（播放器開檔時 Media3 已經解析好，不另外讀檔）。 */
data class MediaInfo(
    val width: Int,
    val height: Int,
    val hasProjection: Boolean,      // 有球面投影標記（MP4 sv3d、MKV Projection）
    val stereoLeftRight: Boolean,    // 有左右並排的立體標記（MP4 st3d、MKV StereoMode）
)

/**
 * 自動判斷影片類型。手動設定由呼叫端先處理；這裡的順序：檔頭標記 → 檔名 → 寬高比 → 一般影片。
 * 規則與關鍵字只寫在這裡，說明見 README「Video type and theater mode」。
 */
object VideoTypeRules {
    /** 單獨出現就代表 VR180 的字。 */
    private val VR_WORDS = setOf("vr", "vr180", "180x180", "3dh", "mkx200", "mkx220", "fisheye", "fisheye180", "fisheye190")

    /** 跟「180」一起出現才代表 VR180 的字（單獨的 180 可能是集數或片長）。 */
    private val WITH_180 = setOf("sbs", "lr", "3d")

    private val SBS_WORDS = setOf("sbs", "hsbs")

    /** VR180 左右並排是兩個正方形：寬高比約 2，而且至少 4K 寬。 */
    private const val VR_ASPECT_MIN = 1.9f
    private const val VR_ASPECT_MAX = 2.1f
    private const val VR_MIN_WIDTH = 3840

    /** 檔名轉小寫，用英數以外的字元切開，整個字相同才算。 */
    private fun words(name: String): Set<String> =
        name.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.toSet()

    /** 只看檔名：VR180、FLAT_SBS，判斷不出來回傳 null。清單上還沒播過的影片用這個。 */
    fun fromName(name: String): VideoLayout? {
        val w = words(name)
        return when {
            w.any { it in VR_WORDS } || ("180" in w && w.any { it in WITH_180 }) -> VideoLayout.VR180
            "3d" in w && w.any { it in SBS_WORDS } -> VideoLayout.FLAT_SBS
            else -> null
        }
    }

    private fun isVrShape(info: MediaInfo): Boolean {
        if (info.height <= 0) return false
        val aspect = info.width.toFloat() / info.height
        return aspect in VR_ASPECT_MIN..VR_ASPECT_MAX && info.width >= VR_MIN_WIDTH
    }

    /** 完整判斷（拿到檔頭之後），一定回傳 VR180、FLAT 或 FLAT_SBS。 */
    fun detect(name: String, info: MediaInfo): VideoLayout = when {
        info.hasProjection -> VideoLayout.VR180
        // 只有立體標記、沒有投影：平面 3D 電影；但 2:1 的 4K 以上幾乎一定是少了投影標記的 VR180
        info.stereoLeftRight -> if (isVrShape(info)) VideoLayout.VR180 else VideoLayout.FLAT_SBS
        else -> fromName(name) ?: if (isVrShape(info)) VideoLayout.VR180 else VideoLayout.FLAT
    }
}
