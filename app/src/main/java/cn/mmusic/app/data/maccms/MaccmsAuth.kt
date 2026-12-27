package cn.mmusic.app.data.maccms

import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MaccmsAuthState(
    val loading: Boolean = true,
    val user: MaccmsUser? = null,
    val error: String? = null,
)

/** mMusic 自有账号（Maccms user_id），与网易 CookieStore 完全独立。 */
object MaccmsAuth {
    private var api: MaccmsAuthApi? = null
    private val _state = MutableStateFlow(MaccmsAuthState())
    val state: StateFlow<MaccmsAuthState> = _state.asStateFlow()

    // R-281：贯穿全局的两个状态 + 用户对象（供其它模块直接查询）
    val isLoggedIn: Boolean get() = _state.value.user != null
    val groupId: Int get() = _state.value.user?.group_id ?: 0
    val groupName: String get() = _state.value.user?.group_name.orEmpty()
    val user: MaccmsUser? get() = _state.value.user

    /** 解灰/拿全曲特权：必须已登录且用户组 > 2 */
    val canUnlockFullSong: Boolean get() = isLoggedIn && groupId > 2

    private var monitorJob: Job? = null

    /** 每 60 秒校验一次单会话；被踢后清状态并全局提示 */
    fun startSessionMonitor(context: Context) {
        init(context)
        if (monitorJob?.isActive == true) return
        monitorJob = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            while (isActive) {
                delay(60_000)
                if (!isLoggedIn) continue
                val a = api ?: continue
                val r = runCatching { a.appinfo() }.getOrNull() ?: continue // 网络失败不算被踢
                if (r.code == 1 && r.data != null) {
                    _state.value = MaccmsAuthState(loading = false, user = r.data)
                } else if (r.code == 1001 || r.code == 1003) {
                    a.clearSession()
                    _state.value = MaccmsAuthState(loading = false, error = "账号已在其他设备登录")
                    Handler(Looper.getMainLooper()).post {
                        android.widget.Toast.makeText(
                            context.applicationContext,
                            "账号已在其他设备登录，请重新登录",
                            android.widget.Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            }
        }
    }

    fun init(context: Context) {
        if (api == null) api = MaccmsAuthApi(context.applicationContext)
    }

    private fun requireApi(): MaccmsAuthApi = api ?: error("MaccmsAuth 未初始化")

    /** R-570：Z家媒体 API 也复用同一 mMusic cookie jar（默认 host mv.6deng.cn 同时覆盖 7443/9443）。 */
    fun cookieJar(): MaccmsCookieJar = requireApi().cookieJar

    suspend fun refresh() {
        val a = requireApi()
        if (!a.hasSession()) {
            _state.value = MaccmsAuthState(loading = false)
            return
        }
        _state.value = _state.value.copy(loading = true)
        runCatching { a.appinfo() }
            .onSuccess { r ->
                if (r.code == 1 && r.data != null) {
                    _state.value = MaccmsAuthState(loading = false, user = r.data)
                } else {
                    a.clearSession()
                    _state.value = MaccmsAuthState(loading = false, error = r.msg.ifBlank { "登录已失效" })
                }
            }
            .onFailure {
                _state.value = MaccmsAuthState(loading = false, error = it.message ?: "网络错误")
            }
    }

    /** 手动登录；返回 null 表示成功，否则错误文案 */
    suspend fun login(phone: String, password: String): String? {
        val a = requireApi()
        return runCatching {
            val r = a.login(phone, password)
            if (r.code == 1) {
                refresh()
                if (_state.value.user == null) _state.value.error ?: "登录态校验失败" else null
            } else {
                r.msg.ifBlank { "登录失败（code=${r.code}）" }
            }
        }.getOrElse { it.message ?: "网络错误" }
    }

    /**
     * 一键登录：手机号 + 1111；用户不存在时自动注册（Maccms 注册后自动登录）。
     * 返回 (错误文案, 是否新注册)。
     */
    suspend fun oneClick(phone: String): Pair<String?, Boolean> {
        val a = requireApi()
        return runCatching {
            val login = a.login(phone, MaccmsAuthApi.DEFAULT_PASSWORD)
            when {
                login.code == 1 -> {
                    refresh()
                    null to false
                }
                login.code == 1011 -> {
                    val reg = a.register(phone)
                    if (reg.code != 1) return@runCatching (reg.msg.ifBlank { "注册失败" }) to false
                    refresh()
                    null to true
                }
                login.code == 1002 -> ("密码已修改过，请手动输入密码登录") to false
                else -> (login.msg.ifBlank { "登录失败（code=${login.code}）" }) to false
            }
        }.getOrElse { (it.message ?: "网络错误") to false }
    }

    suspend fun changePassword(old: String, new: String, confirm: String): String? {
        val a = requireApi()
        return runCatching {
            val r = a.changePassword(old, new, confirm)
            if (r.code == 1) {
                refresh()
                null
            } else r.msg.ifBlank { "修改失败（code=${r.code}）" }
        }.getOrElse { it.message ?: "网络错误" }
    }

    suspend fun bindNetease(uid: Long): String? {
        val a = requireApi()
        return runCatching {
            val r = a.bindNetease(uid)
            if (r.code == 1) { refresh(); null } else r.msg.ifBlank { "绑定失败（code=${r.code}）" }
        }.getOrElse { it.message ?: "网络错误" }
    }

    suspend fun unbindNetease(): String? {
        val a = requireApi()
        return runCatching {
            val r = a.unbindNetease()
            if (r.code == 1) { refresh(); null } else r.msg.ifBlank { "解绑失败（code=${r.code}）" }
        }.getOrElse { it.message ?: "网络错误" }
    }

    suspend fun logout() {
        runCatching { requireApi().logout() }
        _state.value = MaccmsAuthState(loading = false)
    }
}
