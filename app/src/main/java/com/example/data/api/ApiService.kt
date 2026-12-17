package com.example.data.api

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Header

interface ApiService {
    @POST("request_code")
    suspend fun requestCode(
        @Body request: RequestCodeRequest
    ): Response<RequestCodeResponse>

    @POST("verify_code")
    suspend fun verifyCode(
        @Body request: VerifyCodeRequest
    ): Response<Unit>

    @POST("check_user")
    suspend fun checkUser(
        @Body request: CheckUserRequest
    ): Response<CheckUserResponse>

    @POST("create_profile")
    suspend fun createProfile(
        @Body request: CreateProfileRequest
    ): Response<CreateProfileResponse>

    @POST("send_message")
    suspend fun sendMessage(
        @Body request: SendMessageRequest
    ): Response<Unit>

    @GET("poll_messages/{phone}")
    suspend fun pollMessages(
        @Path("phone") phone: String,
        @Query("device_id") deviceId: String? = null
    ): Response<PollMessagesResponse>

    @POST("heartbeat")
    suspend fun heartbeat(
        @Body request: HeartbeatRequest
    ): Response<Unit>

    @GET("search_user/{query}")
    suspend fun searchUser(
        @Path("query") query: String
    ): Response<SearchUserResponse>

    @GET("check_username/{username}")
    suspend fun checkUsername(
        @Path("username") username: String
    ): Response<CheckUsernameResponse>

    @GET("admin_get_users")
    suspend fun adminGetUsers(
        @Header("X-Admin-Phone") phone: String
    ): Response<AdminGetUsersResponse>

    @POST("admin_update_status")
    suspend fun adminUpdateStatus(
        @Header("X-Admin-Phone") phone: String,
        @Body request: AdminUpdateStatusRequest
    ): Response<Unit>

    @POST("admin_submit_complaint")
    suspend fun adminSubmitComplaint(
        @Body request: AdminSubmitComplaintRequest
    ): Response<Unit>

    @POST("register_device")
    suspend fun registerDevice(
        @Body request: RegisterDeviceRequest
    ): Response<Unit>

    @GET("get_devices/{phone}")
    suspend fun getDevices(
        @Path("phone") phone: String
    ): Response<GetDevicesResponse>

    @POST("terminate_device/{phone}/{device_id}")
    suspend fun terminateDeviceApi(
        @Path("phone") phone: String,
        @Path("device_id") deviceId: String
    ): Response<Unit>

    @POST("update_2fa")
    suspend fun update2FA(
        @Body request: Update2FARequest
    ): Response<Unit>

    @POST("delete_account")
    suspend fun deleteAccount(
        @Body request: DeleteAccountRequest
    ): Response<Unit>

    @POST("request_chat_sync")
    suspend fun requestChatSync(
        @Body request: RequestChatSyncRequest
    ): Response<Unit>

    @GET("get_chat_sync_status/{phone}")
    suspend fun getChatSyncStatus(
        @Path("phone") phone: String
    ): Response<GetChatSyncStatusResponse>

    @POST("respond_chat_sync")
    suspend fun respondChatSync(
        @Body request: RespondChatSyncRequest
    ): Response<Unit>

    @POST("upload_chat_payload")
    suspend fun uploadChatPayload(
        @Body request: UploadChatPayloadRequest
    ): Response<Unit>

    @POST("push_chat_share")
    suspend fun pushChatShare(
        @Body request: PushChatShareRequest
    ): Response<Unit>

    @GET("download_chat_payload/{phone}")
    suspend fun downloadChatPayload(
        @Path("phone") phone: String
    ): Response<DownloadChatPayloadResponse>
}
