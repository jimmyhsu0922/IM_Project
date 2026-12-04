package com.example.improject.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import com.example.improject.domain.RoomOption
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.improject.R
import com.example.improject.domain.Role as UserRole

@Composable
fun BrandIcon(modifier: Modifier = Modifier) {
    Surface(modifier.size(48.dp), shape = RoundedCornerShape(15.dp), color = MaterialTheme.colorScheme.primary) {
        Icon(painterResource(R.drawable.ic_chat_brand), null, Modifier.padding(11.dp), tint = MaterialTheme.colorScheme.onPrimary)
    }
}

/**
 * 每個畫面頂端的標題列。
 * onLogout 不是 null 時，右邊會有「帳號」按鈕：點開可以修改密碼或登出，登出前會再確認一次。
 * actions 放額外的按鈕，例如老師的「互動統計」。
 */
@Composable
fun AppHeader(
    title: String,
    subtitle: String,
    onLogout: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    onChangePassword: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    var menuOpen by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }

    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (onBack == null) BrandIcon() else {
            FilledIconButton(onClick = onBack, shape = RoundedCornerShape(15.dp), modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.ArrowBack, "返回")
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        actions()
        if (onLogout != null) {
            Box {
                OutlinedIconButton(onClick = { menuOpen = true }, shape = RoundedCornerShape(14.dp), modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Person, "帳號", tint = MaterialTheme.colorScheme.primary)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (onChangePassword != null) {
                        DropdownMenuItem(
                            text = { Text("修改密碼") },
                            leadingIcon = { Icon(Icons.Default.Lock, null) },
                            onClick = {
                                menuOpen = false
                                onChangePassword()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("登出") },
                        leadingIcon = { Icon(Icons.Default.ExitToApp, null) },
                        onClick = {
                            menuOpen = false
                            confirmLogout = true
                        }
                    )
                }
            }
        }
    }

    if (confirmLogout && onLogout != null) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("要登出嗎？") },
            text = { Text("登出後要重新輸入帳號和密碼才能使用。") },
            confirmButton = {
                Button(onClick = {
                    confirmLogout = false
                    onLogout()
                }) { Text("登出") }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) { Text("取消") }
            }
        )
    }
}

/**
 * 聊天室切換列。只有一個聊天室時不顯示；三個以內用並排按鈕，更多時改成可以左右滑動。
 * 有未讀訊息的聊天室，名稱後面會加上數字。
 */
@Composable
fun RoomSwitcher(
    options: List<RoomOption>,
    selectedId: String,
    unread: Map<String, Int>,
    onSelect: (String) -> Unit
) {
    if (options.size <= 1) return
    fun label(option: RoomOption): String {
        val count = unread[option.id] ?: 0
        val shown = if (count > 49) "49+" else count.toString()
        return if (count > 0) "${option.name}（$shown）" else option.name
    }
    val selectedIndex = options.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    if (options.size <= 3) {
        AppSegments(options.map { label(it) }, selectedIndex) { onSelect(options[it].id) }
        return
    }
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(options, key = { it.id }) { option ->
            val selected = option.id == selectedId
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .selectable(selected, role = Role.Tab, onClick = { onSelect(option.id) })
            ) {
                Text(
                    label(option),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 14.dp)
                )
            }
        }
    }
}

@Composable
fun AppSegments(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(Modifier.padding(4.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            labels.forEachIndexed { index, label ->
                Surface(
                    modifier = Modifier.weight(if (label == "班級社團") 1.35f else 1f)
                        .clip(RoundedCornerShape(14.dp))
                        .selectable(selected == index, role = Role.Tab, onClick = { onSelect(index) }),
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            color = if (selected == index) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/**
 * 頭像圓圈，依角色區分文字與顏色：
 * 學生顯示名字最後一個字（淺藍底）；老師顯示姓氏（奶油黃底，與老師的訊息泡泡同色）；
 * 管理員固定顯示「管」（深綠底）。
 */
@Composable
fun InitialAvatar(name: String, role: UserRole = UserRole.STUDENT) {
    val clean = name.trim()
    val (label, container, content) = when (role) {
        UserRole.TEACHER -> Triple(
            clean.take(1),
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        UserRole.ADMIN -> Triple(
            "管",
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.onPrimary
        )
        UserRole.STUDENT -> Triple(
            clean.takeLast(1),
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer
        )
    }
    Surface(shape = CircleShape, color = container, modifier = Modifier.size(36.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, fontWeight = FontWeight.Bold, color = content)
        }
    }
}

@Composable
fun DesignCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(modifier, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), content = content)
}
