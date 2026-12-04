package com.example.improject.ui.admin

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.improject.BuildConfig
import com.example.improject.data.SchoolRepository
import com.example.improject.data.seed.DemoDataSeeder
import com.example.improject.domain.AppUser
import com.example.improject.domain.CATEGORY_COUNT
import com.example.improject.domain.Club
import com.example.improject.domain.GradeBand
import com.example.improject.domain.Role
import com.example.improject.domain.SchoolClass
import com.example.improject.domain.VocabEntry
import com.example.improject.ui.components.AppHeader
import com.example.improject.ui.components.AppSegments
import com.example.improject.ui.components.DesignCard
import com.example.improject.ui.components.InitialAvatar
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

private const val NONE_LABEL = "（未選擇）"

/** 管理後台：帳號、班級社團、句庫、系統四個分頁。只有管理員角色會進到這裡。 */
@Composable
fun AdminScreen(
    user: AppUser,
    onLogout: () -> Unit,
    onChangePassword: () -> Unit,
    adminViewModel: AdminViewModel = viewModel(key = "admin-${user.uid}")
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf("帳號", "班級社團", "句庫", "系統")
    val message by adminViewModel.message.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        val text = message
        if (text != null) {
            adminViewModel.clearMessage()
            snackbar.showSnackbar(text)
        }
    }

    Scaffold(
        topBar = {
            AppHeader("管理後台", "校園小神通", onLogout = onLogout, onChangePassword = onChangePassword)
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AppSegments(tabs, selectedTab) { selectedTab = it }
            when (selectedTab) {
                0 -> AccountsTab(adminViewModel)
                1 -> SchoolTab(adminViewModel)
                2 -> VocabularyTab(adminViewModel)
                else -> SystemTab(adminViewModel)
            }
        }
    }
}

// ====================== 帳號 ======================

