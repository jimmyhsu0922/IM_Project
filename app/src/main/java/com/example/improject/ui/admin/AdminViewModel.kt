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

    private var vocabularyJob: Job? = null

    init {
        observe(userRepo.observeAll()) { list ->
            _users.value = list.sortedWith(compareBy<AppUser> { it.role.ordinal }.thenBy { it.account })
        }
        observe(schoolRepo.observeClasses()) { list -> _classes.value = list.sortedBy { it.id } }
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

    private fun runTask(successMessage: String?, onSuccess: () -> Unit = {}, block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try {
                block()
                if (successMessage != null) _message.value = successMessage
                onSuccess()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _message.value = e.toFriendlyMessage()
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
        onSuccess: () -> Unit
    ) {
        val cleanAccount = account.trim()
        val error = when {
            !Accounts.isValid(cleanAccount) -> "帳號需為 2～30 個英文或數字"
            Accounts.isAdmin(cleanAccount) -> "這個帳號保留給管理員"
            realName.isBlank() -> "請輸入姓名"
            password.length < 6 -> "密碼至少需要 6 個字元"
            else -> checkMembership(role, classIds, clubIds)
        }
        if (error != null) {
            _message.value = error
            return
        }
        runTask("已建立帳號 $cleanAccount，第一次登入時會要求改密碼", onSuccess) {
            createOne(role, cleanAccount, realName.trim(), password, classIds, clubIds)
        }
    }

    private suspend fun createOne(
        role: Role,
        account: String,
        realName: String,
        password: String,
        classIds: List<String>,
        clubIds: List<String>
    ) {
        val uid = auth.createAccount(account, password)
        userRepo.save(
            AppUser(
                uid = uid,
                account = account,
                realName = realName,
                role = role,
                grade = gradeFor(role, classIds),
                classIds = classIds,
                clubIds = clubIds,
                active = true,
                mustChangePassword = true
            )
        )
    }

    fun updateUser(
        user: AppUser,
        role: Role,
        realName: String,
        classIds: List<String>,
        clubIds: List<String>,
        active: Boolean,
        onSuccess: () -> Unit
    ) {
        if (realName.isBlank()) {
            _message.value = "請輸入姓名"
            return
        }
        if (user.role == Role.ADMIN || role == Role.ADMIN) {
            _message.value = "管理員帳號不能在這裡修改"
            return
        }
        val error = checkMembership(role, classIds, clubIds)
        if (error != null) {
            _message.value = error
            return
        }
        runTask("已更新 ${user.account}", onSuccess) {
            userRepo.save(
                user.copy(
                    role = role,
                    realName = realName.trim(),
                    grade = gradeFor(role, classIds),
                    classIds = classIds,
                    clubIds = clubIds,
                    active = active
                )
            )
        }
    }

    // ---------- 匯入名單（CSV） ----------

    /**
     * 匯入 CSV 名單。每一列：身分,帳號,姓名,初始密碼,班級,社團
     * 班級、社團可以寫名稱或代碼，多個用「;」或「、」分開。第一列是標題時會自動略過。
     * 已經存在的帳號會略過，不會覆蓋。
     */
    fun importCsv(text: String) {
        if (_busy.value) return
        val rows = parseCsv(text)
            .filter { row -> row.any { it.isNotBlank() } }
            .let { list -> if (list.firstOrNull()?.firstOrNull()?.trim() == "身分") list.drop(1) else list }
        if (rows.isEmpty()) {
            _message.value = "檔案裡沒有資料"
            return
        }
        _taskLog.value = emptyList()
        runTask(null) {
            log("共 ${rows.size} 筆，開始建立帳號…")
            var created = 0
            var failed = 0
            rows.forEachIndexed { index, row ->
                val lineNo = index + 1
                val cells = row.map { it.trim() } + List((6 - row.size).coerceAtLeast(0)) { "" }
                val role = when (cells[0]) {
                    "學生", "student" -> Role.STUDENT
                    "老師", "teacher" -> Role.TEACHER
                    else -> null
                }
                val classIds = resolveIds(cells[4], _classes.value.associate { it.name to it.id }, _classes.value.map { it.id })
                val clubIds = resolveIds(cells[5], _clubs.value.associate { it.name to it.id }, _clubs.value.map { it.id })
                val problem = when {
                    role == null -> "身分要填「學生」或「老師」"
                    !Accounts.isValid(cells[1]) -> "帳號需為 2～30 個英文或數字"
                    Accounts.isAdmin(cells[1]) -> "這個帳號保留給管理員"
                    cells[2].isBlank() -> "姓名是空的"
                    cells[3].length < 6 -> "初始密碼至少需要 6 個字元"
                    classIds == null -> "找不到班級「${cells[4]}」"
                    clubIds == null -> "找不到社團「${cells[5]}」"
                    else -> checkMembership(role, classIds, clubIds)
                }
                if (problem != null || role == null || classIds == null || clubIds == null) {
                    failed++
                    log("✗ 第 $lineNo 筆 ${cells[1]}：$problem")
                    return@forEachIndexed
                }
                try {
                    createOne(role, cells[1], cells[2], cells[3], classIds, clubIds)
                    created++
                    log("✓ 第 $lineNo 筆 ${cells[1]}　${cells[2]}")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed++
                    log("✗ 第 $lineNo 筆 ${cells[1]}：${e.toFriendlyMessage()}")
                }
            }
            log("完成：成功 $created 筆，失敗 $failed 筆")
        }
    }

    /** 把「一年一班;二年一班」轉成代碼清單；有任何一個找不到時回傳 null。 */
    private fun resolveIds(cell: String, byName: Map<String, String>, ids: List<String>): List<String>? {
        if (cell.isBlank()) return emptyList()
        val result = mutableListOf<String>()
        cell.split(';', '；', '、', '/').map { it.trim() }.filter { it.isNotEmpty() }.forEach { token ->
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

    fun addClass(grade: Int, number: Int, onSuccess: () -> Unit) {
        val id = SchoolRepository.classId(grade, number)
        if (_classes.value.any { it.id == id }) {
            _message.value = "這個班級已經存在"
            return
        }
        runTask("已新增 ${SchoolRepository.className(grade, number)}", onSuccess) {
            schoolRepo.addClass(grade, number, DemoDataSeeder.SCHOOL_YEAR)
        }
    }

    fun addClub(name: String, onSuccess: () -> Unit) {
        val clean = name.trim()
        if (clean.isBlank()) {
            _message.value = "請輸入社團名稱"
            return
        }
        if (_clubs.value.any { it.name == clean }) {
            _message.value = "這個社團已經存在"
            return
        }
        runTask("已新增 $clean", onSuccess) {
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
            _message.value = "請輸入句子"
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
        runTask("已儲存", onSuccess) { vocabularyRepo.save(entry) }
    }

    fun setVocabEnabled(entry: VocabEntry, enabled: Boolean) {
        runTask(null) { vocabularyRepo.setEnabled(entry.id, enabled) }
    }

    fun deleteVocab(entry: VocabEntry, onSuccess: () -> Unit) {
        runTask("已刪除「${entry.text}」", onSuccess) { vocabularyRepo.delete(entry.id) }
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

    /**
     * 學年升級：一到五年級的學生升到下一個年級的同號班級（沒有的班級會自動建立），
     * 六年級學生視為畢業並停用。老師和社團不變。每個學年只能按一次。
     */
    fun promoteSchoolYear() {
        runTask(null) {
            val classById = _classes.value.associateBy { it.id }
            val created = mutableSetOf<String>()
            val updates = mutableListOf<AppUser>()
            var promoted = 0
            var graduated = 0
            var skipped = 0
            _users.value.filter { it.role == Role.STUDENT && it.active }.forEach { student ->
                val currentId = student.primaryClassId
                val parsed = SchoolRepository.parseClassId(currentId)
                if (parsed == null) {
                    skipped++
                    return@forEach
                }
                val (grade, number) = parsed
                if (grade >= 6) {
                    updates += student.copy(active = false)
                    graduated++
                    return@forEach
                }
                val nextId = SchoolRepository.classId(grade + 1, number)
                if (nextId !in classById && nextId !in created) {
                    val year = classById[currentId]?.schoolYear?.toIntOrNull()?.plus(1)?.toString()
                        ?: DemoDataSeeder.SCHOOL_YEAR
                    schoolRepo.addClass(grade + 1, number, year)
                    created += nextId
                }
                updates += student.copy(classIds = listOf(nextId), grade = grade + 1)
                promoted++
            }
            userRepo.saveAll(updates)
            val extra = if (skipped > 0) "，$skipped 位的班級代碼無法辨識，沒有變動" else ""
            _message.value = "已升級 $promoted 位、畢業停用 $graduated 位，新建 ${created.size} 個班級$extra"
        }
    }
}
