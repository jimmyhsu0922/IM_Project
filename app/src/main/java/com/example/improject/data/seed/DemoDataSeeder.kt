package com.example.improject.data.seed

import com.example.improject.data.AuthRepository
import com.example.improject.data.SchoolRepository
import com.example.improject.data.UserRepository
import com.example.improject.data.VocabularyRepository
import com.example.improject.data.toFriendlyMessage
import com.example.improject.domain.AppUser
import com.example.improject.domain.Role

/**
 * 校內示範用的資料：3 個班級、5 個社團、預設句庫、3 位老師與 12 位學生。
 * 可以重複執行，已存在的帳號會直接更新資料。
 * 帳號數量刻意保持很少，因為 Firebase 對同一來源每小時能建立的帳號數有限制。
 */
class DemoDataSeeder(
    private val auth: AuthRepository,
    private val users: UserRepository,
    private val school: SchoolRepository,
    private val vocabulary: VocabularyRepository
) {
    private data class DemoAccount(
        val account: String,
        val name: String,
        val role: Role,
        /** 所在班級的年級（每個年級只有一班示範班級）。 */
        val classGrade: Int,
        val clubIds: List<String>,
        val seatNo: Int = 0,
        /** 是不是這個班的班導。 */
        val homeroom: Boolean = false
    )

    suspend fun seed(log: (String) -> Unit) {
        log("建立班級與社團…")
        // 已經有同年級一班就沿用，不重複建立。
        val existing = school.getClasses().filter { !it.archived }
        val year = existing.mapNotNull { it.schoolYear.toIntOrNull() }.maxOrNull()?.toString() ?: SCHOOL_YEAR
        val classIdByGrade = DEMO_GRADES.associateWith { grade ->
            existing.firstOrNull { it.grade == grade && it.number == 1 }?.id
                ?: school.addClass(grade, 1, year).id
        }
        DEMO_CLUBS.forEach { (id, name) -> school.addClub(id, name) }

        log("匯入預設句庫（只補上缺少的句子）…")
        val count = vocabulary.importDefaults(overwrite = false)
        log("已補上 $count 句")

        log("建立帳號（密碼皆為 $DEMO_PASSWORD）…")
        demoAccounts().forEach { demo ->
            try {
                val uid = auth.createOrFindAccount(demo.account, DEMO_PASSWORD)
                val classId = classIdByGrade.getValue(demo.classGrade)
                users.save(
                    AppUser(
                        uid = uid,
                        account = demo.account,
                        realName = demo.name,
                        role = demo.role,
                        grade = if (demo.role == Role.STUDENT) demo.classGrade else 0,
                        classIds = listOf(classId),
                        clubIds = demo.clubIds,
                        active = true,
                        mustChangePassword = false,
                        seatNo = demo.seatNo
                    )
                )
                if (demo.homeroom) school.setHomeroom(classId, uid)
                log("✓ ${demo.account}　${demo.name}")
            } catch (e: Exception) {
                log("✗ ${demo.account}：${e.toFriendlyMessage()}")
            }
        }
        log("完成")
    }

    private fun demoAccounts(): List<DemoAccount> = buildDemoAccounts()

    companion object {
        const val DEMO_PASSWORD = "demo1234"
        const val SCHOOL_YEAR = "115"
        val DEMO_GRADES = listOf(1, 3, 5)
        val DEMO_CLUBS = listOf(
            "club-guitar" to "吉他社",
            "club-band" to "熱音社",
            "club-calligraphy" to "書法社",
            "club-basketball" to "籃球社",
            "club-gamedev" to "遊戲開發社"
        )

        /** 所有示範帳號（例如 T101、10101），給「停用示範帳號」使用。 */
        val DEMO_ACCOUNT_NAMES: Set<String> by lazy { buildDemoAccounts().map { it.account.lowercase() }.toSet() }

        private fun buildDemoAccounts(): List<DemoAccount> {
            val teacherNames = listOf("陳怡君", "林志明", "黃淑芬")
            val teacherClubs = listOf(listOf("club-guitar"), listOf("club-band"), emptyList())
            val studentNames = listOf(
                listOf("王小明", "李小華", "張小美", "陳小安"),
                listOf("林子晴", "吳承恩", "周品妍", "許家豪"),
                listOf("蔡宜庭", "鄭宇翔", "謝欣怡", "郭柏翰")
            )
            val result = mutableListOf<DemoAccount>()
            DEMO_GRADES.forEachIndexed { index, grade ->
                result += DemoAccount(
                    account = "T${grade}01",
                    name = teacherNames[index],
                    role = Role.TEACHER,
                    classGrade = grade,
                    clubIds = teacherClubs[index],
                    homeroom = true
                )
                studentNames[index].forEachIndexed { seatIndex, name ->
                    val seat = seatIndex + 1
                    result += DemoAccount(
                        account = "%d01%02d".format(grade, seat),
                        name = name,
                        role = Role.STUDENT,
                        classGrade = grade,
                        clubIds = listOf(if (seat % 2 == 1) "club-guitar" else "club-band"),
                        seatNo = seat
                    )
                }
            }
            return result
        }
    }
}
