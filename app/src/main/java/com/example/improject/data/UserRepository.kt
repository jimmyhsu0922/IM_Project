package com.example.improject.data

import com.example.improject.domain.AppUser
import com.example.improject.domain.Role
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * users 集合：使用者的姓名、角色、年級、所屬班級與社團。密碼不存在這裡。
 * 舊版資料用 classId、clubId 兩個字串欄位；讀取時會自動轉成清單，存檔時一律寫新格式。
 */
class UserRepository {
    private val db = FirebaseFirestore.getInstance()
    private val users = db.collection("users")

    suspend fun getUser(uid: String): AppUser? {
        val doc = users.document(uid).get().awaitResult()
        return if (doc.exists()) doc.toAppUser() else null
    }

    /** 即時監聽某個使用者的資料；文件不存在時送出 null。 */
    fun observeUser(uid: String): Flow<AppUser?> = callbackFlow {
        val registration = users.document(uid).addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error)
                return@addSnapshotListener
            }
            if (snapshot != null) {
                trySend(if (snapshot.exists()) snapshot.toAppUser() else null)
            }
        }
        awaitClose { registration.remove() }
    }

    fun observeAll(): Flow<List<AppUser>> = users.asFlow { it.toAppUser() }

    /** 用合併的方式存，才不會把 sessionId（登入裝置）洗掉、讓本人被登出。 */
    suspend fun save(user: AppUser) {
        users.document(user.uid).set(user.toMap(), SetOptions.merge()).awaitResult()
    }

    /** 一次儲存很多人（學年升級、停用示範帳號用）。每批最多 400 筆。 */
    suspend fun saveAll(list: List<AppUser>) {
        list.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { batch.set(users.document(it.uid), it.toMap(), SetOptions.merge()) }
            batch.commit().awaitResult()
        }
    }

    /** 登入時記下這台裝置的登入代碼；其他裝置看到代碼變了就會自動登出。 */
    suspend fun claimSession(uid: String, sessionId: String) {
        users.document(uid).update(mapOf("sessionId" to sessionId)).awaitResult()
    }

    /** 使用者改完密碼後，取消「下次登入要改密碼」的標記。安全規則只允許改成 false。 */
    suspend fun clearMustChangePassword(uid: String) {
        users.document(uid).update(mapOf("mustChangePassword" to false)).awaitResult()
    }
}

private fun AppUser.toMap(): Map<String, Any> = mapOf(
    "account" to account,
    "realName" to realName,
    "role" to role.key,
    "grade" to grade,
    "classIds" to classIds,
    "clubIds" to clubIds,
    "active" to active,
    "mustChangePassword" to mustChangePassword,
    "seatNo" to seatNo
)

private fun DocumentSnapshot.stringList(listField: String, legacyField: String): List<String> {
    val list = (get(listField) as? List<*>)?.filterIsInstance<String>()
    if (list != null) return list.filter { it.isNotBlank() }
    return listOfNotNull(getString(legacyField)?.takeIf { it.isNotBlank() })
}

private fun DocumentSnapshot.toAppUser(): AppUser = AppUser(
    uid = id,
    account = getString("account").orEmpty(),
    realName = getString("realName").orEmpty(),
    role = Role.fromKey(getString("role")),
    grade = (getLong("grade") ?: 0L).toInt(),
    classIds = stringList("classIds", "classId"),
    clubIds = stringList("clubIds", "clubId"),
    active = getBoolean("active") ?: true,
    mustChangePassword = getBoolean("mustChangePassword") ?: false,
    sessionId = getString("sessionId").orEmpty(),
    seatNo = (getLong("seatNo") ?: 0L).toInt()
)
