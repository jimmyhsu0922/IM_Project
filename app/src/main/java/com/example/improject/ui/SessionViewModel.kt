package com.example.improject.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.improject.data.Accounts
import com.example.improject.data.AuthRepository
import com.example.improject.data.LocalPrefs
import com.example.improject.data.UserRepository
import com.example.improject.data.toFriendlyMessage
import com.example.improject.domain.AppUser
import com.example.improject.domain.Role
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface SessionState {
    data object Loading : SessionState
    data object SignedOut : SessionState
    data class SignedIn(val user: AppUser) : SessionState
}

/**
 * 登入狀態。
 * - 重開 App 時若先前已登入，會直接回到對應的畫面。
 * - 登入後持續監聽自己的使用者資料：被停用就自動登出；改名、換班、換角色會立刻生效。
 * - 同一個帳號只能有一台裝置在線上：每次登入都會在使用者資料寫下這台裝置的登入代碼，
 *   其他裝置發現代碼不是自己的，就自動登出。
 */
class SessionViewModel : ViewModel() {
    private val auth = AuthRepository()
    private val users = UserRepository()

    private val _state = MutableStateFlow<SessionState>(SessionState.Loading)
    val state: StateFlow<SessionState> = _state

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    /** 每次登入失敗加一；登入畫面看到數字變了就清空密碼欄。 */
    private val _failureCount = MutableStateFlow(0)
    val failureCount: StateFlow<Int> = _failureCount

    // ---------- 修改密碼 ----------
    private val _passwordDialogOpen = MutableStateFlow(false)
    val passwordDialogOpen: StateFlow<Boolean> = _passwordDialogOpen

    private val _passwordBusy = MutableStateFlow(false)
    val passwordBusy: StateFlow<Boolean> = _passwordBusy

    private val _passwordError = MutableStateFlow<String?>(null)
    val passwordError: StateFlow<String?> = _passwordError

    /** 給畫面顯示一次的通知，例如「密碼已更新」。 */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice

    private var profileJob: Job? = null

    /** 這台裝置這次登入的代碼。 */
    private var mySessionId: String? = null

    private val stopAuthListener = auth.onSignedOut {
        // 登入憑證被 Firebase 作廢（例如在別台裝置改了密碼）。自己按登出時狀態已經先切換，不會走到這裡。
        if (_state.value is SessionState.SignedIn) logout("登入已失效，請重新登入")
    }

    init {
        restore()
    }

    override fun onCleared() {
        stopAuthListener()
        super.onCleared()
    }

    /** 在使用者資料寫下新的登入代碼，讓同帳號的其他裝置登出。 */
    private suspend fun claimSession(uid: String) {
        val id = UUID.randomUUID().toString()
        users.claimSession(uid, id)
        mySessionId = id
        LocalPrefs.setSessionId(uid, id)
    }

    private fun fail(message: String) {
        _error.value = message
        _failureCount.value = _failureCount.value + 1
    }

