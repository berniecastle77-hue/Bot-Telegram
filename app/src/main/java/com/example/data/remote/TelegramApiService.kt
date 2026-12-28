package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class TgResponse<T>(
  @Json(name = "ok") val ok: Boolean = false,
  @Json(name = "result") val result: T? = null,
  @Json(name = "description") val description: String? = null,
  @Json(name = "error_code") val errorCode: Int? = null,
)

@JsonClass(generateAdapter = true)
data class TgUser(
  @Json(name = "id") val id: Long = 0L,
  @Json(name = "is_bot") val isBot: Boolean = false,
  @Json(name = "first_name") val firstName: String = "",
  @Json(name = "last_name") val lastName: String? = null,
  @Json(name = "username") val username: String? = null,
  @Json(name = "can_read_all_group_messages") val canReadAllGroupMessages: Boolean? = null,
)

@JsonClass(generateAdapter = true)
data class TgBotCommand(
  @Json(name = "command") val command: String,
  @Json(name = "description") val description: String,
)

@JsonClass(generateAdapter = true)
data class TgSetCommandsRequest(
  @Json(name = "commands") val commands: List<TgBotCommand>,
)

@JsonClass(generateAdapter = true)
data class TgInlineKeyboardButton(
  @Json(name = "text") val text: String,
  @Json(name = "url") val url: String? = null,
  @Json(name = "callback_data") val callbackData: String? = null,
)

@JsonClass(generateAdapter = true)
data class TgInlineKeyboardMarkup(
  @Json(name = "inline_keyboard") val inlineKeyboard: List<List<TgInlineKeyboardButton>>,
)

@JsonClass(generateAdapter = true)
data class TgSendMessageRequest(
  @Json(name = "chat_id") val chatId: Long,
  @Json(name = "text") val text: String,
  @Json(name = "parse_mode") val parseMode: String? = null,
  @Json(name = "reply_markup") val replyMarkup: TgInlineKeyboardMarkup? = null,
  @Json(name = "reply_to_message_id") val replyToMessageId: Long? = null,
)

@JsonClass(generateAdapter = true)
data class TgEditMessageTextRequest(
  @Json(name = "chat_id") val chatId: Long,
  @Json(name = "message_id") val messageId: Long,
  @Json(name = "text") val text: String,
  @Json(name = "parse_mode") val parseMode: String? = null,
  @Json(name = "reply_markup") val replyMarkup: TgInlineKeyboardMarkup? = null,
)

@JsonClass(generateAdapter = true)
data class TgSendPhotoRequest(
  @Json(name = "chat_id") val chatId: Long,
  @Json(name = "photo") val photo: String,
  @Json(name = "caption") val caption: String? = null,
  @Json(name = "parse_mode") val parseMode: String? = null,
  @Json(name = "reply_markup") val replyMarkup: TgInlineKeyboardMarkup? = null,
  @Json(name = "reply_to_message_id") val replyToMessageId: Long? = null,
)

@JsonClass(generateAdapter = true)
data class TgSendVideoRequest(
  @Json(name = "chat_id") val chatId: Long,
  @Json(name = "video") val video: String,
  @Json(name = "caption") val caption: String? = null,
  @Json(name = "parse_mode") val parseMode: String? = null,
  @Json(name = "reply_markup") val replyMarkup: TgInlineKeyboardMarkup? = null,
  @Json(name = "reply_to_message_id") val replyToMessageId: Long? = null,
)

@JsonClass(generateAdapter = true)
data class TgSendAnimationRequest(
  @Json(name = "chat_id") val chatId: Long,
  @Json(name = "animation") val animation: String,
  @Json(name = "caption") val caption: String? = null,
  @Json(name = "parse_mode") val parseMode: String? = null,
  @Json(name = "reply_markup") val replyMarkup: TgInlineKeyboardMarkup? = null,
  @Json(name = "reply_to_message_id") val replyToMessageId: Long? = null,
)

@JsonClass(generateAdapter = true)
data class TgMediaStub(
  @Json(name = "file_id") val fileId: String = "",
  @Json(name = "file_name") val fileName: String? = null,
)

@JsonClass(generateAdapter = true)
data class TgChat(
  @Json(name = "id") val id: Long = 0L,
  @Json(name = "type") val type: String = "private",
  @Json(name = "title") val title: String? = null,
  @Json(name = "username") val username: String? = null,
  @Json(name = "first_name") val firstName: String? = null,
)

@JsonClass(generateAdapter = true)
data class TgMessageEntity(
  @Json(name = "type") val type: String = "",
  @Json(name = "offset") val offset: Int = 0,
  @Json(name = "length") val length: Int = 0,
  @Json(name = "url") val url: String? = null,
)

@JsonClass(generateAdapter = true)
data class TgForwardOrigin(
  @Json(name = "type") val type: String = "",
)

