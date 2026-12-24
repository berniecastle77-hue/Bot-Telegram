package com.example

import com.example.data.local.AutoReplyEntity
import com.example.data.local.BotCommandEntity
import com.example.data.local.BotEntity
import com.example.data.local.MatchType
import com.example.domain.BotReplyEngine
import com.example.domain.IncomingContext
import com.example.domain.MatchSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BotReplyEngineTest {
  private val bot =
    BotEntity(
      id = 1L,
      name = "Soporte",
      username = "@soporte_test_bot",
      fallbackEnabled = true,
      fallbackReply = "No entendí: {mensaje}",
    )

  @Test
  fun normalizeCommand_stripsSlashAndInvalidChars() {
    assertEquals("hola_mundo", BotReplyEngine.normalizeCommand("/Hola-Mundo!"))
    assertEquals("precio_2026", BotReplyEngine.normalizeCommand("  /precio 2026 "))
  }

  @Test
  fun isValidBotToken_checksTelegramFormat() {
    assertTrue(BotReplyEngine.isValidBotToken("123456789:AAHdqTcvCH1vGWJxfSeofSAs0K5PALDsaw"))
    assertFalse(BotReplyEngine.isValidBotToken("not-a-valid-token"))
    assertFalse(BotReplyEngine.isValidBotToken("123:short"))
  }

  @Test
  fun evaluate_matchesSlashCommandWithBotMentionAndArgs() {
    val commands =
      listOf(
        BotCommandEntity(
          id = 10,
          botId = 1,
          command = "info",
          description = "Info",
          responseTemplate = "Tema: {args} para {nombre}",
        )
      )
    val match =
      BotReplyEngine.evaluate(
        bot = bot,
        commands = commands,
        autoReplies = emptyList(),
        context = IncomingContext(text = "/info@soporte_test_bot envios", userName = "Ana"),
      )
    assertNotNull(match)
    assertEquals("Tema: envios para Ana", match?.text)
    assertTrue(match?.source is MatchSource.Command)
  }

  @Test
  fun evaluate_picksHighestPriorityAutoReply() {
    val rules =
      listOf(
        AutoReplyEntity(
          id = 1,
          botId = 1,
          name = "Baja",
          triggerPattern = "precio",
          matchType = MatchType.CONTAINS.name,
          responseTemplate = "Respuesta baja",
          priority = 20,
        ),
        AutoReplyEntity(
          id = 2,
          botId = 1,
          name = "Alta",
          triggerPattern = "precio",
          matchType = MatchType.CONTAINS.name,
          responseTemplate = "Respuesta alta",
          priority = 90,
        ),
      )
    val match =
      BotReplyEngine.evaluate(
        bot = bot,
        commands = emptyList(),
        autoReplies = rules,
        context = IncomingContext(text = "Cuál es el precio hoy?"),
      )
    assertEquals("Respuesta alta", match?.text)
  }

  @Test
  fun evaluate_matchesRegexAndRejectsInvalidRegex() {
    assertNotNull(BotReplyEngine.validateRegex("[invalid"))
    assertNull(BotReplyEngine.validateRegex("^pedido\\s+#?\\d+$"))

    val rules =
      listOf(
        AutoReplyEntity(
          id = 3,
          botId = 1,
          name = "Pedido",
          triggerPattern = "^pedido\\s+#?\\d+$",
          matchType = MatchType.REGEX.name,
          responseTemplate = "Revisando {mensaje}",
          priority = 50,
        )
      )
    val match =
      BotReplyEngine.evaluate(
        bot = bot,
        commands = emptyList(),
        autoReplies = rules,
        context = IncomingContext(text = "pedido #4521"),
      )
    assertEquals("Revisando pedido #4521", match?.text)
  }

  @Test
  fun evaluate_fallsBackWhenNothingMatches() {
    val match =
      BotReplyEngine.evaluate(
        bot = bot,
        commands = emptyList(),
        autoReplies = emptyList(),
        context = IncomingContext(text = "xyz desconocido"),
      )
    assertEquals("No entendí: xyz desconocido", match?.text)
    assertEquals(MatchSource.Fallback, match?.source)
  }

  @Test
  fun evaluate_rendersGroupAdminVariablesAndInviteLinkRegex() {
    val commands =
      listOf(
        BotCommandEntity(
          id = 20,
          botId = 1,
          command = "ban",
          description = "Banear",
          responseTemplate = "Baneado {target} en {grupo}. Motivo: {motivo}",
        )
      )
    val rules =
      listOf(
        AutoReplyEntity(
          id = 21,
          botId = 1,
          name = "Anti-invitaciones",
          triggerPattern = "(https?://)?(t\\.me|telegram\\.me)/(joinchat/|\\+)[A-Za-z0-9_-]+",
          matchType = MatchType.REGEX.name,
          responseTemplate = "Sin enlaces, {nombre}",
          priority = 95,
        )
      )

    val banMatch =
      BotReplyEngine.evaluate(
        bot = bot,
        commands = commands,
        autoReplies = rules,
        context =
          IncomingContext(
            text = "/ban Spam repetido",
            userName = "Admin",
            groupTitle = "Comunidad Dev",
            targetName = "@spammer",
          ),
      )
    assertNotNull(banMatch)
    assertEquals("Baneado @spammer en Comunidad Dev. Motivo: Spam repetido", banMatch?.text)

    val inviteMatch =
      BotReplyEngine.evaluate(
        bot = bot,
        commands = commands,
        autoReplies = rules,
        context = IncomingContext(text = "Únete ya a https://t.me/+AbCdEf1234", userName = "Luis"),
      )
    assertNotNull(inviteMatch)
    assertTrue(inviteMatch!!.source is MatchSource.AutoReply)
  }
}
