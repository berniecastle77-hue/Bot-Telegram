package com.example

import com.example.data.local.BotEntity
import com.example.data.local.GroupAdminPack
import com.example.data.local.InlineButtonCodec
import com.example.data.local.MatchType
import com.example.data.local.MediaType
import com.example.domain.BotReplyEngine
import com.example.domain.IncomingContext
import com.example.domain.MatchSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GroupAdminPackTest {

  @Test
  fun buildCommandsAndRules_haveValidUniqueNamesAndRegexes() {
    val commands = GroupAdminPack.buildCommands(botId = 1L)
    val rules = GroupAdminPack.buildAutoReplies(botId = 1L)

    assertEquals(50, commands.size)
    assertEquals(commands.size, commands.map { it.command }.toSet().size)
    assertTrue(commands.all { it.command == BotReplyEngine.normalizeCommand(it.command) })
    assertTrue(commands.all { it.description.isNotBlank() && it.responseTemplate.isNotBlank() })

    assertEquals(12, rules.size)
    rules
      .filter { MatchType.fromKey(it.matchType) == MatchType.REGEX }
      .forEach { rule ->
        assertNull("Invalid regex in ${rule.name}", BotReplyEngine.validateRegex(rule.triggerPattern))
      }

    val bot = BotEntity(id = 1L, name = "AdminBot", username = "@admin_bot")
    val match =
      BotReplyEngine.evaluate(
        bot = bot,
        commands = commands,
        autoReplies = rules,
        context = IncomingContext(text = "/reglas", userName = "Sofia", groupTitle = "Devs"),
      )
    assertNotNull(match)
    assertTrue(match!!.source is MatchSource.Command)
    assertTrue(match.text.contains("Devs"))

    commands.forEach { cmd ->
      val buttons = InlineButtonCodec.decode(cmd.buttonsJson)
      assertTrue(
        "Command /${cmd.command} is missing close button",
        buttons.any { it.callbackData == GroupAdminPack.CLOSE_MESSAGE_CALLBACK },
      )
    }
    rules.forEach { rule ->
      val buttons = InlineButtonCodec.decode(rule.buttonsJson)
      assertTrue(
        "Rule ${rule.name} is missing close button",
        buttons.any { it.callbackData == GroupAdminPack.CLOSE_MESSAGE_CALLBACK },
      )
    }

    val startWithMedia =
      commands
        .first { it.command == "start" }
        .copy(mediaType = MediaType.PHOTO.name, mediaSource = "https://example.com/banner.jpg")
    val mediaMatch =
      BotReplyEngine.evaluate(
        bot = bot,
        commands = listOf(startWithMedia),
        autoReplies = emptyList(),
        context = IncomingContext(text = "/start", userName = "Leo", groupTitle = "MiGrupo"),
      )
    assertNotNull(mediaMatch)
    assertEquals(MediaType.PHOTO, mediaMatch!!.mediaType)
    assertEquals("https://example.com/banner.jpg", mediaMatch.mediaSource)
    assertTrue(mediaMatch.hasMedia)
  }
}