@JsonClass(generateAdapter = true)
data class TgMessage(
  @Json(name = "message_id") val messageId: Long = 0L,
  @Json(name = "from") val from: TgUser? = null,
  @Json(name = "chat") val chat: TgChat = TgChat(),
  @Json(name = "text") val text: String? = null,
  @Json(name = "caption") val caption: String? = null,
  @Json(name = "entities") val entities: List<TgMessageEntity>? = null,
  @Json(name = "caption_entities") val captionEntities: List<TgMessageEntity>? = null,
  @Json(name = "date") val date: Long = 0L,
  @Json(name = "forward_date") val forwardDate: Long? = null,
  @Json(name = "forward_origin") val forwardOrigin: TgForwardOrigin? = null,
  @Json(name = "reply_to_message") val replyToMessage: TgMessage? = null,
  @Json(name = "new_chat_members") val newChatMembers: List<TgUser>? = null,
  @Json(name = "left_chat_member") val leftChatMember: TgUser? = null,
  @Json(name = "photo") val photo: List<TgMediaStub>? = null,
  @Json(name = "video") val video: TgMediaStub? = null,
  @Json(name = "animation") val animation: TgMediaStub? = null,
  @Json(name = "sticker") val sticker: TgMediaStub? = null,
  @Json(name = "voice") val voice: TgMediaStub? = null,
  @Json(name = "audio") val audio: TgMediaStub? = null,
  @Json(name = "document") val document: TgMediaStub? = null,
  @Json(name = "video_note") val videoNote: TgMediaStub? = null,
) {
  val hasMedia: Boolean
    get() = !photo.isNullOrEmpty() || video != null || animation != null

  val hasAnyAttachment: Boolean
    get() = hasMedia || sticker != null || voice != null || audio != null || document != null || videoNote != null

  val isForwarded: Boolean
    get() = forwardOrigin != null || forwardDate != null
}

@JsonClass(generateAdapter = true)
data class TgCallbackQuery(
  @Json(name = "id") val id: String = "",
  @Json(name = "from") val from: TgUser = TgUser(),
  @Json(name = "message") val message: TgMessage? = null,
  @Json(name = "data") val data: String? = null,
)

@JsonClass(generateAdapter = true)
data class TgUpdate(
  @Json(name = "update_id") val updateId: Long = 0L,
  @Json(name = "message") val message: TgMessage? = null,
  @Json(name = "edited_message") val editedMessage: TgMessage? = null,
  @Json(name = "callback_query") val callbackQuery: TgCallbackQuery? = null,
)

@JsonClass(generateAdapter = true)
data class TgAnswerCallbackRequest(
  @Json(name = "callback_query_id") val callbackQueryId: String,
  @Json(name = "text") val text: String? = null,
)

@JsonClass(generateAdapter = true)
data class TgChatMember(
  @Json(name = "status") val status: String = "member",
  @Json(name = "user") val user: TgUser = TgUser(),
)

