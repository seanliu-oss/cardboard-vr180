package com.example.vr180.data

import com.example.vr180.model.SceneCalib
import com.example.vr180.source.SidecarIo
import com.example.vr180.source.SidecarRef
import org.json.JSONObject

/**
 * 一支影片的場景校正（含影片類型）讀寫：影片旁的校正檔優先，手機另存一份。
 * 播放器與清單畫面共用，規則只寫在這裡。會做 I/O，請在背景執行緒呼叫。
 */
class SceneRepository(private val store: ProfileStore, private val sidecarIo: SidecarIo) {
    enum class Saved { PHONE, BOTH, PHONE_ONLY }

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
        if (sidecar == null) return Saved.PHONE
        return runCatching { sidecarIo.write(sidecar, s.toJson().toString(2)) }
            .fold({ Saved.BOTH }, { Saved.PHONE_ONLY })
    }
}
