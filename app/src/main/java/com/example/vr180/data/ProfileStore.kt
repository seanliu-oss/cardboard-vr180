package com.example.vr180.data

import android.content.Context
import com.example.vr180.input.ControllerChoice
import com.example.vr180.player.worthResuming
import com.example.vr180.model.DeviceCalib
import com.example.vr180.model.LensProfile
import com.example.vr180.model.SceneCalib
import com.example.vr180.model.SmbConnection
import com.example.vr180.model.SmbProfile
import com.example.vr180.model.VideoLayout
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * 所有設定都以 JSON 存在 App 私有目錄（filesDir/vr180）。
 * 格式刻意保持簡單，之後 PWA 版可以讀同一份 JSON。
 * 注意：SMB 密碼以明文存於 App 私有目錄（其他 App 讀不到，但已 root 的手機可以）。
 */
class ProfileStore(context: Context) {
    private val dir = File(context.filesDir, "vr180").apply { mkdirs() }
    private val sceneDir = File(dir, "scenes").apply { mkdirs() }

    @Synchronized fun loadDevice(): DeviceCalib =
        read("device.json")?.let(DeviceCalib::fromJson) ?: DeviceCalib()

    @Synchronized fun saveDevice(d: DeviceCalib) = write("device.json", d.toJson())

    @Synchronized fun loadControllerChoice(): ControllerChoice =
        ControllerChoice.parse(read("controller.json")?.optString("choice"))

    @Synchronized fun saveControllerChoice(c: ControllerChoice) =
        write("controller.json", JSONObject().put("choice", c.name))

    /** defaultDescending：切換到這種排序時的預設方向（名稱 A→Z；日期、大小新的／大的在前）。 */
    enum class BrowseSort(val defaultDescending: Boolean) { NAME(false), DATE(true), SIZE(true) }

    /** 清單的類型篩選。FLAT 包含 2D 與 3D（都是劇院模式）；類型還不知道的影片兩邊都顯示。 */
    enum class TypeFilter {
        ALL, VR, FLAT;

        fun accepts(layout: VideoLayout?): Boolean = when {
            layout == null || this == ALL -> true
            this == VR -> !layout.isTheater
            else -> layout.isTheater
        }
    }

    /**
     * 影片清單的顯示方式。排序與隱藏小檔由 NAS 與本機資料夾共用；
     * 「包含子資料夾」每個資料夾各自記住：flatFolders 是開啟的資料夾鍵（FileSource.folderKey），最近開的在前。
     */
    data class BrowseOptions(
        val sort: BrowseSort = BrowseSort.NAME,
        val descending: Boolean = sort.defaultDescending,
        val hideSmall: Boolean = true,
        val flatFolders: List<String> = emptyList(),
        val typeFilter: TypeFilter = TypeFilter.ALL,
    ) {
        fun isFlat(folder: String) = folder in flatFolders

        fun withFlat(folder: String, on: Boolean): BrowseOptions {
            val rest = flatFolders.filter { it != folder }
            return copy(flatFolders = (if (on) listOf(folder) + rest else rest).take(MAX_FLAT_FOLDERS))
        }

        fun toJson(): JSONObject = JSONObject()
            .put("sort", sort.name).put("descending", descending).put("hideSmall", hideSmall)
            .put("flatFolders", JSONArray(flatFolders))
            .put("typeFilter", typeFilter.name)

        companion object {
            /** 記住幾個「包含子資料夾」開啟的資料夾。 */
            const val MAX_FLAT_FOLDERS = 200

            /** 舊版的全域 includeSubfolders 欄位不再讀取：升級後每個資料夾都從關閉開始。 */
            fun fromJson(o: JSONObject): BrowseOptions {
                val d = BrowseOptions()
                val sort = BrowseSort.entries.firstOrNull { it.name == o.optString("sort") } ?: d.sort
                val flat = o.optJSONArray("flatFolders")
                return BrowseOptions(
                    sort = sort,
                    descending = o.optBoolean("descending", sort.defaultDescending),
                    hideSmall = o.optBoolean("hideSmall", d.hideSmall),
                    flatFolders = if (flat == null) emptyList()
                        else (0 until flat.length()).mapNotNull { flat.optString(it).ifEmpty { null } },
                    typeFilter = TypeFilter.entries.firstOrNull { it.name == o.optString("typeFilter") } ?: d.typeFilter,
                )
            }
        }
    }

    @Synchronized fun loadBrowseOptions(): BrowseOptions =
        read("browse.json")?.let(BrowseOptions::fromJson) ?: BrowseOptions()

