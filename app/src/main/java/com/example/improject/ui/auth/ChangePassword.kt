package com.example.improject.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.improject.ui.components.BrandIcon

/** 三個密碼欄位：目前的密碼、新密碼、再輸入一次。 */
@Composable
private fun PasswordFields(
    busy: Boolean,
    current: String,
    onCurrent: (String) -> Unit,
    newPassword: String,
    onNew: (String) -> Unit,
    confirm: String,
    onConfirm: (String) -> Unit,
    error: String?
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(
            Triple("目前的密碼", current, onCurrent),
            Triple("新密碼（至少 6 個字元）", newPassword, onNew),
            Triple("再輸入一次新密碼", confirm, onConfirm)
        ).forEach { (label, value, onChange) ->
            OutlinedTextField(
                value = value,
                onValueChange = onChange,
                label = { Text(label) },
                singleLine = true,
                enabled = !busy,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (error != null) {
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** 從帳號選單打開的「修改密碼」視窗。 */
@Composable
fun ChangePasswordDialog(
    busy: Boolean,
    error: String?,
    onSubmit: (current: String, newPassword: String, confirm: String) -> Unit,
    onDismiss: () -> Unit
) {
    var current by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("修改密碼") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PasswordFields(busy, current, { current = it }, newPassword, { newPassword = it }, confirm, { confirm = it }, error)
            }
        },
        confirmButton = {
            Button(onClick = { onSubmit(current, newPassword, confirm) }, enabled = !busy) {
                Text(if (busy) "更新中…" else "更新密碼")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") }
        }
    )
}

/** 第一次登入、管理員要求改密碼時的全螢幕畫面。改好之前不能使用其他功能。 */
@Composable
fun ForceChangePasswordScreen(
    name: String,
    busy: Boolean,
    error: String?,
    onSubmit: (current: String, newPassword: String, confirm: String) -> Unit,
    onLogout: () -> Unit
) {
    var current by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp)
    ) {
        BrandIcon()
        Spacer(Modifier.height(20.dp))
        Text("請先設定新密碼", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "$name 你好！這是第一次登入，請把學校給的初始密碼換成只有你知道的新密碼。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        PasswordFields(busy, current, { current = it }, newPassword, { newPassword = it }, confirm, { confirm = it }, error)
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = { onSubmit(current, newPassword, confirm) },
            enabled = !busy,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Text(if (busy) "更新中…" else "更新密碼")
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onLogout, enabled = !busy) { Text("先登出") }
    }
}
