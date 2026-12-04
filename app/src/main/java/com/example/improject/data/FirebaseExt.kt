package com.example.improject.data

import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** 把 Firebase 的 Task 轉成 suspend 呼叫。 */
suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { task ->
        if (!cont.isActive) return@addOnCompleteListener
        val error = task.exception
        if (error != null) {
            cont.resumeWithException(error)
        } else if (task.isCanceled) {
            cont.cancel()
        } else {
            cont.resume(task.result)
        }
    }
}

/** 把查詢轉成會即時更新的 Flow；停止收集時自動移除監聽。 */
internal fun <T> Query.asFlow(mapper: (DocumentSnapshot) -> T): Flow<List<T>> = callbackFlow {
    val registration = addSnapshotListener { snapshot, error ->
        if (error != null) {
            close(error)
            return@addSnapshotListener
        }
        if (snapshot != null) {
            trySend(snapshot.documents.map(mapper))
        }
    }
    awaitClose { registration.remove() }
}

/** 把例外轉成給使用者看的中文訊息；不會把英文原文直接丟給使用者。 */
fun Throwable.toFriendlyMessage(): String = when (this) {
    is FirebaseAuthWeakPasswordException -> "密碼至少需要 6 個字元"
    is FirebaseAuthInvalidUserException -> "帳號或密碼錯誤"
    is FirebaseAuthInvalidCredentialsException -> "帳號或密碼錯誤"
    is FirebaseAuthUserCollisionException -> "此帳號已經存在"
    is FirebaseAuthRecentLoginRequiredException -> "登入時間太久，請重新登入後再試一次"
    is FirebaseTooManyRequestsException -> "嘗試次數太多，請稍等幾分鐘再試"
    is FirebaseNetworkException -> "無法連線，請檢查網路"
    is FirebaseFirestoreException -> when (code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED -> "沒有權限執行這個動作"
        FirebaseFirestoreException.Code.UNAVAILABLE -> "無法連線，請檢查網路"
        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> "連線逾時，請稍後再試"
        FirebaseFirestoreException.Code.UNAUTHENTICATED -> "登入已失效，請重新登入"
        FirebaseFirestoreException.Code.NOT_FOUND -> "找不到這筆資料，可能已被刪除"
        FirebaseFirestoreException.Code.ALREADY_EXISTS -> "這筆資料已經存在"
        FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> "今天的使用量已達上限，請稍後再試"
        else -> "資料處理發生問題，請稍後再試"
    }
    is FirebaseAuthException -> "登入服務發生問題，請稍後再試"
    // 程式自己丟出的例外已經寫好中文說明，直接使用；其他一律用通用說明。
    else -> message?.takeIf { text -> text.any { it in '\u4e00'..'\u9fff' } } ?: "發生錯誤，請稍後再試"
}

/**
 * 學號／工號與 Firebase Authentication 電子郵件的對應。
 * 小學生沒有信箱，所以登入時輸入帳號，內部轉成「帳號@固定網域」。
 * ADMIN_ACCOUNT 與 EMAIL_DOMAIN 必須和 firestore.rules 裡的管理員信箱一致。
 */
object Accounts {
    const val EMAIL_DOMAIN = "xiaoshentong.example.com"
    const val ADMIN_ACCOUNT = "admin"

    private val pattern = Regex("^[a-z0-9._-]{2,30}$")

    fun normalize(account: String): String = account.trim().lowercase()

    fun toEmail(account: String): String = "${normalize(account)}@$EMAIL_DOMAIN"

    fun isValid(account: String): Boolean = pattern.matches(normalize(account))

    fun isAdmin(account: String): Boolean = normalize(account) == ADMIN_ACCOUNT
}
