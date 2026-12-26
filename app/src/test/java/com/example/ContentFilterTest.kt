package com.example

import com.example.data.local.BotEntity
import com.example.data.remote.TgForwardOrigin
import com.example.data.remote.TgMediaStub
import com.example.data.remote.TgMessage
import com.example.domain.ContentFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentFilterTest {

  @Test
  fun detectsBannedWordsWithWordBoundaries() {
    val banned = "estafa, spam, mala palabra"
    assertEquals("estafa", ContentFilter.findBannedWord("Esto parece una ESTAFA total", banned))
    assertEquals("mala palabra", ContentFilter.findBannedWord("no digas mala palabra aquí", banned))
    // Partial substring inside another word should NOT trigger
    assertNull(ContentFilter.findBannedWord("estafador no, digo estafan", banned))
    assertNull(ContentFilter.findBannedWord("hola amigos", banned))
  }

  @Test
  fun detectsMediaAndForwardLocks() {
    val bot =
      BotEntity(
        name = "Test",
        blockForwards = true,
        blockStickers = true,
        blockGifs = true,
        blockVoiceAudio = true,
        bannedWords = "prohibido",
      )

    assertNotNull(
      ContentFilter.detectBlockedContent(
        TgMessage(forwardOrigin = TgForwardOrigin(type = "channel")),
        bot,
      )
    )
    assertNotNull(
      ContentFilter.detectBlockedContent(TgMessage(forwardDate = 1700000000L), bot)
    )
    assertNotNull(
      ContentFilter.detectBlockedContent(TgMessage(sticker = TgMediaStub("stk1")), bot)
    )
    assertNotNull(
      ContentFilter.detectBlockedContent(TgMessage(animation = TgMediaStub("gif1")), bot)
    )
    assertNotNull(
      ContentFilter.detectBlockedContent(TgMessage(voice = TgMediaStub("voi1")), bot)
    )
    assertNotNull(
      ContentFilter.detectBlockedContent(TgMessage(caption = "Texto prohibido"), bot)
    )
    assertNull(
      ContentFilter.detectBlockedContent(TgMessage(text = "Mensaje completamente normal"), bot)
    )
  }

  @Test
  fun evaluatesNightModeWindowsCorrectly() {
    // Overnight: 23:00 -> 07:00
    assertTrue(ContentFilter.isNightModeActive(23, 23, 7))
    assertTrue(ContentFilter.isNightModeActive(2, 23, 7))
    assertFalse(ContentFilter.isNightModeActive(7, 23, 7))
    assertFalse(ContentFilter.isNightModeActive(15, 23, 7))

    // Daytime: 09:00 -> 17:00
    assertTrue(ContentFilter.isNightModeActive(9, 9, 17))
    assertTrue(ContentFilter.isNightModeActive(16, 9, 17))
    assertFalse(ContentFilter.isNightModeActive(17, 9, 17))
    assertFalse(ContentFilter.isNightModeActive(8, 9, 17))

    // Same start and end disables window
    assertFalse(ContentFilter.isNightModeActive(12, 10, 10))
  }

  @Test
  fun parsesMultipleChatIds() {
    val ids = ContentFilter.parseChatIds("-1001234567890, -1009876543210; abc")
    assertEquals(listOf(-1001234567890L, -1009876543210L), ids)
  }
}
