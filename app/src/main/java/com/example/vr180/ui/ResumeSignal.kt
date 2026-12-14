package com.example.vr180.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * 手機畫面回到前景的次數（MainActivity.onResume 加一）。從播放器回來時，
 * 清單據此重新讀取播放時記下的資料（例如影片類型），不必另外加 lifecycle-compose 相依。
 */
object ResumeSignal {
    var count by mutableIntStateOf(0)
}
