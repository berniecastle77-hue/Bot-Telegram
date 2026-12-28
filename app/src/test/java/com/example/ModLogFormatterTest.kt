package com.example

import com.example.data.remote.TgChat
import com.example.data.remote.TgForwardOrigin
import com.example.data.remote.TgMediaStub
import com.example.data.remote.TgMessage
import com.example.data.remote.TgMessageEntity
import com.example.data.remote.TgUser
import com.example.domain.LinkDetector
import com.example.domain.ModLogFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModLogFormatterTest {
  @Test
  fun formatUser_escapesHtmlAndIncludesLinkAndUsername() {
    val user = TgUser(id = 42L, firstName = "Ana <script>", lastName = "L&Z", username = "ana_lz")
    val formatted = ModLogFormatter.formatUser(user)
    assertEquals(
      "<a href=\"tg://user?id=42\">Ana &lt;script&gt; L&amp;Z</a> (@ana_lz · <code>42</code>)",
      formatted,
    )
  }

  @Test
  fun formatMessageLink_handlesPublicSupergroupAndPrivate() {
    val pub = TgChat(id = -1001234567890L, type = "supergroup", username = "mi_grupo")
    assertEquals("https://t.me/mi_grupo/99", ModLogFormatter.formatMessageLink(pub, 99L))

    val privSuper = TgChat(id = -1001234567890L, type = "supergroup")
    assertEquals("https://t.me/c/1234567890/55", ModLogFormatter.formatMessageLink(privSuper, 55L))

    val dm = TgChat(id = 12345L, type = "private")
    assertNull(ModLogFormatter.formatMessageLink(dm, 10L))
  }

  @Test
  fun describeMedia_combinesForwardedAndMediaTypes() {
    val msg =
      TgMessage(
        forwardOrigin = TgForwardOrigin(type = "user"),
        photo = listOf(TgMediaStub(fileId = "abc")),
      )
    assertEquals("Reenviado, Foto", ModLogFormatter.describeMedia(msg))
  }

  @Test
  fun buildDetail_includesAllFieldsAndNormalizedHashtags() {
    val chat = TgChat(id = -100555L, type = "supergroup", title = "Comunidad & Tech")
    val user = TgUser(id = 100L, firstName = "Luis", username = "luis")
    val html =
      ModLogFormatter.buildDetail(
        chatLabelHtml = ModLogFormatter.formatChat(chat),
        targetUserHtml = ModLogFormatter.formatUser(user),
        moderatorHtml = "Sistema automático",
        reason = "Enlace no permitido",
        warnProgress = "2/3",
        action = "Mensaje eliminado · Advertencia aplicada",
        result = "OK",
        contentType = "Foto",
        detectedLinks = listOf("https://spam.example/promo"),
        messageId = 77L,
        messageLink = "https://t.me/c/555/77",
        messageSnippet = "Visita <https://spam.example/promo>",
        botUsername = "@MiBot",
        hashtags = listOf("AntiLink", "WARN", "warn"),
        timestampMillis = 1_700_000_000_000L,
      )
    assertTrue(html.contains("<b>Grupo:</b> <b>Comunidad &amp; Tech</b> (<code>-100555</code>)"))
    assertTrue(html.contains("<b>Advertencias:</b> <code>2/3</code>"))
    assertTrue(html.contains("<b>Enlaces:</b> <code>https://spam.example/promo</code>"))
    assertTrue(html.contains("<a href=\"https://t.me/c/555/77\">Ver mensaje</a>"))
    assertTrue(html.contains("<blockquote>Visita &lt;https://spam.example/promo&gt;</blockquote>"))
    assertTrue(html.contains("<b>Bot:</b> @MiBot"))
    assertTrue(html.contains("#antilink #warn"))
  }

  @Test
  fun findDisallowedLinks_extractsHiddenTextLinks() {
    val msg =
      TgMessage(
        text = "Haz clic aquí para entrar",
        entities =
          listOf(
            TgMessageEntity(type = "text_link", offset = 9, length = 4, url = "https://malo.example/join"),
          ),
      )
    val links = LinkDetector.findDisallowedLinks(msg, "ejemplo.com")
    assertEquals(listOf("https://malo.example/join"), links)
  }

  @Test
  fun extractEvidence_handlesStickerDocumentAndHighestResPhoto() {
    val stickerMsg = TgMessage(messageId = 10L, sticker = TgMediaStub(fileId = "stk_1"))
    val stickerEv = ModLogFormatter.extractEvidence(stickerMsg)
    assertEquals(ModLogFormatter.EvidenceKind.STICKER, stickerEv?.kind)
    assertEquals("stk_1", stickerEv?.fileId)
    assertEquals(false, stickerEv?.kind?.supportsCaption)

    val docMsg =
      TgMessage(
        messageId = 11L,
        document = TgMediaStub(fileId = "doc_1", fileName = "promo.apk"),
        caption = "Instala esto",
      )
    val docEv = ModLogFormatter.extractEvidence(docMsg)
    assertEquals(ModLogFormatter.EvidenceKind.DOCUMENT, docEv?.kind)
    assertEquals("promo.apk", docEv?.fileName)
    assertEquals("Instala esto", docEv?.captionSnippet)
    assertEquals("Archivo (promo.apk)", ModLogFormatter.describeMedia(docMsg))

    val photoMsg =
      TgMessage(
        messageId = 12L,
        photo = listOf(TgMediaStub("small"), TgMediaStub("largest")),
      )
    assertEquals("largest", ModLogFormatter.extractEvidence(photoMsg)?.fileId)
  }

  @Test
  fun describeMedia_includesVideoNote() {
    val msg = TgMessage(messageId = 20L, videoNote = TgMediaStub(fileId = "vn_1"))
    assertEquals("Videomensaje", ModLogFormatter.describeMedia(msg))
    assertEquals(ModLogFormatter.EvidenceKind.VIDEO_NOTE, ModLogFormatter.extractEvidence(msg)?.kind)
    assertEquals(false, ModLogFormatter.extractEvidence(msg)?.kind?.supportsCaption)
  }

  @Test
  fun buildDetail_includesRecentTextsHistory() {
    val html =
      ModLogFormatter.buildDetail(
        chatLabelHtml = ModLogFormatter.formatChatById(-100555L, "Grupo"),
        moderatorHtml = "Sistema",
        action = "Ban aplicado",
        recentTexts = listOf("hola <spam>", "mira este link"),
      )
    assertTrue(html.contains("<b>Últimos mensajes (2):</b>"))
    assertTrue(html.contains("hola &lt;spam&gt;"))
    assertTrue(html.contains("mira este link"))
  }
}
