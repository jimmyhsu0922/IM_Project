package com.example.improject.ui.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.improject.data.Accounts
import com.example.improject.data.AuthRepository
import com.example.improject.data.SchoolRepository
import com.example.improject.data.UserRepository
import com.example.improject.data.VocabularyRepository
import com.example.improject.data.seed.DemoDataSeeder
import com.example.improject.data.toFriendlyMessage
import com.example.improject.domain.AppUser
import com.example.improject.domain.Club
import com.example.improject.domain.GradeBand
import com.example.improject.domain.Role
import com.example.improject.domain.SchoolClass
import com.example.improject.domain.VocabEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** 匯入名單中的一筆（已檢查過、可以寫入的）。existing 不是 null 表示更新現有帳號。 */
data class ImportRow(
    val lineNo: Int,
    val role: Role,
    val account: String,
    val realName: String,
    val password: String,
    val classIds: List<String>,
    val clubIds: List<String>,
    val seatNo: Int,
    val grade: Int,
    val homeroomClassId: String?,
    val existing: AppUser?
)

/**
 * 匯入名單的預覽：按「確定匯入」後才真正寫入。
 * newSchoolYear 不是 null 表示這是新學年的全校名單：班級全部重建、舊班級封存。
 */
data class ImportPlan(
    val rows: List<ImportRow>,
    val newClasses: List<SchoolClass>,
    val deactivations: List<AppUser>,
    val archiveClasses: List<SchoolClass>,
    val newSchoolYear: String?,
    val problems: List<String>
) {
    val createCount: Int get() = rows.count { it.existing == null }
    val updateCount: Int get() = rows.count { it.existing != null }
    val homeroomCount: Int get() = rows.count { it.homeroomClassId != null }
}

/** 管理後台的狀態：帳號、班級社團、句庫、系統工具。 */
class AdminViewModel : ViewModel() {
    private val auth = AuthRepository()
    private val userRepo = UserRepository()
    private val schoolRepo = SchoolRepository()
    private val vocabularyRepo = VocabularyRepository()

    private val _users = MutableStateFlow<List<AppUser>>(emptyList())
    val users: StateFlow<List<AppUser>> = _users

    private val _classes = MutableStateFlow<List<SchoolClass>>(emptyList())
    val classes: StateFlow<List<SchoolClass>> = _classes

    private val _clubs = MutableStateFlow<List<Club>>(emptyList())
    val clubs: StateFlow<List<Club>> = _clubs

    private val _band = MutableStateFlow(GradeBand.LOWER)
    val band: StateFlow<GradeBand> = _band

    private val _vocabulary = MutableStateFlow<List<VocabEntry>>(emptyList())
    val vocabulary: StateFlow<List<VocabEntry>> = _vocabulary

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    /** 長時間工作（示範資料、匯入名單）的進度紀錄。 */
    private val _taskLog = MutableStateFlow<List<String>>(emptyList())
    val taskLog: StateFlow<List<String>> = _taskLog

    /**
     * 開著的對話框（新增帳號、新增班級等）裡要顯示的錯誤。
     * 對話框會蓋住畫面下方的提示列，所以這類錯誤要顯示在對話框裡面。
     */
    private val _formError = MutableStateFlow<String?>(null)
    val formError: StateFlow<String?> = _formError

    /** 匯入名單的預覽；null 表示沒有等待確認的匯入。 */
    private val _importPlan = MutableStateFlow<ImportPlan?>(null)
    val importPlan: StateFlow<ImportPlan?> = _importPlan

    private var vocabularyJob: Job? = null

    init {
        observe(userRepo.observeAll()) { list ->
            _users.value = list.sortedWith(compareBy<AppUser> { it.role.ordinal }.thenBy { it.account })
        }
        observe(schoolRepo.observeClasses()) { list ->
            _classes.value = list.sortedWith(compareBy<SchoolClass> { it.grade }.thenBy { it.number }.thenBy { it.id })
        }
        observe(schoolRepo.observeClubs()) { list -> _clubs.value = list.sortedBy { it.name } }
        selectBand(GradeBand.LOWER)
    }