@JsonClass(generateAdapter = true)
data class TgBanChatMemberRequest(
  @Json(name = "chat_id") val chatId: Long,
  @Json(name = "user_id") val userId: Long,
  @Json(name = "until_date") val untilDate: Long? = null,
  @Json(name = "revoke_messages") val revokeMessages: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class TgUnbanChatMemberRequest(
  @Json(name = "chat_id") val chatId: Long,
  @Json(name = "user_id") val userId: Long,
  @Json(name = "only_if_banned") val onlyIfBanned: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class TgChatPermissions(
  @Json(name = "can_send_messages") val canSendMessages: Boolean,
  @Json(name = "can_send_audios") val canSendAudios: Boolean = canSendMessages,
  @Json(name = "can_send_documents") val canSendDocuments: Boolean = canSendMessages,
  @Json(name = "can_send_photos") val canSendPhotos: Boolean = canSendMessages,
  @Json(name = "can_send_videos") val canSendVideos: Boolean = canSendMessages,
  @Json(name = "can_send_other_messages") val canSendOtherMessages: Boolean = canSendMessages,
  @Json(name = "can_add_web_page_previews") val canAddWebPagePreviews: Boolean = canSendMessages,
)

@JsonClass(generateAdapter = true)
data class TgRestrictChatMemberRequest(
  @Json(name = "chat_id") val chatId: Long,
  @Json(name = "user_id") val userId: Long,
  @Json(name = "permissions") val permissions: TgChatPermissions,
  @Json(name = "until_date") val untilDate: Long? = null,
)

@JsonClass(generateAdapter = true)
data class TgSetChatPermissionsRequest(
  @Json(name = "chat_id") val chatId: Long,
  @Json(name = "permissions") val permissions: TgChatPermissions,
)

@JsonClass(generateAdapter = true)
data class TgPinMessageRequest(
  @Json(name = "chat_id") val chatId: Long,
  @Json(name = "message_id") val messageId: Long,
  @Json(name = "disable_notification") val disableNotification: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class TgUnpinMessageRequest(
  @Json(name = "chat_id") val chatId: Long,
  @Json(name = "message_id") val messageId: Long? = null,
)

@JsonClass(generateAdapter = true)
data class TgDeleteMessageRequest(
  @Json(name = "chat_id") val chatId: Long,
  @Json(name = "message_id") val messageId: Long,
)

@JsonClass(generateAdapter = true)
data class TgSendPollRequest(
  @Json(name = "chat_id") val chatId: Long,
  @Json(name = "question") val question: String,
  @Json(name = "options") val options: List<String>,
  @Json(name = "is_anonymous") val isAnonymous: Boolean = true,
  @Json(name = "allows_multiple_answers") val allowsMultipleAnswers: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class TgSendStickerRequest(
  @Json(name = "chat_id") val chatId: Long,
  @Json(name = "sticker") val sticker: String,
  @Json(name = "reply_to_message_id") val replyToMessageId: Long? = null,
)

@JsonClass(generateAdapter = true)
data class TgSendDocumentRequest(
  @Json(name = "chat_id") val chatId: Long,
  @Json(name = "document") val document: String,
  @Json(name = "caption") val caption: String? = null,
  @Json(name = "parse_mode") val parseMode: String? = null,
  @Json(name = "reply_to_message_id") val replyToMessageId: Long? = null,
)

@JsonClass(generateAdapter = true)
data class TgSendVoiceRequest(
  @Json(name = "chat_id") val chatId: Long,
  @Json(name = "voice") val voice: String,
  @Json(name = "caption") val caption: String? = null,
  @Json(name = "parse_mode") val parseMode: String? = null,
  @Json(name = "reply_to_message_id") val replyToMessageId: Long? = null,
)

@JsonClass(generateAdapter = true)
data class TgSendAudioRequest(
  @Json(name = "chat_id") val chatId: Long,
  @Json(name = "audio") val audio: String,
  @Json(name = "caption") val caption: String? = null,
  @Json(name = "parse_mode") val parseMode: String? = null,
  @Json(name = "reply_to_message_id") val replyToMessageId: Long? = null,
)

@JsonClass(generateAdapter = true)
data class TgSendVideoNoteRequest(
  @Json(name = "chat_id") val chatId: Long,
  @Json(name = "video_note") val videoNote: String,
  @Json(name = "reply_to_message_id") val replyToMessageId: Long? = null,
)

@JsonClass(generateAdapter = true)
data class TgCopyMessageRequest(
  @Json(name = "chat_id") val chatId: Long,
  @Json(name = "from_chat_id") val fromChatId: Long,
  @Json(name = "message_id") val messageId: Long,
  @Json(name = "caption") val caption: String? = null,
  @Json(name = "parse_mode") val parseMode: String? = null,
  @Json(name = "reply_to_message_id") val replyToMessageId: Long? = null,
)

interface TelegramApiService {
  @GET("/bot{token}/getMe")
  suspend fun getMe(@Path(value = "token", encoded = true) token: String): TgResponse<TgUser>

  @POST("/bot{token}/setMyCommands")
  suspend fun setMyCommands(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgSetCommandsRequest,
  ): TgResponse<Boolean>

  @POST("/bot{token}/deleteWebhook")
  suspend fun deleteWebhook(
    @Path(value = "token", encoded = true) token: String,
    @Query("drop_pending_updates") dropPendingUpdates: Boolean = false,
  ): TgResponse<Boolean>

  @GET("/bot{token}/getUpdates")
  suspend fun getUpdates(
    @Path(value = "token", encoded = true) token: String,
    @Query("offset") offset: Long? = null,
    @Query("timeout") timeoutSeconds: Int = 20,
  ): TgResponse<List<TgUpdate>>

  @POST("/bot{token}/sendMessage")
  suspend fun sendMessage(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgSendMessageRequest,
  ): TgResponse<TgMessage>

  @POST("/bot{token}/editMessageText")
  suspend fun editMessageText(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgEditMessageTextRequest,
  ): TgResponse<TgMessage>

  @POST("/bot{token}/sendPhoto")
  suspend fun sendPhoto(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgSendPhotoRequest,
  ): TgResponse<TgMessage>

  @POST("/bot{token}/sendVideo")
  suspend fun sendVideo(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgSendVideoRequest,
  ): TgResponse<TgMessage>

  @POST("/bot{token}/sendAnimation")
  suspend fun sendAnimation(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgSendAnimationRequest,
  ): TgResponse<TgMessage>

  @Multipart
  @POST("/bot{token}/sendPhoto")
  suspend fun sendPhotoMultipart(
    @Path(value = "token", encoded = true) token: String,
    @Part("chat_id") chatId: RequestBody,
    @Part photo: MultipartBody.Part,
    @Part("caption") caption: RequestBody? = null,
    @Part("parse_mode") parseMode: RequestBody? = null,
    @Part("reply_markup") replyMarkup: RequestBody? = null,
    @Part("reply_to_message_id") replyToMessageId: RequestBody? = null,
  ): TgResponse<TgMessage>

  @Multipart
  @POST("/bot{token}/sendVideo")
  suspend fun sendVideoMultipart(
    @Path(value = "token", encoded = true) token: String,
    @Part("chat_id") chatId: RequestBody,
    @Part video: MultipartBody.Part,
    @Part("caption") caption: RequestBody? = null,
    @Part("parse_mode") parseMode: RequestBody? = null,
    @Part("reply_markup") replyMarkup: RequestBody? = null,
    @Part("reply_to_message_id") replyToMessageId: RequestBody? = null,
  ): TgResponse<TgMessage>

  @Multipart
  @POST("/bot{token}/sendAnimation")
  suspend fun sendAnimationMultipart(
    @Path(value = "token", encoded = true) token: String,
    @Part("chat_id") chatId: RequestBody,
    @Part animation: MultipartBody.Part,
    @Part("caption") caption: RequestBody? = null,
    @Part("parse_mode") parseMode: RequestBody? = null,
    @Part("reply_markup") replyMarkup: RequestBody? = null,
    @Part("reply_to_message_id") replyToMessageId: RequestBody? = null,
  ): TgResponse<TgMessage>

  @POST("/bot{token}/answerCallbackQuery")
  suspend fun answerCallbackQuery(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgAnswerCallbackRequest,
  ): TgResponse<Boolean>

  @GET("/bot{token}/getChatMember")
  suspend fun getChatMember(
    @Path(value = "token", encoded = true) token: String,
    @Query("chat_id") chatId: Long,
    @Query("user_id") userId: Long,
  ): TgResponse<TgChatMember>

  @GET("/bot{token}/getChatMemberCount")
  suspend fun getChatMemberCount(
    @Path(value = "token", encoded = true) token: String,
    @Query("chat_id") chatId: Long,
  ): TgResponse<Int>

  @GET("/bot{token}/getChatAdministrators")
  suspend fun getChatAdministrators(
    @Path(value = "token", encoded = true) token: String,
    @Query("chat_id") chatId: Long,
  ): TgResponse<List<TgChatMember>>

  @POST("/bot{token}/banChatMember")
  suspend fun banChatMember(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgBanChatMemberRequest,
  ): TgResponse<Boolean>

  @POST("/bot{token}/unbanChatMember")
  suspend fun unbanChatMember(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgUnbanChatMemberRequest,
  ): TgResponse<Boolean>

  @POST("/bot{token}/restrictChatMember")
  suspend fun restrictChatMember(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgRestrictChatMemberRequest,
  ): TgResponse<Boolean>

  @POST("/bot{token}/setChatPermissions")
  suspend fun setChatPermissions(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgSetChatPermissionsRequest,
  ): TgResponse<Boolean>

  @POST("/bot{token}/pinChatMessage")
  suspend fun pinChatMessage(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgPinMessageRequest,
  ): TgResponse<Boolean>

  @POST("/bot{token}/unpinChatMessage")
  suspend fun unpinChatMessage(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgUnpinMessageRequest,
  ): TgResponse<Boolean>

  @POST("/bot{token}/deleteMessage")
  suspend fun deleteMessage(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgDeleteMessageRequest,
  ): TgResponse<Boolean>

  @POST("/bot{token}/sendPoll")
  suspend fun sendPoll(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgSendPollRequest,
  ): TgResponse<TgMessage>

  @POST("/bot{token}/sendSticker")
  suspend fun sendSticker(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgSendStickerRequest,
  ): TgResponse<TgMessage>

  @POST("/bot{token}/sendDocument")
  suspend fun sendDocument(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgSendDocumentRequest,
  ): TgResponse<TgMessage>

  @POST("/bot{token}/sendVoice")
  suspend fun sendVoice(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgSendVoiceRequest,
  ): TgResponse<TgMessage>

  @POST("/bot{token}/sendAudio")
  suspend fun sendAudio(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgSendAudioRequest,
  ): TgResponse<TgMessage>

  @POST("/bot{token}/sendVideoNote")
  suspend fun sendVideoNote(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgSendVideoNoteRequest,
  ): TgResponse<TgMessage>

  @POST("/bot{token}/copyMessage")
  suspend fun copyMessage(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgCopyMessageRequest,
  ): TgResponse<TgMessage>
}
