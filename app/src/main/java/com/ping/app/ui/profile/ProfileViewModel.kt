package com.ping.app.ui.profile

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ping.app.BuildConfig
import com.ping.app.data.ContactRepository
import com.ping.app.data.Identity
import com.ping.app.data.IdentityBook
import com.ping.app.data.IdentityStore
import com.ping.app.data.ProfileRepository
import com.ping.app.model.Contact
import com.ping.app.model.Profile
import com.ping.app.service.NearbyExchangeService
import com.ping.app.service.Pairing
import com.ping.app.support.Info
import com.ping.app.support.render
import com.ping.app.ui.UiState
import com.ping.app.ui.asUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@HiltViewModel
class ProfileViewModel
    @Inject
    constructor(
        private val profileRepository: ProfileRepository,
        private val contactRepository: ContactRepository,
        @ApplicationContext private val context: Context,
        private val identityStore: IdentityStore = IdentityStore(context, profileRepository),
    ) : ViewModel() {

        /** Loading first, then the saved card or Ready(null) for a blank form. */
        val profile: StateFlow<UiState<Profile?>> =
            profileRepository.profile
                .asUiState()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

        /** Every saved card and the active one; null until the store's first read finishes. */
        val identities: StateFlow<IdentityBook?> = identityStore.state

        init {
            viewModelScope.launch { identityStore.load() }
        }

        private val _diagnostics = MutableStateFlow<String?>(null)
        val diagnostics: StateFlow<String?> = _diagnostics

        private var lastExport: File? = null

        fun lastExportFile(): File? = lastExport

        /**
         * Writes a small build-facts file to the cache and returns it, or null when the write fails.
         * The content is also published on [diagnostics] for anyone who wants to show it.
         */
        suspend fun exportDiagnostics(): File? =
            withContext(Dispatchers.IO) {
                try {
                    val info =
                        Info(
                            versionName = BuildConfig.VERSION_NAME,
                            versionCode = BuildConfig.VERSION_CODE,
                            protocolVersion = Pairing.PROTOCOL_VERSION,
                            sdkLevel = Build.VERSION.SDK_INT,
                            deviceModel = Build.MODEL ?: "unknown",
                            buildType = BuildConfig.BUILD_TYPE,
                            contactCount = contactRepository.count(),
                            roomsSaved = "unavailable (not persisted in this build)",
                            rollCallSessions = "unavailable (not persisted in this build)",
                            serviceRunning = isServiceRunning(),
                            lastSwap = "none recorded on this build",
                        )
                    val text = render(info)
                    val file = File(context.cacheDir, "export/diagnostics.txt")
                    file.parentFile?.mkdirs()
                    file.writeText(text)
                    _diagnostics.value = text
                    lastExport = file
                    file
                } catch (e: Exception) {
                    null
                }
            }

        /**
         * From Android 8 this API only reports the calling app's own services, which is exactly what
         * we ask about; when the process is dead the answer is stopped.
         */
        @Suppress("DEPRECATION")
        private fun isServiceRunning(): Boolean =
            try {
                val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                manager.getRunningServices(Int.MAX_VALUE).any {
                    it.service.packageName == context.packageName &&
                        it.service.className == NearbyExchangeService::class.java.name
                }
            } catch (e: Exception) {
                false
            }

        /** The saved card exactly as a swap would send it, or null when nothing is filled in yet. */
        suspend fun myCard(): Contact? =
            profileRepository
                .get()
                ?.toShareableMap()
                ?.takeIf { it.isNotEmpty() }
                ?.let(Contact::fromMap)

        fun save(
            name: String,
            phone: String,
            email: String,
            social: String,
            note: String,
        ) {
            viewModelScope.launch {
                identityStore.saveActive(
                    displayName = name,
                    phone = phone,
                    email = email,
                    social = social,
                    note = note,
                )
            }
        }

        /** Adds a blank card; it becomes the live card only when the user selects it. */
        fun addIdentity(label: String) {
            viewModelScope.launch { identityStore.add(label) }
        }

        /** Makes the card the swap will send, writing it into the single Room profile. */
        fun selectIdentity(id: String) {
            viewModelScope.launch { identityStore.activate(id) }
        }

        fun renameIdentity(
            identity: Identity,
            label: String,
        ) {
            viewModelScope.launch { identityStore.save(identity.copy(label = label)) }
        }

        fun deleteIdentity(id: String) {
            viewModelScope.launch { identityStore.delete(id) }
        }
    }