    private fun <T> observe(flow: Flow<T>, onEach: (T) -> Unit): Job = viewModelScope.launch {
        try {
            flow.collect { onEach(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 已經登出：監聽被伺服器中斷是正常的，不需要提示。
            if (auth.currentUid != null) {
                _message.value = e.toFriendlyMessage()
            }
        }
    }

    /** inForm = true：從對話框發動的工作，失敗時把錯誤顯示在對話框裡。 */
    private fun runTask(
        successMessage: String?,
        onSuccess: () -> Unit = {},
        inForm: Boolean = false,
        block: suspend () -> Unit
    ) {
        if (_busy.value) return
        _busy.value = true
        if (inForm) _formError.value = null
        viewModelScope.launch {
            try {
                block()
                if (successMessage != null) _message.value = successMessage
                onSuccess()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (inForm) _formError.value = e.toFriendlyMessage() else _message.value = e.toFriendlyMessage()
            } finally {
                _busy.value = false
            }
        }
    }

    private fun log(line: String) {
        _taskLog.value = _taskLog.value + line
    }

    fun clearMessage() {
        _message.value = null
    }

    fun clearFormError() {
        _formError.value = null
    }

    fun clearTaskLog() {
        _taskLog.value = emptyList()
    }

    // ---------- 帳號 ----------

    /** 檢查身分與班級社團的組合，有問題時回傳說明文字。 */
    private fun checkMembership(role: Role, classIds: List<String>, clubIds: List<String>): String? = when {
        role == Role.STUDENT && classIds.size != 1 -> "學生必須選擇一個班級"
        role == Role.TEACHER && classIds.isEmpty() && clubIds.isEmpty() -> "老師至少要負責一個班級或社團"
        else -> null
    }

    private fun gradeFor(role: Role, classIds: List<String>): Int =
        if (role == Role.STUDENT) _classes.value.firstOrNull { it.id == classIds.firstOrNull() }?.grade ?: 0 else 0

    fun createAccount(
        role: Role,
        account: String,
        realName: String,
        password: String,
        classIds: List<String>,
        clubIds: List<String>,
        seatNo: Int,
        onSuccess: () -> Unit
    ) {
        val cleanAccount = account.trim()
        val error = when {
            !Accounts.isValid(cleanAccount) -> "帳號需為 2～30 個英文或數字"
            Accounts.isAdmin(cleanAccount) -> "這個帳號保留給管理員"
            realName.isBlank() -> "請輸入姓名"
            password.length < 6 -> "密碼至少需要 6 個字元"
            seatNo !in 0..99 -> "座號要在 1～99 之間"
            else -> checkMembership(role, classIds, clubIds)
        }
        if (error != null) {
            _formError.value = error
            return
        }
        runTask("已建立帳號 $cleanAccount，第一次登入時會要求改密碼", onSuccess, inForm = true) {
            createOne(
                role, cleanAccount, realName.trim(), password, classIds, clubIds,
                seatNo = if (role == Role.STUDENT) seatNo else 0,
                grade = gradeFor(role, classIds)
            )
        }
    }

    /** 建立登入帳號與使用者資料，回傳 uid。 */
    private suspend fun createOne(
        role: Role,
        account: String,
        realName: String,
        password: String,
        classIds: List<String>,
        clubIds: List<String>,
        seatNo: Int,
        grade: Int
    ): String {
        val uid = auth.createAccount(account, password)
        userRepo.save(
            AppUser(
                uid = uid,
                account = account,
                realName = realName,
                role = role,
                grade = grade,
                classIds = classIds,
                clubIds = clubIds,
                active = true,
                mustChangePassword = true,
                seatNo = seatNo
            )
        )
        return uid
    }

    fun updateUser(
        user: AppUser,
        role: Role,
        realName: String,
        classIds: List<String>,
        clubIds: List<String>,
        seatNo: Int,
        active: Boolean,
        onSuccess: () -> Unit
    ) {
        if (realName.isBlank()) {
            _formError.value = "請輸入姓名"
            return
        }
        if (user.role == Role.ADMIN || role == Role.ADMIN) {
            _formError.value = "管理員帳號不能在這裡修改"
            return
        }
        if (seatNo !in 0..99) {
            _formError.value = "座號要在 1～99 之間"
            return
        }
        val error = checkMembership(role, classIds, clubIds)
        if (error != null) {
            _formError.value = error
            return
        }
        runTask("已更新 ${user.account}", onSuccess, inForm = true) {
            userRepo.save(
                user.copy(
                    role = role,
                    realName = realName.trim(),
                    grade = gradeFor(role, classIds),
                    classIds = classIds,
                    clubIds = clubIds,
                    seatNo = if (role == Role.STUDENT) seatNo else 0,
                    active = active
                )
            )
        }
    }

    // ---------- 匯入名單（CSV） ----------

    /**
     * 讀取 CSV 名單並產生預覽（還不會寫入）。每一列：
     * 身分,帳號,姓名,初始密碼,班級,社團,座號,導師班（後兩欄可以省略）
     * - 帳號已存在：更新姓名、身分、班級、社團、座號，並重新啟用；密碼不變。
     * - 帳號不存在：建立新帳號，需要初始密碼。
     * - 班級寫名稱（例如「三年二班」）或代碼；系統裡還沒有的班級會自動建立。
     * - 導師班：老師擔任班導的班級，會同時加入那個班。
     * - newYear：這是新學年的全校名單。名單裡的班級一律建立成新學年的新班級（聊天室從頭開始），
     *   原本的班級全部封存（聊天紀錄只有管理員看得到），名單外的學生與老師一律停用。
     *   用在每年開學前：升級、重新編班、換班導、畢業，都靠這份名單完成。
     */
    fun prepareImport(text: String, newYear: Boolean) {
        if (_busy.value) return
        val lines = parseCsv(text)
            .filter { row -> row.any { it.isNotBlank() } }
            .let { list -> if (list.firstOrNull()?.firstOrNull()?.trim()?.removePrefix("\uFEFF") == "身分") list.drop(1) else list }
        if (lines.isEmpty()) {
            _message.value = "檔案裡沒有資料"
            return
        }

        val current = currentSchoolYear()
        val year = if (newYear) current.toIntOrNull()?.plus(1)?.toString() ?: current else current
        val activeClasses = _classes.value.filter { !it.archived }
        // 新學年名單不沿用舊班級：同名的班級也會建成新的（例如新的「二年一班」），避免看到上一屆的聊天紀錄。
        val reusable = if (newYear) emptyList() else activeClasses
        val byName = reusable.associateBy { it.name }.toMutableMap()
        val byId = reusable.associateBy { it.id }
        val byGradeNumber = reusable.associateBy { it.grade to it.number }.toMutableMap()
        val tentative = mutableMapOf<String, SchoolClass>()

        /** 找班級；系統裡沒有但名稱看得懂（例如「三年二班」）時，先記成待建立。 */
        fun resolveClass(token: String): SchoolClass? {
            byName[token]?.let { return it }
            byId[token]?.let { return it }
            val parsed = SchoolRepository.parseClassName(token) ?: return null
            byGradeNumber[parsed]?.let { return it }
            val created = SchoolRepository.newClass(parsed.first, parsed.second, year)
            tentative[created.id] = created
            byGradeNumber[parsed] = created
            byName[created.name] = created
            return created
        }

        val usersByAccount = _users.value.associateBy { it.account.lowercase() }
        val clubByName = _clubs.value.associate { it.name to it.id }
        val clubIdList = _clubs.value.map { it.id }
        val mentioned = mutableSetOf<String>()
        val rows = mutableListOf<ImportRow>()
        val problems = mutableListOf<String>()

        lines.forEachIndexed { index, raw ->
            val lineNo = index + 1
            val cells = raw.map { it.trim() } + List((8 - raw.size).coerceAtLeast(0)) { "" }
            val account = cells[1]
            val key = account.lowercase()
            val duplicate = key in mentioned
            mentioned += key
            val existing = usersByAccount[key]
            val role = when (cells[0]) {
                "學生", "student" -> Role.STUDENT
                "老師", "teacher" -> Role.TEACHER
                else -> null
            }
            val classTokens = splitTokens(cells[4])
            val classes = classTokens.map { resolveClass(it) }
            val missingClass = classTokens.zip(classes).firstOrNull { it.second == null }?.first
            val clubIds = resolveIds(cells[5], clubByName, clubIdList)
            val seatNo = if (cells[6].isBlank()) 0 else cells[6].toIntOrNull()
            val homeroom = if (cells[7].isBlank()) null else resolveClass(cells[7])

            val problem = when {
                role == null -> "身分要填「學生」或「老師」"
                !Accounts.isValid(account) -> "帳號需為 2～30 個英文或數字"
                Accounts.isAdmin(account) -> "這個帳號保留給管理員"
                duplicate -> "這個帳號在名單裡重複出現"
                existing?.role == Role.ADMIN -> "管理員帳號不能用名單修改"
                existing == null && cells[2].isBlank() -> "新帳號的姓名是空的"
                existing == null && cells[3].length < 6 -> "新帳號的初始密碼至少需要 6 個字元"
                missingClass != null -> "看不懂班級「$missingClass」，請寫成「三年二班」這種格式"
                clubIds == null -> "找不到社團「${cells[5]}」，請先在「班級社團」分頁新增"
                seatNo == null || seatNo !in 0..99 -> "座號要填 1～99 的數字"
                cells[7].isNotBlank() && homeroom == null -> "看不懂導師班「${cells[7]}」"
                homeroom != null && role != Role.TEACHER -> "只有老師可以填導師班"
                role == Role.STUDENT && classes.size != 1 -> "學生要剛好填一個班級"
                else -> null
            }
            if (problem != null || role == null || clubIds == null || seatNo == null) {
                problems += "第 $lineNo 筆 ${account.ifBlank { "（沒有帳號）" }}：$problem"
                return@forEachIndexed
            }
            val classIds = (classes.filterNotNull().map { it.id } + listOfNotNull(homeroom?.id)).distinct()
            rows += ImportRow(
                lineNo = lineNo,
                role = role,
                account = existing?.account ?: account,
                realName = cells[2],
                password = cells[3],
                classIds = classIds,
                clubIds = clubIds,
                seatNo = if (role == Role.STUDENT) seatNo else 0,
                grade = if (role == Role.STUDENT) classes.firstOrNull()?.grade ?: 0 else 0,
                homeroomClassId = homeroom?.id,
                existing = existing
            )
        }

        // 只建立有用到的新班級（有問題而被略過的那幾列提到的班級不建立）。
        val used = rows.flatMap { it.classIds }.toSet()
        val newClasses = tentative.values.filter { it.id in used }.sortedWith(compareBy({ it.grade }, { it.number }))
        // 名單上提到的帳號（就算那一列有問題）都不會被停用，避免誤停。
        val deactivations = if (newYear) {
            _users.value.filter { it.role != Role.ADMIN && it.active && it.account.lowercase() !in mentioned }
        } else {
            emptyList()
        }
        _importPlan.value = ImportPlan(
            rows = rows,
            newClasses = newClasses,
            deactivations = deactivations,
            archiveClasses = if (newYear) activeClasses else emptyList(),
            newSchoolYear = if (newYear) year else null,
            problems = problems
        )
    }

    fun cancelImport() {
        _importPlan.value = null
    }

    /** 依照預覽寫入：建立新班級 → 新增與更新帳號 → 停用名單外的人 → 指定班導 → 封存舊班級。 */
    fun applyImport() {
        val plan = _importPlan.value ?: return
        if (_busy.value) return
        _importPlan.value = null
        _taskLog.value = emptyList()
        runTask(null) {
            plan.problems.forEach { log("略過 $it") }
            if (plan.newClasses.isNotEmpty()) {
                schoolRepo.addClasses(plan.newClasses)
                log("✓ 新建班級：" + plan.newClasses.joinToString("、") { it.name })
            }
            val uidByAccount = mutableMapOf<String, String>()
            val updates = mutableListOf<AppUser>()
            var created = 0
            var failed = 0
            plan.rows.forEach { row ->
                val existing = row.existing
                if (existing != null) {
                    updates += existing.copy(
                        role = row.role,
                        realName = row.realName.ifBlank { existing.realName },
                        grade = row.grade,
                        classIds = row.classIds,
                        clubIds = row.clubIds,
                        seatNo = row.seatNo,
                        active = true
                    )
                    uidByAccount[row.account.lowercase()] = existing.uid
                    return@forEach
                }
                try {
                    val uid = createOne(
                        row.role, row.account, row.realName, row.password,
                        row.classIds, row.clubIds, row.seatNo, row.grade
                    )
                    uidByAccount[row.account.lowercase()] = uid
                    created++
                    log("✓ 新增 ${row.account}　${row.realName}")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed++
                    log("✗ 第 ${row.lineNo} 筆 ${row.account}：${e.toFriendlyMessage()}")
                }
            }
            if (updates.isNotEmpty()) {
                userRepo.saveAll(updates)
                log("✓ 更新 ${updates.size} 個帳號")
            }
            if (plan.deactivations.isNotEmpty()) {
                userRepo.saveAll(plan.deactivations.map { it.copy(active = false) })
                log("✓ 停用名單外的 ${plan.deactivations.size} 個帳號")
            }
            var homerooms = 0
            plan.rows.forEach { row ->
                val classId = row.homeroomClassId ?: return@forEach
                val uid = uidByAccount[row.account.lowercase()] ?: return@forEach
                schoolRepo.setHomeroom(classId, uid)
                homerooms++
            }
            if (homerooms > 0) log("✓ 指定 $homerooms 位班導")
            if (plan.archiveClasses.isNotEmpty()) {
                schoolRepo.saveClasses(plan.archiveClasses.map { it.copy(archived = true) })
                log("✓ 封存上一學年的 ${plan.archiveClasses.size} 個班級")
            }
            plan.newSchoolYear?.let { log("新學年：$it 學年") }
            log("完成：新增 $created、更新 ${updates.size}、停用 ${plan.deactivations.size}、失敗 $failed、略過 ${plan.problems.size}")
        }
    }

    private fun splitTokens(cell: String): List<String> =
        cell.split(';', '；', '、', '/').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    /** 把「一年一班;二年一班」轉成代碼清單；有任何一個找不到時回傳 null。 */
    private fun resolveIds(cell: String, byName: Map<String, String>, ids: List<String>): List<String>? {
        if (cell.isBlank()) return emptyList()
        val result = mutableListOf<String>()
        splitTokens(cell).forEach { token ->
            val id = byName[token] ?: token.takeIf { it in ids } ?: return null
            if (id !in result) result += id
        }
        return result
    }

    /** 簡單的 CSV 解析：支援用雙引號包住含逗號的欄位。 */
    private fun parseCsv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && i + 1 < text.length && text[i + 1] == '"' -> {
                    cell.append('"')
                    i++
                }
                c == '"' -> quoted = !quoted
                !quoted && c == ',' -> {
                    row.add(cell.toString())
                    cell.clear()
                }
                !quoted && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row.add(cell.toString())
                    cell.clear()
                    rows.add(row)
                    row = mutableListOf()
                }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row.add(cell.toString())
            rows.add(row)
        }
        return rows
    }

    // ---------- 班級與社團 ----------

    fun memberCount(roomId: String): Int = _users.value.count { roomId in it.roomIds }

    /** 目前學年：以還在使用的班級為準；全部封存時用最近一次的學年＋1。 */
    fun currentSchoolYear(): String {
        val active = _classes.value.filter { !it.archived }.mapNotNull { it.schoolYear.toIntOrNull() }.maxOrNull()
        if (active != null) return active.toString()
        val last = _classes.value.mapNotNull { it.schoolYear.toIntOrNull() }.maxOrNull()
        return last?.plus(1)?.toString() ?: DemoDataSeeder.SCHOOL_YEAR
    }

    fun addClass(grade: Int, number: Int, onSuccess: () -> Unit) {
        if (_classes.value.any { !it.archived && it.grade == grade && it.number == number }) {
            _formError.value = "這個班級已經存在"
            return
        }
        runTask("已新增 ${SchoolRepository.className(grade, number)}", onSuccess, inForm = true) {
            schoolRepo.addClass(grade, number, currentSchoolYear())
        }
    }

    /** 指定班導；teacher 為 null 表示取消。班導如果還不是這個班的成員，會自動加入。 */
    fun setHomeroom(item: SchoolClass, teacher: AppUser?, onSuccess: () -> Unit) {
        val done = if (teacher == null) "已取消${item.name}的班導" else "已指定 ${teacher.realName} 為${item.name}的班導"
        runTask(done, onSuccess, inForm = true) {
            schoolRepo.setHomeroom(item.id, teacher?.uid.orEmpty())
            if (teacher != null && item.id !in teacher.classIds) {
                userRepo.save(teacher.copy(classIds = teacher.classIds + item.id))
            }
        }
    }

    fun addClub(name: String, onSuccess: () -> Unit) {
        val clean = name.trim()
        if (clean.isBlank()) {
            _formError.value = "請輸入社團名稱"
            return
        }
        if (_clubs.value.any { it.name == clean }) {
            _formError.value = "這個社團已經存在"
            return
        }
        runTask("已新增 $clean", onSuccess, inForm = true) {
            schoolRepo.addClub("", clean)
        }
    }

    fun deleteClass(item: SchoolClass) {
        val members = memberCount(item.id)
        if (members > 0) {
            _message.value = "${item.name}還有 $members 位成員，請先到「帳號」分頁把他們移到別的班級"
            return
        }
        runTask("已刪除 ${item.name}") { schoolRepo.deleteClass(item.id) }
    }

    fun deleteClub(item: Club) {
        val members = memberCount(item.id)
        if (members > 0) {
            _message.value = "${item.name}還有 $members 位成員，請先到「帳號」分頁把他們移出社團"
            return
        }
        runTask("已刪除 ${item.name}") { schoolRepo.deleteClub(item.id) }
    }

    // ---------- 句庫 ----------

    fun selectBand(band: GradeBand) {
        _band.value = band
        vocabularyJob?.cancel()
        _vocabulary.value = emptyList()
        vocabularyJob = observe(vocabularyRepo.observeBand(band)) { list -> _vocabulary.value = list }
    }

    /** existing 為 null 表示新增。suggestionsText 每行一句推薦回應。 */
    fun saveVocab(
        existing: VocabEntry?,
        text: String,
        category: Int,
        suggestionsText: String,
        onSuccess: () -> Unit
    ) {
        val clean = text.trim()
        if (clean.isBlank()) {
            _formError.value = "請輸入句子"
            return
        }
        val suggestions = suggestionsText.lines().map { it.trim() }.filter { it.isNotBlank() }
        val entry = if (existing != null) {
            existing.copy(text = clean, category = category, suggestions = suggestions)
        } else {
            VocabEntry(
                id = "",
                text = clean,
                category = category,
                gradeBand = _band.value,
                suggestions = suggestions,
                enabled = true,
                order = (_vocabulary.value.maxOfOrNull { it.order } ?: 0) + 1
            )
        }
        runTask("已儲存", onSuccess, inForm = true) { vocabularyRepo.save(entry) }
    }

    fun setVocabEnabled(entry: VocabEntry, enabled: Boolean) {
        runTask(null) { vocabularyRepo.setEnabled(entry.id, enabled) }
    }

    fun deleteVocab(entry: VocabEntry, onSuccess: () -> Unit) {
        runTask("已刪除「${entry.text}」", onSuccess, inForm = true) { vocabularyRepo.delete(entry.id) }
    }

    /** overwrite = false 只補上缺少的句子；true 會把預設句子全部還原，管理員的修改會被蓋掉。 */
    fun importDefaults(overwrite: Boolean) {
        runTask(null) {
            val count = vocabularyRepo.importDefaults(overwrite)
            _message.value = when {
                overwrite -> "已還原 $count 句預設句子"
                count == 0 -> "預設句子都已經在句庫裡了"
                else -> "已補上 $count 句預設句子"
            }
        }
    }

    // ---------- 系統 ----------

    /** 建立示範資料（只有測試版看得到這個功能）。 */
    fun seedDemo() {
        _taskLog.value = emptyList()
        runTask("示範資料建立完成") {
            DemoDataSeeder(auth, userRepo, schoolRepo, vocabularyRepo).seed { line -> log(line) }
        }
    }

    /** 把所有示範帳號（T101、10101 等）停用。正式使用前請先按這個。 */
    fun deactivateDemoAccounts() {
        val targets = _users.value.filter { it.active && it.account.lowercase() in DemoDataSeeder.DEMO_ACCOUNT_NAMES }
        if (targets.isEmpty()) {
            _message.value = "沒有啟用中的示範帳號"
            return
        }
        runTask("已停用 ${targets.size} 個示範帳號") {
            userRepo.saveAll(targets.map { it.copy(active = false) })
        }
    }
}
