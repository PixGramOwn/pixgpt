package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Base64
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.api.CheckUserRequest
import com.example.data.api.CreateProfileRequest
import com.example.data.api.HeartbeatRequest
import com.example.data.api.MessageObj
import com.example.data.api.ProfileObj
import com.example.data.api.*
import com.example.data.local.ChatPartnerEntity
import com.example.data.local.MessageEntity
import com.example.data.local.PixGramDatabase
import com.example.data.local.SessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class DeviceObj(
    val id: String,
    val name: String,
    val ip: String,
    val isCurrent: Boolean,
    val colorHex: Long
)

enum class AppScreen {
    LANGUAGE, PHONE, OTP, PROFILE, HOME, SEARCH, CHAT, SETTINGS, DEVICES, SAFETY,
    TWO_FACTOR_PROMPT, COMPLAINT, ADMIN_PANEL, ADMIN_USER_LIST, ADMIN_COMPLAINTS_DETAIL
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val db = PixGramDatabase.getDatabase(application)
    private val messageDao = db.messageDao()
    private val chatPartnerDao = db.chatPartnerDao()
    val sessionManager = SessionManager(application)

    // STACK BASED NAVIGATION
    private val _screenStack = MutableStateFlow<List<AppScreen>>(listOf(AppScreen.LANGUAGE))
    val screenStack: StateFlow<List<AppScreen>> = _screenStack.asStateFlow()

    // SESSION AND LOCAL SETTINGS
    private val _selectedLanguage = MutableStateFlow("UZ")
    val selectedLanguage: StateFlow<String> = _selectedLanguage.asStateFlow()

    // MY PERSONAL SESSION FIELDS
    private val _myAvatar = MutableStateFlow<String?>(null)
    val myAvatar: StateFlow<String?> = _myAvatar.asStateFlow()

    private val _myName = MutableStateFlow<String>("")
    val myName: StateFlow<String> = _myName.asStateFlow()

    private val _myUsername = MutableStateFlow<String>("")
    val myUsername: StateFlow<String> = _myUsername.asStateFlow()

    private val _myPhone = MutableStateFlow<String>("")
    val myPhone: StateFlow<String> = _myPhone.asStateFlow()

    private val _myBio = MutableStateFlow<String>("")
    val myBio: StateFlow<String> = _myBio.asStateFlow()

    // SETTINGS EDIT TEMP FIELDS
    val tempName = MutableStateFlow("")
    val tempUsername = MutableStateFlow("")
    val tempBio = MutableStateFlow("")
    val tempAvatarB64 = MutableStateFlow("")

    // PASCODE & SECURITY STATES
    private val _isLockedByPasscode = MutableStateFlow(false)
    val isLockedByPasscode: StateFlow<Boolean> = _isLockedByPasscode.asStateFlow()

    private val _isAccountSwitching = MutableStateFlow(false)
    val isAccountSwitching: StateFlow<Boolean> = _isAccountSwitching.asStateFlow()

    private val _isPasscodeActive = MutableStateFlow(false)
    val isPasscodeActive: StateFlow<Boolean> = _isPasscodeActive.asStateFlow()

    private val _my2FA = MutableStateFlow("")
    val my2FA: StateFlow<String> = _my2FA.asStateFlow()

    // DEVICE SIMULATOR LIST
    private val _simulatedDevices = MutableStateFlow<List<DeviceObj>>(emptyList())
    val simulatedDevices: StateFlow<List<DeviceObj>> = _simulatedDevices.asStateFlow()

    // PLAYING VOICE ID TRACKER
    private val _isPlayingId = MutableStateFlow<String?>(null)
    val isPlayingId: StateFlow<String?> = _isPlayingId.asStateFlow()

    private val _myStatus = MutableStateFlow("active")
    val myStatus: StateFlow<String> = _myStatus.asStateFlow()

    // PHONE / OTP SCREEN STATES
    private val _phoneCode = MutableStateFlow("998")
    val phoneCode: StateFlow<String> = _phoneCode.asStateFlow()

    private val _phoneNumber = MutableStateFlow("")
    val phoneNumber: StateFlow<String> = _phoneNumber.asStateFlow()

    private val _otpDigits = MutableStateFlow(List(5) { "" })
    val otpDigits: StateFlow<List<String>> = _otpDigits.asStateFlow()

    private val _otpErrorTrigger = MutableStateFlow(0)
    val otpErrorTrigger: StateFlow<Int> = _otpErrorTrigger.asStateFlow()

    private val _networkErrorText = MutableStateFlow("")
    val networkErrorText: StateFlow<String> = _networkErrorText.asStateFlow()

    private val _isNetworkLoading = MutableStateFlow(false)
    val isNetworkLoading: StateFlow<Boolean> = _isNetworkLoading.asStateFlow()

    // PROFILE CREATION STATES
    private val _profileName = MutableStateFlow("")
    val profileName: StateFlow<String> = _profileName.asStateFlow()

    private val _profileUsername = MutableStateFlow("")
    val profileUsername: StateFlow<String> = _profileUsername.asStateFlow()

    private val _profileAvatarBase64 = MutableStateFlow("")
    val profileAvatarBase64: StateFlow<String> = _profileAvatarBase64.asStateFlow()

    private val _profileAvatarPath = MutableStateFlow("")
    val profileAvatarPath: StateFlow<String> = _profileAvatarPath.asStateFlow()

