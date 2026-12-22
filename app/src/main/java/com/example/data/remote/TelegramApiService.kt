package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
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
data class TgMessage(
  @Json(name = "message_id") val messageId: Long = 0L,
  @Json(name = "from") val from: TgUser? = null,
  @Json(name = "chat") val chat: TgChat = TgChat(),
  @Json(name = "text") val text: String? = null,
  @Json(name = "date") val date: Long = 0L,
)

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
  @Json(name = "callback_query") val callbackQuery: TgCallbackQuery? = null,
)

@JsonClass(generateAdapter = true)
data class TgAnswerCallbackRequest(
  @Json(name = "callback_query_id") val callbackQueryId: String,
  @Json(name = "text") val text: String? = null,
)

interface TelegramApiService {
  @GET("bot{token}/getMe")
  suspend fun getMe(@Path(value = "token", encoded = true) token: String): TgResponse<TgUser>

  @POST("bot{token}/setMyCommands")
  suspend fun setMyCommands(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgSetCommandsRequest,
  ): TgResponse<Boolean>

  @POST("bot{token}/deleteWebhook")
  suspend fun deleteWebhook(
    @Path(value = "token", encoded = true) token: String,
    @Query("drop_pending_updates") dropPendingUpdates: Boolean = false,
  ): TgResponse<Boolean>

  @GET("bot{token}/getUpdates")
  suspend fun getUpdates(
    @Path(value = "token", encoded = true) token: String,
    @Query("offset") offset: Long? = null,
    @Query("timeout") timeoutSeconds: Int = 20,
  ): TgResponse<List<TgUpdate>>

  @POST("bot{token}/sendMessage")
  suspend fun sendMessage(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgSendMessageRequest,
  ): TgResponse<TgMessage>

  @POST("bot{token}/answerCallbackQuery")
  suspend fun answerCallbackQuery(
    @Path(value = "token", encoded = true) token: String,
    @Body request: TgAnswerCallbackRequest,
  ): TgResponse<Boolean>
}
