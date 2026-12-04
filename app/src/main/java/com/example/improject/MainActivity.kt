package com.example.improject

import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.improject.domain.Role
import com.example.improject.ui.SessionState
import com.example.improject.ui.SessionViewModel
import com.example.improject.ui.admin.AdminScreen
import com.example.improject.ui.auth.ChangePasswordDialog
import com.example.improject.ui.auth.ForceChangePasswordScreen
import com.example.improject.ui.auth.LoginScreen
import com.example.improject.ui.student.StudentChatScreen
import com.example.improject.ui.teacher.TeacherChatScreen
import com.example.improject.ui.theme.IMProjectTheme

/** 舊款三鍵導覽列的半透明白底。 */
private val LIGHT_NAV_SCRIM = AndroidColor.argb(0xE6, 0xFF, 0xFF, 0xFF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 固定淺色：狀態列與導覽列一律用深色圖示，手機開深色模式也看得到。
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(LIGHT_NAV_SCRIM, LIGHT_NAV_SCRIM)
        )
        setContent {
            IMProjectTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppRoot()
                }
            }
        }
    }
}

/**
 * 一次登入期間專用的 ViewModel 容器。
 * 登出時整個清掉，聊天室與後台的資料監聽會跟著停止，
 * 下一位登入的人（即使是同一個帳號）拿到的是全新的狀態。
 */
private class LoginSessionStoreOwner : ViewModelStoreOwner {
    override val viewModelStore: ViewModelStore = ViewModelStore()
}

/** 依登入狀態與角色決定顯示哪個畫面。 */
@Composable
fun AppRoot(sessionViewModel: SessionViewModel = viewModel()) {
    val state by sessionViewModel.state.collectAsState()
    val error by sessionViewModel.error.collectAsState()
    val busy by sessionViewModel.busy.collectAsState()
    val failureCount by sessionViewModel.failureCount.collectAsState()
    val passwordDialogOpen by sessionViewModel.passwordDialogOpen.collectAsState()
    val passwordBusy by sessionViewModel.passwordBusy.collectAsState()
    val passwordError by sessionViewModel.passwordError.collectAsState()
    val notice by sessionViewModel.notice.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(notice) {
        val text = notice
        if (text != null) {
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
            sessionViewModel.clearNotice()
        }
    }

    when (val current = state) {
        SessionState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        SessionState.SignedOut -> {
            LoginScreen(
                busy = busy,
                error = error,
                failureCount = failureCount,
                onLogin = { account, password -> sessionViewModel.login(account, password) }
            )
        }
        is SessionState.SignedIn -> {
            val user = current.user
            val onLogout = { sessionViewModel.logout() }
            val onChangePassword = { sessionViewModel.openPasswordDialog() }
            if (user.mustChangePassword) {
                ForceChangePasswordScreen(
                    name = user.realName,
                    busy = passwordBusy,
                    error = passwordError,
                    onSubmit = { old, new, confirm -> sessionViewModel.changePassword(old, new, confirm) },
                    onLogout = onLogout
                )
            } else {
                key(user.uid) {
                    val storeOwner = remember { LoginSessionStoreOwner() }
                    DisposableEffect(storeOwner) {
                        onDispose { storeOwner.viewModelStore.clear() }
                    }
                    CompositionLocalProvider(LocalViewModelStoreOwner provides storeOwner) {
                        when (user.role) {
                            Role.STUDENT -> StudentChatScreen(user = user, onLogout = onLogout, onChangePassword = onChangePassword)
                            Role.TEACHER -> TeacherChatScreen(user = user, onLogout = onLogout, onChangePassword = onChangePassword)
                            Role.ADMIN -> AdminScreen(user = user, onLogout = onLogout, onChangePassword = onChangePassword)
                        }
                    }
                }
                if (passwordDialogOpen) {
                    ChangePasswordDialog(
                        busy = passwordBusy,
                        error = passwordError,
                        onSubmit = { old, new, confirm -> sessionViewModel.changePassword(old, new, confirm) },
                        onDismiss = { sessionViewModel.closePasswordDialog() }
                    )
                }
            }
        }
    }
}
