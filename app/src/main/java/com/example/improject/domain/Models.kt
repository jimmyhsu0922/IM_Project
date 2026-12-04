package com.example.improject.domain

/** 使用者角色。key 是存在 Firestore 的值，安全規則也用同一組字串判斷。 */
enum class Role(val key: String, val label: String) {
    STUDENT("student", "學生"),
    TEACHER("teacher", "老師"),
    ADMIN("admin", "管理員");

    companion object {
        fun fromKey(key: String?): Role = entries.firstOrNull { it.key == key } ?: STUDENT
    }
}

/** 年段：決定學生使用哪一套句庫。三個年段的分類名稱相同。 */
enum class GradeBand(val key: String, val label: String) {
    LOWER("lower", "低年級"),
    MIDDLE("middle", "中年級"),
    UPPER("upper", "高年級");

    fun categoryName(category: Int): String = CATEGORY_LABELS.getOrElse(category - 1) { "其他" }

    companion object {
        fun fromKey(key: String?): GradeBand = entries.firstOrNull { it.key == key } ?: LOWER

        fun forGrade(grade: Int): GradeBand = when (grade) {
            3, 4 -> MIDDLE
            5, 6 -> UPPER
            else -> LOWER
        }
    }
}

/** 句子分類共七類（1～7）。 */
val CATEGORY_LABELS = listOf("問候與日常", "回應與確認", "讚美與肯定", "感謝與道歉", "關心與鼓勵", "合作與團隊", "求助與師生")
const val CATEGORY_COUNT = 7

/**
 * users/{uid}
 * 學生只屬於一個班級（classIds 只有一個），可以參加多個社團；
 * 老師可以負責多個班級與多個社團。
 */
data class AppUser(
    val uid: String = "",
    val account: String = "",
    val realName: String = "",
    val role: Role = Role.STUDENT,
    val grade: Int = 0,
    val classIds: List<String> = emptyList(),
    val clubIds: List<String> = emptyList(),
    val active: Boolean = true,
    /** 管理員建立的帳號第一次登入時必須先改密碼。 */
    val mustChangePassword: Boolean = false,
    /** 最後一次登入的那台裝置的登入代碼；同一個帳號只能有一台裝置在線上。 */
    val sessionId: String = "",
    /** 座號；0 表示還沒有座號（例如重新編班前的待分班學生、老師）。 */
    val seatNo: Int = 0
) {
    val gradeBand: GradeBand get() = GradeBand.forGrade(grade)

    /** 學生的班級（老師則是第一個負責的班級）。 */
    val primaryClassId: String get() = classIds.firstOrNull().orEmpty()

    /** 這個人可以進入的所有聊天室：先班級、後社團。 */
    val roomIds: List<String> get() = (classIds + clubIds).distinct()
}

/**
 * classes/{classId}
 * 一個班級代表一個學年的一群人。新學年匯入全校名單時，班級一律重建成新學年的新班級，
 * 上一學年的班級封存（archived），聊天紀錄只有管理員看得到。代碼只是識別用。
 */
data class SchoolClass(
    val id: String = "",
    val name: String = "",
    val grade: Int = 0,
    /** 班號，例如「三年二班」的 2。 */
    val number: Int = 0,
    /** 目前學年，例如 115。 */
    val schoolYear: String = "",
    /** 班導的 uid；空字串表示還沒指定。 */
    val homeroomTeacherId: String = "",
    /** 已封存：重新編班或畢業後的舊班級，不再有成員，聊天紀錄保留給管理員查看。 */
    val archived: Boolean = false
)

/** clubs/{clubId} */
data class Club(
    val id: String = "",
    val name: String = ""
)

/** rooms/{roomId} 的 announcement 欄位 */
data class Announcement(
    val text: String = "",
    val senderName: String = "",
    val messageId: String = ""
)

/** rooms/{roomId}：聊天室代碼與班級或社團代碼相同。 */
data class Room(
    val id: String = "",
    val name: String = "",
    val type: String = "",
    val announcement: Announcement? = null
)

/** rooms/{roomId}/messages/{messageId} */
data class ChatMessage(
    val id: String = "",
    val text: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val senderRole: Role = Role.STUDENT,
    val vocabId: String = "",
    val category: Int = 0,
    val timestamp: Long = 0L,
    val edited: Boolean = false,
    /** 老師隱藏的訊息：學生端只會看到「已被老師隱藏」。 */
    val hidden: Boolean = false
)

/** 聊天室切換列上的一個選項。 */
data class RoomOption(
    val id: String,
    val name: String,
    val isClub: Boolean
)

/** vocabulary/{vocabId} */
data class VocabEntry(
    val id: String = "",
    val text: String = "",
    val category: Int = 1,
    val gradeBand: GradeBand = GradeBand.LOWER,
    /** 同學收到這句時，推薦給同學的回應。 */
    val suggestions: List<String> = emptyList(),
    /** 老師收到這句時，推薦給老師的回應。 */
    val teacherSuggestions: List<String> = emptyList(),
    /** 這句容易被拿來反諷，後台會標示提醒。 */
    val caution: Boolean = false,
    val enabled: Boolean = true,
    val order: Int = 0
)
