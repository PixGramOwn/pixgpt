package com.example.data.api

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ProfileObj(
    @Json(name = "phone") val phone: String,
    @Json(name = "name") val name: String,
    @Json(name = "username") val username: String,
    @Json(name = "avatar") val avatar: String?,
    @Json(name = "online") val online: Boolean? = false,
    @Json(name = "bio") val bio: String? = ""
)

@JsonClass(generateAdapter = true)
data class MessageObj(
    @Json(name = "id") val id: String,
    @Json(name = "fromPhone") val from: String,
    @Json(name = "text") val text: String,
    @Json(name = "ts") val ts: Double,
    @Json(name = "delivered") val delivered: Boolean? = false,
    @Json(name = "type") val type: String? = "text",
    @Json(name = "duration") val duration: Double? = 0.0
)

@JsonClass(generateAdapter = true)
data class RequestCodeRequest(
    @Json(name = "phone") val phone: String
)

@JsonClass(generateAdapter = true)
data class RequestCodeResponse(
    @Json(name = "status") val status: String
)

@JsonClass(generateAdapter = true)
data class VerifyCodeRequest(
    @Json(name = "phone") val phone: String,
    @Json(name = "code") val code: String
)

@JsonClass(generateAdapter = true)
data class CheckUserRequest(
    @Json(name = "phone") val phone: String
)

@JsonClass(generateAdapter = true)
data class CheckUserResponse(
    @Json(name = "status") val status: String, // "exists" or "new"
    @Json(name = "profile") val profile: ProfileObj?,
    @Json(name = "has_2fa") val has_2fa: Boolean? = false,
    @Json(name = "two_factor_pass") val two_factor_pass: String? = "",
    @Json(name = "spam_duration") val spam_duration: String? = ""
)

@JsonClass(generateAdapter = true)
data class Update2FARequest(
    @Json(name = "phone") val phone: String,
    @Json(name = "password") val password: String
)

@JsonClass(generateAdapter = true)
data class DeleteAccountRequest(
    @Json(name = "phone") val phone: String
)

@JsonClass(generateAdapter = true)
data class CreateProfileRequest(
    @Json(name = "phone") val phone: String,
    @Json(name = "name") val name: String,
    @Json(name = "username") val username: String,
    @Json(name = "avatar_b64") val avatar_b64: String,
    @Json(name = "bio") val bio: String = ""
)

@JsonClass(generateAdapter = true)
data class CreateProfileResponse(
    @Json(name = "profile") val profile: ProfileObj
)

@JsonClass(generateAdapter = true)
data class SendMessageRequest(
    @Json(name = "from_phone") val from_phone: String,
    @Json(name = "to_phone") val to_phone: String,
    @Json(name = "text") val text: String,
    @Json(name = "msg_id") val msg_id: String,
    @Json(name = "timestamp") val timestamp: Double,
    @Json(name = "type") val type: String? = "text",
    @Json(name = "duration") val duration: Double? = 0.0
)

@JsonClass(generateAdapter = true)
data class PollMessagesResponse(
    @Json(name = "messages") val messages: List<MessageObj>
)

@JsonClass(generateAdapter = true)
data class HeartbeatRequest(
    @Json(name = "phone") val phone: String
)

@JsonClass(generateAdapter = true)
data class SearchUserResponse(
    @Json(name = "results") val results: List<ProfileObj>
)

@JsonClass(generateAdapter = true)
data class CheckUsernameResponse(
    @Json(name = "available") val available: Boolean
)

@JsonClass(generateAdapter = true)
data class AdminUserApiModel(
    @Json(name = "id") val id: Int,
    @Json(name = "phone") val phone: String,
    @Json(name = "name") val name: String,
    @Json(name = "username") val username: String,
    @Json(name = "avatar") val avatar: String? = "",
    @Json(name = "status") val status: String = "active",
    @Json(name = "spamDuration") val spamDuration: String? = ""
)

@JsonClass(generateAdapter = true)
data class ComplaintApiModel(
    @Json(name = "id") val id: String,
    @Json(name = "targetPhone") val targetPhone: String,
    @Json(name = "targetName") val targetName: String,
    @Json(name = "reporterPhone") val reporterPhone: String,
    @Json(name = "reporterName") val reporterName: String,
    @Json(name = "text") val text: String,
    @Json(name = "timestamp") val timestamp: Long
)

@JsonClass(generateAdapter = true)
data class AdminGetUsersResponse(
    @Json(name = "users") val users: List<AdminUserApiModel>,
    @Json(name = "complaints") val complaints: List<ComplaintApiModel>
)

@JsonClass(generateAdapter = true)
data class AdminUpdateStatusRequest(
    @Json(name = "phone") val phone: String,
    @Json(name = "status") val status: String,
    @Json(name = "spamDuration") val spamDuration: String? = ""
)

@JsonClass(generateAdapter = true)
data class AdminSubmitComplaintRequest(
    @Json(name = "targetPhone") val targetPhone: String,
    @Json(name = "reporterPhone") val reporterPhone: String,
    @Json(name = "text") val text: String
)

@JsonClass(generateAdapter = true)
data class DeviceApiModel(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "ip") val ip: String,
    @Json(name = "is_current") val is_current: Boolean,
    @Json(name = "os") val os: String? = "Android"
)

@JsonClass(generateAdapter = true)
data class RegisterDeviceRequest(
    @Json(name = "phone") val phone: String,
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "ip") val ip: String,
    @Json(name = "os") val os: String? = "Android"
)

@JsonClass(generateAdapter = true)
data class GetDevicesResponse(
    @Json(name = "devices") val devices: List<DeviceApiModel>
)

@JsonClass(generateAdapter = true)
data class RequestChatSyncRequest(
    @Json(name = "phone") val phone: String,
    @Json(name = "device_id") val deviceId: String
)

@JsonClass(generateAdapter = true)
data class GetChatSyncStatusResponse(
    @Json(name = "status") val status: String,
    @Json(name = "requesting_device_id") val requestingDeviceId: String,
    @Json(name = "timestamp") val timestamp: Long
)

@JsonClass(generateAdapter = true)
data class RespondChatSyncRequest(
    @Json(name = "phone") val phone: String,
    @Json(name = "status") val status: String
)

@JsonClass(generateAdapter = true)
data class UploadChatPayloadRequest(
    @Json(name = "phone") val phone: String,
    @Json(name = "payload") val payload: String
)

@JsonClass(generateAdapter = true)
data class PushChatShareRequest(
    @Json(name = "phone") val phone: String,
    @Json(name = "target_device_id") val targetDeviceId: String,
    @Json(name = "payload") val payload: String
)

@JsonClass(generateAdapter = true)
data class DownloadChatPayloadResponse(
    @Json(name = "payload") val payload: String
)