    @Synchronized fun saveBrowseOptions(b: BrowseOptions) = write("browse.json", b.toJson())

    /**
     * NAS 連線清單。connections.json 不存在時，從舊版的 connection.json 升級（舊檔留著不刪）；
     * 檔案存在但損毀時回傳空清單，不再升級，免得已刪除的舊連線又出現。
     */
    @Synchronized fun loadSmbProfiles(): List<SmbProfile> =
        if (File(dir, "connections.json").exists()) read("connections.json")?.let(SmbProfile::listFromJson).orEmpty()
        else SmbProfile.migrate(read("connection.json")?.let(SmbConnection::fromJson))

    @Synchronized fun saveSmbProfiles(list: List<SmbProfile>) {
        writeSmbProfiles(list)
    }

    private fun writeSmbProfiles(list: List<SmbProfile>): Boolean =
        writeFile(File(dir, "connections.json"), SmbProfile.listToJson(list))

    @Synchronized fun setSmbBookmark(profileId: String, path: String, saved: Boolean): SmbProfile {
        val profiles = loadSmbProfiles()
        val profile = profiles.firstOrNull { it.id == profileId } ?: throw IOException("NAS connection not found")
        val updated = profile.withBookmark(path, saved)
        if (updated != profile && !writeSmbProfiles(profiles.map { if (it.id == profileId) updated else it })) {
            throw IOException("Could not save connections.json")
        }
        return updated
    }

    /** 使用者授權過的本機資料夾（SAF tree URI）。 */
    data class LocalFolder(val uri: String, val name: String)

