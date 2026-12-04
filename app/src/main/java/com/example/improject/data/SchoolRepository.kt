package com.example.improject.data

import com.example.improject.domain.Club
import com.example.improject.domain.SchoolClass
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.flow.Flow

/** classes 與 clubs 集合。建立班級或社團時，同時建立同代碼的聊天室（rooms）。 */
class SchoolRepository {
    private val db = FirebaseFirestore.getInstance()
    private val classes = db.collection("classes")
    private val rooms = db.collection("rooms")

    fun observeClasses(): Flow<List<SchoolClass>> = classes.asFlow { it.toSchoolClass() }

    suspend fun getClasses(): List<SchoolClass> =
        classes.get().awaitResult().documents.map { it.toSchoolClass() }

    fun observeClubs(): Flow<List<Club>> = db.collection("clubs").asFlow { doc ->
        Club(id = doc.id, name = doc.getString("name").orEmpty())
    }

    /** 新增一個班級（代號由學年、年級、班號組成，例如 class-115-101）。 */
    suspend fun addClass(grade: Int, number: Int, schoolYear: String): SchoolClass {
        val schoolClass = newClass(grade, number, schoolYear)
        addClasses(listOf(schoolClass))
        return schoolClass
    }

    /** 一次新增多個班級與它們的聊天室（匯入名單時用）。 */
    suspend fun addClasses(list: List<SchoolClass>) {
        list.chunked(200).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { item ->
                batch.set(classes.document(item.id), item.toMap())
                batch.set(rooms.document(item.id), mapOf("name" to item.name, "type" to "class"), SetOptions.merge())
            }
            batch.commit().awaitResult()
        }
    }

    /** 學年升級：更新直升班級的年級與班名、封存舊班級。聊天室名稱跟著改。 */
    suspend fun saveClasses(list: List<SchoolClass>) {
        list.chunked(200).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { item ->
                batch.set(classes.document(item.id), item.toMap())
                batch.set(rooms.document(item.id), mapOf("name" to item.name, "type" to "class"), SetOptions.merge())
            }
            batch.commit().awaitResult()
        }
    }

    /** 指定班導；teacherUid 傳空字串表示取消。 */
    suspend fun setHomeroom(classId: String, teacherUid: String) {
        classes.document(classId).update(mapOf("homeroomTeacherId" to teacherUid)).awaitResult()
    }

    /** id 傳空字串時由 Firestore 自動產生代碼。 */
    suspend fun addClub(id: String, name: String): Club {
        val ref = if (id.isBlank()) db.collection("clubs").document() else db.collection("clubs").document(id)
        val batch = db.batch()
        batch.set(ref, mapOf("name" to name))
        batch.set(
            rooms.document(ref.id),
            mapOf("name" to name, "type" to "club"),
            SetOptions.merge()
        )
        batch.commit().awaitResult()
        return Club(id = ref.id, name = name)
    }

    /** 刪除班級，連同它的聊天室。聊天室裡的舊訊息不會自動刪除，但已經沒有人能進入。 */
    suspend fun deleteClass(classId: String) {
        val batch = db.batch()
        batch.delete(classes.document(classId))
        batch.delete(rooms.document(classId))
        batch.commit().awaitResult()
    }

    /** 刪除社團，連同它的聊天室。 */
    suspend fun deleteClub(clubId: String) {
        val batch = db.batch()
        batch.delete(db.collection("clubs").document(clubId))
        batch.delete(rooms.document(clubId))
        batch.commit().awaitResult()
    }

    companion object {
        val GRADE_NAMES = listOf("一年", "二年", "三年", "四年", "五年", "六年")
        val CLASS_NAMES = listOf(
            "一班", "二班", "三班", "四班", "五班", "六班",
            "七班", "八班", "九班", "十班", "十一班", "十二班"
        )

        /** 新班級的代號：學年＋年級＋班號，例如 115 學年的一年一班 → class-115-101。 */
        fun newClassId(schoolYear: String, grade: Int, number: Int): String =
            "class-%s-%d%02d".format(schoolYear, grade, number)

        fun newClass(grade: Int, number: Int, schoolYear: String) = SchoolClass(
            id = newClassId(schoolYear, grade, number),
            name = className(grade, number),
            grade = grade,
            number = number,
            schoolYear = schoolYear
        )

        /** 舊版代號 class-305 → (3, 5)；格式不符時回傳 null。 */
        fun parseClassId(id: String): Pair<Int, Int>? {
            val match = Regex("^class-(?:\\d+-)?(\\d)(\\d{2})$").matchEntire(id) ?: return null
            return match.groupValues[1].toInt() to match.groupValues[2].toInt()
        }

        fun className(grade: Int, number: Int): String =
            GRADE_NAMES.getOrElse(grade - 1) { "${grade}年" } + CLASS_NAMES.getOrElse(number - 1) { "${number}班" }

        /** 「三年二班」或「3年2班」→ (3, 2)；看不懂時回傳 null。 */
        fun parseClassName(name: String): Pair<Int, Int>? {
            val match = Regex("^(.+?)年(.+?)班$").matchEntire(name.trim()) ?: return null
            val grade = chineseNumber(match.groupValues[1]) ?: return null
            val number = chineseNumber(match.groupValues[2]) ?: return null
            return if (grade in 1..6 && number in 1..CLASS_NAMES.size) grade to number else null
        }

        private fun chineseNumber(text: String): Int? {
            text.toIntOrNull()?.let { return it }
            val digits = "一二三四五六七八九"
            return when {
                text.length == 1 && text[0] in digits -> digits.indexOf(text[0]) + 1
                text == "十" -> 10
                text.length == 2 && text[0] == '十' && text[1] in digits -> 10 + digits.indexOf(text[1]) + 1
                else -> null
            }
        }
    }
}

private fun SchoolClass.toMap(): Map<String, Any> = mapOf(
    "name" to name,
    "grade" to grade,
    "number" to number,
    "schoolYear" to schoolYear,
    "homeroomTeacherId" to homeroomTeacherId,
    "archived" to archived
)

private fun DocumentSnapshot.toSchoolClass(): SchoolClass {
    val legacy = SchoolRepository.parseClassId(id)
    return SchoolClass(
        id = id,
        name = getString("name").orEmpty(),
        grade = (getLong("grade") ?: legacy?.first?.toLong() ?: 0L).toInt(),
        number = (getLong("number") ?: legacy?.second?.toLong() ?: 0L).toInt(),
        schoolYear = getString("schoolYear").orEmpty(),
        homeroomTeacherId = getString("homeroomTeacherId").orEmpty(),
        archived = getBoolean("archived") ?: false
    )
}
