package com.example

import com.example.data.remote.TgMessage
import com.example.data.remote.TgMessageEntity
import com.example.domain.LinkDetector
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkDetectorTest {

  @Test
  fun detectsAllCommonLinkTypes() {
    val samples =
      listOf(
        "https://google.com",
        "Mira esto http://ejemplo.es/promo?x=1",
        "www.sitio-web.com",
        "Únete en t.me/mi_grupo",
        "telegram.me/+AbCdEf123",
        "discord.gg/abc123",
        "chat.whatsapp.com/XYZ987",
        "Revisa bit.ly/oferta",
        "Visita mi tienda en ofertas.shop",
        "Entra a promo.xyz/gratis",
        "Página oficial: ejemplo.com",
        "ftp://files.example.org/data",
        "tg://resolve?domain=botfather",
        "http://192.168.1.10/login",
      )
    samples.forEach { sample ->
      assertTrue("Expected link to be detected: $sample", LinkDetector.containsAnyLink(sample))
    }
  }

  @Test
  fun detectsHiddenTextLinkEntitiesAndCaptions() {
    val hiddenLinkMsg =
      TgMessage(
        text = "Haz clic aquí para ver",
        entities = listOf(TgMessageEntity(type = "text_link", url = "https://spam.example")),
      )
    assertTrue(LinkDetector.containsAnyLink(hiddenLinkMsg))

    val captionLinkMsg =
      TgMessage(
        caption = "Info en miweb.com",
      )
    assertTrue(LinkDetector.containsAnyLink(captionLinkMsg))

    val captionEntityMsg =
      TgMessage(
        caption = "Pulsa aquí",
        captionEntities = listOf(TgMessageEntity(type = "url")),
      )
    assertTrue(LinkDetector.containsAnyLink(captionEntityMsg))
  }

  @Test
  fun ignoresNormalMessagesAndUsernames() {
    val safeSamples =
      listOf(
        "Hola a todos!",
        "¿Alguien sabe cómo funciona /reglas?",
        "Versión 2.1.4 ya está lista",
        "Gracias @admin por la ayuda",
        "Nos vemos mañana... saludos",
        "Compré 3.5 kilos de manzanas",
      )
    safeSamples.forEach { sample ->
      assertFalse("Expected NO link in: $sample", LinkDetector.containsAnyLink(sample))
    }
  }

  @Test
  fun respectsAllowedDomainsWhitelist() {
    val whitelist = "youtube.com, https://miweb.org/"
    assertFalse(LinkDetector.containsDisallowedLink("Mira https://youtube.com/watch?v=123", whitelist))
    assertFalse(LinkDetector.containsDisallowedLink("También en m.youtube.com/shorts/abc", whitelist))
    assertFalse(LinkDetector.containsDisallowedLink("Visita miweb.org/guia", whitelist))
    assertTrue(LinkDetector.containsDisallowedLink("Spam en https://otro-sitio.com", whitelist))
    assertTrue(LinkDetector.containsDisallowedLink("Mira fake-youtube.com", whitelist))

    val allowedEntityMsg =
      TgMessage(
        text = "Tutorial oficial",
        entities = listOf(TgMessageEntity(type = "text_link", url = "https://www.youtube.com/watch?v=xyz")),
      )
    assertFalse(LinkDetector.containsDisallowedLink(allowedEntityMsg, whitelist))

    val blockedEntityMsg =
      TgMessage(
        text = "Oferta secreta",
        entities = listOf(TgMessageEntity(type = "text_link", url = "https://t.me/+spamlink")),
      )
    assertTrue(LinkDetector.containsDisallowedLink(blockedEntityMsg, whitelist))
  }
}
