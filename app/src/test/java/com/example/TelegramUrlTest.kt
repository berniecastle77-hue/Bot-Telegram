package com.example

import com.example.data.remote.TelegramApiService
import com.example.data.remote.TgEditMessageTextRequest
import com.example.data.remote.TgSendPhotoRequest
import com.example.data.remote.TgSendVideoRequest
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

class TelegramUrlTest {
  private val dummyToken = "123456789:AAHdqTcvCH1vGWJxfSeofSAs0K5PALDsaw"

  private fun createCapturingApi(captured: MutableList<String>): TelegramApiService {
    val client =
      OkHttpClient.Builder()
        .addInterceptor { chain ->
          val req = chain.request()
          captured.add(req.url.toString())
          Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body("""{"ok":true,"result":[]}""".toResponseBody("application/json".toMediaType()))
            .build()
        }
        .build()

    val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    return Retrofit.Builder()
      .baseUrl("https://api.telegram.org/")
      .client(client)
      .addConverterFactory(MoshiConverterFactory.create(moshi))
      .build()
      .create(TelegramApiService::class.java)
  }

  @Test
  fun getUpdates_resolvesColonTokenUrlProperlyWithQueryParams() = runTest {
    val captured = mutableListOf<String>()
    val api = createCapturingApi(captured)

    api.getUpdates(token = dummyToken, offset = 42L, timeoutSeconds = 20)

    assertEquals(
      listOf("https://api.telegram.org/bot$dummyToken/getUpdates?offset=42&timeout=20"),
      captured,
    )
  }

  @Test
  fun deleteWebhook_resolvesColonTokenUrlProperlyWithQueryParam() = runTest {
    val captured = mutableListOf<String>()
    val client =
      OkHttpClient.Builder()
        .addInterceptor { chain ->
          val req = chain.request()
          captured.add(req.url.toString())
          Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body("""{"ok":true,"result":true}""".toResponseBody("application/json".toMediaType()))
            .build()
        }
        .build()

    val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    val api =
      Retrofit.Builder()
        .baseUrl("https://api.telegram.org/")
        .client(client)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(TelegramApiService::class.java)

    api.deleteWebhook(token = dummyToken, dropPendingUpdates = false)

    assertEquals(
      listOf("https://api.telegram.org/bot$dummyToken/deleteWebhook?drop_pending_updates=false"),
      captured,
    )
  }

  @Test
  fun editMessageText_resolvesColonTokenUrlProperly() = runTest {
    val captured = mutableListOf<String>()
    val client =
      OkHttpClient.Builder()
        .addInterceptor { chain ->
          val req = chain.request()
          captured.add(req.url.toString())
          Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body("""{"ok":true,"result":{"message_id":7,"chat":{"id":123}}}""".toResponseBody("application/json".toMediaType()))
            .build()
        }
        .build()

    val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    val api =
      Retrofit.Builder()
        .baseUrl("https://api.telegram.org/")
        .client(client)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(TelegramApiService::class.java)

    api.editMessageText(
      token = dummyToken,
      request = TgEditMessageTextRequest(chatId = 123L, messageId = 7L, text = "Actualizado"),
    )

    assertEquals(
      listOf("https://api.telegram.org/bot$dummyToken/editMessageText"),
      captured,
    )
  }

  @Test
  fun sendPhotoAndVideo_resolveColonTokenUrlsProperly() = runTest {
    val captured = mutableListOf<String>()
    val client =
      OkHttpClient.Builder()
        .addInterceptor { chain ->
          val req = chain.request()
          captured.add(req.url.toString())
          Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body("""{"ok":true,"result":{"message_id":9,"chat":{"id":123}}}""".toResponseBody("application/json".toMediaType()))
            .build()
        }
        .build()

    val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    val api =
      Retrofit.Builder()
        .baseUrl("https://api.telegram.org/")
        .client(client)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(TelegramApiService::class.java)

    api.sendPhoto(
      token = dummyToken,
      request = TgSendPhotoRequest(chatId = 123L, photo = "https://example.com/a.jpg", caption = "Hola"),
    )
    api.sendVideo(
      token = dummyToken,
      request = TgSendVideoRequest(chatId = 123L, video = "https://example.com/v.mp4", caption = "Video"),
    )

    assertEquals(
      listOf(
        "https://api.telegram.org/bot$dummyToken/sendPhoto",
        "https://api.telegram.org/bot$dummyToken/sendVideo",
      ),
      captured,
    )
  }
}