/** 帳號清單的身分篩選；null 表示全部。 */
private val ROLE_FILTERS = listOf<Role?>(null, Role.STUDENT, Role.TEACHER, Role.ADMIN)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountsTab(vm: AdminViewModel) {
    val users by vm.users.collectAsState()
    val classes by vm.classes.collectAsState()
    val clubs by vm.clubs.collectAsState()
    val busy by vm.busy.collectAsState()
    val context = LocalContext.current

    var showCreate by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var showImportLog by remember { mutableStateOf(false) }
    var newYear by remember { mutableStateOf(false) }
    val plan by vm.importPlan.collectAsState()
    val formError by vm.formError.collectAsState()
    var editing by remember { mutableStateOf<AppUser?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var roleFilter by remember { mutableStateOf<Role?>(null) }

    val classNames = remember(classes) { classes.associate { it.id to it.name } }
    val clubNames = remember(clubs) { clubs.associate { it.id to it.name } }

    val activeClasses = remember(classes) { classes.filter { !it.archived } }

    /** 清單上顯示的班級、座號、社團；新學年還沒分班的學生標示「待分班」。 */
    fun groupNames(item: AppUser): List<String> = buildList {
        addAll(item.classIds.map { classNames[it] ?: it })
        if (item.role == Role.STUDENT && item.seatNo > 0) add("${item.seatNo} 號")
        if (item.role == Role.STUDENT && item.active && item.classIds.isEmpty()) add("待分班")
        addAll(item.clubIds.map { clubNames[it] ?: it })
    }

    val shown = remember(users, query, roleFilter, classNames, clubNames) {
        val q = query.trim()
        users.filter { item ->
            (roleFilter == null || item.role == roleFilter) &&
                (q.isEmpty() ||
                    item.realName.contains(q, ignoreCase = true) ||
                    item.account.contains(q, ignoreCase = true) ||
                    groupNames(item).any { it.contains(q) })
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) {
                showImport = false
                vm.prepareImport(decodeText(bytes), newYear)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("使用者帳號", Modifier.weight(1f), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = { showImport = true }, enabled = !busy, shape = RoundedCornerShape(14.dp)) {
                Text("匯入名單")
            }
            Button(onClick = { vm.clearFormError(); showCreate = true }, enabled = !busy, shape = RoundedCornerShape(14.dp)) {
                Text("＋ 新增")
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("搜尋姓名、帳號、班級、社團或「待分班」") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(ROLE_FILTERS) { option ->
                val count = if (option == null) users.size else users.count { it.role == option }
                FilterChip(
                    selected = roleFilter == option,
                    onClick = { roleFilter = option },
                    label = { Text("${option?.label ?: "全部"}（$count）") }
                )
            }
        }
        if (shown.isEmpty()) {
            Text(
                if (users.isEmpty()) "還沒有任何帳號。" else "找不到符合的帳號。",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(20.dp)
            )
        }
        LazyColumn(modifier = Modifier.weight(1f).padding(horizontal = 20.dp)) {
            items(shown, key = { it.uid }) { item: AppUser ->
                val parts = listOf(item.role.label) + groupNames(item)
                ListItem(
                    headlineContent = { Text(item.realName, fontWeight = FontWeight.Bold) },
                    leadingContent = { InitialAvatar(item.realName, item.role) },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    supportingContent = { Text(item.account + "・" + parts.joinToString("・"), fontSize = 12.sp) },
                    trailingContent = {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (item.active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                if (item.active) "啟用" else "已停用", fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                color = if (item.active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    },
                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(enabled = item.role != Role.ADMIN) { vm.clearFormError(); editing = item }
                )
                HorizontalDivider()
            }
        }
    }

    if (showCreate) {
        AccountDialog(
            initial = null,
            classes = activeClasses,
            clubs = clubs,
            busy = busy,
            error = formError,
            onDismiss = { vm.clearFormError(); showCreate = false },
            onSave = { role, account, name, password, classIds, clubIds, seatNo, _ ->
                vm.createAccount(role, account, name, password, classIds, clubIds, seatNo) { showCreate = false }
            }
        )
    }

    val target = editing
    if (target != null) {
        AccountDialog(
            initial = target,
            classes = activeClasses,
            clubs = clubs,
            busy = busy,
            error = formError,
            onDismiss = { vm.clearFormError(); editing = null },
            onSave = { role, _, name, _, classIds, clubIds, seatNo, active ->
                vm.updateUser(target, role, name, classIds, clubIds, seatNo, active) { editing = null }
            }
        )
    }

    if (showImport) {
        AlertDialog(
            onDismissRequest = { showImport = false },
            title = { Text("匯入名單") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("請準備一個 CSV 檔（Excel 可以「另存新檔」成 CSV），每一列一個人，欄位依序是：")
                    Text("身分,帳號,姓名,初始密碼,班級,社團,座號,導師班", fontWeight = FontWeight.Bold)
                    Text(
                        "例：\n學生,115001,王大同,abc12345,三年二班,吉他社,5,\n老師,T012,李美華,abc12345,三年二班,,,三年二班",
                        fontSize = 13.sp
                    )
                    Text(
                        "・身分填「學生」或「老師」；座號、導師班可以留空\n" +
                            "・帳號已經存在：更新姓名、班級、社團、座號，並重新啟用，密碼不變（初始密碼可留空）\n" +
                            "・帳號不存在：建立新帳號，需要初始密碼\n" +
                            "・班級寫成「三年二班」；系統裡還沒有的班級會自動建立\n" +
                            "・導師班：這位老師擔任班導的班級\n" +
                            "・班級、社團有多個時用分號「;」分開；學生只能有一個班級\n" +
                            "・第一列是標題也沒關係，會自動略過\n" +
                            "・匯入前會先顯示預覽，確認後才寫入\n" +
                            "・Firebase 限制同一個網路每小時大約只能建立 100 個新帳號，人數多時請分批匯入",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { newYear = !newYear }
                    ) {
                        Checkbox(checked = newYear, onCheckedChange = { newYear = it })
                        Text(
                            "這是新學年的全校名單：班級全部建立成新學年的新班級，上一學年的班級封存，名單上沒有的學生與老師一律停用",
                            fontSize = 13.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    picker.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/vnd.ms-excel"))
                }) { Text("選擇檔案") }
            },
            dismissButton = { TextButton(onClick = { showImport = false }) { Text("取消") } }
        )
    }

    val preview = plan
    if (preview != null) {
        ImportPreviewDialog(
            plan = preview,
            classNames = classNames,
            onConfirm = {
                showImportLog = true
                vm.applyImport()
            },
            onDismiss = { vm.cancelImport() }
        )
    }

    if (showImportLog) {
        TaskLogDialog(vm, title = "匯入名單", onClose = { showImportLog = false })
    }
}

/** 匯入前的預覽：列出會新增、更新、停用多少人，以及有問題而會被略過的列。 */
@Composable
private fun ImportPreviewDialog(
    plan: ImportPlan,
    classNames: Map<String, String>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val nothingToDo = plan.rows.isEmpty() && plan.deactivations.isEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("確認匯入") },
        text = {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                plan.newSchoolYear?.let { year ->
                    Text("新學年：$year 學年", fontWeight = FontWeight.Bold)
                }
                Text("新增帳號：${plan.createCount} 個")
                Text("更新帳號：${plan.updateCount} 個")
                if (plan.deactivations.isNotEmpty()) {
                    Text(
                        "停用名單外的帳號：${plan.deactivations.size} 個",
                        color = MaterialTheme.colorScheme.error
                    )
                    Text(
                        plan.deactivations.take(30).joinToString("、") { it.realName } +
                            if (plan.deactivations.size > 30) "…" else "",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (plan.newClasses.isNotEmpty()) {
                    Text("自動新建班級：" + plan.newClasses.joinToString("、") { it.name })
                }
                if (plan.archiveClasses.isNotEmpty()) {
                    Text(
                        "封存上一學年的班級：" + plan.archiveClasses.joinToString("、") { it.name } +
                            "（聊天紀錄只有管理員看得到）",
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (plan.homeroomCount > 0) {
                    val names = plan.rows.mapNotNull { row ->
                        row.homeroomClassId?.let { id ->
                            val className = classNames[id] ?: plan.newClasses.firstOrNull { it.id == id }?.name ?: id
                            "$className：${row.realName.ifBlank { row.account }}"
                        }
                    }
                    Text("指定班導：" + names.joinToString("、"))
                }
                if (plan.problems.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        "有 ${plan.problems.size} 筆有問題，會被略過：",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                    plan.problems.forEach { Text(it, fontSize = 12.sp) }
                }
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, enabled = !nothingToDo) { Text("確定匯入") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

/** Excel 存的 CSV 可能是 UTF-8 或 Big5，先試 UTF-8，不行再用 Big5。 */
private fun decodeText(bytes: ByteArray): String {
    val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    return try {
        decoder.decode(ByteBuffer.wrap(bytes)).toString().removePrefix("﻿")
    } catch (e: CharacterCodingException) {
        String(bytes, Charset.forName("Big5"))
    }
}

/**
 * 新增或編輯帳號。initial 為 null 是新增。
 * 學生：一個班級（必選）＋任意社團；老師：任意班級＋任意社團（至少一個）。
 */
@Composable
private fun AccountDialog(
    initial: AppUser?,
    classes: List<SchoolClass>,
    clubs: List<Club>,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (Role, String, String, String, List<String>, List<String>, Int, Boolean) -> Unit
) {
    val key = initial?.uid ?: "new"
    var role by remember(key) { mutableStateOf(initial?.role ?: Role.STUDENT) }
    var account by remember(key) { mutableStateOf(initial?.account.orEmpty()) }
    var name by remember(key) { mutableStateOf(initial?.realName.orEmpty()) }
    var password by remember(key) { mutableStateOf("") }
    var classIds by remember(key) { mutableStateOf(initial?.classIds.orEmpty().toSet()) }
    var clubIds by remember(key) { mutableStateOf(initial?.clubIds.orEmpty().toSet()) }
    var active by remember(key) { mutableStateOf(initial?.active ?: true) }
    var seatText by remember(key) { mutableStateOf(initial?.seatNo?.takeIf { it > 0 }?.toString().orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "新增帳號" else "編輯 ${initial.account}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FormError(error)
                DropdownField(
                    label = "身分",
                    options = listOf(Role.STUDENT, Role.TEACHER),
                    selectedLabel = role.label,
                    optionLabel = { it.label },
                    onSelect = { selected ->
                        // 改成學生時只保留一個班級。
                        if (selected == Role.STUDENT && classIds.size > 1) classIds = setOf(classIds.first())
                        role = selected
                    }
                )
                if (initial == null) {
                    OutlinedTextField(
                        value = account,
                        onValueChange = { account = it },
                        label = { Text("帳號（學號／工號）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (role == Role.TEACHER) "姓名（請填全名，頭像會顯示姓氏）" else "姓名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (initial == null) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("初始密碼（至少 6 碼）") },
                        supportingText = { Text("第一次登入時會要求本人改成新密碼") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (role == Role.STUDENT) {
                    val selectedClass = classes.firstOrNull { it.id in classIds }
                    DropdownField(
                        label = "班級（必選）",
                        options = classes,
                        selectedLabel = selectedClass?.name ?: NONE_LABEL,
                        optionLabel = { it.name },
                        onSelect = { classIds = setOf(it.id) }
                    )
                    OutlinedTextField(
                        value = seatText,
                        onValueChange = { text -> seatText = text.filter { it.isDigit() }.take(2) },
                        label = { Text("座號（可留空）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    MultiSelectField(
                        label = "負責的班級",
                        options = classes.map { it.id to it.name },
                        selected = classIds,
                        onChange = { classIds = it }
                    )
                }
                MultiSelectField(
                    label = "社團",
                    options = clubs.map { it.id to it.name },
                    selected = clubIds,
                    onChange = { clubIds = it }
                )
                if (initial != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("帳號啟用", modifier = Modifier.weight(1f))
                        Switch(checked = active, onCheckedChange = { active = it })
                    }
                    Text(
                        "停用後該帳號無法登入，已登入的人也會立刻被登出。",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    // 依班級清單原本的順序存，畫面上的切換列才會固定。
                    val orderedClasses = classes.map { it.id }.filter { it in classIds }
                    val orderedClubs = clubs.map { it.id }.filter { it in clubIds }
                    onSave(role, account, name, password, orderedClasses, orderedClubs, seatText.toIntOrNull() ?: 0, active)
                },
                enabled = !busy
            ) {
                Text(if (busy) "處理中…" else if (initial == null) "建立" else "儲存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

// ====================== 班級與社團 ======================

@Composable
private fun SchoolTab(vm: AdminViewModel) {
    val classes by vm.classes.collectAsState()
    val clubs by vm.clubs.collectAsState()
    val users by vm.users.collectAsState()
    val busy by vm.busy.collectAsState()
    val formError by vm.formError.collectAsState()

    var showAddClass by remember { mutableStateOf(false) }
    var showAddClub by remember { mutableStateOf(false) }
    var deletingClass by remember { mutableStateOf<SchoolClass?>(null) }
    var deletingClub by remember { mutableStateOf<Club?>(null) }
    var homeroomFor by remember { mutableStateOf<SchoolClass?>(null) }
    var showArchived by rememberSaveable { mutableStateOf(false) }

    val activeClasses = classes.filter { !it.archived }
    val archivedClasses = classes.filter { it.archived }
    val userById = users.associateBy { it.uid }
    val teachers = users.filter { it.role == Role.TEACHER && it.active }
    val homeroomIds = activeClasses.map { it.homeroomTeacherId }.filter { it.isNotBlank() }.toSet()
    val waitingStudents = users.count { it.role == Role.STUDENT && it.active && it.classIds.isEmpty() }
    val classesWithoutHomeroom = activeClasses.filter { it.homeroomTeacherId.isBlank() }
    val freeTeachers = teachers.filter { it.uid !in homeroomIds }

    fun members(id: String) = users.count { id in it.roomIds }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        if (waitingStudents > 0 || classesWithoutHomeroom.isNotEmpty()) {
            item {
                DesignCard(Modifier.fillMaxWidth().padding(16.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("待處理", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        if (waitingStudents > 0) {
                            Text("・沒有班級的學生 $waitingStudents 位：到「帳號」分頁搜尋「待分班」，逐一設定班級。", fontSize = 13.sp)
                        }
                        if (classesWithoutHomeroom.isNotEmpty()) {
                            Text(
                                "・還沒有班導：" + classesWithoutHomeroom.joinToString("、") { it.name } + "。點班級即可指定。",
                                fontSize = 13.sp
                            )
                        }
                        if (freeTeachers.isNotEmpty()) {
                            Text(
                                "・目前沒有帶班的老師：" + freeTeachers.joinToString("、") { it.realName },
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        item {
            SectionHeader(title = "班級（${activeClasses.size}）", actionLabel = "＋ 新增班級", enabled = !busy) {
                vm.clearFormError()
                showAddClass = true
            }
        }
        items(activeClasses, key = { "class-item-${it.id}" }) { item: SchoolClass ->
            val homeroom = userById[item.homeroomTeacherId]
            ListItem(
                headlineContent = { Text(item.name) },
                supportingContent = {
                    Text(
                        "班導：${homeroom?.realName ?: "尚未指定"}・${members(item.id)} 位成員",
                        color = if (homeroom == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingContent = {
                    IconButton(onClick = { deletingClass = item }, enabled = !busy) {
                        Icon(Icons.Default.Delete, "刪除${item.name}")
                    }
                },
                modifier = Modifier.clickable(enabled = !busy) {
                    vm.clearFormError()
                    homeroomFor = item
                }
            )
            HorizontalDivider()
        }
        item {
            SectionHeader(title = "社團（${clubs.size}）", actionLabel = "＋ 新增社團", enabled = !busy) {
                vm.clearFormError()
                showAddClub = true
            }
        }
        items(clubs, key = { "club-item-${it.id}" }) { item: Club ->
            ListItem(
                headlineContent = { Text(item.name) },
                supportingContent = { Text("${members(item.id)} 位成員") },
                trailingContent = {
                    IconButton(onClick = { deletingClub = item }, enabled = !busy) {
                        Icon(Icons.Default.Delete, "刪除${item.name}")
                    }
                }
            )
            HorizontalDivider()
        }
        if (archivedClasses.isNotEmpty()) {
            item {
                TextButton(onClick = { showArchived = !showArchived }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text(if (showArchived) "收起已封存的班級" else "已封存的班級（${archivedClasses.size}）")
                }
            }
            if (showArchived) {
                items(archivedClasses, key = { "archived-${it.id}" }) { item: SchoolClass ->
                    val homeroom = userById[item.homeroomTeacherId]
                    ListItem(
                        headlineContent = { Text("${item.name}（${item.schoolYear} 學年）") },
                        supportingContent = { Text("已封存・班導：${homeroom?.realName ?: "無"}") },
                        trailingContent = {
                            IconButton(onClick = { deletingClass = item }, enabled = !busy) {
                                Icon(Icons.Default.Delete, "刪除${item.name}")
                            }
                        }
                    )
                    HorizontalDivider()
                }
            }
        }
        item {
            Text(
                "點班級可以指定班導。新增班級或社團時會自動建立對應的聊天室，成員請到「帳號」分頁指派或用匯入名單。" +
                    "還有成員的班級或社團不能刪除。匯入新學年名單後，上一學年的班級會封存，聊天紀錄只有管理員看得到。",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
        }
    }

    if (showAddClass) {
        var grade by remember { mutableIntStateOf(1) }
        var number by remember { mutableIntStateOf(1) }
        AlertDialog(
            onDismissRequest = { showAddClass = false },
            title = { Text("新增班級") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FormError(formError)
                    DropdownField(
                        label = "年級",
                        options = (1..6).toList(),
                        selectedLabel = SchoolRepository.GRADE_NAMES[grade - 1],
                        optionLabel = { SchoolRepository.GRADE_NAMES[it - 1] },
                        onSelect = { grade = it }
                    )
                    DropdownField(
                        label = "班別",
                        options = (1..SchoolRepository.CLASS_NAMES.size).toList(),
                        selectedLabel = SchoolRepository.CLASS_NAMES[number - 1],
                        optionLabel = { SchoolRepository.CLASS_NAMES[it - 1] },
                        onSelect = { number = it }
                    )
                }
            },
            confirmButton = {
                Button(onClick = { vm.addClass(grade, number) { showAddClass = false } }, enabled = !busy) {
                    Text("新增")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddClass = false }) { Text("取消") }
            }
        )
    }

    if (showAddClub) {
        var clubName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddClub = false },
            title = { Text("新增社團") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FormError(formError)
                    OutlinedTextField(
                        value = clubName,
                        onValueChange = { clubName = it },
                        label = { Text("社團名稱") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = { vm.addClub(clubName) { showAddClub = false } }, enabled = !busy) {
                    Text("新增")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddClub = false }) { Text("取消") }
            }
        )
    }

    homeroomFor?.let { item ->
        var selected by remember(item.id) { mutableStateOf(userById[item.homeroomTeacherId]) }
        AlertDialog(
            onDismissRequest = { homeroomFor = null },
            title = { Text("${item.name}的班導") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FormError(formError)
                    DropdownField(
                        label = "班導",
                        options = listOf<AppUser?>(null) + teachers,
                        selectedLabel = selected?.realName ?: NONE_LABEL,
                        optionLabel = { teacher ->
                            when {
                                teacher == null -> NONE_LABEL
                                teacher.uid in homeroomIds && teacher.uid != item.homeroomTeacherId -> "${teacher.realName}（已帶其他班）"
                                else -> teacher.realName
                            }
                        },
                        onSelect = { selected = it }
                    )
                    Text(
                        "班導會自動加入這個班的聊天室。也可以在匯入名單的「導師班」欄位一次指定。",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = { vm.setHomeroom(item, selected) { homeroomFor = null } }, enabled = !busy) {
                    Text("儲存")
                }
            },
            dismissButton = { TextButton(onClick = { homeroomFor = null }) { Text("取消") } }
        )
    }

    deletingClass?.let { item ->
        ConfirmDialog(
            title = "刪除${item.name}？",
            body = if (item.archived) {
                "這個封存的班級和它的聊天紀錄都會刪除，無法復原。"
            } else {
                "班級和它的聊天室都會刪除，無法復原。"
            },
            confirmLabel = "刪除",
            danger = true,
            onConfirm = { vm.deleteClass(item) },
            onDismiss = { deletingClass = null }
        )
    }
    deletingClub?.let { item ->
        ConfirmDialog(
            title = "刪除${item.name}？",
            body = "社團和它的聊天室都會刪除，無法復原。",
            confirmLabel = "刪除",
            danger = true,
            onConfirm = { vm.deleteClub(item) },
            onDismiss = { deletingClub = null }
        )
    }
}

@Composable
private fun SectionHeader(title: String, actionLabel: String, enabled: Boolean, onAction: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        TextButton(onClick = onAction, enabled = enabled) { Text(actionLabel) }
    }
}

// ====================== 句庫 ======================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VocabularyTab(vm: AdminViewModel) {
    val band by vm.band.collectAsState()
    val entries by vm.vocabulary.collectAsState()
    val busy by vm.busy.collectAsState()
    val formError by vm.formError.collectAsState()

    var category by rememberSaveable { mutableIntStateOf(1) }
    var editing by remember { mutableStateOf<VocabEntry?>(null) }
    var creating by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }

    val shown = remember(entries, category) { entries.filter { it.category == category } }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GradeBand.entries.forEach { option ->
                FilterChip(
                    selected = band == option,
                    onClick = { vm.selectBand(option) },
                    label = { Text(option.label) }
                )
            }
        }
        LazyRow(
            modifier = Modifier.padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items((1..CATEGORY_COUNT).toList()) { option: Int ->
                FilterChip(
                    selected = category == option,
                    onClick = { category = option },
                    label = { Text(band.categoryName(option)) }
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = { vm.clearFormError(); creating = true }, enabled = !busy, modifier = Modifier.weight(1f)) {
                Text("＋ 新增句子")
            }
            OutlinedButton(onClick = { showImport = true }, enabled = !busy, modifier = Modifier.weight(1f)) {
                Text("匯入預設句庫")
            }
        }

        if (entries.isEmpty()) {
            Text(
                "這個年段還沒有句子。按「匯入預設句庫」可以一次建立三個年段各 50 句。",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
        }

        LazyColumn(modifier = Modifier.weight(1f)) {
            items(shown, key = { it.id }) { item: VocabEntry ->
                val notes = buildList {
                    if (item.suggestions.isNotEmpty()) add("推薦回應：" + item.suggestions.joinToString("、"))
                    if (item.teacherSuggestions.isNotEmpty()) add("老師回應：" + item.teacherSuggestions.joinToString("、"))
                    if (item.caution) add("注意：容易被拿來反諷")
                }
                val supporting: (@Composable () -> Unit)? = if (notes.isNotEmpty()) {
                    { Text(notes.joinToString("\n")) }
                } else {
                    null
                }
                ListItem(
                    headlineContent = { Text(item.text) },
                    supportingContent = supporting,
                    trailingContent = {
                        Switch(
                            checked = item.enabled,
                            onCheckedChange = { vm.setVocabEnabled(item, it) },
                            enabled = !busy
                        )
                    },
                    modifier = Modifier.clickable { vm.clearFormError(); editing = item }
                )
                HorizontalDivider()
            }
        }
    }

    val target = editing
    if (creating || target != null) {
        VocabDialog(
            band = band,
            initial = target,
            defaultCategory = category,
            busy = busy,
            error = formError,
            onDismiss = {
                vm.clearFormError()
                creating = false
                editing = null
            },
            onSave = { text, selectedCategory, suggestionsText ->
                vm.saveVocab(target, text, selectedCategory, suggestionsText) {
                    creating = false
                    editing = null
                }
            },
            onDelete = { entry ->
                vm.deleteVocab(entry) {
                    creating = false
                    editing = null
                }
            }
        )
    }

    if (showImport) {
        AlertDialog(
            onDismissRequest = { showImport = false },
            title = { Text("匯入預設句庫") },
            text = {
                Text(
                    "「只補上缺少的」會加入句庫裡還沒有的預設句子，你改過的句子不會變。\n\n" +
                        "「全部還原」會把三個年段的預設句子改回原本的內容，你對這些句子的修改會被蓋掉；你自己新增的句子不受影響。"
                )
            },
            confirmButton = {
                Button(onClick = {
                    showImport = false
                    vm.importDefaults(overwrite = false)
                }) { Text("只補上缺少的") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { showImport = false }) { Text("取消") }
                    TextButton(onClick = {
                        showImport = false
                        vm.importDefaults(overwrite = true)
                    }) { Text("全部還原", color = MaterialTheme.colorScheme.error) }
                }
            }
        )
    }
}

@Composable
private fun VocabDialog(
    band: GradeBand,
    initial: VocabEntry?,
    defaultCategory: Int,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (String, Int, String) -> Unit,
    onDelete: (VocabEntry) -> Unit
) {
    var text by remember(initial?.id) { mutableStateOf(initial?.text.orEmpty()) }
    var category by remember(initial?.id) { mutableIntStateOf(initial?.category ?: defaultCategory) }
    var suggestionsText by remember(initial?.id) {
        mutableStateOf(initial?.suggestions?.joinToString("\n").orEmpty())
    }
    var confirmDelete by remember(initial?.id) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "新增句子（${band.label}）" else "編輯句子") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FormError(error)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("句子") },
                    modifier = Modifier.fillMaxWidth()
                )
                DropdownField(
                    label = "分類",
                    options = (1..CATEGORY_COUNT).toList(),
                    selectedLabel = band.categoryName(category),
                    optionLabel = { band.categoryName(it) },
                    onSelect = { category = it }
                )
                OutlinedTextField(
                    value = suggestionsText,
                    onValueChange = { suggestionsText = it },
                    label = { Text("推薦回應（每行一句，可留空）") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                if (initial != null) {
                    TextButton(onClick = { confirmDelete = true }, enabled = !busy) {
                        Text("刪除這句", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(text, category, suggestionsText) }, enabled = !busy) {
                Text("儲存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )

    if (confirmDelete && initial != null) {
        ConfirmDialog(
            title = "刪除這句？",
            body = "「${initial.text}」會從句庫移除，學生就看不到了。只想暫時不用的話，關掉清單右邊的開關就好。",
            confirmLabel = "刪除",
            danger = true,
            onConfirm = { onDelete(initial) },
            onDismiss = { confirmDelete = false }
        )
    }
}

// ====================== 系統 ======================

@Composable
private fun SystemTab(vm: AdminViewModel) {
    val busy by vm.busy.collectAsState()
    val log by vm.taskLog.collectAsState()
    var confirmDeactivate by remember { mutableStateOf(false) }
    var confirmSeed by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        DesignCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("新學年", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    "每年開學前，到「帳號」分頁按「匯入名單」，勾選「這是新學年的全校名單」，匯入整理好的全校名單即可。" +
                        "升級、重新編班、換班導、新生入學、畢業都由名單決定：名單裡的班級會建立成新學年的新班級，" +
                        "上一學年的班級封存，名單上沒有的人停用。",
                    fontSize = 14.sp
                )
            }
        }

        DesignCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("示範帳號", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    "示範帳號（T101、10101 等）的密碼是公開的。正式給學校使用前，請先把它們全部停用。",
                    fontSize = 14.sp
                )
                OutlinedButton(onClick = { confirmDeactivate = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text("停用所有示範帳號")
                }
                // 建立示範資料只在測試版（Debug）出現，正式版看不到。
                if (BuildConfig.DEBUG) {
                    HorizontalDivider()
                    Text("測試版專用", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "一次建立一年一班、三年一班、五年一班，5 個社團，預設句庫（只補缺少的），" +
                            "以及 3 位老師和 12 位學生，密碼都是 ${DemoDataSeeder.DEMO_PASSWORD}。",
                        fontSize = 14.sp
                    )
                    Button(onClick = { confirmSeed = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text(if (busy) "處理中…" else "建立示範資料")
                    }
                }
            }
        }

        log.forEach { line ->
            Text(line, fontSize = 13.sp)
        }
    }

    if (confirmDeactivate) {
        ConfirmDialog(
            title = "停用所有示範帳號？",
            body = "示範帳號將無法登入。之後需要時，可以在「帳號」分頁逐一重新啟用。",
            confirmLabel = "停用",
            danger = false,
            onConfirm = { vm.deactivateDemoAccounts() },
            onDismiss = { confirmDeactivate = false }
        )
    }
    if (confirmSeed) {
        ConfirmDialog(
            title = "建立示範資料？",
            body = "會建立 15 個密碼公開的示範帳號，只適合展示或測試使用。",
            confirmLabel = "建立",
            danger = false,
            onConfirm = { vm.seedDemo() },
            onDismiss = { confirmSeed = false }
        )
    }
}

// ====================== 共用元件 ======================

/** 對話框裡的錯誤訊息（對話框會蓋住畫面下方的提示列，所以錯誤要顯示在這裡）。 */
@Composable
private fun FormError(text: String?) {
    if (text.isNullOrBlank()) return
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text,
            color = MaterialTheme.colorScheme.onErrorContainer,
            fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

/** 確認視窗；danger 為 true 時確認按鈕用紅色。按下確認後會自動關閉。 */
@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    danger: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onConfirm()
                },
                colors = if (danger) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                } else {
                    ButtonDefaults.buttonColors()
                }
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

/** 顯示長時間工作的進度紀錄；工作還在進行時不能關閉。 */
@Composable
private fun TaskLogDialog(vm: AdminViewModel, title: String, onClose: () -> Unit) {
    val busy by vm.busy.collectAsState()
    val log by vm.taskLog.collectAsState()
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(if (busy) "$title（處理中…）" else title) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                if (log.isEmpty()) Text("準備中…")
                log.forEach { Text(it, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.clearTaskLog()
                onClose()
            }, enabled = !busy) { Text("關閉") }
        }
    )
}

/** 可以複選的欄位：點一下打開清單勾選。options 是（代碼, 名稱）。 */
@Composable
private fun MultiSelectField(
    label: String,
    options: List<Pair<String, String>>,
    selected: Set<String>,
    onChange: (Set<String>) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val summary = options.filter { it.first in selected }.joinToString("、") { it.second }.ifBlank { NONE_LABEL }

    OutlinedButton(
        onClick = { open = true },
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(summary, color = MaterialTheme.colorScheme.onSurface)
        }
    }

    if (open) {
        var draft by remember { mutableStateOf(selected) }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(label) },
            text = {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    if (options.isEmpty()) Text("目前沒有可以選的項目，請先到「班級社團」分頁新增。")
                    options.forEach { (id, name) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { draft = if (id in draft) draft - id else draft + id }
                        ) {
                            Checkbox(checked = id in draft, onCheckedChange = { checked ->
                                draft = if (checked) draft + id else draft - id
                            })
                            Text(name)
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onChange(draft)
                    open = false
                }) { Text("確定") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("取消") } }
        )
    }
}

/** 下拉選單欄位。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> DropdownField(
    label: String,
    options: List<T>,
    selectedLabel: String,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    }
                )
            }
        }
    }
}
