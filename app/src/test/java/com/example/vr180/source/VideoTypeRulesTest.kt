package com.example.vr180.source

import com.example.vr180.model.VideoLayout
import org.junit.Assert.assertEquals
import org.junit.Test

/** 影片類型自動判斷的規則（README「Video type and theater mode」）。 */
class VideoTypeRulesTest {
    private val none = MediaInfo(1920, 1080, hasProjection = false, stereoLeftRight = false)
    private val vrShape = MediaInfo(5760, 2880, hasProjection = false, stereoLeftRight = false)

    @Test fun vrWordsInFileName() {
        listOf(
            "trip vr 8k", "Trip_VR_4K", "beach-vr180", "trip_180x180_3dh_LR", "Concert_180_SBS",
            "clip.180.lr", "show_MKX200", "cam fisheye190", "trip_3dh",
        ).forEach { assertEquals(it, VideoLayout.VR180, VideoTypeRules.fromName(it)) }
    }

    @Test fun threeDMovieWords() {
        listOf("Movie.2024.3D.HSBS", "film 3d sbs", "Avatar_3D_SBS_1080p")
            .forEach { assertEquals(it, VideoLayout.FLAT_SBS, VideoTypeRules.fromName(it)) }
    }

    @Test fun wordsMustStandAlone() {
        listOf("Episode 180", "Survey", "vrchat_notes", "180days", "3d animation", "sbsnews", "trip 8k")
            .forEach { assertEquals(it, null, VideoTypeRules.fromName(it)) }
    }

    @Test fun metadataWinsOverNameAndShape() {
        assertEquals(VideoLayout.VR180, VideoTypeRules.detect("family dinner", none.copy(hasProjection = true)))
        assertEquals(VideoLayout.FLAT_SBS, VideoTypeRules.detect("trip vr", none.copy(stereoLeftRight = true)))
        // 只有立體標記，但 2:1 的 4K 以上：當成少了投影標記的 VR180
        assertEquals(VideoLayout.VR180, VideoTypeRules.detect("x", vrShape.copy(stereoLeftRight = true)))
    }

    @Test fun nameThenShapeThenFlat() {
        assertEquals(VideoLayout.VR180, VideoTypeRules.detect("trip vr 8k", none))
        assertEquals(VideoLayout.FLAT_SBS, VideoTypeRules.detect("Movie.3D.HSBS", none))
        assertEquals(VideoLayout.VR180, VideoTypeRules.detect("untitled", vrShape))
        assertEquals(VideoLayout.FLAT, VideoTypeRules.detect("untitled", none))
        assertEquals(VideoLayout.FLAT, VideoTypeRules.detect("untitled", MediaInfo(1920, 960, false, false)))   // 2:1 但不到 4K
        assertEquals(VideoLayout.FLAT, VideoTypeRules.detect("untitled", MediaInfo(-1, -1, false, false)))     // 大小不明
    }
}