    // CHAT DIRECTORY & MESSAGES
    private val sendingMessageIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val chatPartners: StateFlow<List<ChatPartnerEntity>> = _myPhone
        .flatMapLatest { phone ->
            chatPartnerDao.getAllPartners(phone)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeChatPartner = MutableStateFlow<ChatPartnerEntity?>(null)
    val activeChatPartner: StateFlow<ChatPartnerEntity?> = _activeChatPartner.asStateFlow()

    private val _activeChatMessages = MutableStateFlow<List<MessageEntity>>(emptyList())
    val activeChatMessages: StateFlow<List<MessageEntity>> = _activeChatMessages.asStateFlow()

    // Pagination window: how many of the most recent messages to keep loaded for the open chat.
    // Grows (see loadOlderMessages) when the user scrolls near the top instead of ever loading a
    // conversation's entire history into memory at once.
    private val _messageLoadLimit = MutableStateFlow(60)
    private val _hasMoreOlderMessages = MutableStateFlow(false)
    val hasMoreOlderMessages: StateFlow<Boolean> = _hasMoreOlderMessages.asStateFlow()
    private val _isLoadingOlderMessages = MutableStateFlow(false)
    val isLoadingOlderMessages: StateFlow<Boolean> = _isLoadingOlderMessages.asStateFlow()

    // SEARCH FIELDS
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()
    private var searchRequestJob: Job? = null

    private val _searchResults = MutableStateFlow<List<ProfileObj>>(emptyList())
    val searchResults: StateFlow<List<ProfileObj>> = _searchResults.asStateFlow()
    private val _isSearchLoading = MutableStateFlow(false)
    val isSearchLoading: StateFlow<Boolean> = _isSearchLoading.asStateFlow()

    private val _searchHistory = MutableStateFlow<List<ProfileObj>>(emptyList())
    val searchHistory: StateFlow<List<ProfileObj>> = _searchHistory.asStateFlow()

    // INPUT AND MIC STATES
    private val _chatInputText = MutableStateFlow("")
    val chatInputText: StateFlow<String> = _chatInputText.asStateFlow()
    // The full draft is observed only by ChatMessageField. The large chat screen observes this
    // distinct boolean so typing a character does not recompose the entire 2,500-line screen.
    val chatInputHasText: StateFlow<Boolean> = _chatInputText
        .map { it.isNotBlank() }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _recordingLocked = MutableStateFlow(false)
    val recordingLocked: StateFlow<Boolean> = _recordingLocked.asStateFlow()

    private val _recordingDurationSec = MutableStateFlow(0)
    val recordingDurationSec: StateFlow<Int> = _recordingDurationSec.asStateFlow()

    private val _waveformBars = MutableStateFlow(List(30) { 4 })
    val waveformBars: StateFlow<List<Int>> = _waveformBars.asStateFlow()

    // AUDIO HARDWARE HANDLERS
    private var mediaRecorder: MediaRecorder? = null
    private var mediaPlayer: MediaPlayer? = null
    private var playbackTempFile: File? = null
    private var voicePlaybackGeneration = 0L
    private var recordingFile: File? = null
    private var recordingTimerJob: Job? = null
    // Every raw amplitude sample captured during the current recording, in order — this is the
    // real loudness contour of the recording, used both to scroll the live waveform (recent tail
    // of this list) and, once recording stops, downsampled into the waveform saved with the sent
    // voice message.
    private val recordingAmplitudeHistory = mutableListOf<Int>()
    private val _playbackProgress = MutableStateFlow(0f)
    val playbackProgress: StateFlow<Float> = _playbackProgress.asStateFlow()
    private var playbackProgressJob: Job? = null

    // POLLING WORKER
    private var pollingJob: Job? = null
    private var isApplyingPushedChatShare = false
    private var messageCollectionJob: Job? = null

    fun updateMyLocalProfileInfo() {
        _myAvatar.value = sessionManager.getAvatar()
        _myName.value = sessionManager.getName() ?: ""
        _myUsername.value = sessionManager.getUsername() ?: ""
        _myPhone.value = sessionManager.getPhone() ?: ""
        _myBio.value = sessionManager.getBio()
    }

    private fun mapApiDevicesToDeviceObjs(apiDevices: List<DeviceApiModel>, currentDeviceId: String): List<DeviceObj> {
        return apiDevices.map { dev ->
            DeviceObj(
                id = dev.id,
                name = dev.name,
                ip = dev.ip,
                isCurrent = (dev.id == currentDeviceId),
                colorHex = when (dev.os) {
                    "Android" -> 0xFF00BCD4
                    "iOS" -> 0xFFFF9800
                    else -> 0xFF2196F3
                }
            )
        }
    }

    fun initializeDevicesList() {
        val phone = sessionManager.getPhone() ?: ""
        val currentDeviceName = (android.os.Build.MANUFACTURER ?: "Android").replaceFirstChar { it.uppercase() } + " " + (android.os.Build.MODEL ?: "Device")
        val ipAddress = "192.168.1." + (100 + (phone.hashCode() % 100).coerceAtLeast(0)) + " (WiFi)"
        val currentDeviceId = sessionManager.getDeviceInstallId()

        val defaultDev = DeviceObj(
            id = currentDeviceId,
            name = currentDeviceName,
            ip = ipAddress,
            isCurrent = true,
            colorHex = 0xFF00BCD4
        )

        if (phone.isEmpty()) {
            _simulatedDevices.value = listOf(defaultDev)
            return
        }

        viewModelScope.launch {
            try {
                val api = RetrofitClient.getService(getApplication())
                
                api.registerDevice(
                    RegisterDeviceRequest(
                        phone = phone,
                        id = currentDeviceId,
                        name = currentDeviceName,
                        ip = ipAddress,
                        os = "Android"
                    )
                )

                val response = api.getDevices(phone)
                if (response.isSuccessful && response.body() != null) {
                    _simulatedDevices.value = mapApiDevicesToDeviceObjs(response.body()!!.devices, currentDeviceId)
                }
            } catch (e: Exception) {
                _simulatedDevices.value = listOf(defaultDev)
            }
        }
    }

    fun terminateDevice(id: String) {
        val phone = sessionManager.getPhone() ?: ""
        if (phone.isEmpty()) {
            _simulatedDevices.value = _simulatedDevices.value.filter { it.id != id }
            return
        }
        viewModelScope.launch {
            try {
                val api = RetrofitClient.getService(getApplication())
                api.terminateDeviceApi(phone, id)
                initializeDevicesList()
            } catch (e: Exception) {
                _simulatedDevices.value = _simulatedDevices.value.filter { it.id != id }
            }
        }
    }

    fun enterPasscode(pin: String): Boolean {
        val actual = sessionManager.getPasscode()
        if (actual == pin) {
            _isLockedByPasscode.value = false
            return true
        }
        return false
    }

    fun setPasscode(code: String) {
        sessionManager.savePasscode(code)
        _isPasscodeActive.value = code.isNotEmpty()
    }

    fun set2FA(password: String) {
        sessionManager.saveTwoFactorPass(password)
        _my2FA.value = password
        val phone = sessionManager.getPhone() ?: ""
        if (phone.isNotEmpty()) {
            sessionManager.saveTwoFactorPassForUser(phone, password)
        }
    }

    fun unlockWithPasscode(pin: String): Boolean {
        return enterPasscode(pin)
    }

    private var appBackgroundedTime: Long = 0
    // Read from the polling loop's background thread, written from the main-thread lifecycle
    // callbacks below — a plain @Volatile Boolean is enough here since it only ever gates which
    // delay() value the loop picks next, not any data consistency-sensitive logic.
    @Volatile private var isInBackgroundMode = false

    // Called from MainActivity.onStop() — the app is no longer visible (backgrounded, screen off,
    // task-switched away from, etc).
    fun onAppBackgrounded() {
        appBackgroundedTime = System.currentTimeMillis()
        // Keep polling running (see isInBackgroundMode below) instead of cancelling it outright —
        // otherwise incoming messages could never trigger a notification while the app is merely
        // minimized (not force-killed). It just polls much less often to stay battery/network
        // friendly, since instant delivery only matters while the person is actually looking at
        // the screen.
        isInBackgroundMode = true
    }

    // Called from MainActivity.onStart() — the app is visible again.
    fun onAppForegrounded() {
        val passcode = sessionManager.getPasscode()
        if (passcode.isNotEmpty()) {
            val delta = System.currentTimeMillis() - appBackgroundedTime
            if (appBackgroundedTime > 0 && delta > 120000) { // 2 minutes (120,000ms)
                _isLockedByPasscode.value = true
            }
        }
        isInBackgroundMode = false

        // Always resume from a clean slate: cancel anything (there shouldn't be anything left
        // running, but this makes the restart idempotent no matter what called it) and start
        // exactly one fresh polling loop.
        if (sessionManager.hasSession()) {
            pollingJob?.cancel()
            pollingJob = null
            startPolling()
        }
    }

    private fun initialize() {
        updateMyLocalProfileInfo()
        initializeDevicesList()
        val passcode = sessionManager.getPasscode()
        _isPasscodeActive.value = passcode.isNotEmpty()
        _my2FA.value = sessionManager.getTwoFactorPass()
        if (passcode.isNotEmpty()) {
            _isLockedByPasscode.value = true
        }
        if (sessionManager.hasSession()) {
            val phone = sessionManager.getPhone() ?: ""
            // On a fresh process start (app was fully closed, not just backgrounded), this used to
            // fire the heartbeat call and start the 1s poll loop immediately — at the exact same
            // moment the splash fade-out and Home slide-in animations are running, and Home's
            // partner list is decoding every avatar from scratch (the in-memory image cache doesn't
            // survive a process restart). On weak/old CPUs that pile-up of work is what showed up as
            // "much worse" stutter right after a cold launch. A short delay here just lets the
            // startup animation finish first before adding polling/network load on top of it —
            // messages/status still arrive within ~2 seconds of launch, which isn't noticeable.
            viewModelScope.launch {
                delay(2300)
                try {
                    val api = RetrofitClient.getService(getApplication())
                    api.heartbeat(HeartbeatRequest(phone))
                } catch (e: Exception) {
                    Log.e("MainViewModel", "Heartbeat initialization failed", e)
                }
            }
            _screenStack.value = listOf(AppScreen.HOME)
            viewModelScope.launch {
                delay(2300)
                startPolling()
            }
        } else {
            _screenStack.value = listOf(AppScreen.LANGUAGE)
        }
    }

    // NAVIGATION
    fun pushScreen(screen: AppScreen) {
        val current = _screenStack.value.toMutableList()
        if (current.lastOrNull() != screen) {
            if (screen == AppScreen.SEARCH) resetSearchState()
            current.add(screen)
            _screenStack.value = current
        }
    }

    fun popScreen() {
        val current = _screenStack.value.toMutableList()
        if (current.size > 1) {
            val leaving = current.removeAt(current.size - 1)
            if (leaving == AppScreen.SEARCH) resetSearchState()
            _screenStack.value = current
        }
    }

    private fun resetSearchState() {
        searchRequestJob?.cancel()
        searchRequestJob = null
        _searchQuery.value = ""
        _searchResults.value = emptyList()
        _isSearchLoading.value = false
    }

    // Used by the inline Home search so it can open/close without pushing a separate screen.
    // Search history is intentionally preserved.
    fun clearSearchQuery() {
        resetSearchState()
    }

    fun selectLanguage(lang: String) {
        _selectedLanguage.value = lang
        sessionManager.saveLanguage(lang)
    }

    // PHONE / OTP ACTIONS
    fun setPhoneCode(code: String) {
        _phoneCode.value = code
    }

    fun setPhoneNumber(num: String) {
        _phoneNumber.value = num
    }

    fun updateOtpDigit(index: Int, value: String) {
        val current = _otpDigits.value.toMutableList()
        if (index in current.indices) {
            current[index] = value
            _otpDigits.value = current
        }
    }

    // Wipes the phone-number and OTP entry fields. Without this, whatever phone number and verification
    // code were typed for the PREVIOUS account (still sitting in these StateFlows since they live at the
    // ViewModel level, not per-account) would show up pre-filled the next time the phone/OTP screens are
    // shown — for a brand new sign-in flow, they should always start completely empty.
    private fun resetPhoneAndOtpEntry() {
        _phoneCode.value = "998"
        _phoneNumber.value = ""
        _otpDigits.value = List(5) { "" }
    }

    fun clearOtp() {
        _otpDigits.value = List(5) { "" }
    }

    fun setNetworkError(text: String) {
        _networkErrorText.value = text
    }

    fun requestCode() {
        viewModelScope.launch {
            val fullPhone = getFullPhone()
            _isNetworkLoading.value = true
            _networkErrorText.value = ""

            // Note: an account previously deleted on this phone number no longer blocks re-registration.
            // A phone number that was marked "deleted" on the server simply opens as a brand new account
            // (fresh id, empty profile, no old chat history) the next time someone verifies it — see
            // deleteMyAccount()'s local id/2FA cache cleanup and the server's create_profile reset.

            try {
                val api = RetrofitClient.getService(getApplication())
                val response = api.requestCode(RequestCodeRequest(fullPhone))
                _isNetworkLoading.value = false
                if (response.isSuccessful && response.body() != null) {
                    val status = response.body()?.status ?: ""
                    if (status == "sent" || status == "pending") {
                        _networkErrorText.value = ""
                        pushScreen(AppScreen.OTP)
                    } else {
                        _networkErrorText.value = "Ulanish xatosi"
                    }
                } else {
                    _networkErrorText.value = "Ulanish xatosi"
                }
            } catch (e: Exception) {
                _isNetworkLoading.value = false
                _networkErrorText.value = "Ulanish xatosi"
            }
        }
    }

    private var otpAttemptsCount = 0

    // When the phone number being verified turns out to be brand new (no profile on the server yet,
    // or previously deleted), any name/username/avatar left over in memory from a PREVIOUS account in
    // this same app session (e.g. after adding a second account, or after a deleted account) must be
    // wiped before showing the profile-creation screen — otherwise the old account's name/username
    // shows up pre-filled on what should be an empty, brand-new profile form.
    private fun clearStaleProfileEntryFields() {
        _profileName.value = ""
        _profileUsername.value = ""
        _profileAvatarBase64.value = ""
        _profileAvatarPath.value = ""
    }

    fun verifyCode() {
        viewModelScope.launch {
            val fullPhone = getFullPhone()
            val code = _otpDigits.value.joinToString("").trim().uppercase()
            _isNetworkLoading.value = true
            
            try {
                val api = RetrofitClient.getService(getApplication())
                val response = api.verifyCode(VerifyCodeRequest(fullPhone, code))
                if (response.isSuccessful) {
                    val userResponse = api.checkUser(CheckUserRequest(fullPhone))
                    if (userResponse.isSuccessful && userResponse.body() != null) {
                        val body = userResponse.body()!!
                        val remote2FA = body.two_factor_pass ?: ""
                        if (remote2FA.isNotEmpty() || body.has_2fa == true) {
                            _twoFactorPassOnServer.value = remote2FA
                            _isNetworkLoading.value = false
                            _loginTwoFactorInput.value = ""
                            _loginTwoFactorError.value = ""
                            pushScreen(AppScreen.TWO_FACTOR_PROMPT)
                            return@launch
                        }

                        _isNetworkLoading.value = false
                        if ((body.status == "exists" || body.status == "active" || body.status == "spam" || body.status == "deleted") && body.profile != null) {
                            val prof = body.profile
                            _profileName.value = prof.name
                            _profileUsername.value = prof.username
                            sessionManager.saveSession(
                                phone = fullPhone,
                                name = prof.name,
                                username = prof.username,
                                avatar = prof.avatar ?: ""
                            )
                            updateMyLocalProfileInfo()
                            
                            viewModelScope.launch {
                                try {
                                    val devRes = api.getDevices(fullPhone)
                                    if (devRes.isSuccessful && devRes.body() != null) {
                                        val devicesList = devRes.body()!!.devices
                                        val currentDeviceId = sessionManager.getDeviceInstallId()
                                        val hasOtherDevices = devicesList.any { it.id != currentDeviceId }
                                        if (hasOtherDevices) {
                                            _showRestoreDialog.value = true
                                        }
                                    }
                                } catch (e: Exception) {
                                    // ignore
                                }
                            }
                            
                            // (moved: old/other devices detect this via polling instead of self-flagging here)
                            navigateToHome(prof)
                        } else {
                            clearStaleProfileEntryFields()
                            sessionManager.saveSession(fullPhone, "", "", "")
                            updateMyLocalProfileInfo()
                            pushScreen(AppScreen.PROFILE)
                        }
                    } else {
                        // Fallback in case of server response error
                        _isNetworkLoading.value = false
                        clearStaleProfileEntryFields()
                        sessionManager.saveSession(fullPhone, "", "", "")
                        updateMyLocalProfileInfo()
                        pushScreen(AppScreen.PROFILE)
                    }
                    otpAttemptsCount = 0 // reset on success
                } else {
                    handleFailedOtpAttempt()
                }
            } catch (e: Exception) {
                handleFailedOtpAttempt()
            }
        }
    }

    private fun handleFailedOtpAttempt() {
        otpAttemptsCount++
        _isNetworkLoading.value = false
        if (otpAttemptsCount >= 5) {
            otpAttemptsCount = 0
            viewModelScope.launch(Dispatchers.Main) {
                android.widget.Toast.makeText(
                    getApplication(),
                    when (_selectedLanguage.value) {
                        "UZ" -> "Kod 5 marta xato kiritildi! Ortga qaytarilasiz."
                        "RU" -> "Код введен неверно 5 раз! Возврат назад."
                        else -> "Code entered incorrectly 5 times! Going back."
                    },
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
            popScreen() // Go back to Phone screen
        } else {
            triggerOtpErrorAnimation()
        }
    }

    private fun triggerOtpErrorAnimation() {
        _otpErrorTrigger.value = _otpErrorTrigger.value + 1
        _otpDigits.value = List(5) { "" }
    }

    private fun navigateToHome(prof: ProfileObj) {
        // Build active partner caches initially if files exist
        _screenStack.value = listOf(AppScreen.HOME)
        // Register this device on the server BEFORE polling starts — otherwise the polling loop's
        // "is my device still in the list?" check runs immediately and, finding no device registered
        // yet, kicks the user straight back out to the login screen.
        initializeDevicesList()
        startPolling()
    }

    private fun getFullPhone(): String {
        val code = _phoneCode.value.replace("+", "").trim()
        val num = _phoneNumber.value.trim()
        return "$code$num"
    }

    // PROFILE CREATION ACTIONS
    fun setProfileName(name: String) {
        _profileName.value = name
    }

    fun setProfileUsername(uname: String) {
        // Sanitize username: remove @ and spaces, and convert to lowercase
        val sanitized = uname.replace("@", "").replace(" ", "").lowercase()
        _profileUsername.value = sanitized
    }

    fun setProfileAvatar(base64: String, path: String) {
        _profileAvatarBase64.value = base64
        _profileAvatarPath.value = path
    }

    // Decode on an IO worker and center-crop to a square avatar. This keeps camera-sized
    // images from being read, scaled, and Base64-encoded on the UI thread.
    private fun encodeProfileAvatar(context: Context, uri: Uri): String? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val longestEdge = maxOf(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (longestEdge / sampleSize > 640) {
            sampleSize *= 2
        }

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val source = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, options)
        } ?: return null

        var squareBitmap: Bitmap? = null
        try {
            val side = minOf(source.width, source.height)
            val left = (source.width - side) / 2
            val top = (source.height - side) / 2

            squareBitmap = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(squareBitmap)
            val paint = android.graphics.Paint(
                android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG
            )
            canvas.drawBitmap(
                source,
                android.graphics.Rect(left, top, left + side, top + side),
                android.graphics.Rect(0, 0, 320, 320),
                paint
            )

            val output = java.io.ByteArrayOutputStream()
            if (!squareBitmap.compress(Bitmap.CompressFormat.JPEG, 78, output)) return null
            return Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
        } finally {
            if (!source.isRecycled) source.recycle()
            squareBitmap?.takeIf { !it.isRecycled }?.recycle()
        }
    }

    fun compressAndSetAvatar(context: Context, uri: Uri) {
        viewModelScope.launch {
            _isNetworkLoading.value = true
            _networkErrorText.value = ""
            try {
                val encoded = withContext(Dispatchers.IO) {
                    encodeProfileAvatar(context, uri)
                }
                if (!encoded.isNullOrEmpty()) {
                    _profileAvatarBase64.value = encoded
                    _profileAvatarPath.value = uri.toString()
                } else {
                    _networkErrorText.value = if (_selectedLanguage.value == "UZ") {
                        "Rasm yuklashda xatolik"
                    } else {
                        "Ошибка загрузки фото"
                    }
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Error compressing avatar", e)
                _networkErrorText.value = if (_selectedLanguage.value == "UZ") {
                    "Rasm yuklashda xatolik"
                } else {
                    "Ошибка загрузки фото"
                }
            } finally {
                _isNetworkLoading.value = false
            }
        }
    }

    // The settings screen uses the same bounded encoder. Keep the local edit state in sync,
    // but let the screen show its own short progress indicator while the image is prepared.
    fun compressAvatarForSettings(context: Context, uri: Uri, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                val encoded = withContext(Dispatchers.IO) {
                    encodeProfileAvatar(context, uri)
                }
                if (encoded.isNullOrEmpty()) {
                    onResult(null)
                } else {
                    tempAvatarB64.value = encoded
                    onResult(encoded)
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Error compressing settings avatar", e)
                onResult(null)
            }
        }
    }
    fun createProfile() {
        viewModelScope.launch {
            val phone = sessionManager.getPhone() ?: getFullPhone()
            val name = _profileName.value.trim()
            val username = _profileUsername.value.trim()
            val rawAvatar = _profileAvatarBase64.value
            val avatarB64 = if (rawAvatar.isEmpty()) {
                // Return a tiny 1x1 transparent PNG base64 representation to prevent PIL/decode error on the server
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII="
            } else {
                rawAvatar
            }

            _isNetworkLoading.value = true
            _networkErrorText.value = ""
            try {
                val api = RetrofitClient.getService(getApplication())
                
                // 1. Verify username availability using checkUsername API first to give highly precise error
                try {
                    val checkUsernameRes = api.checkUsername(username)
                    if (checkUsernameRes.isSuccessful && checkUsernameRes.body() != null) {
                        val available = checkUsernameRes.body()!!.available
                        if (!available) {
                            _isNetworkLoading.value = false
                            _networkErrorText.value = when (_selectedLanguage.value) {
                                "UZ" -> "Bu username band! Iltimos, boshqasini tanlang."
                                "RU" -> "Этот юзернейм занят! Выберите другой."
                                else -> "This username is already taken! Choose another."
                            }
                            return@launch
                        }
                    }
                } catch (e: Exception) {
                    Log.e("MainViewModel", "checkUsername check failed", e)
                }

                // 2. Clear to create profile
                val response = api.createProfile(CreateProfileRequest(phone, name, username, avatarB64))
                _isNetworkLoading.value = false
                if (response.isSuccessful && response.body() != null) {
                    val prof = response.body()!!.profile
                    val returnedAvatar = prof.avatar.orEmpty()
                    // Some server versions echo the 1x1 transparent placeholder used for
                    // accounts created without a photo. Never persist that as a real avatar:
                    // the UI must fall back to the name initial on #B1B1B1 instead.
                    val savedAvatar = when {
                        rawAvatar.isNotBlank() && returnedAvatar.isBlank() -> rawAvatar
                        rawAvatar.isNotBlank() && returnedAvatar == "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=" -> rawAvatar
                        returnedAvatar.isNotBlank() && returnedAvatar != "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=" -> returnedAvatar
                        else -> rawAvatar
                    }
                    sessionManager.saveSession(
                        phone = prof.phone,
                        name = prof.name,
                        username = prof.username,
                        avatar = savedAvatar
                    )
                    updateMyLocalProfileInfo()
                    _screenStack.value = listOf(AppScreen.HOME)
                    initializeDevicesList()
                    startPolling()
                } else {
                    val code = response.code()
                    val errorBodyString = response.errorBody()?.string() ?: ""
                    Log.e("MainViewModel", "createProfile non-success: code=$code, body=$errorBodyString")
                    
                    val cleanError = errorBodyString.trim()
                    _networkErrorText.value = when {
                        code == 413 -> when (_selectedLanguage.value) {
                            "UZ" -> "Rasm hajmi juda katta! Iltimos, boshqa kichikroq rasm tanlang."
                            "RU" -> "Размер фото слишком велик! Выберите другое фото."
                            else -> "Profile picture is too large! Please choose a smaller one."
                        }
                        errorBodyString.contains("exists", ignoreCase = true) || errorBodyString.contains("already", ignoreCase = true) -> when (_selectedLanguage.value) {
                            "UZ" -> "Ushbu raqam yoki username allaqachon ro'yxatdan o'tgan!"
                            "RU" -> "Этот номер телефона или юзернейм уже зарегистрирован!"
                            else -> "This phone or username is already registered!"
                        }
                        else -> {
                            val detail = if (cleanError.isNotEmpty()) " ($cleanError)" else ""
                            when (_selectedLanguage.value) {
                                "UZ" -> "Profil yaratishda xatolik yuz berdi (Kod: $code)$detail"
                                "RU" -> "Произошла ошибка при создании профиля (Код: $code)$detail"
                                else -> "Error code $code during profile creation$detail"
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                _isNetworkLoading.value = false
                _networkErrorText.value = when (_selectedLanguage.value) {
                    "UZ" -> "Internet ulanishini tekshiring: ${e.localizedMessage}"
                    "RU" -> "Проверьте подключение к интернету: ${e.localizedMessage}"
                    else -> "Check internet connection: ${e.localizedMessage}"
                }
            }
        }
    }

    // CHAT ACTIONS
    fun setChatInputText(text: String) {
        _chatInputText.value = text
    }

    fun openChatThread(partner: ChatPartnerEntity) {
        _activeChatPartner.value = partner
        messageCollectionJob?.cancel() // Cancel previous message collection job
        messageCollectionJob = viewModelScope.launch {
            val myPhoneVal = _myPhone.value
            val partnerPhoneVal = partner.phone
            
            val latest = chatPartnerDao.getPartner(myPhoneVal, partnerPhoneVal) ?: partner
            chatPartnerDao.insertPartner(latest.copy(unreadCount = 0)) // Clear unread on open safely
            
            val cleanPartner = partnerPhoneVal.replace("+", "").trim()
            val localAccounts = sessionManager.getActiveAccounts()
            if (localAccounts.contains(cleanPartner)) {
                messageDao.markAllAsDelivered(myPhoneVal, partnerPhoneVal)
                messageDao.markAllAsDelivered(partnerPhoneVal, myPhoneVal)
            }
            
            // distinctUntilChanged: Room's invalidation tracker re-fires this Flow on ANY write to the
            // messages table — including writes that belong to a completely different chat, or delivery
            // -status updates that don't actually change what THIS conversation looks like. Without this,
            // every background poll tick (~every 1s) could push a brand-new (but identical-content) list
            // into _activeChatMessages, forcing Compose to recompute/re-diff the whole chat list even
            // while the user is mid-scroll — this was a big remaining contributor to the scroll stutter.
            // Pagination: only the most recent `_messageLoadLimit` messages are loaded and observed —
            // opening a chat with a huge history no longer pulls every message into memory at once
            // (this was a real contributor to freezing as conversations grow, exactly the "Telegram
            // doesn't load a million messages at once" idea). distinctUntilChanged still applies for
            // the same reason as before — avoid redundant recomposition from unrelated table writes.
            _messageLoadLimit.value = 60
            _hasMoreOlderMessages.value = false
            _messageLoadLimit
                .flatMapLatest { limit ->
                    messageDao.getRecentMessagesForPartner(myPhoneVal, partnerPhoneVal, limit)
                }
                .distinctUntilChanged()
                .collect { messages ->
                if (_activeChatPartner.value?.phone == partnerPhoneVal) {
                    _activeChatMessages.value = messages
                    _isLoadingOlderMessages.value = false
                    // If we got back fewer messages than the current window size, we've already
                    // loaded the entire history — no more "older messages" to fetch.
                    _hasMoreOlderMessages.value = messages.size >= _messageLoadLimit.value
                }
            }
        }
        pushScreen(AppScreen.CHAT)
    }

    // Called when the chat's LazyColumn scrolls near the top — widens the pagination window so the
    // next batch of older messages loads in, instead of the app ever holding a conversation's entire
    // history in memory at once.
    fun loadOlderMessages() {
        if (_isLoadingOlderMessages.value || !_hasMoreOlderMessages.value) return
        _isLoadingOlderMessages.value = true
        _messageLoadLimit.value = _messageLoadLimit.value + 60
    }

    // Called once from MainActivity.onCreate() when the Activity was (re)launched by tapping a
    // message notification. Waits briefly for a logged-in session (the app may still be doing its
    // normal startup/auto-login at this exact moment) before jumping into that chat.
    fun openChatByPhoneOnLaunch(phone: String) {
        viewModelScope.launch {
            var attemptsLeft = 20 // ~5 seconds total, in case startup/auto-login is still running
            var myPhoneVal = sessionManager.getPhone() ?: ""
            while (myPhoneVal.isEmpty() && attemptsLeft > 0) {
                delay(250)
                myPhoneVal = sessionManager.getPhone() ?: ""
                attemptsLeft--
            }
            if (myPhoneVal.isEmpty()) return@launch
            val partner = chatPartnerDao.getPartner(myPhoneVal, phone) ?: return@launch
            openChatThread(partner)
        }
    }

    fun closeChatThread() {
        popScreen()
        viewModelScope.launch {
            delay(500)
            if (!screenStack.value.contains(AppScreen.CHAT)) {
                _activeChatPartner.value = null
                _activeChatMessages.value = emptyList()
            }
        }
    }

    fun startEditingSettings() {
        tempName.value = _myName.value
        tempUsername.value = _myUsername.value
        tempBio.value = _myBio.value
        tempAvatarB64.value = _myAvatar.value ?: ""
    }

    fun saveSettingsChanges(onComplete: (Boolean, String) -> Unit) {
        val name = tempName.value.trim()
        val username = tempUsername.value.trim().replace("@", "")
        val bio = tempBio.value.trim()
        val avatar = tempAvatarB64.value

        if (name.isEmpty() || username.isEmpty()) {
            onComplete(false, "Ism va username bo'sh bo'lmasligi kerak")
            return
        }

        val myPhone = sessionManager.getPhone() ?: ""
        if (myPhone.isEmpty()) {
            onComplete(false, "Tizimda telefon xatoligi")
            return
        }

        _isNetworkLoading.value = true
        viewModelScope.launch {
            try {
                val api = RetrofitClient.getService(getApplication())
                // Verify username if it changed
                if (username != _myUsername.value) {
                    val uRes = api.checkUsername(username)
                    if (uRes.isSuccessful && uRes.body()?.available == false) {
                        _isNetworkLoading.value = false
                        onComplete(false, "Ushbu username band!")
                        return@launch
                    }
                }

                // Sync with server. Uses a raw HTTP call (not the api.createProfile() Retrofit
                // method) specifically so we can send is_new_registration=false — this is a
                // settings SAVE on an account that's definitely already logged in, never a fresh
                // signup, and the server now refuses to wipe/recreate data for calls marked this
                // way if it can't find the account (see create_profile in server.py). If the
                // server reports the account is genuinely missing, log out rather than silently
                // letting the server recreate a blank one.
                var accountMissing = false
                var saveSucceeded = false
                withContext(Dispatchers.IO) {
                    var connection: java.net.HttpURLConnection? = null
                    try {
                        val body = org.json.JSONObject().apply {
                            put("phone", myPhone)
                            put("name", name)
                            put("username", username)
                            put("avatar_b64", avatar ?: "")
                            put("bio", bio)
                            put("is_new_registration", false)
                        }
                        val url = java.net.URL("${getServerBaseUrl()}/create_profile")
                        connection = (url.openConnection() as java.net.HttpURLConnection).apply {
                            requestMethod = "POST"
                            doOutput = true
                            connectTimeout = 10000
                            readTimeout = 10000
                            setRequestProperty("Content-Type", "application/json")
                        }
                        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                        val code = connection.responseCode
                        if (code == 404) {
                            accountMissing = true
                        } else if (code in 200..299) {
                            saveSucceeded = true
                        }
                    } catch (e: Exception) {
                        // Leave both flags false — falls through to the offline-save path below.
                    } finally {
                        connection?.disconnect()
                    }
                }

                if (accountMissing) {
                    _isNetworkLoading.value = false
                    onComplete(false, "Hisobingiz serverda topilmadi. Qaytadan kiring.")
                    logout()
                    return@launch
                }

                _isNetworkLoading.value = false
                if (saveSucceeded) {
                    sessionManager.saveSession(myPhone, name, username, avatar ?: "")
                    sessionManager.saveBio(bio)
                    updateMyLocalProfileInfo()
                    // Safety net: re-register this device and re-open the polling grace window right
                    // after a profile save, in case the server round-trip briefly dropped device state.
                    initializeDevicesList()
                    pollingStartedAt = System.currentTimeMillis()
                    knownDeviceIds = null
                    onComplete(true, "Muvaffaqiyatli saqlandi")
                    popScreen()
                } else {
                    onComplete(false, "Serverga saqlashda xatolik yuz berdi")
                }
            } catch (e: Exception) {
                _isNetworkLoading.value = false
                // fallback save locally if offline
                sessionManager.saveSession(myPhone, name, username, avatar ?: "")
                sessionManager.saveBio(bio)
                updateMyLocalProfileInfo()
                onComplete(true, "Oflayn rejimda saqlandi (internet yo'q)")
                popScreen()
            }
        }
    }

    private fun isSpamBlockedForPartner(partnerPhone: String): Boolean {
        if (_myStatus.value == "spam") {
            val messages = _activeChatMessages.value
            val hasIncoming = messages.any { it.fromPhone == partnerPhone }
            return !hasIncoming
        }
        return false
    }

    fun sendMessage(messageType: String = "text", includeAttachments: Boolean = true) {
        val partner = _activeChatPartner.value ?: return

        // Snapshot once: both an image batch and a text message can be sent together in one tap,
        // and both should carry the same reply-quote if the user swiped to reply before typing.
        val replySnapshot = replyingTo.value
        val replyToIdSnapshot = replySnapshot?.id
        val replyToPreviewSnapshot = replySnapshot?.let { replyPreviewTextFor(it) }
        val replyToIsMineSnapshot = replySnapshot?.let { it.fromPhone == (sessionManager.getPhone() ?: "") } ?: false

        val images = if (includeAttachments) attachedImageUris.value else emptyList()
        if (images.isNotEmpty()) {
            if (isSpamBlockedForPartner(partner.phone)) {
                android.widget.Toast.makeText(
                    getApplication(),
                    "Sizda cheklov (spam) mavjud. Sizga birinchi bo'lib xabar yubormagan begona foydalanuvchiga xabar yo'llay olmaysiz.",
                    android.widget.Toast.LENGTH_LONG
                ).show()
                return
            }
            // Pre-assign strictly increasing timestamps (1ms apart) for every photo in this batch,
            // in the order the user picked/attached them. Each photo is still compressed and
            // uploaded concurrently in the background (so a slow one doesn't block the others),
            // but since ordering is driven by `ts` (not by which upload finishes first), the group
            // always renders in the original picked order instead of shuffling on screen.
            //
            // groupId ties every photo in THIS send action together so the chat screen can fan/stack
            // them as one group — and, just as importantly, so a photo sent later (even seconds
            // later) never gets visually glued onto this group. See PixGramScreens.kt's chatItems
            // grouping, which now groups strictly by groupId instead of a "within 15 seconds" guess.
            val batchGroupId = UUID.randomUUID().toString()
            val batchBaseTs = System.currentTimeMillis()
            images.forEachIndexed { index, uri ->
                sendImageMessage(
                    uri,
                    forcedTs = batchBaseTs + index,
                    groupId = batchGroupId,
                    replyToId = if (index == 0) replyToIdSnapshot else null,
                    replyToPreviewText = if (index == 0) replyToPreviewSnapshot else null,
                    replyToIsMine = replyToIsMineSnapshot
                )
            }
            clearAttachedImages()
            if (replyToIdSnapshot != null) cancelReply()
        }

        val pendingFiles = if (includeAttachments) pendingFileAttachments.value else emptyList()
        if (pendingFiles.isNotEmpty()) {
            pendingFileAttachments.value = emptyList()
            pendingFiles.forEach { attachment ->
                sendFileOrVideoAttachment(partner.phone, attachment)
            }
        }

        val text = _chatInputText.value.trim()
        if (text.isEmpty()) return

        if (isSpamBlockedForPartner(partner.phone)) {
            android.widget.Toast.makeText(
                getApplication(),
                "Sizda cheklov (spam) mavjud. Sizga birinchi bo'lib xabar yubormagan begona foydalanuvchiga xabar yo'llay olmaysiz.",
                android.widget.Toast.LENGTH_LONG
            ).show()
            return
        }

        val myPhone = sessionManager.getPhone() ?: ""
        val uniqueId = UUID.randomUUID().toString()
        val ts = System.currentTimeMillis()

        sendingMessageIds.add(uniqueId)

        // If an image batch was just sent above, it already took the reply-quote (on its first
        // photo) — don't attach the same quote to the text bubble too.
        val textTakesReply = images.isEmpty()

        // Create pessimistic locally saved voice/text message
        val localMsg = MessageEntity(
            id = uniqueId,
            ownerPhone = myPhone,
            chatPartnerPhone = partner.phone,
            fromPhone = myPhone,
            toPhone = partner.phone,
            text = text,
            ts = ts,
            delivered = false,
            type = messageType,
            duration = 0.0,
            replyToId = if (textTakesReply) replyToIdSnapshot else null,
            replyToPreviewText = if (textTakesReply) replyToPreviewSnapshot else null,
            replyToIsMine = if (textTakesReply) replyToIsMineSnapshot else false
        )

        _chatInputText.value = ""
        if (textTakesReply && replyToIdSnapshot != null) cancelReply()

        viewModelScope.launch {
            // Local inserts happen instantly!
            messageDao.insertMessage(localMsg)
            com.example.util.SoundSynthesizer.playSound(getApplication(), true)
            
            val partnerPhoneWithPlus = partner.phone
            val cleanPartnerPhone = partnerPhoneWithPlus.replace("+", "").trim()
            val localAccounts = sessionManager.getActiveAccounts()
            val isPartnerLocal = localAccounts.contains(cleanPartnerPhone)

            if (isPartnerLocal && cleanPartnerPhone != myPhone.replace("+", "").trim()) {
                // CRITICAL: must get its own id. MessageEntity.id is the sole @PrimaryKey and
                // insertMessage() uses OnConflictStrategy.REPLACE — reusing localMsg's id here
                // (as this used to do) meant this second insert silently REPLACED the sender's own
                // just-inserted row, flipping its ownerPhone over to the partner. That's exactly
                // why a sent photo would vanish from its group a moment later (the row now
                // belonged to the *other* account) and why a reply quote would "revert" — the
                // original row was gone, hijacked by this echo copy.
                val partnerLocalMsg = localMsg.copy(
                    id = UUID.randomUUID().toString(),
                    ownerPhone = partnerPhoneWithPlus,
                    chatPartnerPhone = myPhone,
                    delivered = true
                )
                messageDao.insertMessage(partnerLocalMsg)
                
                val myDetails = sessionManager.getAccountDetails(myPhone)
                val myNameVal = myDetails?.name ?: myPhone
                val myUsernameVal = myDetails?.username ?: ""
                val myAvatarVal = myDetails?.avatar ?: ""
                
                val partnerExistingSelf = chatPartnerDao.getPartner(partnerPhoneWithPlus, myPhone)
                val unreadIncrement = if (partnerExistingSelf != null) partnerExistingSelf.unreadCount + 1 else 1
                
                chatPartnerDao.insertPartner(
                    ChatPartnerEntity(
                        ownerPhone = partnerPhoneWithPlus,
                        phone = myPhone,
                        name = myNameVal,
                        username = myUsernameVal,
                        avatar = myAvatarVal,
                        lastMsg = text,
                        unreadCount = unreadIncrement,
                        online = true,
                        lastMsgTimestamp = ts
                    )
                )
            }

            chatPartnerDao.insertPartner(
                ChatPartnerEntity(
                    ownerPhone = myPhone,
                    phone = partner.phone,
                    name = partner.name,
                    username = partner.username,
                    avatar = partner.avatar,
                    lastMsg = text,
                    unreadCount = 0,
                    online = partner.online,
                    lastMsgTimestamp = ts
                )
            )

            // Submit network callback in background concurrently for 0 latency!
            launch(Dispatchers.IO) {
                try {
                    if (isPartnerBlocked(partner.phone)) {
                        messageDao.insertMessage(localMsg.copy(delivered = true))
                        return@launch
                    }
                    try {
                        val api = RetrofitClient.getService(getApplication())
                        val response = api.sendMessage(
                            SendMessageRequest(
                                from_phone = myPhone,
                                to_phone = partner.phone,
                                text = text,
                                msg_id = uniqueId,
                                timestamp = ts.toDouble() / 1000.0,
                                type = messageType,
                                duration = 0.0
                            )
                        )
                        if (response.isSuccessful) {
                            // NOTE: intentionally NOT overwriting `ts` here anymore. The list is sorted
                            // by `ts`, and server delivery confirmations for messages sent in quick
                            // succession can arrive back in a different order than they were sent in —
                            // resetting `ts` to "now" on each confirmation caused the whole chat (and
                            // grouped photo order) to visibly reshuffle every time a confirmation came in.
                            // Keeping the original client send time makes the order permanent and stable.
                            messageDao.insertMessage(localMsg.copy(delivered = true))
                        }
                    } catch (e: Exception) {
                        Log.e("MainViewModel", "SendMessage payload failure", e)
                    }
                } finally {
                    sendingMessageIds.remove(uniqueId)
                }
            }
        }
    }

    fun sendStickerMessage(sticker: String) {
        val payload = sticker.trim()
        if (payload.isEmpty()) return
        // Stickers use the same optimistic-send/offline-retry path as text, but retain their
        // distinct type so receivers render them as stickers rather than small text bubbles.
        val previousDraft = _chatInputText.value
        _chatInputText.value = payload
        sendMessage(messageType = "sticker", includeAttachments = false)
        // Sending a sticker must not erase text the person was already composing.
        _chatInputText.value = previousDraft
    }

    // uri -> in-flight/completed pre-compression job. Kicked off the moment a photo is attached
    // (see attachImages below) so that by the time the user taps Send, the JPEG is already
    // compressed and base64-encoded — sending becomes a near-instant DB insert instead of waiting
    // on compression, which is what made multi-photo sends feel slow and let ordering drift.
    private val imageCompressionJobs = java.util.Collections.synchronizedMap(
        mutableMapOf<android.net.Uri, kotlinx.coroutines.Deferred<String?>>()
    )
    // Keep large bitmap decodes/encodes bounded on low-memory phones.
    private val imageCompressionSemaphore = kotlinx.coroutines.sync.Semaphore(2)
    // Uris whose pre-compression is still running — the composer UI shows a small spinner over
    // these thumbnails so the user can see a photo isn't "ready" to send yet.
    val compressingImageUris = MutableStateFlow<Set<android.net.Uri>>(emptySet())

    private suspend fun compressImageToBase64(uri: android.net.Uri): String? {
        val resolver = getApplication<android.app.Application>().contentResolver
        val maxDimension = 1600

        // Read dimensions first. High-resolution camera files are sampled during decode rather
        // than allocating a full 12MP/48MP bitmap and scaling it down afterwards.
        val bounds = android.graphics.BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        val boundsStream = resolver.openInputStream(uri) ?: return null
        boundsStream.use { stream ->
            android.graphics.BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (maxOf(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > maxDimension * 2) {
            sampleSize *= 2
        }

        val decodeOptions = android.graphics.BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
        }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            android.graphics.BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: return null

        var outputBitmap = decoded
        try {
            // BitmapFactory doesn't apply the camera's EXIF orientation by itself. Read the small
            // metadata block from a separate stream and normalize the pixels before encoding so
            // portrait shots and clipboard photos don't arrive sideways in the conversation.
            val orientation = try {
                resolver.openInputStream(uri)?.use { stream ->
                    android.media.ExifInterface(stream).getAttributeInt(
                        android.media.ExifInterface.TAG_ORIENTATION,
                        android.media.ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: android.media.ExifInterface.ORIENTATION_NORMAL
            } catch (_: Exception) {
                android.media.ExifInterface.ORIENTATION_NORMAL
            }

            val orientationMatrix = android.graphics.Matrix()
            when (orientation) {
                android.media.ExifInterface.ORIENTATION_ROTATE_90 -> orientationMatrix.postRotate(90f)
                android.media.ExifInterface.ORIENTATION_ROTATE_180 -> orientationMatrix.postRotate(180f)
                android.media.ExifInterface.ORIENTATION_ROTATE_270 -> orientationMatrix.postRotate(270f)
                android.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> orientationMatrix.postScale(-1f, 1f)
                android.media.ExifInterface.ORIENTATION_FLIP_VERTICAL -> orientationMatrix.postScale(1f, -1f)
                android.media.ExifInterface.ORIENTATION_TRANSPOSE -> {
                    orientationMatrix.postScale(-1f, 1f)
                    orientationMatrix.postRotate(90f)
                }
                android.media.ExifInterface.ORIENTATION_TRANSVERSE -> {
                    orientationMatrix.postScale(-1f, 1f)
                    orientationMatrix.postRotate(270f)
                }
            }
            if (!orientationMatrix.isIdentity) {
                val oriented = android.graphics.Bitmap.createBitmap(
                    outputBitmap,
                    0,
                    0,
                    outputBitmap.width,
                    outputBitmap.height,
                    orientationMatrix,
                    true
                )
                if (oriented !== outputBitmap) {
                    outputBitmap.recycle()
                    outputBitmap = oriented
                }
            }

            val longestSide = maxOf(outputBitmap.width, outputBitmap.height)
            if (longestSide > maxDimension) {
                val scale = maxDimension.toFloat() / longestSide.toFloat()
                val targetWidth = (outputBitmap.width * scale).toInt().coerceAtLeast(1)
                val targetHeight = (outputBitmap.height * scale).toInt().coerceAtLeast(1)
                val scaledBitmap = android.graphics.Bitmap.createScaledBitmap(
                    outputBitmap, targetWidth, targetHeight, true
                )
                if (scaledBitmap !== outputBitmap) {
                    outputBitmap.recycle()
                    outputBitmap = scaledBitmap
                }
            }

            val outputStream = java.io.ByteArrayOutputStream()
            outputBitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, outputStream)
            return android.util.Base64.encodeToString(
                outputStream.toByteArray(),
                android.util.Base64.NO_WRAP
            )
        } finally {
            if (!outputBitmap.isRecycled) outputBitmap.recycle()
        }
    }

    fun sendImageMessage(
        uri: android.net.Uri,
        forcedTs: Long? = null,
        groupId: String? = null,
        replyToId: String? = null,
        replyToPreviewText: String? = null,
        replyToIsMine: Boolean = false
    ) {
        val partner = _activeChatPartner.value ?: return
        val myPhone = sessionManager.getPhone() ?: ""
        if (myPhone.isEmpty()) return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                // Reuse the pre-compression started when the photo was attached, if it's there —
                // this is what makes Send feel instant even for several photos at once. Only falls
                // back to compressing right now if the user somehow sent before that finished.
                val pendingJob = imageCompressionJobs.remove(uri)
                // If pre-compression already ran and failed, don't immediately decode/encode the
                // same source a second time. That duplicate retry was a needless CPU and RAM spike
                // on weaker phones, and it hid the real failure from the person sending the photo.
                val base64Image = if (pendingJob != null) {
                    pendingJob.await()
                } else {
                    imageCompressionSemaphore.withPermit { compressImageToBase64(uri) }
                }
                if (base64Image == null) {
                    withContext(Dispatchers.Main) {
                        android.widget.Toast.makeText(
                            getApplication(),
                            "Rasmni o'qib bo'lmadi. Qayta tanlab yuboring.",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                    return@launch
                }
                
                val uniqueId = UUID.randomUUID().toString()
                val ts = forcedTs ?: System.currentTimeMillis()

                sendingMessageIds.add(uniqueId)

                val imageMsg = MessageEntity(
                    id = uniqueId,
                    ownerPhone = myPhone,
                    chatPartnerPhone = partner.phone,
                    fromPhone = myPhone,
                    toPhone = partner.phone,
                    text = "[Rasm]",
                    ts = ts,
                    delivered = false,
                    type = "image",
                    duration = 0.0,
                    wavBase64 = base64Image,
                    groupId = groupId,
                    replyToId = replyToId,
                    replyToPreviewText = replyToPreviewText,
                    replyToIsMine = replyToIsMine
                )

                messageDao.insertMessage(imageMsg)
                com.example.util.SoundSynthesizer.playSound(getApplication(), true)
                
                val partnerPhoneWithPlus = partner.phone
                val cleanPartnerPhone = partnerPhoneWithPlus.replace("+", "").trim()
                val localAccounts = sessionManager.getActiveAccounts()
                val isPartnerLocal = localAccounts.contains(cleanPartnerPhone)

                if (isPartnerLocal && cleanPartnerPhone != myPhone.replace("+", "").trim()) {
                    // See the text-message send path for why this MUST get a fresh id.
                    val partnerLocalMsg = imageMsg.copy(
                        id = UUID.randomUUID().toString(),
                        ownerPhone = partnerPhoneWithPlus,
                        chatPartnerPhone = myPhone,
                        delivered = true
                    )
                    messageDao.insertMessage(partnerLocalMsg)
                    
                    val myDetails = sessionManager.getAccountDetails(myPhone)
                    val myNameVal = myDetails?.name ?: myPhone
                    val myUsernameVal = myDetails?.username ?: ""
                    val myAvatarVal = myDetails?.avatar ?: ""
                    
                    val partnerExistingSelf = chatPartnerDao.getPartner(partnerPhoneWithPlus, myPhone)
                    val unreadIncrement = if (partnerExistingSelf != null) partnerExistingSelf.unreadCount + 1 else 1
                    
                    chatPartnerDao.insertPartner(
                        ChatPartnerEntity(
                            ownerPhone = partnerPhoneWithPlus,
                            phone = myPhone,
                            name = myNameVal,
                            username = myUsernameVal,
                            avatar = myAvatarVal,
                            lastMsg = "[Rasm]",
                            unreadCount = unreadIncrement,
                            online = true,
                            lastMsgTimestamp = ts
                        )
                    )
                }

                chatPartnerDao.insertPartner(
                    ChatPartnerEntity(
                        ownerPhone = myPhone,
                        phone = partner.phone,
                        name = partner.name,
                        username = partner.username,
                        avatar = partner.avatar,
                        lastMsg = "[Rasm]",
                        unreadCount = 0,
                        online = partner.online,
                        lastMsgTimestamp = ts
                    )
                )

                launch(Dispatchers.IO) {
                    try {
                        if (isPartnerBlocked(partner.phone)) {
                            messageDao.insertMessage(imageMsg.copy(delivered = true))
                            return@launch
                        }
                        val api = RetrofitClient.getService(getApplication())
                        val response = api.sendMessage(
                            SendMessageRequest(
                                from_phone = myPhone,
                                to_phone = partner.phone,
                                text = base64Image,
                                msg_id = uniqueId,
                                timestamp = ts.toDouble() / 1000.0,
                                type = "image",
                                duration = 0.0
                            )
                        )
                        if (response.isSuccessful) {
                            // See note in sendMessage(): don't reset ts on delivery, it breaks ordering.
                            messageDao.insertMessage(imageMsg.copy(delivered = true))
                        }
                    } catch (e: Exception) {
                        Log.e("MainViewModel", "Image send payload error", e)
                    } finally {
                        sendingMessageIds.remove(uniqueId)
                    }
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Image send general error", e)
            }
        }
    }

    // SEARCH ACTIONS
    fun setSearchQuery(query: String) {
        _searchQuery.value = query
        searchRequestJob?.cancel()
        if (query.isBlank()) {
            _searchResults.value = emptyList()
            _isSearchLoading.value = false
            return
        }
        _searchResults.value = emptyList()
        _isSearchLoading.value = true
        // Debounce typing and cancel stale requests to avoid repeated list refreshes.
        searchRequestJob = viewModelScope.launch {
            delay(280)
            val requestedQuery = query.trim()
            try {
                val response = withContext(Dispatchers.IO) {
                    RetrofitClient.getService(getApplication()).searchUser(requestedQuery)
                }
                if (requestedQuery == _searchQuery.value.trim() &&
                    response.isSuccessful && response.body() != null
                ) {
                    _searchResults.value = response.body()!!.results
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("MainViewModel", "Search query failure", e)
                if (requestedQuery == _searchQuery.value.trim()) {
                    _searchResults.value = emptyList()
                }
            } finally {
                if (requestedQuery == _searchQuery.value.trim()) {
                    _isSearchLoading.value = false
                }
            }
        }
    }

    fun clickSearchResult(profile: ProfileObj, closeSearchScreen: Boolean = true) {
        // Add to history
        val currentHist = _searchHistory.value.toMutableList()
        currentHist.removeAll { it.phone == profile.phone }
        currentHist.add(0, profile)
        _searchHistory.value = currentHist.take(10)

        // Convert to chat partner Entity
        val partner = ChatPartnerEntity(
            ownerPhone = _myPhone.value,
            phone = profile.phone,
            name = profile.name,
            username = profile.username,
            avatar = profile.avatar ?: "",
            lastMsg = "",
            unreadCount = 0,
            online = false,
            lastMsgTimestamp = 0L
        )
        // The full-screen search removes its own stack entry; the Home inline search does not.
        if (closeSearchScreen) popScreen()
        openChatThread(partner)
        resetSearchState()
    }

    private suspend fun processOfflineQueue() {
        try {
            val undelivered = messageDao.getUndeliveredMessages().filter { !sendingMessageIds.contains(it.id) }
            if (undelivered.isEmpty()) return
            val api = RetrofitClient.getService(getApplication())
            undelivered.forEach { msg ->
                if (sendingMessageIds.add(msg.id)) {
                    try {
                        val response = api.sendMessage(
                            SendMessageRequest(
                                from_phone = msg.fromPhone,
                                to_phone = msg.toPhone,
                                text = msg.wavBase64 ?: msg.text,
                                msg_id = msg.id,
                                timestamp = System.currentTimeMillis().toDouble() / 1000.0,
                                type = msg.type,
                                duration = msg.duration
                            )
                        )
                        if (response.isSuccessful) {
                            // Don't touch ts here either — see the note in sendMessage(). This retry
                            // loop can confirm several queued messages in one pass, and resetting each
                            // one's ts independently (in whatever order their network calls finished)
                            // was the biggest remaining source of messages/photos reshuffling.
                            messageDao.updateDeliveryStatus(msg.id, true)
                        }
                    } catch (e: Exception) {
                        // ignore
                    } finally {
                        sendingMessageIds.remove(msg.id)
                    }
                }
            }
        } catch (e: Exception) {
            // silent ignore
        }
    }

    // POLLING ENGINE
    // Class-level (not local) so other actions — like a successful profile save — can push this
    // forward and re-open a short grace window on the "is my device still registered?" check, as a
    // defense-in-depth safety net in case the server round-trip momentarily drops device registration.
    @Volatile private var pollingStartedAt = 0L
    @Volatile private var knownDeviceIds: Set<String>? = null

    private fun startPolling() {
        if (pollingJob != null && pollingJob?.isActive == true) return
        pollingStartedAt = System.currentTimeMillis()
        knownDeviceIds = null
        pollingJob = viewModelScope.launch(Dispatchers.IO) {
            val myPhone = sessionManager.getPhone() ?: ""
            if (myPhone.isEmpty()) return@launch

            // Continuous status heartbeat loop: tells the server "I'm still here" and checks for
            // spam/deletion every 5 seconds — relaxed from 1s since this only drives presence/spam
            // status (comfortably inside the server's 15s online threshold either way), not message
            // delivery, so halving its frequency is a free reduction in background CPU/network wake-ups
            // with no visible difference. The device-list check (getDevices) runs even less often,
            // once every ~5 of these ticks (~25 seconds).
            launch {
                var heartbeatTickCount = 0
                while (true) {
                    try {
                        val api = RetrofitClient.getService(getApplication())
                        api.heartbeat(HeartbeatRequest(myPhone))
                        
                        // Check own spam/deleted status during heartbeat
                        val checkRes = api.checkUser(CheckUserRequest(myPhone))
                        if (checkRes.isSuccessful && checkRes.body() != null) {
                            val statusRes = checkRes.body()!!.status
                            if (statusRes == "deleted") {
                                launch(Dispatchers.Main) {
                                    logout()
                                    android.widget.Toast.makeText(getApplication(), "Ushbu hisob admin tomonidan o'chirib tashlandi!", android.widget.Toast.LENGTH_LONG).show()
                                }
                            } else if (statusRes == "spam" || statusRes == "active") {
                                _myStatus.value = statusRes
                            }
                        }
                        
                        // Device list check — every ~5 ticks (~25s) instead of every tick, and
                        // skipped for the first few seconds after login/switch (initializeDevicesList
                        // may not have reached the server yet, which would otherwise cause a false
                        // "kicked out" right after signing in). This also keeps _simulatedDevices —
                        // what the Linked Devices screen actually renders — live: before, that list
                        // was only ever populated once at login, so a device linked/unlinked while
                        // this device stayed open wouldn't show up until the app was restarted.
                        heartbeatTickCount++
                        if (heartbeatTickCount % 5 == 0 && System.currentTimeMillis() - pollingStartedAt > 6000) {
                            val currentDeviceId = sessionManager.getDeviceInstallId()
                            val devRes = api.getDevices(myPhone)
                            if (devRes.isSuccessful && devRes.body() != null) {
                                val apiDevices = devRes.body()!!.devices
                                val deviceIds = apiDevices.map { it.id }.toSet()
                                val stillExists = deviceIds.contains(currentDeviceId)
                                if (!stillExists) {
                                    launch(Dispatchers.Main) {
                                        logout()
                                        android.widget.Toast.makeText(getApplication(), "Seans faol qurilmalar ro'yxatidan o'chirildi!", android.widget.Toast.LENGTH_LONG).show()
                                    }
                                } else {
                                    launch(Dispatchers.Main) {
                                        _simulatedDevices.value = mapApiDevicesToDeviceObjs(apiDevices, currentDeviceId)
                                    }

                                    // "Is this you?" belongs on the OLD/already-open devices, not on the
                                    // device that's currently the one logging in — asking a device that
                                    // just logged in whether it recognizes itself makes no sense. Each
                                    // already-running session keeps its own snapshot of device IDs it has
                                    // seen; the first time a session notices an ID that wasn't there a
                                    // moment ago (and isn't itself), that's a genuinely new device, so it
                                    // surfaces the banner locally.
                                    val previouslyKnown = knownDeviceIds
                                    if (previouslyKnown != null) {
                                        val newlyAppeared = deviceIds - previouslyKnown - currentDeviceId
                                        if (newlyAppeared.isNotEmpty()) {
                                            launch(Dispatchers.Main) {
                                                _showNewDeviceConnectedBanner.value = true
                                            }
                                        }
                                    }
                                    knownDeviceIds = deviceIds
                                }
                            }
                        }
                    } catch (e: Exception) {
                        // ignore
                    }
                    syncReadReceipts()
                    checkAccountStillExistsOnServerThrottled()
                    delay(5000)
                }
            }

            var tickCount = 0

            while (true) {
                try {
                    val api = RetrofitClient.getService(getApplication())

                    // Try processing undelivered messages from offline outbox queue
                    processOfflineQueue()

                    // Poll incoming messages
                    val response = api.pollMessages(myPhone, sessionManager.getDeviceInstallId())
                    if (response.isSuccessful && response.body() != null) {
                        val messages = response.body()!!.messages
                        if (messages.isNotEmpty()) {
                            processPolledMessages(messages, myPhone)
                        }
                    }

                    // Query active chat partner's online status dynamically (every 3 seconds)
                    val activePartner = _activeChatPartner.value
                    if (activePartner != null && tickCount % 3 == 0) {
                        launch {
                            try {
                                val checkRes = api.checkUser(CheckUserRequest(activePartner.phone))
                                if (checkRes.isSuccessful && checkRes.body() != null) {
                                    val resBody = checkRes.body()!!
                                    val isDeleted = resBody.status == "deleted"
                                    val serverProfile = resBody.profile
                                    val isOnline = if (isDeleted) false else (serverProfile?.online ?: false)
                                    val name = if (isDeleted) "Delete Account" else (serverProfile?.name ?: activePartner.name)
                                    val username = if (isDeleted) "" else (serverProfile?.username ?: activePartner.username)
                                    val avatar = if (isDeleted) "" else (serverProfile?.avatar ?: activePartner.avatar)

                                    // Only write to Room (and update the StateFlow) if something
                                    // actually changed — an unconditional write every 3 seconds fires
                                    // Room's table-invalidation for every screen observing the partner
                                    // list, forcing needless recomposition (and contributing to scroll
                                    // jank) even when nothing about the partner visibly changed.
                                    val unchanged = activePartner.name == name &&
                                        activePartner.username == username &&
                                        activePartner.avatar == avatar &&
                                        activePartner.online == isOnline
                                    if (!unchanged) {
                                        chatPartnerDao.updatePartnerProfile(myPhone, activePartner.phone, name, username, avatar, isOnline)
                                    if (_activeChatPartner.value?.phone == activePartner.phone) {
                                        _activeChatPartner.value = _activeChatPartner.value?.copy(
                                            name = name,
                                            username = username,
                                            avatar = avatar,
                                            online = isOnline
                                        )
                                    }
                                    }
                                }
                            } catch (e: Exception) {
                                // ignore
                            }
                        }
                    }

                    // Periodically refresh the online status of all chat partners (every 20 seconds)
                    tickCount++
                    if (tickCount % 20 == 0) {
                        val partners = chatPartnerDao.getAllPartnersList(myPhone)
                        partners.forEach { partner ->
                            launch {
                                try {
                                    val checkRes = api.checkUser(CheckUserRequest(partner.phone))
                                    if (checkRes.isSuccessful && checkRes.body() != null) {
                                        val resBody = checkRes.body()!!
                                        val isDeleted = resBody.status == "deleted"
                                        val serverProfile = resBody.profile
                                        val isOnline = if (isDeleted) false else (serverProfile?.online ?: false)
                                        val name = if (isDeleted) "Delete Account" else (serverProfile?.name ?: partner.name)
                                        val username = if (isDeleted) "" else (serverProfile?.username ?: partner.username)
                                        val avatar = if (isDeleted) "" else (serverProfile?.avatar ?: partner.avatar)

                                        val unchanged2 = partner.name == name &&
                                            partner.username == username &&
                                            partner.avatar == avatar &&
                                            partner.online == isOnline
                                        if (!unchanged2) {
                                            chatPartnerDao.updatePartnerProfile(myPhone, partner.phone, name, username, avatar, isOnline)
                                            if (_activeChatPartner.value?.phone == partner.phone) {
                                                _activeChatPartner.value = _activeChatPartner.value?.copy(
                                                    name = name,
                                                    username = username,
                                                    avatar = avatar,
                                                    online = isOnline
                                                )
                                            }
                                        }
                                    }
                                } catch (e: Exception) {
                                    // ignore
                                }
                            }
                        }
                    }

                    // Periodically check for any incoming chat restore requests (every 4 seconds)
                    if (tickCount % 4 == 0) {
                        try {
                            val syncRes = api.getChatSyncStatus(myPhone)
                            if (syncRes.isSuccessful && syncRes.body() != null) {
                                val syncBody = syncRes.body()!!
                                val currentDeviceId = sessionManager.getDeviceInstallId()
                                if (syncBody.status == "requested" && syncBody.requestingDeviceId != currentDeviceId) {
                                    _syncRequestingDeviceId.value = syncBody.requestingDeviceId
                                    _showRestoreRequestedDialog.value = true
                                } else if (
                                    syncBody.status == "uploaded" &&
                                    syncBody.requestingDeviceId == currentDeviceId &&
                                    !isApplyingPushedChatShare
                                ) {
                                    // A chat share was pushed TO this exact device (Settings ->
                                    // Linked Devices -> "Chatlarni ulashish" on some other device
                                    // this account is logged into) — this device never requested
                                    // anything itself, so the dedicated restore-monitoring loop
                                    // (startMonitoringRestoreStatus) never runs for it; this is the
                                    // only place that would ever notice and download it.
                                    isApplyingPushedChatShare = true
                                    try {
                                        val downloadRes = api.downloadChatPayload(myPhone)
                                        if (downloadRes.isSuccessful && downloadRes.body() != null) {
                                            deserializeAndStoreSyncData(downloadRes.body()!!.payload)
                                            api.respondChatSync(RespondChatSyncRequest(myPhone, "completed"))
                                            withContext(Dispatchers.Main) {
                                                android.widget.Toast.makeText(getApplication(), "Boshqa qurilmadan chatlar qabul qilindi!", android.widget.Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    } finally {
                                        isApplyingPushedChatShare = false
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            // ignore
                        }
                    }

                } catch (e: Exception) {
                    Log.e("MainViewModel", "Periodic Polling Worker error", e)
                }
                delay(if (isInBackgroundMode) 6000 else 1000) // Slower while backgrounded — see isInBackgroundMode
            }
        }
    }

    private suspend fun processPolledMessages(messages: List<MessageObj>, myPhone: String) {
        var playReceiveSound = false
        messages.forEach { msg ->
            val chatPartner = msg.from

            // A locally blocked sender must not populate the inbox, chat history, unread count,
            // or notifications. Apply this before handling normal messages and sync events.
            if (chatPartner != myPhone && sessionManager.isBlocked(chatPartner)) {
                return@forEach
            }

            // Sync events (edit/delete/delete_chat) ride the normal message channel but are never
            // meant to show up as their own bubble — apply the effect locally and move on.
            if (msg.type == "edit" || msg.type == "delete" || msg.type == "delete_chat") {
                try {
                    val json = org.json.JSONObject(msg.text)
                    when (msg.type) {
                        "edit" -> {
                            val targetId = json.optString("target_id")
                            val newText = json.optString("new_text")
                            if (targetId.isNotEmpty()) {
                                messageDao.updateMessageText(targetId, newText)
                            }
                        }
                        "delete" -> {
                            val idsArray = json.optJSONArray("target_ids")
                            if (idsArray != null) {
                                val ids = (0 until idsArray.length()).map { idsArray.getString(it) }
                                if (ids.isNotEmpty()) messageDao.deleteMessagesByIds(ids)
                            }
                        }
                        "delete_chat" -> {
                            val allIds = messageDao.getAllMessagesForOwner(myPhone)
                                .filter { it.chatPartnerPhone == chatPartner }
                                .map { it.id }
                            if (allIds.isNotEmpty()) messageDao.deleteMessagesByIds(allIds)
                        }
                    }
                } catch (e: Exception) {
                    // Malformed event payload — ignore rather than let it break the whole poll cycle.
                }
                return@forEach
            }

            // A locally blocked sender must not leak new content into the conversation, unread
            // count, notifications, or local message storage. Blocking is enforced at receive time.
            if (msg.from != myPhone && sessionManager.isBlocked(msg.from)) {
                return@forEach
            }

            val openPartner = _activeChatPartner.value?.phone

            // Preserve explicit sticker type before the Base64 heuristics for older image/voice
            // payloads. A sticker is a short Unicode payload, never a binary attachment.
            val isSticker = msg.type == "sticker"
            val isImage = !isSticker && ((msg.type == "image") ||
                          msg.text.startsWith("/9j/") ||
                          msg.text.startsWith("iVBORw0KGgo"))
            val isVoice = !isSticker && !isImage && ((msg.type == "voice") ||
                          msg.text.startsWith("UklGR") ||
                          (msg.text.length > 120 && !msg.text.contains(" ") && !msg.text.contains("\n")))
            val rxType = when {
                isSticker -> "sticker"
                isImage -> "image"
                isVoice -> "voice"
                else -> "text"
            }
            val rxText = if (isImage) "[Rasm]" else if (isVoice) "[VOICE:${(msg.duration ?: 0.0).toInt()}s]" else msg.text
            val rxWav = if (isVoice || isImage) msg.text else null

            // Convert to Local Room Entity
            val isCurrentThreadOpen = (openPartner == chatPartner)
            val entity = MessageEntity(
                id = msg.id,
                ownerPhone = myPhone,
                chatPartnerPhone = chatPartner,
                fromPhone = msg.from,
                toPhone = myPhone,
                text = rxText,
                ts = if (msg.ts > 10000000000.0) msg.ts.toLong() else (msg.ts * 1000).toLong(),
                delivered = true,
                type = rxType,
                duration = msg.duration ?: 0.0,
                wavBase64 = rxWav
            )

            // Check if message is already in our DB BEFORE inserting/replacing
            val messageAlreadyExists = messageDao.getMessageById(msg.id) != null

            if (!messageAlreadyExists && msg.from != myPhone) {
                playReceiveSound = true
            }

            if (messageAlreadyExists) {
                // Already have this message locally — most commonly this IS our own message,
                // echoed back by the server during a poll. Re-inserting a freshly-reconstructed
                // `entity` here used to silently wipe out client-only fields the server was never
                // told about — groupId (photo grouping) and replyToId/replyToPreviewText (reply
                // quotes) — which is exactly why a photo group would visually "come apart" a few
                // seconds after sending, and a reply quote would flash and then vanish. Just
                // confirm delivery; leave everything else untouched.
                messageDao.updateDeliveryStatus(msg.id, true)
            } else {
                messageDao.insertMessage(entity)
            }

            // Look up existing partner in db
            val existingPartner = chatPartnerDao.getPartner(myPhone, chatPartner)
            var partnerName = chatPartner
            var partnerUsername = ""
            var partnerAvatar = ""

            // Attempt to fetch name/username from server if not cached locally or avatar is missing
            if (existingPartner == null || existingPartner.name == chatPartner || existingPartner.avatar.isEmpty()) {
                try {
                    val api = RetrofitClient.getService(getApplication())
                    val checkRes = api.checkUser(CheckUserRequest(chatPartner))
                    if (checkRes.isSuccessful && checkRes.body()?.profile != null) {
                        val prof = checkRes.body()!!.profile!!
                        partnerName = prof.name
                        partnerUsername = prof.username
                        partnerAvatar = prof.avatar ?: ""
                    }
                } catch (e: Exception) {
                    // fallback
                }
            } else {
                partnerName = existingPartner.name
                partnerUsername = existingPartner.username
                partnerAvatar = existingPartner.avatar
            }

            // Notification rules (in order):
            //  - Never for a message we already have, our own echo, or the "Saved Messages" self-chat.
            //  - Never for the exact chat currently open on screen.
            //  - If the app is backgrounded: always notify otherwise.
            //  - If the app is in the foreground: only notify when the person is actually inside a
            //    DIFFERENT chat right now — browsing the chat list (or any other non-chat screen)
            //    while in the app should stay quiet, since they'll see the update in the list itself.
            val topScreen = _screenStack.value.lastOrNull()
            val isInsideAnyChatScreen = topScreen == AppScreen.CHAT
            val shouldNotify = !messageAlreadyExists && msg.from != myPhone && chatPartner != myPhone &&
                !isCurrentThreadOpen && (isInBackgroundMode || isInsideAnyChatScreen)
            if (shouldNotify) {
                com.example.util.NotificationHelper.showMessageNotification(
                    context = getApplication(),
                    senderPhone = chatPartner,
                    senderName = partnerName,
                    senderAvatarBase64 = partnerAvatar,
                    messageType = rxType,
                    messageText = rxText
                )
            }

            val freshPartner = if (existingPartner != null) {
                existingPartner.copy(
                    name = partnerName,
                    username = partnerUsername,
                    avatar = partnerAvatar,
                    lastMsg = if (rxType == "voice") "[Ovozli xabar]" else rxText,
                    unreadCount = if (isCurrentThreadOpen || chatPartner == myPhone) {
                        0
                    } else if (messageAlreadyExists) {
                        existingPartner.unreadCount
                    } else {
                        existingPartner.unreadCount + 1
                    },
                    online = existingPartner.online,
                    lastMsgTimestamp = maxOf(existingPartner.lastMsgTimestamp, entity.ts)
                )
            } else {
                ChatPartnerEntity(
                    ownerPhone = myPhone,
                    phone = chatPartner,
                    name = partnerName,
                    username = partnerUsername,
                    avatar = partnerAvatar,
                    lastMsg = if (rxType == "voice") "[Ovozli xabar]" else rxText,
                    unreadCount = if (isCurrentThreadOpen || chatPartner == myPhone) {
                        0
                    } else if (messageAlreadyExists) {
                        0
                    } else {
                        1
                    },
                    online = false,
                    lastMsgTimestamp = entity.ts
                )
            }

            chatPartnerDao.insertPartner(freshPartner)
        }
        if (playReceiveSound) {
            com.example.util.SoundSynthesizer.playSound(getApplication(), false)
        }
    }

    // MIC / VOICE RECORDING METHODS
    private var recordingStartedAtMs = 0L

    private fun releaseAudioRecorder(stopRecording: Boolean) {
        val recorder = mediaRecorder
        mediaRecorder = null
        if (recorder != null) {
            if (stopRecording) {
                try {
                    recorder.stop()
                } catch (e: Exception) {
                    Log.w("MainViewModel", "Recorder stop failed; releasing anyway", e)
                }
            }
            try {
                recorder.reset()
            } catch (_: Exception) {
                // An invalid recorder state is possible after prepare/start failures.
            }
            try {
                recorder.release()
            } catch (e: Exception) {
                Log.w("MainViewModel", "Recorder release failed", e)
            }
        }
    }

    private fun resetRecordingUi() {
        _isRecording.value = false
        _recordingLocked.value = false
        _recordingDurationSec.value = 0
        _waveformBars.value = List(30) { 4 }
        recordingTimerJob?.cancel()
        recordingTimerJob = null
        recordingStartedAtMs = 0L
    }

    fun startAudioRecording() {
        if (_isRecording.value || mediaRecorder != null) return
        if (sessionManager.getPhone().isNullOrEmpty()) return

        val context: Context = getApplication()
        resetRecordingUi()
        recordingAmplitudeHistory.clear()

        val file = File(context.cacheDir, "rec_${System.currentTimeMillis()}.mp4")
        recordingFile = file
        try {
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mediaRecorder = recorder
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }

            recordingStartedAtMs = android.os.SystemClock.elapsedRealtime()
            _isRecording.value = true
            recordingTimerJob = viewModelScope.launch {
                while (_isRecording.value) {
                    delay(100)
                    if (!_isRecording.value) break
                    val elapsedMs = android.os.SystemClock.elapsedRealtime() - recordingStartedAtMs
                    _recordingDurationSec.value = (elapsedMs / 100L).toInt()

                    val amp = try {
                        mediaRecorder?.maxAmplitude ?: 0
                    } catch (_: Exception) {
                        0
                    }
                    val scale = amp.coerceIn(0, 32767).toFloat() / 32767f
                    val level = (4 + scale * 32).toInt().coerceIn(4, 36)
                    recordingAmplitudeHistory.add(level)
                    _waveformBars.value = recordingAmplitudeHistory.takeLast(30).let { recent ->
                        List(30 - recent.size) { 4 } + recent
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("MainViewModel", "Failed to start MediaRecorder", e)
            releaseAudioRecorder(stopRecording = false)
            resetRecordingUi()
            recordingFile?.delete()
            recordingFile = null
            recordingAmplitudeHistory.clear()
        }
    }

    fun lockAudioRecording() {
        if (_isRecording.value) _recordingLocked.value = true
    }

    fun cancelAudioRecording() {
        resetRecordingUi()
        releaseAudioRecorder(stopRecording = true)
        recordingFile?.delete()
        recordingFile = null
        recordingAmplitudeHistory.clear()
    }

    fun stopAndSubmitAudio() {
        val startedAt = recordingStartedAtMs
        val duration = if (startedAt > 0L) {
            (android.os.SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L) / 1000.0
        } else {
            _recordingDurationSec.value.toDouble() / 10.0
        }

        val history = recordingAmplitudeHistory.toList()
        val file = recordingFile
        recordingFile = null
        resetRecordingUi()
        releaseAudioRecorder(stopRecording = true)
        recordingAmplitudeHistory.clear()

        val partner = _activeChatPartner.value
        val myPhone = sessionManager.getPhone()

        if (file == null || !file.exists() || partner == null || myPhone.isNullOrEmpty()) {
            file?.delete()
            return
        }

        if (isSpamBlockedForPartner(partner.phone)) {
            android.widget.Toast.makeText(
                getApplication(),
                "Sizda cheklov (spam) mavjud. Sizga birinchi bo'lib xabar yubormagan begona foydalanuvchiga xabar yo'llay olmaysiz.",
                android.widget.Toast.LENGTH_LONG
            ).show()
            file.delete()
            return
        }

        if (duration < 1.0) {
            file.delete()
            return
        }

        viewModelScope.launch {
            val base64Wav = try {
                withContext(Dispatchers.IO) {
                    Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Could not read recorded audio", e)
                return@launch
            } finally {
                file.delete()
            }

            val uniqueId = UUID.randomUUID().toString()
            val ts = System.currentTimeMillis()

            sendingMessageIds.add(uniqueId)

            // Downsample the full captured history to a fixed 40 points so every voice bubble's
            // waveform is a consistent width regardless of how long the recording was.
            val targetBars = 40
            val waveformString = if (history.isEmpty()) {
                null
            } else {
                (0 until targetBars).joinToString(",") { i ->
                    val start = (i * history.size) / targetBars
                    val end = (((i + 1) * history.size) / targetBars).coerceAtLeast(start + 1).coerceAtMost(history.size)
                    val slice = history.subList(start, end)
                    (slice.sum() / slice.size).toString()
                }
            }
            val voiceMsg = MessageEntity(
                id = uniqueId,
                ownerPhone = myPhone,
                chatPartnerPhone = partner.phone,
                fromPhone = myPhone,
                toPhone = partner.phone,
                text = "[VOICE:${duration.toInt()}s]",
                ts = ts,
                delivered = false,
                type = "voice",
                duration = duration,
                wavBase64 = base64Wav,
                waveformData = waveformString
            )

            messageDao.insertMessage(voiceMsg)
            com.example.util.SoundSynthesizer.playSound(getApplication(), true)
            
            val partnerPhoneWithPlus = partner.phone
            val cleanPartnerPhone = partnerPhoneWithPlus.replace("+", "").trim()
            val localAccounts = sessionManager.getActiveAccounts()
            val isPartnerLocal = localAccounts.contains(cleanPartnerPhone)

            if (isPartnerLocal && cleanPartnerPhone != myPhone.replace("+", "").trim()) {
                // See the text-message send path for why this MUST get a fresh id.
                val partnerLocalMsg = voiceMsg.copy(
                    id = UUID.randomUUID().toString(),
                    ownerPhone = partnerPhoneWithPlus,
                    chatPartnerPhone = myPhone,
                    delivered = true
                )
                messageDao.insertMessage(partnerLocalMsg)
                
                val myDetails = sessionManager.getAccountDetails(myPhone)
                val myNameVal = myDetails?.name ?: myPhone
                val myUsernameVal = myDetails?.username ?: ""
                val myAvatarVal = myDetails?.avatar ?: ""
                
                val partnerExistingSelf = chatPartnerDao.getPartner(partnerPhoneWithPlus, myPhone)
                val unreadIncrement = if (partnerExistingSelf != null) partnerExistingSelf.unreadCount + 1 else 1
                
                chatPartnerDao.insertPartner(
                    ChatPartnerEntity(
                        ownerPhone = partnerPhoneWithPlus,
                        phone = myPhone,
                        name = myNameVal,
                        username = myUsernameVal,
                        avatar = myAvatarVal,
                        lastMsg = "[Ovozli xabar]",
                        unreadCount = unreadIncrement,
                        online = true,
                        lastMsgTimestamp = ts
                    )
                )
            }

            chatPartnerDao.insertPartner(
                ChatPartnerEntity(
                    ownerPhone = myPhone,
                    phone = partner.phone,
                    name = partner.name,
                    username = partner.username,
                    avatar = partner.avatar,
                    lastMsg = "[Ovozli xabar]",
                    unreadCount = 0,
                    online = partner.online,
                    lastMsgTimestamp = ts
                )
            )

            // Upload voice message bytes to Python backend via Base64 string payload
            try {
                if (isPartnerBlocked(partner.phone)) {
                    messageDao.insertMessage(voiceMsg.copy(delivered = true))
                    return@launch
                }
                try {
                    val api = RetrofitClient.getService(getApplication())
                    val response = api.sendMessage(
                        SendMessageRequest(
                            from_phone = myPhone,
                            to_phone = partner.phone,
                            text = base64Wav, // text contains voice base64 WAV payload
                            msg_id = uniqueId,
                            timestamp = ts.toDouble() / 1000.0,
                            type = "voice",
                            duration = duration
                        )
                    )
                    if (response.isSuccessful) {
                        // See note in sendMessage(): don't reset ts on delivery, it breaks ordering.
                        messageDao.insertMessage(voiceMsg.copy(delivered = true))
                    }
                } catch (e: Exception) {
                    Log.e("MainViewModel", "Voice file upload failure", e)
                }
            } finally {
                sendingMessageIds.remove(uniqueId)
            }
        }
    }

    /**
     * Releases the currently active voice player and its cache file.
     *
     * MediaPlayer callbacks are delivered on the Looper of the thread where the player was
     * created (the main thread in this class), so this helper is called only from the main thread.
     */
    private fun releaseVoicePlayback() {
        playbackProgressJob?.cancel()
        playbackProgressJob = null

        val player = mediaPlayer
        mediaPlayer = null
        try {
            player?.release()
        } catch (e: Exception) {
            Log.w("MainViewModel", "Voice player release failed", e)
        }

        playbackTempFile?.delete()
        playbackTempFile = null
        _isPlayingId.value = null
        _playbackProgress.value = 0f
    }

    /**
     * Completes playback only when the callback belongs to the latest request. Old async
     * preparations may finish after the user has already selected another message.
     */
    private fun finishVoicePlayback(
        player: MediaPlayer,
        tempFile: File,
        requestGeneration: Long
    ) {
        if (requestGeneration != voicePlaybackGeneration || mediaPlayer !== player) {
            try {
                player.release()
            } catch (_: Exception) {
            }
            tempFile.delete()
            return
        }

        mediaPlayer = null
        if (playbackTempFile === tempFile) {
            playbackTempFile = null
        }
        try {
            player.release()
        } catch (e: Exception) {
            Log.w("MainViewModel", "Voice player release failed", e)
        }
        tempFile.delete()

        playbackProgressJob?.cancel()
        playbackProgressJob = null
        _isPlayingId.value = null
        _playbackProgress.value = 0f
    }

    fun playRecordedVoice(msgId: String, base64Wav: String) {
        // Treat taps during preparation exactly like taps during playback: the same message
        // cancels the pending request; a different message replaces it.
        val togglingOff = _isPlayingId.value == msgId
        voicePlaybackGeneration += 1L
        val requestGeneration = voicePlaybackGeneration
        releaseVoicePlayback()
        if (togglingOff) return

        _isPlayingId.value = msgId

        viewModelScope.launch(Dispatchers.IO) {
            var tempPlayingFile: File? = null
            try {
                val bytes = Base64.decode(base64Wav, Base64.DEFAULT)
                val context: Context = getApplication()
                val preparedFile = File.createTempFile(
                    "playing_voice_${msgId}_",
                    ".mp4",
                    context.cacheDir
                )
                tempPlayingFile = preparedFile
                preparedFile.writeBytes(bytes)
                withContext(Dispatchers.Main) {
                    // The user may have tapped another voice message while Base64 decoding or
                    // disk I/O was in progress. Never allow an old request to replace the new one.
                    if (requestGeneration != voicePlaybackGeneration) {
                        preparedFile.delete()
                        return@withContext
                    }

                    val player = MediaPlayer()
                    mediaPlayer = player
                    playbackTempFile = preparedFile

                    player.setOnPreparedListener { preparedPlayer ->
                        if (requestGeneration != voicePlaybackGeneration ||
                            mediaPlayer !== preparedPlayer
                        ) {
                            finishVoicePlayback(preparedPlayer, preparedFile, requestGeneration)
                            return@setOnPreparedListener
                        }

                        try {
                            preparedPlayer.start()
                            val totalDurationMs = preparedPlayer.duration.coerceAtLeast(1)
                            playbackProgressJob?.cancel()
                            playbackProgressJob = viewModelScope.launch {
                                // Ten updates per second are smooth enough for the progress UI
                                // without needlessly invalidating the chat composition 20 times/s.
                                while (
                                    requestGeneration == voicePlaybackGeneration &&
                                    _isPlayingId.value == msgId &&
                                    mediaPlayer === preparedPlayer
                                ) {
                                    val positionMs = try {
                                        preparedPlayer.currentPosition
                                    } catch (_: Exception) {
                                        0
                                    }
                                    _playbackProgress.value =
                                        (positionMs.toFloat() / totalDurationMs.toFloat())
                                            .coerceIn(0f, 1f)
                                    delay(100)
                                }
                            }
                        } catch (e: Exception) {
                            Log.e("MainViewModel", "Could not start voice playback", e)
                            finishVoicePlayback(preparedPlayer, preparedFile, requestGeneration)
                        }
                    }

                    player.setOnCompletionListener { completedPlayer ->
                        finishVoicePlayback(completedPlayer, preparedFile, requestGeneration)
                    }

                    player.setOnErrorListener { failedPlayer, what, extra ->
                        Log.e(
                            "MainViewModel",
                            "Voice playback failed (what=$what, extra=$extra)"
                        )
                        finishVoicePlayback(failedPlayer, preparedFile, requestGeneration)
                        true
                    }

                    // prepare() blocks the main thread until the media is ready. prepareAsync()
                    // keeps chat scrolling and navigation responsive while the file is prepared.
                    player.setDataSource(preparedFile.absolutePath)
                    player.prepareAsync()
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Could not prepare voice playback", e)
                tempPlayingFile?.delete()
                withContext(Dispatchers.Main) {
                    if (requestGeneration == voicePlaybackGeneration) {
                        releaseVoicePlayback()
                    }
                }
            }
        }
    }

    // LOGIN 2FA FLOW
    private val _loginTwoFactorInput = MutableStateFlow("")
    val loginTwoFactorInput: StateFlow<String> = _loginTwoFactorInput.asStateFlow()

    private val _loginTwoFactorError = MutableStateFlow("")
    val loginTwoFactorError: StateFlow<String> = _loginTwoFactorError.asStateFlow()

    private val _twoFactorPassOnServer = MutableStateFlow("")
    val twoFactorPassOnServer: StateFlow<String> = _twoFactorPassOnServer.asStateFlow()

    private val _showNewDeviceConnectedBanner = MutableStateFlow(false)
    val showNewDeviceConnectedBanner: StateFlow<Boolean> = _showNewDeviceConnectedBanner.asStateFlow()

    // CHAT SYNC / BACKUP RESTORE STATES
    private val _showRestoreDialog = MutableStateFlow(false)
    val showRestoreDialog: StateFlow<Boolean> = _showRestoreDialog.asStateFlow()

    private val _showRestoreRequestedDialog = MutableStateFlow(false)
    val showRestoreRequestedDialog: StateFlow<Boolean> = _showRestoreRequestedDialog.asStateFlow()

    private val _syncRequestingDeviceId = MutableStateFlow("")
    val syncRequestingDeviceId: StateFlow<String> = _syncRequestingDeviceId.asStateFlow()

    fun dismissRestoreDialog() {
        _showRestoreDialog.value = false
    }

    fun dismissRestoreRequestedDialog() {
        _showRestoreRequestedDialog.value = false
    }

    // Serializes local messages and partners to a custom JSON string
    private suspend fun serializeSyncData(ownerPhone: String): String {
        val messages = db.messageDao().getAllMessagesForOwner(ownerPhone)
        val partners = db.chatPartnerDao().getAllPartnersForOwner(ownerPhone)
        val sb = java.lang.StringBuilder()
        sb.append("{")
        
        sb.append("\"partners\":[")
        partners.forEachIndexed { idx, p ->
            sb.append("{")
            sb.append("\"ownerPhone\":\"${escapeJson(p.ownerPhone)}\",")
            sb.append("\"phone\":\"${escapeJson(p.phone)}\",")
            sb.append("\"name\":\"${escapeJson(p.name)}\",")
            sb.append("\"username\":\"${escapeJson(p.username)}\",")
            sb.append("\"avatar\":\"${escapeJson(p.avatar)}\",")
            sb.append("\"lastMsg\":\"${escapeJson(p.lastMsg)}\",")
            sb.append("\"lastMsgTimestamp\":${p.lastMsgTimestamp},")
            sb.append("\"unreadCount\":${p.unreadCount},")
            sb.append("\"online\":${p.online}")
            sb.append("}")
            if (idx < partners.size - 1) sb.append(",")
        }
        sb.append("],")
        
        sb.append("\"messages\":[")
        messages.forEachIndexed { idx, m ->
            sb.append("{")
            sb.append("\"id\":\"${escapeJson(m.id)}\",")
            sb.append("\"ownerPhone\":\"${escapeJson(m.ownerPhone)}\",")
            sb.append("\"chatPartnerPhone\":\"${escapeJson(m.chatPartnerPhone)}\",")
            sb.append("\"fromPhone\":\"${escapeJson(m.fromPhone)}\",")
            sb.append("\"toPhone\":\"${escapeJson(m.toPhone)}\",")
            sb.append("\"text\":\"${escapeJson(m.text)}\",")
            sb.append("\"type\":\"${escapeJson(m.type)}\",")
            sb.append("\"wavBase64\":\"${escapeJson(m.wavBase64 ?: "")}\",")
            sb.append("\"duration\":${m.duration},")
            sb.append("\"ts\":${m.ts},")
            sb.append("\"delivered\":${if (m.delivered) 1 else 0}")
            sb.append("}")
            if (idx < messages.size - 1) sb.append(",")
        }
        sb.append("]")
        
        sb.append("}")
        return sb.toString()
    }

    private fun escapeJson(s: String): String {
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t")
    }

    // Deserializes custom JSON string and inserts everything into Room local database
    private suspend fun deserializeAndStoreSyncData(jsonStr: String) {
        if (jsonStr.isEmpty()) return
        try {
            val root = org.json.JSONObject(jsonStr)
            
            val partnersArray = root.optJSONArray("partners")
            if (partnersArray != null) {
                val partnerDao = db.chatPartnerDao()
                for (i in 0 until partnersArray.length()) {
                    val obj = partnersArray.getJSONObject(i)
                    val partner = com.example.data.local.ChatPartnerEntity(
                        ownerPhone = obj.getString("ownerPhone"),
                        phone = obj.getString("phone"),
                        name = obj.getString("name"),
                        username = obj.getString("username"),
                        avatar = obj.optString("avatar"),
                        lastMsg = obj.getString("lastMsg"),
                        lastMsgTimestamp = obj.getLong("lastMsgTimestamp"),
                        unreadCount = obj.getInt("unreadCount"),
                        online = obj.getBoolean("online")
                    )
                    partnerDao.insertPartner(partner)
                }
            }
            
            val messagesArray = root.optJSONArray("messages")
            if (messagesArray != null) {
                val messageDao = db.messageDao()
                for (i in 0 until messagesArray.length()) {
                    val obj = messagesArray.getJSONObject(i)
                    val message = com.example.data.local.MessageEntity(
                        id = obj.getString("id"),
                        ownerPhone = obj.getString("ownerPhone"),
                        chatPartnerPhone = obj.getString("chatPartnerPhone"),
                        fromPhone = obj.getString("fromPhone"),
                        toPhone = obj.optString("toPhone").ifEmpty { "" },
                        text = obj.getString("text"),
                        type = obj.getString("type"),
                        wavBase64 = obj.optString("wavBase64").ifEmpty { null },
                        duration = obj.optDouble("duration", 0.0),
                        ts = obj.getLong("ts"),
                        delivered = obj.getInt("delivered") == 1
                    )
                    messageDao.insertMessage(message)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun requestChatRestore() {
        _showRestoreDialog.value = false
        _isNetworkLoading.value = true
        _networkErrorText.value = ""
        viewModelScope.launch {
            try {
                val api = RetrofitClient.getService(getApplication())
                val fullPhone = getFullPhone()
                val currentDeviceId = sessionManager.getDeviceInstallId()
                
                val res = api.requestChatSync(RequestChatSyncRequest(fullPhone, currentDeviceId))
                if (res.isSuccessful) {
                    startMonitoringRestoreStatus()
                } else {
                    _isNetworkLoading.value = false
                    withContext(Dispatchers.Main) {
                        android.widget.Toast.makeText(getApplication(), "Sinxronizatsiya so'rovida xatolik", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                _isNetworkLoading.value = false
            }
        }
    }

    private fun startMonitoringRestoreStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            val api = RetrofitClient.getService(getApplication())
            val fullPhone = getFullPhone()
            var secondsPassed = 0
            
            while (secondsPassed < 60) {
                try {
                    val res = api.getChatSyncStatus(fullPhone)
                    if (res.isSuccessful && res.body() != null) {
                        val status = res.body()!!.status
                        if (status == "uploaded") {
                            val downloadRes = api.downloadChatPayload(fullPhone)
                            if (downloadRes.isSuccessful && downloadRes.body() != null) {
                                val payload = downloadRes.body()!!.payload
                                deserializeAndStoreSyncData(payload)
                                api.respondChatSync(RespondChatSyncRequest(fullPhone, "completed"))
                                
                                withContext(Dispatchers.Main) {
                                    _isNetworkLoading.value = false
                                    android.widget.Toast.makeText(getApplication(), "Yozishmalar muvaffaqiyatli tiklandi!", android.widget.Toast.LENGTH_LONG).show()
                                }
                            } else {
                                withContext(Dispatchers.Main) {
                                    _isNetworkLoading.value = false
                                    android.widget.Toast.makeText(getApplication(), "Yuklab olishda xatolik yuz berdi", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                            break
                        } else if (status == "denied") {
                            withContext(Dispatchers.Main) {
                                _isNetworkLoading.value = false
                                android.widget.Toast.makeText(getApplication(), "Sinxronizatsiya rad etildi.", android.widget.Toast.LENGTH_LONG).show()
                            }
                            break
                        }
                    }
                } catch (e: Exception) {
                    // ignore
                }
                delay(2000)
                secondsPassed += 2
            }
            if (secondsPassed >= 60) {
                withContext(Dispatchers.Main) {
                    _isNetworkLoading.value = false
                    android.widget.Toast.makeText(getApplication(), "Sinxronizatsiya vaqti tugadi.", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Drives _isSharingChats/_shareProgress/_shareTargetDeviceName (and the globally-shown progress
    // dialog they back) around any "send my chat history somewhere" network call — used by both
    // the proactive "share to device" flow and approving an incoming restore request, so neither
    // one leaves the person staring at a settings screen with no feedback while the upload runs.
    private suspend fun runChatTransferWithProgress(targetLabel: String, upload: suspend (String) -> Boolean) {
        _shareTargetDeviceName.value = targetLabel
        _isSharingChats.value = true
        _shareProgress.value = 0f

        val myPhone = sessionManager.getPhone() ?: ""
        if (myPhone.isEmpty()) {
            _isSharingChats.value = false
            return
        }

        val payload = withContext(Dispatchers.Default) { serializeSyncData(myPhone) }
        // Rough estimate: ~250KB/s effective throughput, clamped to a 1.2s–6s range so tiny
        // histories don't finish instantly (feels broken) and huge ones don't crawl forever.
        val estimatedMs = (payload.length / 250).coerceIn(1200, 6000)

        val animationJob = viewModelScope.launch {
            val steps = 40
            for (i in 1..steps) {
                delay((estimatedMs / steps).toLong())
                // Ease toward 90% — the last 10% is reserved for confirmation the upload
                // actually succeeded, not just that time has passed.
                _shareProgress.value = (i.toFloat() / steps) * 0.9f
            }
        }

        var success = false
        try {
            success = upload(payload)
        } catch (e: Exception) {
            e.printStackTrace()
        }

        animationJob.cancel()
        _shareProgress.value = 1f
        delay(500) // let the user see the filled bar before it disappears
        _isSharingChats.value = false

        withContext(Dispatchers.Main) {
            android.widget.Toast.makeText(
                getApplication(),
                if (success) "Yozishmalar muvaffaqiyatli uzatildi!"
                else "Yozishmalarni uzatib bo'lmadi. Qaytadan urinib ko'ring.",
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }

    fun approveChatRestoreRequest(approved: Boolean) {
        _showRestoreRequestedDialog.value = false
        val requestingDeviceId = _syncRequestingDeviceId.value
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val api = RetrofitClient.getService(getApplication())
                val myPhone = sessionManager.getPhone() ?: ""
                if (myPhone.isEmpty()) return@launch

                if (approved) {
                    val requestingDeviceLabel = _simulatedDevices.value
                        .firstOrNull { it.id == requestingDeviceId }?.name ?: "boshqa qurilma"
                    runChatTransferWithProgress(requestingDeviceLabel) { payload ->
                        api.uploadChatPayload(UploadChatPayloadRequest(myPhone, payload)).isSuccessful
                    }
                } else {
                    api.respondChatSync(RespondChatSyncRequest(myPhone, "denied"))
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // "Share chats to this device" — three states in sequence:
    // 1) _pendingShareDevice != null      -> confirmation dialog is showing ("share to X, are you sure?")
    // 2) _isSharingChats == true          -> upload in progress, _shareProgress (0f..1f) drives the bar
    // 3) both null/false again            -> done (a toast reports success/failure)
    private val _pendingShareDevice = MutableStateFlow<DeviceObj?>(null)
    val pendingShareDeviceName: StateFlow<String?> = _pendingShareDevice.map { it?.name }.stateIn(
        viewModelScope, SharingStarted.Eagerly, null
    )

    private val _isSharingChats = MutableStateFlow(false)
    val isSharingChats: StateFlow<Boolean> = _isSharingChats.asStateFlow()

    private val _shareProgress = MutableStateFlow(0f)
    val shareProgress: StateFlow<Float> = _shareProgress.asStateFlow()

    private val _shareTargetDeviceName = MutableStateFlow("")
    val shareTargetDeviceName: StateFlow<String> = _shareTargetDeviceName.asStateFlow()

    // Step 1: user tapped a device in the linked-devices list — ask for confirmation first instead
    // of firing the transfer immediately.
    fun requestShareChatsToDevice(device: DeviceObj) {
        _pendingShareDevice.value = device
    }

    fun cancelShareChatsRequest() {
        _pendingShareDevice.value = null
    }

    // Step 2: user confirmed. Runs the real upload while driving a believable animated progress bar.
    fun confirmShareChatsToDevice() {
        val device = _pendingShareDevice.value ?: return
        _pendingShareDevice.value = null

        viewModelScope.launch {
            val myPhone = sessionManager.getPhone() ?: ""
            if (myPhone.isEmpty()) return@launch
            runChatTransferWithProgress(device.name) { payload ->
                // push_chat_share (not upload_chat_payload!): the target device never called
                // request_chat_sync itself, so there's no existing chat_sync row for
                // upload_chat_payload's UPDATE to match — it would silently affect zero rows and
                // nothing would ever actually be sent. push_chat_share creates the row directly,
                // addressed at this specific target device.
                val api = RetrofitClient.getService(getApplication())
                api.pushChatShare(PushChatShareRequest(myPhone, device.id, payload)).isSuccessful
            }
        }
    }



    fun dismissNewDeviceBanner() {
        _showNewDeviceConnectedBanner.value = false
    }

    // COMPLAINT SCREEN STATE
    private val _complaintText = MutableStateFlow("")
    val complaintText: StateFlow<String> = _complaintText.asStateFlow()

    // ADMIN PANEL MANAGEMENT
    private val _adminUsers = MutableStateFlow<List<AdminUser>>(emptyList())
    val adminUsers: StateFlow<List<AdminUser>> = _adminUsers.asStateFlow()

    private val _currentAdminCategory = MutableStateFlow("active") // "active", "spam", "afk", "deleted", "complaints"
    val currentAdminCategory: StateFlow<String> = _currentAdminCategory.asStateFlow()

    private val _selectedAdminUser = MutableStateFlow<AdminUser?>(null)
    val selectedAdminUser: StateFlow<AdminUser?> = _selectedAdminUser.asStateFlow()

    private val _adminSearchQuery = MutableStateFlow("")
    val adminSearchQuery: StateFlow<String> = _adminSearchQuery.asStateFlow()

    private val _allComplaints = MutableStateFlow<List<ComplaintObj>>(emptyList())
    val allComplaints: StateFlow<List<ComplaintObj>> = _allComplaints.asStateFlow()

    fun getUserId(phone: String): Int {
        return sessionManager.getUserIdForPhone(phone)
    }

    // Methods for initializing admin users dynamically
    fun initAdminMockData() {
        if (_adminUsers.value.isNotEmpty()) return
        
        // Seed mock complaints & users
        val c1 = ComplaintObj("c1", "998947778899", "Madina Sharipova", "998901234567", "Ali Valiyev", "Ronaldu haqida asossiz post qoldirmoqda!", System.currentTimeMillis() - 86400000)
        val c2 = ComplaintObj("c2", "998993216549", "Zilola Tojiya", "998931112233", "Sardor Rahimov", "Spam xabar ketma-ket yo'llamoqda.", System.currentTimeMillis() - 7200000)

        _allComplaints.value = listOf(c1, c2)

        _adminUsers.value = listOf(
            AdminUser(3000001, "998901234567", "Ali Valiyev", "ali_valiyev", "", "active"),
            AdminUser(3000002, "998931112233", "Sardor Rahimov", "sardor_r", "", "afk"),
            AdminUser(3000003, "998947778899", "Madina Sharipova", "madina_sh", "", "spam", "7 kun", listOf(c1)),
            AdminUser(3000004, "998954445566", "Dostonbek", "doston_99", "", "deleted"),
            AdminUser(3000005, "998993216549", "Zilola Tojiya", "zilola_t", "", "active", "", listOf(c2)),
            AdminUser(3000006, "998908889900", "Jahongir Olimov", "jahongir_o", "", "active"),
            AdminUser(3000007, "998712003040", "O'zbekiston Qizlari", "uzb_girls", "", "spam", "3 kun"),
            AdminUser(3000008, "998935556677", "Temur Malikov", "temur_m", "", "afk")
        )
    }

    fun setLogin2FAInput(input: String) {
        _loginTwoFactorInput.value = input
        _loginTwoFactorError.value = ""
    }

    fun setComplaintText(text: String) {
        if (text.length <= 250) {
            _complaintText.value = text
        }
    }

    fun setAdminSearchQuery(query: String) {
        _adminSearchQuery.value = query
    }

    fun setAdminCategory(cat: String) {
        _currentAdminCategory.value = cat
        _adminSearchQuery.value = ""
    }

    fun setSelectedAdminUser(user: AdminUser?) {
        _selectedAdminUser.value = user
    }

    fun submitComplaintText() {
        val partner = _activeChatPartner.value ?: return
        val text = _complaintText.value.trim()
        if (text.isEmpty()) return

        val myPhone = sessionManager.getPhone() ?: ""
        val myName = sessionManager.getName() ?: ""

        val newComplaint = ComplaintObj(
            id = UUID.randomUUID().toString(),
            targetPhone = partner.phone.replace("+",""),
            targetName = partner.name,
            reporterPhone = myPhone.replace("+",""),
            reporterName = myName,
            text = text,
            timestamp = System.currentTimeMillis()
        )

        // Add to global list
        val current = _allComplaints.value.toMutableList()
        current.add(0, newComplaint)
        _allComplaints.value = current

        // Also add to mock users if present
        val users = _adminUsers.value.map { u ->
            if (u.phone == partner.phone.replace("+","")) {
                u.copy(complaints = (u.complaints.toMutableList() + newComplaint))
            } else {
                u
            }
        }
        _adminUsers.value = users

        // Real API Call to the Server!
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val api = RetrofitClient.getService(getApplication())
                val response = api.adminSubmitComplaint(
                    AdminSubmitComplaintRequest(
                        targetPhone = partner.phone.replace("+", ""),
                        reporterPhone = myPhone.replace("+", ""),
                        text = text
                    )
                )
                if (response.isSuccessful) {
                    Log.d("MainViewModel", "Complaint successfully submitted to server.")
                } else {
                    Log.e("MainViewModel", "Failed to submit complaint: code=${response.code()}")
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Error submitting complaint to server", e)
            }
        }

        // Reset
        _complaintText.value = ""
        popScreen() // Go back from Complaint screen
    }

    fun deleteCurrentChat() {
        val partner = _activeChatPartner.value ?: return
        viewModelScope.launch {
            messageDao.deleteMessagesForPartner(_myPhone.value, partner.phone)
            chatPartnerDao.deletePartner(_myPhone.value, partner.phone)
            closeChatThread()
        }
        deleteEntireChatSynced(partner.phone)
    }

    fun isPartnerBlocked(phone: String): Boolean {
        return sessionManager.isBlocked(phone)
    }

    fun toggleBlockCurrentPartner() {
        val partner = _activeChatPartner.value ?: return
        val currentBlock = sessionManager.isBlocked(partner.phone)
        sessionManager.setBlocked(partner.phone, !currentBlock)
        
        viewModelScope.launch {
            val updated = chatPartnerDao.getPartner(_myPhone.value, partner.phone)
            if (updated != null) {
                _activeChatPartner.value = updated
            } else {
                _activeChatPartner.value = partner // Fallback
            }
        }
    }

    fun deletePartnerChatHistory(phone: String) {
        viewModelScope.launch {
            chatPartnerDao.deletePartner(_myPhone.value, phone)
            messageDao.deleteMessagesForPartner(_myPhone.value, phone)
        }
    }

    fun loadAdminRealData() {
        val myPhone = sessionManager.getPhone() ?: ""
        viewModelScope.launch {
            try {
                val api = RetrofitClient.getService(getApplication())
                val res = api.adminGetUsers(myPhone)
                if (res.isSuccessful && res.body() != null) {
                    val body = res.body()!!
                    val complaintsList = body.complaints.map { c ->
                        ComplaintObj(
                            id = c.id,
                            targetPhone = c.targetPhone,
                            targetName = c.targetName,
                            reporterPhone = c.reporterPhone,
                            reporterName = c.reporterName,
                            text = c.text,
                            timestamp = c.timestamp
                        )
                    }
                    _allComplaints.value = complaintsList

                    val userList = body.users.map { u ->
                        AdminUser(
                            id = u.id,
                            phone = u.phone,
                            name = u.name,
                            username = u.username,
                            avatar = u.avatar ?: "",
                            status = u.status,
                            spamDuration = u.spamDuration ?: "",
                            complaints = complaintsList.filter { it.targetPhone == u.phone }
                        )
                    }
                    _adminUsers.value = userList
                } else {
                    _adminUsers.value = emptyList()
                    _allComplaints.value = emptyList()
                }
            } catch (e: Exception) {
                _adminUsers.value = emptyList()
                _allComplaints.value = emptyList()
            }
        }
    }

    fun adminSpamUser(phone: String, duration: String) {
        val myPhone = sessionManager.getPhone() ?: ""
        val updated = _adminUsers.value.map { u ->
            if (u.phone == phone) {
                u.copy(status = "spam", spamDuration = duration)
            } else {
                u
            }
        }
        _adminUsers.value = updated
        _selectedAdminUser.value = updated.find { it.phone == phone }

        viewModelScope.launch {
            try {
                val api = RetrofitClient.getService(getApplication())
                api.adminUpdateStatus(myPhone, AdminUpdateStatusRequest(phone, "spam", duration))
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    fun adminUnspamUser(phone: String) {
        val myPhone = sessionManager.getPhone() ?: ""
        val updated = _adminUsers.value.map { u ->
            if (u.phone == phone) {
                u.copy(status = "active", spamDuration = "")
            } else {
                u
            }
        }
        _adminUsers.value = updated
        _selectedAdminUser.value = updated.find { it.phone == phone }

        viewModelScope.launch {
            try {
                val api = RetrofitClient.getService(getApplication())
                api.adminUpdateStatus(myPhone, AdminUpdateStatusRequest(phone, "active", ""))
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    fun adminDeleteUser(phone: String) {
        val myPhone = sessionManager.getPhone() ?: ""
        val updated = _adminUsers.value.map { u ->
            if (u.phone == phone) {
                u.copy(status = "deleted", username = "", name = "Delete Account")
            } else {
                u
            }
        }
        _adminUsers.value = updated
        _selectedAdminUser.value = updated.find { it.phone == phone }

        viewModelScope.launch {
            try {
                val api = RetrofitClient.getService(getApplication())
                api.adminUpdateStatus(myPhone, AdminUpdateStatusRequest(phone, "deleted", ""))
                
                // Update local Room entity if we chat with them
                val existing = chatPartnerDao.getPartner(_myPhone.value, phone)
                if (existing != null) {
                    chatPartnerDao.insertPartner(
                        existing.copy(
                            name = "Delete Account",
                            username = "",
                            online = false
                        )
                    )
                }
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    fun verifyTwoFactorPass(onResult: (Boolean) -> Unit) {
        val fullPhone = getFullPhone()
        val actualTwoFactor = _twoFactorPassOnServer.value.ifEmpty { sessionManager.getTwoFactorPassForUser(fullPhone) }
        val entered = _loginTwoFactorInput.value.trim().uppercase()
        
        if (entered == actualTwoFactor.uppercase()) {
            _isNetworkLoading.value = true
            viewModelScope.launch {
                try {
                    val api = RetrofitClient.getService(getApplication())
                    val userResponse = api.checkUser(CheckUserRequest(fullPhone))
                    _isNetworkLoading.value = false
                    if (userResponse.isSuccessful) {
                        val body = userResponse.body()
                        if ((body?.status == "exists" || body?.status == "active" || body?.status == "spam" || body?.status == "deleted") && body.profile != null) {
                            val prof = body.profile
                            _profileName.value = prof.name
                            _profileUsername.value = prof.username
                            sessionManager.saveSession(
                                phone = fullPhone,
                                name = prof.name,
                                username = prof.username,
                                avatar = prof.avatar ?: ""
                            )
                            val twoFactorToSave = entered
                            sessionManager.saveTwoFactorPass(twoFactorToSave)
                            sessionManager.saveTwoFactorPassForUser(fullPhone, twoFactorToSave)
                            _my2FA.value = twoFactorToSave
 
                            updateMyLocalProfileInfo()
                            
                            viewModelScope.launch {
                                try {
                                    val devRes = api.getDevices(fullPhone)
                                    if (devRes.isSuccessful && devRes.body() != null) {
                                        val devicesList = devRes.body()!!.devices
                                        val currentDeviceId = sessionManager.getDeviceInstallId()
                                        val hasOtherDevices = devicesList.any { it.id != currentDeviceId }
                                        if (hasOtherDevices) {
                                            _showRestoreDialog.value = true
                                        }
                                    }
                                } catch (e: Exception) {
                                    // ignore
                                }
                            }
                            
                            // (moved: old/other devices detect this via polling instead of self-flagging here)
                            navigateToHome(prof)
                            onResult(true)
                        } else {
                            sessionManager.saveSession(fullPhone, "", "", "")
                            updateMyLocalProfileInfo()
                            pushScreen(AppScreen.PROFILE)
                            onResult(true)
                        }
                    } else {
                        sessionManager.saveSession(fullPhone, "", "", "")
                        updateMyLocalProfileInfo()
                        pushScreen(AppScreen.PROFILE)
                        onResult(true)
                    }
                } catch (e: Exception) {
                    _isNetworkLoading.value = false
                    _loginTwoFactorError.value = "Ulanish muvaffaqiyatsiz bo'ldi"
                    onResult(false)
                }
            }
        } else {
            _loginTwoFactorError.value = "2FA parol xato!"
            onResult(false)
        }
    }

    fun updateUserDetailsGlobally(phone: String, newName: String, newUsername: String) {
        viewModelScope.launch {
            val formattedPhone = phone.replace("+", "").trim()
            val partner = chatPartnerDao.getPartner(_myPhone.value, formattedPhone)
            if (partner != null) {
                chatPartnerDao.insertPartner(partner.copy(name = newName, username = newUsername))
            }
            // Update search history
            val history = _searchHistory.value.map {
                if (it.phone.replace("+", "").trim() == formattedPhone) {
                    it.copy(name = newName, username = newUsername)
                } else {
                    it
                }
            }
            _searchHistory.value = history
            
            // Check if active open chat
            val active = _activeChatPartner.value
            if (active != null && active.phone.replace("+", "").trim() == formattedPhone) {
                _activeChatPartner.value = active.copy(name = newName, username = newUsername)
            }
        }
    }

    fun logout() {
        val currentPhone = sessionManager.getPhone()
        if (currentPhone != null) {
            val cleanPhone = currentPhone.replace("+", "").trim()
            val phoneWithPlus = if (currentPhone.startsWith("+")) currentPhone else "+$currentPhone"

            // Wipe ONLY this account's local chat data (messages + chat-partner list). Everything is
            // scoped by ownerPhone in Room, so other accounts saved on this device are untouched.
            viewModelScope.launch {
                try {
                    messageDao.deleteAllMessagesForOwner(phoneWithPlus)
                    chatPartnerDao.deleteAllPartnersForOwner(phoneWithPlus)
                    messageDao.deleteAllMessagesForOwner(cleanPhone)
                    chatPartnerDao.deleteAllPartnersForOwner(cleanPhone)
                } catch (e: Exception) {
                    Log.e("MainViewModel", "Error purging local DB on logout", e)
                }
            }

            val list = sessionManager.getActiveAccounts().toMutableList()
            list.remove(cleanPhone)
            
            sessionManager.removeAccountDetails(cleanPhone)
            
            val sharedPrefs = getApplication<android.app.Application>().getSharedPreferences("pixgram_session_prefs", android.content.Context.MODE_PRIVATE)
            sharedPrefs.edit().putString("registered_phones_list", list.joinToString(",")).apply()
            
            if (list.isNotEmpty()) {
                val nextPhone = list.first()
                sessionManager.switchAccount(nextPhone, saveCurrent = false)
                reinitializeForSwitchedUser()
                return
            }
        }
        
        sessionManager.clearSession()
        pollingJob?.cancel()
        pollingJob = null
        messageCollectionJob?.cancel()
        messageCollectionJob = null
        resetPhoneAndOtpEntry()
        _screenStack.value = listOf(AppScreen.LANGUAGE)
    }

    fun deleteMyAccount() {
        val phoneToDelete = _myPhone.value
        if (phoneToDelete.isEmpty()) return
        
        viewModelScope.launch {
            _isNetworkLoading.value = true
            try {
                val api = RetrofitClient.getService(getApplication())
                api.deleteAccount(DeleteAccountRequest(phoneToDelete))
            } catch (e: Exception) {
                // Ignore API failure and continue with local deletion
            }
            
            // Purge local database tables for this account (using both clean and plus-prefixed phones for total safety)
            val cleanPhone = phoneToDelete.replace("+", "").trim()
            val phoneWithPlus = if (phoneToDelete.startsWith("+")) phoneToDelete else "+$phoneToDelete"
            try {
                messageDao.deleteAllMessagesForOwner(phoneWithPlus)
                chatPartnerDao.deleteAllPartnersForOwner(phoneWithPlus)
                messageDao.deleteAllMessagesForOwner(cleanPhone)
                chatPartnerDao.deleteAllPartnersForOwner(cleanPhone)
            } catch (e: Exception) {
                Log.e("MainViewModel", "Error purging local DB on delete account", e)
            }
            
            // Clean local files cache recursively
            try {
                val context = getApplication<android.app.Application>()
                context.cacheDir.deleteRecursively()
                context.filesDir.deleteRecursively()
            } catch (e: Exception) {
                // Ignore
            }
            
            // Reset the locally-cached identity for this phone number (user id, 2FA, block flag) so that
            // if this same phone number is used to sign up again later, it is treated as a completely
            // fresh account (new "Foydalanuvchi ID") rather than resuming the deleted one.
            sessionManager.resetUserIdForPhone(phoneToDelete)
            sessionManager.resetUserIdForPhone(cleanPhone)

            _isNetworkLoading.value = false
            // logout() removes this account from the active-accounts list, switches to another
            // signed-in account if one exists, or fully clears the session (back to language/login
            // screen) if this was the only account — either way it never lingers in the account list.
            logout()
        }
    }

    val attachedImageUris = MutableStateFlow<List<android.net.Uri>>(emptyList())

    // Swipe-to-reply: holds the message currently being replied to (shown as a preview above the
    // composer). Cleared automatically once the reply is actually sent, or if the user cancels it.
    val replyingTo = MutableStateFlow<MessageEntity?>(null)

    fun startReply(message: MessageEntity) {
        replyingTo.value = message
    }

    fun cancelReply() {
        replyingTo.value = null
    }

    private fun replyPreviewTextFor(message: MessageEntity): String = when (message.type) {
        "image" -> "\uD83D\uDCF7 Rasm"
        "voice" -> "\uD83C\uDFA4 Ovozli xabar"
        else -> if (message.text.length > 60) message.text.take(60) + "…" else message.text
    }

    // Multi-select delete: removes the given local messages, AND tells the other side to remove
    // their copy too (a small "delete" event ridden on the normal message-send channel — see
    // sendRawMessageEvent below). If currently offline, this event is queued through the SAME
    // offline-retry path normal messages use, so it's delivered "later" automatically once back
    // online, per what was asked.
    fun deleteMessages(ids: Set<String>, partnerPhone: String? = null) {
        if (ids.isEmpty()) return
        val myPhone = sessionManager.getPhone() ?: return
        viewModelScope.launch(Dispatchers.IO) {
            messageDao.deleteMessagesByIds(ids.toList())
            if (partnerPhone != null) {
                val payload = org.json.JSONObject().apply {
                    put("target_ids", org.json.JSONArray(ids.toList()))
                }
                queueMessageEvent(myPhone, partnerPhone, "delete", payload.toString())
            }
        }
    }

    // "Butun chatni o'chirish": wipes every local message in this thread and tells the other side
    // to wipe their copy of the whole thread too.
    fun deleteEntireChatSynced(partnerPhone: String) {
        val myPhone = sessionManager.getPhone() ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val allIds = messageDao.getAllMessagesForOwner(myPhone)
                .filter { it.chatPartnerPhone == partnerPhone }
                .map { it.id }
            if (allIds.isNotEmpty()) {
                messageDao.deleteMessagesByIds(allIds)
            }
            queueMessageEvent(myPhone, partnerPhone, "delete_chat", "{}")
        }
    }

    // ── EDIT MESSAGE ────────────────────────────────────────────────────────────────────────
    val editingMessage = MutableStateFlow<MessageEntity?>(null)
    private val EDIT_WINDOW_MS = 10 * 60 * 1000L // 10 minutes, matches what was asked for

    fun canEditMessage(msg: MessageEntity, myPhone: String): Boolean =
        msg.fromPhone == myPhone && msg.type == "text" &&
            (System.currentTimeMillis() - msg.ts) <= EDIT_WINDOW_MS

    fun startEditingMessage(msg: MessageEntity) {
        editingMessage.value = msg
        _chatInputText.value = msg.text
    }

    fun cancelEditingMessage() {
        editingMessage.value = null
        _chatInputText.value = ""
    }

    fun submitEditedMessage() {
        val target = editingMessage.value ?: return
        val newText = _chatInputText.value.trim()
        if (newText.isEmpty() || newText == target.text) {
            cancelEditingMessage()
            return
        }
        val myPhone = sessionManager.getPhone() ?: return
        editingMessage.value = null
        _chatInputText.value = ""
        viewModelScope.launch(Dispatchers.IO) {
            messageDao.updateMessageText(target.id, newText)
            val payload = org.json.JSONObject().apply {
                put("target_id", target.id)
                put("new_text", newText)
            }
            queueMessageEvent(myPhone, target.chatPartnerPhone, "edit", payload.toString())
        }
    }

    // ── FORWARD MESSAGE ─────────────────────────────────────────────────────────────────────
    // Re-sends the same content (text/photo/voice) to a different chat as a brand-new message —
    // reuses whatever base64 content is already sitting locally, no re-recording/re-picking needed.
    fun forwardMessage(msg: MessageEntity, targetPartnerPhone: String) {
        val myPhone = sessionManager.getPhone() ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val newId = UUID.randomUUID().toString()
            val newTs = System.currentTimeMillis()
            val forwarded = MessageEntity(
                id = newId,
                ownerPhone = myPhone,
                chatPartnerPhone = targetPartnerPhone,
                fromPhone = myPhone,
                toPhone = targetPartnerPhone,
                text = msg.text,
                ts = newTs,
                delivered = false,
                type = msg.type,
                duration = msg.duration,
                wavBase64 = msg.wavBase64,
                waveformData = msg.waveformData
            )
            messageDao.insertMessage(forwarded)
            queueRawMessageSend(forwarded)
        }
    }

    // ── SHARED LOW-LEVEL SEND HELPERS ───────────────────────────────────────────────────────
    // Both used above to avoid depending on ApiService's exact request/response shapes (unknown
    // at the time these were written) — talks straight to /send_message the same way server.py
    // expects, using only java.net + org.json (built into Android, zero dependency risk).

    // "Events" (edit/delete/delete_chat) ride the normal message channel as a real row with a
    // special `type`, marked delivered=false so the EXISTING offline-retry loop (processOfflineQueue)
    // picks it up and keeps retrying automatically if the first send attempt fails while offline —
    // this is what makes a delete/edit "sent later" once back online, without needing a second retry
    // system.
    private suspend fun queueMessageEvent(myPhone: String, partnerPhone: String, type: String, text: String) {
        val eventMsg = MessageEntity(
            id = UUID.randomUUID().toString(),
            ownerPhone = myPhone,
            chatPartnerPhone = partnerPhone,
            fromPhone = myPhone,
            toPhone = partnerPhone,
            text = text,
            ts = System.currentTimeMillis(),
            delivered = false,
            type = type,
            duration = 0.0
        )
        // Inserted into Room (with delivered=false) specifically so the EXISTING offline-retry loop
        // (processOfflineQueue, which already scans for any undelivered row regardless of type)
        // picks this up and keeps retrying automatically if the immediate attempt below fails while
        // offline — genuinely "sent later" once back online, not just a one-shot best-effort try.
        // The chat UI filters out type == edit/delete/delete_chat so this row never renders as a
        // bubble (see chatItems in PixGramScreens.kt).
        messageDao.insertMessage(eventMsg)
        queueRawMessageSend(eventMsg)
    }

    private suspend fun queueRawMessageSend(msg: MessageEntity) {
        var connection: java.net.HttpURLConnection? = null
        try {
            val body = org.json.JSONObject().apply {
                put("from_phone", msg.fromPhone)
                put("to_phone", msg.toPhone)
                put("text", msg.text)
                put("msg_id", msg.id)
                put("type", msg.type)
                put("media_b64", msg.wavBase64 ?: "")
                put("duration", msg.duration)
            }
            val url = java.net.URL("${getServerBaseUrl()}/send_message")
            connection = (url.openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 10000
                readTimeout = 15000
                setRequestProperty("Content-Type", "application/json")
            }
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode in 200..299) {
                messageDao.updateDeliveryStatus(msg.id, true)
            }
        } catch (e: Exception) {
            // Real messages (not events) stay delivered=false and get picked up by the existing
            // offline-retry loop automatically.
        } finally {
            connection?.disconnect()
        }
    }

    // ── READ RECEIPTS ──────────────────────────────────────────────────────────────────────
    // Model: a lightweight "watermark" per (reader, chat_partner) pair — "reader has seen
    // chat_partner's messages up to this timestamp" — rather than tracking read-state per
    // individual message server-side (messages already get deleted from the server once
    // delivered, so there'd be nothing left to mark).
    //
    // Talks to the server directly with HttpURLConnection + org.json (both built into Android)
    // instead of going through ApiService/Retrofit, specifically so this feature doesn't need any
    // changes to ApiService.kt / PixGramApiModels.kt / RetrofitClient.kt — those files' exact
    // contents weren't available while writing this, and guessing at their structure is what
    // caused the previous build failure (MarkReadRequest/ReadStatusResponse never actually existed
    // there). Requires server.py to have the /mark_read and /get_read_status/<phone> routes.

    private var cachedServerBaseUrl: String? = null

    private fun getServerBaseUrl(): String {
        cachedServerBaseUrl?.let { return it }
        val url = try {
            getApplication<android.app.Application>().assets.open("server_url.txt")
                .bufferedReader().use { it.readText() }.trim()
        } catch (e: Exception) {
            "http://127.0.0.1:5000"
        }
        val cleaned = url.trimEnd('/')
        cachedServerBaseUrl = cleaned
        return cleaned
    }

    private var lastReportedReadTs = mutableMapOf<String, Long>()

    // Called from the chat screen whenever the set of visible messages changes (see
    // Screen7Chat's LazyListState viewport-tracking effect) — reports the newest message FROM
    // THE PARTNER that has actually scrolled into view, so the sender can see it turn into a
    // double-tick. Cheaply no-ops if we've already reported this far or further.
    fun reportMessagesVisibleUpTo(partnerPhone: String, upToTs: Long) {
        val myPhone = sessionManager.getPhone() ?: return
        if (upToTs <= (lastReportedReadTs[partnerPhone] ?: 0L)) return
        lastReportedReadTs[partnerPhone] = upToTs
        viewModelScope.launch(Dispatchers.IO) {
            var connection: java.net.HttpURLConnection? = null
            try {
                val body = org.json.JSONObject().apply {
                    put("reader_phone", myPhone)
                    put("chat_partner_phone", partnerPhone)
                    put("read_up_to_ts", upToTs)
                }
                val url = java.net.URL("${getServerBaseUrl()}/mark_read")
                connection = (url.openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Content-Type", "application/json")
                }
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                connection.responseCode // triggers the request
            } catch (e: Exception) {
                // Non-critical — next visibility change (or the next periodic sync) will retry.
            } finally {
                connection?.disconnect()
            }
        }
    }

    // Periodically (see startPolling()) checks whether any partner has read messages I sent
    // them, and flips the local isRead flag so the UI can animate single-tick -> double-tick.
    suspend fun syncReadReceipts() {
        val myPhone = sessionManager.getPhone() ?: return
        withContext(Dispatchers.IO) {
            var connection: java.net.HttpURLConnection? = null
            try {
                val url = java.net.URL("${getServerBaseUrl()}/get_read_status/$myPhone")
                connection = (url.openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                }
                if (connection.responseCode in 200..299) {
                    val responseText = connection.inputStream.bufferedReader().use { it.readText() }
                    val statuses = org.json.JSONObject(responseText).optJSONArray("statuses")
                        ?: org.json.JSONArray()
                    for (i in 0 until statuses.length()) {
                        val entry = statuses.getJSONObject(i)
                        val readerPhone = entry.optString("reader_phone")
                        val readUpToTs = entry.optLong("read_up_to_ts")
                        if (readerPhone.isNotEmpty()) {
                            messageDao.markSentMessagesReadUpTo(myPhone, readerPhone, readUpToTs)
                        }
                    }
                }
            } catch (e: Exception) {
                // Best-effort — tries again on the next cycle.
            } finally {
                connection?.disconnect()
            }
        }
    }

    private var lastAccountExistenceCheckAt = 0L

    // "Agar serverda hisob bo'lmasa (o'chib ketgan bo'lsa-yu, lokal keshda hali turgan bo'lsa)
    // darhol chiqarib yuborilsin" — this is what makes that happen without waiting for the person
    // to open Settings. Cheap: reuses the existing /check_user endpoint, throttled to roughly once
    // every 2 minutes (60 heartbeat cycles), piggybacking on the loop that's already running.
    private suspend fun checkAccountStillExistsOnServerThrottled() {
        val now = System.currentTimeMillis()
        if (now - lastAccountExistenceCheckAt < 120_000L) return
        lastAccountExistenceCheckAt = now

        val myPhone = sessionManager.getPhone() ?: return
        withContext(Dispatchers.IO) {
            var connection: java.net.HttpURLConnection? = null
            try {
                val body = org.json.JSONObject().apply { put("phone", myPhone) }
                val url = java.net.URL("${getServerBaseUrl()}/check_user")
                connection = (url.openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Content-Type", "application/json")
                }
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                if (connection.responseCode in 200..299) {
                    val responseText = connection.inputStream.bufferedReader().use { it.readText() }
                    val status = org.json.JSONObject(responseText).optString("status")
                    // "new" = server has never heard of this phone (or it's gone). Don't treat
                    // "deleted" as missing here — that's a real, intentional account deletion,
                    // already handled elsewhere (the person sees a "Delete Account" chat state).
                    if (status == "new") {
                        withContext(Dispatchers.Main) {
                            logout()
                        }
                    }
                }
            } catch (e: Exception) {
                // Network hiccup — never log someone out just because a single check failed to
                // reach the server. Only an explicit "new" (account genuinely not found) response
                // triggers a logout.
            } finally {
                connection?.disconnect()
            }
        }
    }

    // ── FILES & VIDEOS (attach menu: "Fayl" / "Surat & Video") ─────────────────────────────
    data class PendingFileAttachment(
        val uri: android.net.Uri,
        val fileName: String,
        val sizeBytes: Long,
        val isVideo: Boolean,
        val durationSec: Int = 0,
        val thumbnailBase64: String? = null
    )

    val pendingFileAttachments = MutableStateFlow<List<PendingFileAttachment>>(emptyList())
    // Keyed by fileName+sizeBytes (good enough uniqueness for the pending list) -> 0f..1f.
    val fileUploadProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    // Set whenever an upload/download fails, with the specific reason — shown as a toast so the
    // person (and you, debugging) sees exactly why instead of a generic "try again".
    val lastUploadErrorMessage = MutableStateFlow<String?>(null)

    private val MAX_VIDEO_DURATION_SEC = 90 // 1.5 daqiqa
    private val MAX_VIDEO_SIZE_BYTES = 50L * 1024 * 1024 // 50MB
    private val BLOCKED_FILE_EXTENSIONS = setOf("apk")

    private fun queryNameAndSize(context: android.content.Context, uri: android.net.Uri): Pair<String, Long> {
        var name = "fayl"
        var size = 0L
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIdx >= 0) cursor.getString(nameIdx)?.let { name = it }
                    if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                }
            }
        } catch (e: Exception) { /* fall back to defaults above */ }
        return name to size
    }

    // "Surat & Video" bo'limi: aralash tanlangan fayllardan rasmlar mavjud attachImages() orqali
    // (o'zgarishsiz, allaqachon ishlayapti), videolar esa shu yerda — alohida — qayta ishlanadi,
    // shunda "rasm alohida, video alohida bo'lsin" degan talab tabiiy bajariladi.
    fun addPendingMediaFiles(uris: List<android.net.Uri>) {
        val context: android.content.Context = getApplication()
        val videoUris = mutableListOf<android.net.Uri>()
        val imageUris = mutableListOf<android.net.Uri>()
        uris.forEach { uri ->
            val mime = context.contentResolver.getType(uri) ?: ""
            if (mime.startsWith("video/")) videoUris.add(uri) else imageUris.add(uri)
        }
        if (imageUris.isNotEmpty()) attachImages(imageUris)
        if (videoUris.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                videoUris.forEach { uri -> addPendingVideo(context, uri) }
            }
        }
    }

    private suspend fun addPendingVideo(context: android.content.Context, uri: android.net.Uri) {
        val (name, size) = queryNameAndSize(context, uri)
        if (size > MAX_VIDEO_SIZE_BYTES) {
            withContext(Dispatchers.Main) {
                android.widget.Toast.makeText(context, "$name 50MB dan katta — yuborib bo'lmaydi", android.widget.Toast.LENGTH_LONG).show()
            }
            return
        }

        var retriever: android.media.MediaMetadataRetriever? = null
        var frame: android.graphics.Bitmap? = null
        var scaled: android.graphics.Bitmap? = null
        try {
            retriever = android.media.MediaMetadataRetriever()
            retriever.setDataSource(context, uri)

            val durationMs = retriever.extractMetadata(
                android.media.MediaMetadataRetriever.METADATA_KEY_DURATION
            )?.toLongOrNull() ?: 0L
            val durationSec = (durationMs / 1000).toInt()
            if (durationSec > MAX_VIDEO_DURATION_SEC) {
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(context, "$name 1.5 daqiqadan uzun — yuborib bo'lmaydi", android.widget.Toast.LENGTH_LONG).show()
                }
                return
            }

            frame = retriever.getFrameAtTime(0)
            var thumbBase64: String? = null
            if (frame != null) {
                val targetW = 320
                val scale = targetW.toFloat() / frame!!.width.toFloat()
                scaled = android.graphics.Bitmap.createScaledBitmap(
                    frame!!,
                    targetW,
                    (frame!!.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                val output = java.io.ByteArrayOutputStream()
                scaled!!.compress(android.graphics.Bitmap.CompressFormat.JPEG, 70, output)
                thumbBase64 = android.util.Base64.encodeToString(
                    output.toByteArray(),
                    android.util.Base64.NO_WRAP
                )
            }

            val attachment = PendingFileAttachment(
                uri,
                name,
                size,
                isVideo = true,
                durationSec = durationSec,
                thumbnailBase64 = thumbBase64
            )
            withContext(Dispatchers.Main) {
                pendingFileAttachments.value = pendingFileAttachments.value + attachment
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                android.widget.Toast.makeText(context, "$name videoni o'qib bo'lmadi", android.widget.Toast.LENGTH_SHORT).show()
            }
        } finally {
            try { retriever?.release() } catch (_: Exception) {}
            try { scaled?.recycle() } catch (_: Exception) {}
            if (frame !== scaled) {
                try { frame?.recycle() } catch (_: Exception) {}
            }
        }
    }

    // "Fayl" bo'limi: istalgan turdagi fayl, faqat APK bloklanadi.
    fun addPendingDocumentFiles(uris: List<android.net.Uri>) {
        val context: android.content.Context = getApplication()
        viewModelScope.launch(Dispatchers.IO) {
            uris.forEach { uri ->
                val (name, size) = queryNameAndSize(context, uri)
                val ext = name.substringAfterLast('.', "").lowercase()
                if (ext in BLOCKED_FILE_EXTENSIONS) {
                    withContext(Dispatchers.Main) {
                        android.widget.Toast.makeText(context, "\"$name\" — APK fayllarni yuborib bo'lmaydi", android.widget.Toast.LENGTH_LONG).show()
                    }
                    return@forEach
                }
                val attachment = PendingFileAttachment(uri, name, size, isVideo = false)
                withContext(Dispatchers.Main) {
                    pendingFileAttachments.value = pendingFileAttachments.value + attachment
                }
            }
        }
    }

    fun removePendingFileAttachment(uri: android.net.Uri) {
        pendingFileAttachments.value = pendingFileAttachments.value.filter { it.uri != uri }
    }

    // Multipart upload with real progress — written by hand with HttpURLConnection (no
    // Retrofit/OkHttp multipart dependency assumed) so the byte-by-byte write loop can report
    // exactly how far along it is, driving the circular progress ring in the UI.
    private suspend fun uploadFileWithProgress(
        context: android.content.Context,
        attachment: PendingFileAttachment,
        progressKey: String
    ): org.json.JSONObject? = withContext(Dispatchers.IO) {
        var connection: java.net.HttpURLConnection? = null
        val uploadUrl = "${getServerBaseUrl()}/upload_file"
        try {
            val myPhone = sessionManager.getPhone() ?: return@withContext null
            val boundary = "PixGramBoundary${System.currentTimeMillis()}"
            val url = java.net.URL(uploadUrl)
            connection = (url.openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 15000
                readTimeout = 120000
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                setChunkedStreamingMode(256 * 1024)
            }

            // Filenames can contain characters (quotes, non-ASCII like Cyrillic filenames common
            // here) that would corrupt the multipart structure if embedded raw into the header —
            // strip anything that could break the "..." boundary the server parses against.
            val safeFileName = attachment.fileName.replace("\"", "").replace("\r", "").replace("\n", "")

            val nameFieldBytes = "--$boundary\r\nContent-Disposition: form-data; name=\"uploaded_by\"\r\n\r\n$myPhone\r\n".toByteArray(Charsets.UTF_8)
            val fileHeaderBytes = ("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$safeFileName\"\r\n" +
                "Content-Type: application/octet-stream\r\n\r\n").toByteArray(Charsets.UTF_8)
            val closingBytes = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)

            val totalBytes = nameFieldBytes.size + fileHeaderBytes.size + attachment.sizeBytes + closingBytes.size

            connection.outputStream.use { output ->
                output.write(nameFieldBytes)
                output.write(fileHeaderBytes)

                val input = context.contentResolver.openInputStream(attachment.uri)
                if (input == null) {
                    Log.e("PixGramUpload", "Could not open input stream for ${attachment.fileName} (uri=${attachment.uri})")
                    lastUploadErrorMessage.value = "\"${attachment.fileName}\": fayl o'qilmadi (ehtimol o'chirilgan yoki ruxsat yo'q)"
                    return@withContext null
                }
                input.use { stream ->
                    val buffer = ByteArray(64 * 1024)
                    var sentBytes = (nameFieldBytes.size + fileHeaderBytes.size).toLong()
                    var lastReportedProgress = -1
                    while (true) {
                        val read = stream.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        sentBytes += read
                        val progress = (sentBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                        val progressPct = (progress * 100).toInt()
                        if (progressPct != lastReportedProgress) {
                            lastReportedProgress = progressPct
                            fileUploadProgress.value = fileUploadProgress.value + (progressKey to progress)
                        }
                    }
                }
                output.write(closingBytes)
            }

            val code = connection.responseCode
            if (code in 200..299) {
                val responseText = connection.inputStream.bufferedReader().use { it.readText() }
                org.json.JSONObject(responseText)
            } else {
                // THIS is what actually tells us why an upload failed — read the server's own
                // error body (e.g. "APK fayllarni yuborish taqiqlangan", or a 404 meaning the
                // /upload_file route itself isn't deployed yet, or a 413 meaning the file was too
                // big for the server's configured limit) instead of just failing silently.
                val errorBody = try {
                    connection.errorStream?.bufferedReader()?.use { it.readText() } ?: "(bo'sh javob)"
                } catch (e: Exception) { "(xato matnini o'qib bo'lmadi)" }
                Log.e("PixGramUpload", "Upload failed for ${attachment.fileName}: HTTP $code — $errorBody (url=$uploadUrl)")
                lastUploadErrorMessage.value = "\"${attachment.fileName}\" yuklanmadi (server: $code). Batafsil: Logcat'da \"PixGramUpload\" filtri."
                null
            }
        } catch (e: Exception) {
            Log.e("PixGramUpload", "Upload exception for ${attachment.fileName} (url=$uploadUrl): ${e.javaClass.simpleName}: ${e.message}", e)
            lastUploadErrorMessage.value = "\"${attachment.fileName}\" yuklanmadi: ${e.javaClass.simpleName} — ${e.message ?: "noma'lum xato"}"
            null
        } finally {
            connection?.disconnect()
        }
    }


    private fun sendFileOrVideoAttachment(partnerPhone: String, attachment: PendingFileAttachment) {
        val myPhone = sessionManager.getPhone() ?: return
        val progressKey = "${attachment.fileName}_${attachment.sizeBytes}"
        viewModelScope.launch(Dispatchers.IO) {
            val context: android.content.Context = getApplication()
            val uploadResult = uploadFileWithProgress(context, attachment, progressKey)
            fileUploadProgress.value = fileUploadProgress.value - progressKey

            if (uploadResult == null) {
                withContext(Dispatchers.Main) {
                    val reason = lastUploadErrorMessage.value ?: "\"${attachment.fileName}\" yuklanmadi. Qayta urinib ko'ring."
                    android.widget.Toast.makeText(context, reason, android.widget.Toast.LENGTH_LONG).show()
                }
                return@launch
            }

            val fileId = uploadResult.optString("file_id")
            val payload = org.json.JSONObject().apply {
                put("file_id", fileId)
                put("file_name", attachment.fileName)
                put("size_bytes", attachment.sizeBytes)
                if (attachment.isVideo) {
                    put("duration_sec", attachment.durationSec)
                    put("thumbnail_b64", attachment.thumbnailBase64 ?: "")
                }
            }

            val newId = UUID.randomUUID().toString()
            val newTs = System.currentTimeMillis()
            val msgType = if (attachment.isVideo) "video" else "file"
            val newMsg = MessageEntity(
                id = newId,
                ownerPhone = myPhone,
                chatPartnerPhone = partnerPhone,
                fromPhone = myPhone,
                toPhone = partnerPhone,
                text = payload.toString(),
                ts = newTs,
                delivered = false,
                type = msgType,
                duration = attachment.durationSec.toDouble()
            )
            messageDao.insertMessage(newMsg)
            queueRawMessageSend(newMsg)
        }
    }

    // Downloads an already-uploaded file/video to local app storage, reporting progress the same
    // way uploads do. Used when the recipient taps a file/video bubble to open it.
    suspend fun downloadFileWithProgress(fileId: String, fileName: String, progressKey: String): java.io.File? =
        withContext(Dispatchers.IO) {
            var connection: java.net.HttpURLConnection? = null
            try {
                val context: android.content.Context = getApplication()
                val url = java.net.URL("${getServerBaseUrl()}/download_file/$fileId")
                connection = (url.openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15000
                    readTimeout = 120000
                }
                if (connection.responseCode !in 200..299) return@withContext null

                val totalBytes = connection.contentLength.coerceAtLeast(1)
                val outFile = java.io.File(context.cacheDir, "dl_${System.currentTimeMillis()}_$fileName")
                connection.inputStream.use { input ->
                    outFile.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var readTotal = 0L
                        var lastReportedProgress = -1
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            readTotal += read
                            val progress = (readTotal.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            val progressPct = (progress * 100).toInt()
                            if (progressPct != lastReportedProgress) {
                                lastReportedProgress = progressPct
                                fileUploadProgress.value = fileUploadProgress.value + (progressKey to progress)
                            }
                        }
                    }
                }
                fileUploadProgress.value = fileUploadProgress.value - progressKey
                outFile
            } catch (e: Exception) {
                fileUploadProgress.value = fileUploadProgress.value - progressKey
                null
            } finally {
                connection?.disconnect()
            }
        }

    fun attachImages(uris: List<android.net.Uri>) {
        val currentList = attachedImageUris.value.toMutableList()
        val newlyAdded = mutableListOf<android.net.Uri>()
        uris.forEach { uri ->
            if (currentList.size < 15 && !currentList.contains(uri)) {
                currentList.add(uri)
                newlyAdded.add(uri)
            }
        }
        attachedImageUris.value = currentList

        // Start compressing each newly-picked photo right away, in the background, so it's
        // already ready by the time the user taps Send — no waiting, and no ordering drift
        // caused by some photos taking longer to compress than others.
        newlyAdded.forEach { uri ->
            compressingImageUris.value = compressingImageUris.value + uri
            val job = viewModelScope.async(Dispatchers.IO) {
                val result = try {
                    imageCompressionSemaphore.withPermit {
                        compressImageToBase64(uri)
                    }
                } catch (e: Exception) {
                    null
                }
                compressingImageUris.value = compressingImageUris.value - uri
                result
            }
            imageCompressionJobs[uri] = job
        }
    }

    fun removeAttachedImage(uri: android.net.Uri) {
        val currentList = attachedImageUris.value.toMutableList()
        currentList.remove(uri)
        attachedImageUris.value = currentList
        // Cancel/drop any in-progress pre-compression for a photo the user un-attached.
        imageCompressionJobs.remove(uri)?.cancel()
        compressingImageUris.value = compressingImageUris.value - uri
    }

    fun clearAttachedImages() {
        attachedImageUris.value = emptyList()
        compressingImageUris.value = emptySet()
    }

    fun initiateAddAccount() {
        val currentPhone = sessionManager.getPhone()
        if (currentPhone != null) {
            sessionManager.saveAccountDetails(
                phone = currentPhone,
                name = sessionManager.getName() ?: "",
                username = sessionManager.getUsername() ?: "",
                avatar = sessionManager.getAvatar() ?: "",
                bio = sessionManager.getBio()
            )
        }
        
        sessionManager.clearSession()
        pollingJob?.cancel()
        pollingJob = null
        messageCollectionJob?.cancel()
        messageCollectionJob = null
        
        _activeChatPartner.value = null
        _activeChatMessages.value = emptyList()
        
        resetPhoneAndOtpEntry()
        // Was resetting to [LANGUAGE, PHONE], which meant pressing "back" from the phone-entry
        // screen landed on language selection — wrong, since the language was already chosen for
        // this device. Just PHONE alone means "back" safely does nothing from here instead of
        // jumping somewhere unexpected.
        _screenStack.value = listOf(AppScreen.PHONE)
    }

    fun switchActiveAccount() {
        val accounts = sessionManager.getActiveAccounts()
        if (accounts.size < 2) return
        val current = sessionManager.getPhone() ?: return
        val target = accounts.firstOrNull { it != current } ?: return
        
        sessionManager.switchAccount(target)
        reinitializeForSwitchedUser()
    }

    fun reinitializeForSwitchedUser() {
        viewModelScope.launch {
            _isAccountSwitching.value = true
            
            pollingJob?.cancel()
            pollingJob = null
            messageCollectionJob?.cancel()
            messageCollectionJob = null
            
            _activeChatPartner.value = null
            _activeChatMessages.value = emptyList()
            
            val myPhone = sessionManager.getPhone() ?: ""
            
            // Update local ViewModel states
            updateMyLocalProfileInfo()

            // Restart the heartbeat loop right away rather than after the cosmetic delay below —
            // the server only counts an account "online" while heartbeats keep arriving, so every
            // moment polling sits paused after a switch is a moment the just-switched-into account
            // shows as offline to everyone else (until, e.g., it sends a message and that request
            // happens to touch last_seen as a side effect). The 850ms delay is purely for the
            // switching animation to feel nice, so it shouldn't be gating something functional.
            initializeDevicesList()
            startPolling()

            kotlinx.coroutines.delay(850) // Give a nice feel to the switching animation
            _isAccountSwitching.value = false
            
            _screenStack.value = listOf(AppScreen.HOME)
        }
    }

    fun clearAppCache() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val context = getApplication<android.app.Application>()
                context.cacheDir.deleteRecursively()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun changeServerUrl(newUrl: String) {
        RetrofitClient.updateBaseUrl(getApplication(), newUrl)
        initialize() // reinitialize with the newly updated URL configuration
    }

    fun getCurrentServerUrl(): String {
        return RetrofitClient.getBaseUrl(getApplication())
    }

    override fun onCleared() {
        super.onCleared()
        pollingJob?.cancel()
        messageCollectionJob?.cancel()
        resetRecordingUi()
        releaseAudioRecorder(stopRecording = false)
        recordingFile?.delete()
        recordingFile = null
        voicePlaybackGeneration += 1L
        releaseVoicePlayback()
    }

    init {
        _selectedLanguage.value = sessionManager.getLanguage()
        initialize()
    }
}

data class ComplaintObj(
    val id: String,
    val targetPhone: String,
    val targetName: String,
    val reporterPhone: String,
    val reporterName: String,
    val text: String,
    val timestamp: Long
)

data class AdminUser(
    val id: Int,
    val phone: String,
    val name: String,
    val username: String,
    val avatar: String = "",
    val status: String = "active", // "active", "spam", "afk", "deleted"
    val spamDuration: String = "", // "3 kun", "7 kun", "1 oy", "1 umr", etc.
    val complaints: List<ComplaintObj> = emptyList()
)
