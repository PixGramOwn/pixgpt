package com.example.data.local

import android.content.Context
import android.content.SharedPreferences

class SessionManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("pixgram_session_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_PHONE = "phone"
        private const val KEY_DEVICE_INSTALL_ID = "device_install_id"
        private const val KEY_NAME = "name"
        private const val KEY_USERNAME = "username"
        private const val KEY_AVATAR = "avatar"
        private const val KEY_LANG = "language"
        private const val KEY_BIO = "bio"
        private const val KEY_PASSCODE = "passcode2"
        private const val KEY_TWO_FACTOR = "two_factor_pass"
    }

    fun saveSession(phone: String, name: String, username: String, avatar: String) {
        val cleanPhone = phone.replace("+", "").trim()
        prefs.edit().apply {
            putString(KEY_PHONE, cleanPhone)
            putString(KEY_NAME, name)
            putString(KEY_USERNAME, username)
            putString(KEY_AVATAR, avatar)
            apply()
        }
        saveAccountDetails(cleanPhone, name, username, avatar, getBio())
    }

    fun clearSession() {
        prefs.edit().apply {
            remove(KEY_PHONE)
            remove(KEY_NAME)
            remove(KEY_USERNAME)
            remove(KEY_AVATAR)
            remove(KEY_BIO)
            remove(KEY_PASSCODE)
            remove(KEY_TWO_FACTOR)
            apply()
        }
    }

    fun getPhone(): String? = prefs.getString(KEY_PHONE, null)

    // A random ID generated once per app install and persisted forever, independent of phone number
    // or account. Previously the "device id" sent to /register_device was computed purely from the
    // phone number's hashCode(), so every device signed into the SAME account produced the exact same
    // id and silently overwrote each other's row in the server's `devices` table — which is why "Faol
    // qurilmalar" (active sessions) only ever showed one device even when logged in from two phones.
    fun getDeviceInstallId(): String {
        var id = prefs.getString(KEY_DEVICE_INSTALL_ID, null)
        if (id == null) {
            id = "dev_" + java.util.UUID.randomUUID().toString().replace("-", "")
            prefs.edit().putString(KEY_DEVICE_INSTALL_ID, id).apply()
        }
        return id
    }
    fun getName(): String? = prefs.getString(KEY_NAME, null)
    fun getUsername(): String? = prefs.getString(KEY_USERNAME, null)
    fun getAvatar(): String? = prefs.getString(KEY_AVATAR, null)

    fun getBio(): String = prefs.getString(KEY_BIO, "") ?: ""
    fun saveBio(bio: String) {
        prefs.edit().putString(KEY_BIO, bio).apply()
    }

    fun getPasscode(): String = prefs.getString(KEY_PASSCODE, "") ?: ""
    fun savePasscode(code: String) {
        prefs.edit().putString(KEY_PASSCODE, code).apply()
    }

    fun getTwoFactorPass(): String = prefs.getString(KEY_TWO_FACTOR, "") ?: ""
    fun saveTwoFactorPass(password: String) {
        prefs.edit().putString(KEY_TWO_FACTOR, password).apply()
    }

    fun hasSession(): Boolean {
        return !getPhone().isNullOrEmpty() && !getName().isNullOrEmpty() && !getUsername().isNullOrEmpty()
    }

    fun saveLanguage(lang: String) {
        prefs.edit().putString(KEY_LANG, lang).apply()
    }

    fun getLanguage(): String = prefs.getString(KEY_LANG, "UZ") ?: "UZ"

    fun getUserIdForPhone(phone: String): Int {
        val cleanPhone = phone.replace("+", "").trim()
        if (cleanPhone.isEmpty()) return 3000000
        val key = "user_id_$cleanPhone"
        var id = prefs.getInt(key, 0)
        if (id == 0) {
            val currentMax = prefs.getInt("last_allocated_user_id", 3000000)
            id = currentMax + 1
            prefs.edit()
                .putInt("last_allocated_user_id", id)
                .putInt(key, id)
                .apply()
        }
        return id
    }

    fun isBlocked(phone: String): Boolean {
        val clean = phone.replace("+", "").trim()
        return prefs.getBoolean("blocked_$clean", false)
    }

    fun setBlocked(phone: String, blocked: Boolean) {
        val clean = phone.replace("+", "").trim()
        prefs.edit().putBoolean("blocked_$clean", blocked).apply()
    }

    fun getTwoFactorPassForUser(phone: String): String {
        val clean = phone.replace("+", "").trim()
        return prefs.getString("user_2fa_$clean", "") ?: ""
    }

    fun saveTwoFactorPassForUser(phone: String, pass: String) {
        val clean = phone.replace("+", "").trim()
        prefs.edit().putString("user_2fa_$clean", pass).apply()
    }

    fun getDeviceId(): String {
        var id = prefs.getString("local_device_id", null)
        if (id == null) {
            id = "device_uid_" + java.util.UUID.randomUUID().toString().take(8)
            prefs.edit().putString("local_device_id", id).apply()
        }
        return id
    }

    // MULTI-ACCOUNT MANAGEMENT
    fun getActiveAccounts(): List<String> {
        val raw = prefs.getString("registered_phones_list", "") ?: ""
        if (raw.isEmpty()) return emptyList()
        val distinct = raw.split(",").filter { it.isNotEmpty() }.distinct()
        // Self-heal: an older build could leave a stale/duplicate phone in this list (e.g. one
        // that was already logged out of, whose acc_name_* details are gone). Keep only entries
        // that still have real saved account details, and persist the cleaned-up list so this
        // only needs to run once per corrupted install.
        val healed = distinct.filter { getAccountDetails(it) != null }
        if (healed != distinct) {
            prefs.edit().putString("registered_phones_list", healed.joinToString(",")).apply()
        }
        return healed
    }

    fun saveAccountDetails(phone: String, name: String, username: String, avatar: String, bio: String = "") {
        val cleanPhone = phone.replace("+", "").trim()
        prefs.edit().apply {
            putString("acc_name_$cleanPhone", name)
            putString("acc_username_$cleanPhone", username)
            putString("acc_avatar_$cleanPhone", avatar)
            putString("acc_bio_$cleanPhone", bio)
            
            val list = getActiveAccounts().toMutableList()
            if (!list.contains(cleanPhone)) {
                if (list.size < 2) {
                    list.add(cleanPhone)
                }
            }
            putString("registered_phones_list", list.joinToString(","))
            apply()
        }
    }

    fun getAccountDetails(phone: String): AccountDetails? {
        val cleanPhone = phone.replace("+", "").trim()
        val name = prefs.getString("acc_name_$cleanPhone", null) ?: return null
        val username = prefs.getString("acc_username_$cleanPhone", "") ?: ""
        val avatar = prefs.getString("acc_avatar_$cleanPhone", "") ?: ""
        val bio = prefs.getString("acc_bio_$cleanPhone", "") ?: ""
        return AccountDetails(cleanPhone, name, username, avatar, bio)
    }

    // saveCurrent=true is the normal "switch to my other account" flow: it first snapshots the
    // session that's currently active so you can switch back to it later.
    // saveCurrent=false is used by logout(): the phone we're switching away FROM is the one being
    // logged out of and was already wiped via removeAccountDetails() just before this call. If we
    // still saved it here, saveAccountDetails() would recreate its acc_* entries and re-add it to
    // registered_phones_list (since the just-updated list no longer contains it) — silently
    // resurrecting an account you just logged out of. That was the bug behind logout() sometimes
    // leaving you signed in and jumping straight to a chat list instead of the login screen.
    fun switchAccount(toPhone: String, saveCurrent: Boolean = true) {
        val cleanPhone = toPhone.replace("+", "").trim()
        val details = getAccountDetails(cleanPhone) ?: return
        
        val currentPhone = getPhone()
        if (saveCurrent && currentPhone != null) {
            saveAccountDetails(
                phone = currentPhone,
                name = getName() ?: "",
                username = getUsername() ?: "",
                avatar = getAvatar() ?: "",
                bio = getBio()
            )
            prefs.edit().apply {
                putString("acc_passcode_$currentPhone", getPasscode())
                putString("acc_two_factor_$currentPhone", getTwoFactorPass())
                apply()
            }
        }

        val targetPasscode = prefs.getString("acc_passcode_$cleanPhone", "") ?: ""
        val targetTwoFactor = prefs.getString("acc_two_factor_$cleanPhone", "") ?: ""

        prefs.edit().apply {
            putString(KEY_PHONE, cleanPhone)
            putString(KEY_NAME, details.name)
            putString(KEY_USERNAME, details.username)
            putString(KEY_AVATAR, details.avatar)
            putString(KEY_BIO, details.bio)
            putString(KEY_PASSCODE, targetPasscode)
            putString(KEY_TWO_FACTOR, targetTwoFactor)
            apply()
        }
    }

    fun removeAccountDetails(phone: String) {
        val cleanPhone = phone.replace("+", "").trim()
        prefs.edit().apply {
            remove("acc_name_$cleanPhone")
            remove("acc_username_$cleanPhone")
            remove("acc_avatar_$cleanPhone")
            remove("acc_bio_$cleanPhone")
            remove("acc_passcode_$cleanPhone")
            remove("acc_two_factor_$cleanPhone")
            apply()
        }
    }

    // Called when an account is deleted so that if the same phone number registers again later,
    // it gets treated as a brand new account instead of resuming the old cached identity.
    fun resetUserIdForPhone(phone: String) {
        val cleanPhone = phone.replace("+", "").trim()
        prefs.edit().apply {
            remove("user_id_$cleanPhone")
            remove("blocked_$cleanPhone")
            remove("user_2fa_$cleanPhone")
            apply()
        }
    }
}

data class AccountDetails(
    val phone: String,
    val name: String,
    val username: String,
    val avatar: String,
    val bio: String = ""
)

