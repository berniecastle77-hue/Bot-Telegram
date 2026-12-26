package com.example

import com.example.domain.GiveawayCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GiveawayCodecTest {

  @Test
  fun extractsChatIdFromLogInfo() {
    assertEquals(-1001928374650L, GiveawayCodec.extractChatId("Chat -1001928374650 · Carlos"))
    assertEquals(123456789L, GiveawayCodec.extractChatId("Chat 123456789"))
    assertNull(GiveawayCodec.extractChatId("Sistema interno"))
  }

  @Test
  fun normalizesQuickNoteKeys() {
    assertEquals("precios", GiveawayCodec.normalizeNoteKey(" #Precios! "))
    assertEquals("horario_2025", GiveawayCodec.normalizeNoteKey("Horario_2025"))
    assertEquals("reglas", GiveawayCodec.normalizeNoteKey("REGLAS"))
  }
}
