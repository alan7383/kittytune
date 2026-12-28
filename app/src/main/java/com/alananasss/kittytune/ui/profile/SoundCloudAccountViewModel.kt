package com.alananasss.kittytune.ui.profile

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alananasss.kittytune.data.SessionManager
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.getMePreferMobile
import com.alananasss.kittytune.domain.User
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SoundCloudAccountViewModel(application: Application) : AndroidViewModel(application) {
    private val api = RetrofitClient.create(application)
    val tokenManager = TokenManager(application)

    var user by mutableStateOf<User?>(null)
        private set

    var configuration by mutableStateOf<com.alananasss.kittytune.domain.SoundCloudConfigurationResponse?>(null)
        private set

    var emails by mutableStateOf<List<com.alananasss.kittytune.domain.MeEmail>>(emptyList())
        private set

    var isLoading by mutableStateOf(false)
        private set

    var isRefreshing by mutableStateOf(false)
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    var isGuest by mutableStateOf(tokenManager.isGuestMode() || !tokenManager.hasAccessToken())
        private set

    private val settingsSource = com.alananasss.kittytune.data.account.AccountSettingsSource(api)

    /** The switches SoundCloud keeps on the account. */
    internal val settings = com.alananasss.kittytune.ui.account.AccountSettingsState(
        viewModelScope,
        read = { user?.id?.takeIf { it > 0L }?.let { settingsSource.read(it) }.orEmpty() },
        write = settingsSource::write,
        refused = { android.widget.Toast.makeText(application, com.alananasss.kittytune.R.string.scacc_save_failed, android.widget.Toast.LENGTH_SHORT).show() },
    )

    var deleting by mutableStateOf(false)
        private set

    /** Signs out only once the account is known to be gone, even if the page was left meanwhile. */
    fun deleteAccount(onDone: (com.alananasss.kittytune.data.account.AccountDeletion) -> Unit) {
        val id = user?.id ?: return
        if (deleting) return
        deleting = true
        viewModelScope.launch {
            withContext(kotlinx.coroutines.NonCancellable) {
                val result = settingsSource.deleteAccount(id)
                deleting = false
                if (result == com.alananasss.kittytune.data.account.AccountDeletion.DELETED) {
                    com.alananasss.kittytune.ui.account.AccountFarewell.shown = true
                    logout { onDone(result) }
                } else onDone(result)
            }
        }
    }

    init {
        loadAccount()
    }

    fun loadAccount(forceRefresh: Boolean = false) {
        val app = getApplication<Application>()
        isGuest = tokenManager.isGuestMode() || !tokenManager.hasAccessToken()
        if (isGuest) {
            user = null
            configuration = null
            emails = emptyList()
            isLoading = false
            com.alananasss.kittytune.data.together.Together.soundCloudAvatarUrl = null
            return
        }

        viewModelScope.launch {
            if (forceRefresh) {
                isRefreshing = true
            } else {
                isLoading = true
            }
            errorMessage = null

            try {
                if (forceRefresh) {
                    SessionManager.harvestStoredSession(app)
                }
                withContext(Dispatchers.IO) {
                    val legacyMe = runCatching { api.getMe() }.getOrNull()
                    val me = api.getMePreferMobile(fallback = legacyMe, preserveEditableFieldsFromFallback = false)
                    user = me
                    val pPrefs = com.alananasss.kittytune.data.local.PlayerPreferences(app)
                    pPrefs.rememberSoundCloudTier(me)
                    pPrefs.setCachedAvatarUrl(me.avatarUrl)
                    com.alananasss.kittytune.data.together.Together.soundCloudAvatarUrl = me.avatarUrl
                    try {
                        val config = api.getAndroidConfiguration()
                        configuration = config
                    } catch (configEx: Exception) {
                        configEx.printStackTrace()
                    }
                    try {
                        val emailList = api.getMeEmails()
                        emails = emailList
                    } catch (emailEx: Exception) {
                        emailEx.printStackTrace()
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                errorMessage = e.localizedMessage ?: "Unknown error"
            } finally {
                isLoading = false
                isRefreshing = false
            }
        }
    }

    fun resendConfirmationEmail(onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    api.resendEmailConfirmation()
                }
                if (response.isSuccessful) {
                    onResult(true, null)
                } else {
                    onResult(false, response.errorBody()?.string() ?: "Failed to resend confirmation")
                }
            } catch (e: Exception) {
                e.printStackTrace()
                onResult(false, e.localizedMessage ?: "Unknown error")
            }
        }
    }

    fun logout(onLoggedOut: () -> Unit) {
        tokenManager.logout()
        isGuest = true
        user = null
        onLoggedOut()
    }
}
