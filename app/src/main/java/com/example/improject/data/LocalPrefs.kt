package com.example.improject.data

import android.content.Context
import com.example.improject.SchoolApp

/** 存在這支手機上的小設定：每個聊天室讀到哪裡、老師的提示看過沒、這台裝置的登入代碼。不含個人資料。 */
object LocalPrefs {
    private fun prefs() = SchoolApp.instance.getSharedPreferences("school_prefs", Context.MODE_PRIVATE)

    fun lastRead(uid: String, roomId: String): Long = prefs().getLong("read_${uid}_$roomId", 0L)

    fun setLastRead(uid: String, roomId: String, timestamp: Long) {
        if (timestamp > lastRead(uid, roomId)) {
            prefs().edit().putLong("read_${uid}_$roomId", timestamp).apply()
        }
    }

    /** 這台裝置目前登入代碼；沒有時是 null。 */
    fun sessionId(uid: String): String? = prefs().getString("session_$uid", null)

    fun setSessionId(uid: String, sessionId: String?) {
        prefs().edit().apply {
            if (sessionId == null) remove("session_$uid") else putString("session_$uid", sessionId)
        }.apply()
    }

    fun isTeacherHintSeen(uid: String): Boolean = prefs().getBoolean("hint_$uid", false)

    fun markTeacherHintSeen(uid: String) {
        prefs().edit().putBoolean("hint_$uid", true).apply()
    }
}
