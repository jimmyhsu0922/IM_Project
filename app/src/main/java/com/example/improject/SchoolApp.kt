package com.example.improject

import android.app.Application
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings

/**
 * App 啟動時最先執行的地方。
 * 聊天資料只暫存在記憶體，不寫進手機儲存空間：
 * 共用平板時，前一個人登出後，下一個人在手機上找不到他的聊天紀錄。
 * 沒有網路時送出的訊息仍會先排隊，連上網路後送出（只要 App 沒有被關掉）。
 */
class SchoolApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        FirebaseFirestore.getInstance().firestoreSettings = FirebaseFirestoreSettings.Builder()
            .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
            .build()
    }

    companion object {
        lateinit var instance: SchoolApp
            private set
    }
}