    @Synchronized fun loadFolders(): List<LocalFolder> =
        read("folders.json")?.optJSONArray("folders")?.let { arr ->
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                LocalFolder(o.optString("uri"), o.optString("name"))
            }
        }.orEmpty()

    @Synchronized fun saveFolders(list: List<LocalFolder>) {
        val arr = JSONArray().apply { list.forEach { put(JSONObject().put("uri", it.uri).put("name", it.name)) } }
        write("folders.json", JSONObject().put("folders", arr))
    }

    data class Lenses(val profiles: List<LensProfile>, val activeId: String) {
        val active: LensProfile get() = profiles.firstOrNull { it.id == activeId } ?: profiles.first()
    }

    @Synchronized fun loadLenses(): Lenses {
        val o = read("lenses.json")
        val saved = o?.optJSONArray("profiles")?.let { arr ->
            (0 until arr.length()).map { LensProfile.fromJson(arr.getJSONObject(it)) }
        }.orEmpty().filter { !it.isPreset }
        // 預設檔一律以程式內的數值為準，排在最前面
        val list = LensProfile.presets() + saved
        val active = o?.optString("activeId").orEmpty()
            .takeIf { id -> list.any { it.id == id } } ?: LensProfile.CARDBOARD_DEFAULT_ID
        return Lenses(list, active)
    }

    @Synchronized fun activate(id: String) = saveLenses(loadLenses().copy(activeId = id))

    @Synchronized fun saveLenses(l: Lenses) {
        val arr = JSONArray().apply { l.profiles.filter { !it.isPreset }.forEach { put(it.toJson()) } }
        write("lenses.json", JSONObject().put("activeId", l.activeId).put("profiles", arr))
    }

    /** 更新（或新增）一個設定檔並設為使用中。預設檔不可修改，呼叫端需先另存成新 id。 */
    @Synchronized fun upsertActive(p: LensProfile) {
        require(!p.isPreset) { "Preset profiles are read-only" }
        val cur = loadLenses()
        val list = if (cur.profiles.any { it.id == p.id })
            cur.profiles.map { if (it.id == p.id) p else it } else cur.profiles + p
        saveLenses(Lenses(list, p.id))
    }

    /** 影片最後播放位置。key 跟場景校正相同（同一支影片的各版本共用），存的是 SHA-1。 */
    @Synchronized fun loadPosition(key: String): Long? {
        val h = hash(key)
        val arr = read("positions.json")?.optJSONArray("items") ?: return null
        return (0 until arr.length()).map { arr.optJSONObject(it) }
            .firstOrNull { it?.optString("key") == h }?.optLong("posMs")
    }

    /**
     * 每支影片的類型紀錄（清單顯示類型標記用），key 跟場景校正相同。
     * manual：手動設定（真正的設定存在場景校正，這裡是副本，清單才不用逐一去 NAS 讀）；
     * 不是 manual 的是上次播放時的自動判斷。
     */
    data class VideoTypeEntry(val layout: VideoLayout, val manual: Boolean) {
        fun toJson(hashedKey: String): JSONObject =
            JSONObject().put("key", hashedKey).put("layout", layout.name).put("manual", manual)

        companion object {
            /** 不認得的類型或 AUTO 都不是有效紀錄。 */
            fun fromJson(o: JSONObject): VideoTypeEntry? {
                val l = VideoLayout.parse(o.optString("layout")).takeIf { it != VideoLayout.AUTO } ?: return null
                return VideoTypeEntry(l, o.optBoolean("manual", false))
            }
        }
    }

    /** 某個時間點的類型紀錄快照，用影片的 key 查。 */
    class VideoTypes internal constructor(
        private val byHash: Map<String, VideoTypeEntry>,
        private val hash: (String) -> String,
    ) {
        operator fun get(key: String): VideoTypeEntry? = byHash[hash(key)]
    }

    @Synchronized fun loadVideoTypes(): VideoTypes {
        val arr = read("video_types.json")?.optJSONArray("items")
        val map = HashMap<String, VideoTypeEntry>()
        for (i in 0 until (arr?.length() ?: 0)) {
            val o = arr?.optJSONObject(i) ?: continue
            val key = o.optString("key").ifEmpty { null } ?: continue
            VideoTypeEntry.fromJson(o)?.let { map.putIfAbsent(key, it) }
        }
        return VideoTypes(map, ::hash)
    }

    /** 記錄自動判斷的結果；這支影片手動設過時不動（手動優先）。 */
    @Synchronized fun saveAutoType(key: String, layout: VideoLayout) {
        if (loadVideoTypes()[key]?.manual == true) return
        putVideoType(key, VideoTypeEntry(layout, manual = false))
    }

    /** 手動設定的副本；layout 為 AUTO 時清掉手動紀錄（下次播放再記自動判斷）。 */
    @Synchronized fun saveManualType(key: String, layout: VideoLayout) {
        if (layout == VideoLayout.AUTO) {
            if (loadVideoTypes()[key]?.manual == true) putVideoType(key, null)
        } else {
            putVideoType(key, VideoTypeEntry(layout, manual = true))
        }
    }

    /** 最新的排最前面，只留 MAX_VIDEO_TYPES 筆；entry 為 null 時刪掉這支的紀錄。 */
    private fun putVideoType(key: String, entry: VideoTypeEntry?) {
        val h = hash(key)
        val old = read("video_types.json")?.optJSONArray("items")
        val others = (0 until (old?.length() ?: 0)).mapNotNull { old?.optJSONObject(it) }
            .filter { it.optString("key") != h }
        val keep = listOfNotNull(entry?.toJson(h)) + others
        val arr = JSONArray().apply { keep.take(MAX_VIDEO_TYPES).forEach { put(it) } }
        write("video_types.json", JSONObject().put("items", arr))
    }

    /** 記住位置（最新的排最前面，只留 MAX_POSITIONS 筆）；不值得續播時刪掉這支的紀錄。 */
    @Synchronized fun savePosition(key: String, posMs: Long, durMs: Long) {
        val h = hash(key)
        val old = read("positions.json")?.optJSONArray("items")
        val others = (0 until (old?.length() ?: 0)).mapNotNull { old?.optJSONObject(it) }
            .filter { it.optString("key") != h }
        val keep = if (worthResuming(posMs, durMs)) {
            listOf(JSONObject().put("key", h).put("posMs", posMs).put("durMs", durMs)) + others
        } else others
        val arr = JSONArray().apply { keep.take(MAX_POSITIONS).forEach { put(it) } }
        write("positions.json", JSONObject().put("items", arr))
    }

    @Synchronized fun loadScene(key: String): SceneCalib? =
        readFile(File(sceneDir, hash(key) + ".json"))?.let(SceneCalib::fromJson)

    @Synchronized fun saveScene(key: String, s: SceneCalib) {
        writeFile(File(sceneDir, hash(key) + ".json"), s.toJson())
    }

    private fun read(name: String) = readFile(File(dir, name))
    private fun readFile(f: File): JSONObject? =
        if (f.exists()) runCatching { JSONObject(f.readText()) }.getOrNull() else null

    private fun write(name: String, o: JSONObject) {
        writeFile(File(dir, name), o)
    }

    private fun writeFile(f: File, o: JSONObject): Boolean {
        // 先寫暫存檔再改名，避免寫到一半斷電把設定弄壞
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(o.toString(2))
        return tmp.renameTo(f)
    }

    private fun hash(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray())
            .joinToString("") { "%02x".format(it) }

    private companion object {
        const val MAX_POSITIONS = 200
        const val MAX_VIDEO_TYPES = 200
    }
}