    private fun restore() {
        val uid = auth.currentUid
        if (uid == null) {
            _state.value = SessionState.SignedOut
            return
        }
        viewModelScope.launch {
            try {
                val user = users.getUser(uid)
                if (user != null && user.active) {
                    val saved = LocalPrefs.sessionId(uid)
                    when {
                        // 上次關 App 之後，這個帳號已經在別台裝置登入。
                        saved != null && user.sessionId.isNotBlank() && user.sessionId != saved -> {
                            LocalPrefs.setSessionId(uid, null)
                            auth.signOut()
                            _error.value = SIGNED_IN_ELSEWHERE
                            _state.value = SessionState.SignedOut
                            return@launch
                        }
                        saved != null -> mySessionId = saved
                        // 舊版 App 升級上來還沒有登入代碼：補一組。
                        else -> claimSession(uid)
                    }
                    signedIn(user.copy(sessionId = mySessionId.orEmpty()))
                } else {
                    auth.signOut()
                    _state.value = SessionState.SignedOut
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = e.toFriendlyMessage()
                _state.value = SessionState.SignedOut
            }
        }
    }

    private fun signedIn(user: AppUser) {
        _state.value = SessionState.SignedIn(user)
        watchProfile(user.uid)
    }

    /** 監聽自己的使用者資料，讓管理員的修改立刻生效。 */
    private fun watchProfile(uid: String) {
        profileJob?.cancel()
        profileJob = viewModelScope.launch {
            try {
                users.observeUser(uid).collect { latest ->
                    if (_state.value !is SessionState.SignedIn) return@collect
                    when {
                        latest == null -> logout("此帳號已被移除，請聯絡管理員")
                        !latest.active -> logout("此帳號已停用，請聯絡管理員")
                        latest.sessionId.isNotBlank() && latest.sessionId != mySessionId -> logout(SIGNED_IN_ELSEWHERE)
                        else -> _state.value = SessionState.SignedIn(latest)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 監聽中斷（例如網路問題）時不打擾使用者，下次登入會重新開始監聽。
            }
        }
    }

    fun login(account: String, password: String) {
        if (account.isBlank() || password.isBlank()) {
            fail("請輸入帳號和密碼")
            return
        }
        if (!Accounts.isValid(account)) {
            fail("帳號只能使用英文、數字")
            return
        }
        _busy.value = true
        _error.value = null
        viewModelScope.launch {
            try {
                val uid = auth.signIn(account, password)
                var user = users.getUser(uid)
                if (user == null && Accounts.isAdmin(account)) {
                    // 第一次用管理員帳號登入：自動建立管理員資料（安全規則只允許這個帳號這麼做）。
                    user = AppUser(
                        uid = uid,
                        account = Accounts.ADMIN_ACCOUNT,
                        realName = "系統管理員",
                        role = Role.ADMIN
                    )
                    users.save(user)
                }
                when {
                    user == null -> {
                        auth.signOut()
                        fail("此帳號尚未開通，請聯絡管理員")
                    }
                    !user.active -> {
                        auth.signOut()
                        fail("此帳號已停用，請聯絡管理員")
                    }
                    else -> {
                        claimSession(uid)
                        signedIn(user.copy(sessionId = mySessionId.orEmpty()))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mySessionId = null
                auth.signOut()
                fail(e.toFriendlyMessage())
            } finally {
                _busy.value = false
            }
        }
    }

    /** reason 不是 null 時（例如帳號被停用），登入畫面會顯示原因。 */
    fun logout(reason: String? = null) {
        profileJob?.cancel()
        profileJob = null
        auth.currentUid?.let { LocalPrefs.setSessionId(it, null) }
        mySessionId = null
        _passwordDialogOpen.value = false
        _passwordError.value = null
        // 先切換畫面狀態，再登出。畫面離開時會一併停止該帳號的所有資料監聽。
        _state.value = SessionState.SignedOut
        _error.value = reason
        auth.signOut()
    }

    fun openPasswordDialog() {
        _passwordError.value = null
        _passwordDialogOpen.value = true
    }

    fun closePasswordDialog() {
        _passwordDialogOpen.value = false
        _passwordError.value = null
    }

    fun clearNotice() {
        _notice.value = null
    }

    fun changePassword(current: String, newPassword: String, confirm: String) {
        val user = (_state.value as? SessionState.SignedIn)?.user ?: return
        val problem = when {
            current.isBlank() || newPassword.isBlank() || confirm.isBlank() -> "三個欄位都要填寫"
            newPassword.length < 6 -> "新密碼至少需要 6 個字元"
            newPassword != confirm -> "兩次輸入的新密碼不一樣"
            newPassword == current -> "新密碼不能和目前的密碼相同"
            else -> null
        }
        if (problem != null) {
            _passwordError.value = problem
            return
        }
        _passwordBusy.value = true
        _passwordError.value = null
        viewModelScope.launch {
            try {
                auth.changePassword(current, newPassword)
                if (user.mustChangePassword) users.clearMustChangePassword(user.uid)
                _passwordDialogOpen.value = false
                _notice.value = "密碼已更新"
            } catch (e: CancellationException) {
                throw e
            } catch (e: FirebaseAuthWeakPasswordException) {
                _passwordError.value = "新密碼太簡單，請換一組"
            } catch (e: FirebaseAuthInvalidCredentialsException) {
                _passwordError.value = "目前的密碼不正確"
            } catch (e: Exception) {
                _passwordError.value = e.toFriendlyMessage()
            } finally {
                _passwordBusy.value = false
            }
        }
    }

    private companion object {
        const val SIGNED_IN_ELSEWHERE = "此帳號已在其他裝置登入，這台已自動登出"
    }
}
