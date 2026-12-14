package com.example.vr180.data

import com.example.vr180.model.SceneCalib
import com.example.vr180.model.VideoLayout
import com.example.vr180.source.SidecarIo
import com.example.vr180.source.SidecarRef
import org.json.JSONObject

/**
 * 一支影片的場景校正（含影片類型）讀寫：影片旁的校正檔優先，手機另存一份。
 * 播放器與清單畫面共用，規則只寫在這裡。會做 I/O，請在背景執行緒呼叫。
 */
class SceneRepository(private val store: ProfileStore, private val sidecarIo: SidecarIo) {
    enum class Saved { PHONE, BOTH, PHONE_ONLY }

    /** setLayout 的結果。READ_ONLY：影片旁有讀得懂的校正檔但寫不進去，播放時讀到的仍是它，所以類型沒有變。 */
    enum class LayoutResult { SAVED, PHONE_ONLY, READ_ONLY, READ_FAILED }

    /** key：影片旁校正檔的位置（沒有的話用播放網址），也是手機那份的鍵。 */
    fun load(key: String, sidecar: SidecarRef?): SceneCalib? {
        val remote = sidecar?.let { sc ->
            runCatching { sidecarIo.read(sc) }.getOrNull()
                ?.let { runCatching { SceneCalib.fromJson(JSONObject(it)) }.getOrNull() }
        }
        return remote ?: store.loadScene(key)
    }

    /** 手機一定存；影片旁的校正檔寫不進去（唯讀位置）時回傳 PHONE_ONLY。 */
    fun save(key: String, sidecar: SidecarRef?, s: SceneCalib): Saved {
        store.saveScene(key, s)
        store.saveManualType(key, s.layout)
        if (sidecar == null) return Saved.PHONE
        return runCatching { sidecarIo.write(sidecar, s.toJson().toString(2)) }
            .fold({ Saved.BOTH }, { Saved.PHONE_ONLY })
    }

    /**
     * 只改影片類型，其他校正照舊（清單長按用，沒有使用者按「儲存」，所以比 load 嚴格）：
     * 讀影片旁的校正檔出錯（不是「不存在」）就不寫，免得用預設值蓋掉原本的校正。
     */
    fun setLayout(key: String, sidecar: SidecarRef, layout: VideoLayout): LayoutResult {
        val text = try {
            sidecarIo.read(sidecar)
        } catch (e: Exception) {
            return LayoutResult.READ_FAILED
        }
        val remote = text?.let { runCatching { SceneCalib.fromJson(JSONObject(it)) }.getOrNull() }
        val base = remote ?: store.loadScene(key) ?: SceneCalib()
        return when (save(key, sidecar, base.copy(layout = layout))) {
            Saved.PHONE_ONLY -> if (remote != null) {
                // 播放時讀到的仍是影片旁那份：清單的類型紀錄也照它，不顯示沒生效的設定
                store.saveManualType(key, remote.layout)
                LayoutResult.READ_ONLY
            } else LayoutResult.PHONE_ONLY
            else -> LayoutResult.SAVED
        }
    }
}
