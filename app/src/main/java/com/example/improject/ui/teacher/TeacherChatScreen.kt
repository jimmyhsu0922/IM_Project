package com.example.improject.ui.teacher

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.improject.data.LocalPrefs
import com.example.improject.domain.AppUser
import com.example.improject.domain.ChatMessage
import com.example.improject.domain.Role
import com.example.improject.ui.chat.ChatViewModel
import com.example.improject.ui.components.AnnouncementBar
import com.example.improject.ui.components.AppHeader
import com.example.improject.ui.components.MessageList
import com.example.improject.ui.components.RoomSwitcher

/** 訊息內容的字數上限，和安全規則一致。 */
const val MESSAGE_MAX_LENGTH = 500

/** 老師聊天室：自由輸入廣播、設定公告、編輯與隱藏訊息、查看互動統計。 */
@Composable
fun TeacherChatScreen(
    user: AppUser,
    onLogout: () -> Unit,
    onChangePassword: () -> Unit,
    chatViewModel: ChatViewModel = viewModel(key = "chat-${user.uid}")
) {
    LaunchedEffect(user) { chatViewModel.setMember(user) }
    LaunchedEffect(Unit) { chatViewModel.loadAllVocabulary() }

    val options by chatViewModel.roomOptions.collectAsState()
    val unread by chatViewModel.unread.collectAsState()
    var selectedRoom by rememberSaveable { mutableStateOf("") }
    val roomId = if (selectedRoom in user.roomIds) selectedRoom else user.roomIds.firstOrNull().orEmpty()

    LaunchedEffect(roomId) { chatViewModel.openRoom(roomId) }

    val room by chatViewModel.room.collectAsState()
    val loadedMessages by chatViewModel.messages.collectAsState()
    val messagesRoomId by chatViewModel.messagesRoomId.collectAsState()
    // 只顯示目前這間聊天室的訊息（切換的瞬間不會閃出上一間的內容）。
    val messages = if (messagesRoomId == roomId) loadedMessages else emptyList()
    val error by chatViewModel.error.collectAsState()
    val vocabulary by chatViewModel.vocabulary.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    // 已經回應過的學生訊息：回應後收起推薦。
    var answeredMessageId by remember { mutableStateOf("") }
    var showStats by rememberSaveable { mutableStateOf(false) }
    var showHint by remember { mutableStateOf(!LocalPrefs.isTeacherHintSeen(user.uid)) }
    var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var editText by remember { mutableStateOf("") }

    LaunchedEffect(error) {
        val text = error
        if (text != null) {
            chatViewModel.clearError()
            snackbar.showSnackbar(text)
        }
    }

    if (showStats) {
        TeacherStatsScreen(
            roomName = room?.name ?: "聊天室",
            chatViewModel = chatViewModel,
            onBack = { showStats = false }
        )
        return
    }

    Scaffold(
        topBar = {
            AppHeader(
                title = room?.name ?: "聊天室",
                subtitle = user.realName + " 老師",
                onLogout = onLogout,
                onChangePassword = onChangePassword,
                actions = {
                    if (roomId.isNotBlank()) {
                        OutlinedIconButton(
                            onClick = { showStats = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.List, "互動統計", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        // 系統列與鍵盤的空間由下面的 Column 自己處理，Scaffold 不再另外加。
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                // 底部只留「導覽列」和「鍵盤」兩者中較高的那個，鍵盤收起時也不會多出空白。
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
        ) {
            RoomSwitcher(options, roomId, unread) { selectedRoom = it }

            if (roomId.isBlank()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("還沒有指派班級或社團，請聯絡管理員。")
                }
                return@Column
            }

            AnnouncementBar(
                announcement = room?.announcement,
                onClear = { chatViewModel.clearAnnouncement() }
            )

            key(roomId) {
                MessageList(
                    messages = messages,
                    myUid = user.uid,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    viewerIsTeacher = true,
                    onPin = { chatViewModel.setAnnouncement(it) },
                    onEdit = {
                        editingMessage = it
                        editText = it.text
                    },
                    onHide = { message, hidden -> chatViewModel.setHidden(message, hidden) },
                    onReadUpTo = { chatViewModel.markRead(roomId, it) }
                )
            }

            // 學生最新一句若設定了「老師回應」，在輸入框上方提供一鍵回覆。
            val lastMessage = messages.lastOrNull()
            val teacherReplies: List<String> =
                if (lastMessage != null &&
                    lastMessage.senderRole == Role.STUDENT &&
                    !lastMessage.hidden &&
                    lastMessage.id != answeredMessageId
                ) {
                    vocabulary.firstOrNull { it.id == lastMessage.vocabId && it.text == lastMessage.text }
                        ?.teacherSuggestions ?: emptyList()
                } else {
                    emptyList()
                }
            if (teacherReplies.isNotEmpty() && lastMessage != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 4.dp)
                ) {
                    Text(
                        "可以這樣回",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(teacherReplies) { reply ->
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        chatViewModel.send(user, reply)
                                        answeredMessageId = lastMessage.id
                                    }
                            ) {
                                Text(
                                    reply,
                                    fontSize = 15.sp,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.heightIn(min = 40.dp).padding(horizontal = 14.dp, vertical = 9.dp)
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest
            ) {
                Column(Modifier.padding(12.dp)) {
                    if (showHint) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "長按訊息可以編輯、設為公告或隱藏",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = {
                                LocalPrefs.markTeacherHintSeen(user.uid)
                                showHint = false
                            }) { Text("知道了") }
                        }
                    }
                    TeacherKeyboardInput(onMessageSend = { text -> chatViewModel.send(user, text) })
                }
            }
        }
    }

    val target = editingMessage
    if (target != null) {
        val tooLong = editText.length > MESSAGE_MAX_LENGTH
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            title = { Text("編輯訊息") },
            text = {
                OutlinedTextField(
                    value = editText,
                    onValueChange = { editText = it },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 5,
                    isError = tooLong,
                    supportingText = { Text("${editText.length} / $MESSAGE_MAX_LENGTH") }
                )
            },
            confirmButton = {
                Button(
                    enabled = editText.isNotBlank() && !tooLong,
                    onClick = {
                        chatViewModel.editMessage(target, editText)
                        editingMessage = null
                    }
                ) {
                    Text("儲存")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingMessage = null }) {
                    Text("取消")
                }
            }
        )
    }
}

/** 老師的輸入框：顯示字數，超過上限或空白時「廣播」按鈕不能按。 */
@Composable
fun TeacherKeyboardInput(onMessageSend: (String) -> Unit) {
    var inputText by remember { mutableStateOf("") }
    val tooLong = inputText.length > MESSAGE_MAX_LENGTH
    val canSend = inputText.isNotBlank() && !tooLong

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.Top
    ) {
        OutlinedTextField(
            value = inputText,
            onValueChange = { inputText = it },
            placeholder = { Text("寫給全班的話") },
            maxLines = 4,
            isError = tooLong,
            supportingText = {
                Text(
                    if (tooLong) "超過 $MESSAGE_MAX_LENGTH 字，請刪短一點（${inputText.length}）"
                    else "${inputText.length} / $MESSAGE_MAX_LENGTH"
                )
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Button(
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.heightIn(min = 56.dp),
            enabled = canSend,
            onClick = {
                onMessageSend(inputText)
                inputText = ""
            }
        ) {
            Text("廣播")
        }
    }
}
