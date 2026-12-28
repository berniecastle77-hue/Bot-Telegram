package com.example.domain

import com.example.data.remote.TgChat
import com.example.data.remote.TgMessage
import com.example.data.remote.TgUser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Formats detailed, HTML-safe moderation log cards for a bot's private Telegram log channel.
 * Every user-provided field is escaped so arbitrary names or message text can never break HTML parsing.
 */
object ModLogFormatter {
  private const val MAX_SNIPPET_LENGTH = 360
  private const val MAX_LINKS_SHOWN = 5
  private const val MAX_LINK_LENGTH = 120
  private const val MAX_LOG_LENGTH = 3900

  fun escapeHtml(raw: String): String =
    raw
      .replace("&", "&amp;")
      .replace("<", "&lt;")
      .replace(">", "&gt;")
      .replace("\"", "&quot;")

  fun formatUser(user: TgUser): String {
    val fullName = listOfNotNull(user.firstName.takeIf { it.isNotBlank() }, user.lastName?.takeIf { it.isNotBlank() })
      .joinToString(" ")
      .ifBlank { "Usuario" }
    val safeName = escapeHtml(fullName)
    val idPart = "<code>${user.id}</code>"
    val usernamePart = user.username?.takeIf { it.isNotBlank() }?.let { "@${escapeHtml(it)} · " }.orEmpty()
    return "<a href=\"tg://user?id=${user.id}\">$safeName</a> ($usernamePart$idPart)"
  }

  fun formatUserById(userId: Long, fallbackLabel: String? = null): String {
    val cleanLabel = fallbackLabel?.trim().orEmpty()
    return if (cleanLabel.isNotBlank() && cleanLabel != userId.toString()) {
      "<a href=\"tg://user?id=$userId\">${escapeHtml(cleanLabel)}</a> (<code>$userId</code>)"
    } else {
      "<a href=\"tg://user?id=$userId\">Usuario</a> (<code>$userId</code>)"
    }
  }

  fun formatChat(chat: TgChat): String {
    val title = escapeHtml(chat.title?.takeIf { it.isNotBlank() } ?: chat.firstName?.takeIf { it.isNotBlank() } ?: "Chat")
    val usernamePart = chat.username?.takeIf { it.isNotBlank() }?.let { " · @${escapeHtml(it)}" }.orEmpty()
    return "<b>$title</b> (<code>${chat.id}</code>)$usernamePart"
  }

  fun formatChatById(chatId: Long, title: String? = null): String {
    val safeTitle = title?.takeIf { it.isNotBlank() }?.let { "<b>${escapeHtml(it)}</b> " }.orEmpty()
    return "$safeTitle(<code>$chatId</code>)"
  }

  fun formatMessageLink(chat: TgChat, messageId: Long): String? {
    if (messageId <= 0L) return null
    val username = chat.username?.trim()?.removePrefix("@")?.takeIf { it.isNotBlank() }
    if (username != null) {
      return "https://t.me/$username/$messageId"
    }
    if (chat.type == "supergroup" || chat.type == "channel") {
      val idStr = chat.id.toString()
      if (idStr.startsWith("-100") && idStr.length > 4) {
        return "https://t.me/c/${idStr.removePrefix("-100")}/$messageId"
      }
    }
    return null
  }

  enum class EvidenceKind(val label: String, val supportsCaption: Boolean) {
    PHOTO("Foto", true),
    VIDEO("Video", true),
    ANIMATION("GIF/Animación", true),
    STICKER("Sticker", false),
    DOCUMENT("Archivo", true),
    VOICE("Nota de voz", true),
    AUDIO("Audio", true),
    VIDEO_NOTE("Videomensaje", false),
  }

  data class LogEvidence(
    val messageId: Long,
    val kind: EvidenceKind,
    val fileId: String,
    val fileName: String? = null,
    val captionSnippet: String? = null,
    val recordedAt: Long = System.currentTimeMillis(),
  )

  fun extractEvidence(message: TgMessage): LogEvidence? {
    val snippet = extractSnippet(message, maxLength = 220)
    message.photo?.lastOrNull()?.fileId?.takeIf { it.isNotBlank() }?.let { fid ->
      return LogEvidence(message.messageId, EvidenceKind.PHOTO, fid, captionSnippet = snippet)
    }
    message.video?.fileId?.takeIf { it.isNotBlank() }?.let { fid ->
      return LogEvidence(message.messageId, EvidenceKind.VIDEO, fid, fileName = message.video.fileName, captionSnippet = snippet)
    }
    message.animation?.fileId?.takeIf { it.isNotBlank() }?.let { fid ->
      return LogEvidence(message.messageId, EvidenceKind.ANIMATION, fid, fileName = message.animation.fileName, captionSnippet = snippet)
    }
    message.sticker?.fileId?.takeIf { it.isNotBlank() }?.let { fid ->
      return LogEvidence(message.messageId, EvidenceKind.STICKER, fid)
    }
    message.document?.fileId?.takeIf { it.isNotBlank() }?.let { fid ->
      return LogEvidence(message.messageId, EvidenceKind.DOCUMENT, fid, fileName = message.document.fileName, captionSnippet = snippet)
    }
    message.voice?.fileId?.takeIf { it.isNotBlank() }?.let { fid ->
      return LogEvidence(message.messageId, EvidenceKind.VOICE, fid, captionSnippet = snippet)
    }
    message.audio?.fileId?.takeIf { it.isNotBlank() }?.let { fid ->
      return LogEvidence(message.messageId, EvidenceKind.AUDIO, fid, fileName = message.audio.fileName, captionSnippet = snippet)
    }
    message.videoNote?.fileId?.takeIf { it.isNotBlank() }?.let { fid ->
      return LogEvidence(message.messageId, EvidenceKind.VIDEO_NOTE, fid)
    }
    return null
  }

  fun describeMedia(message: TgMessage): String? {
    val tags = mutableListOf<String>()
    if (message.isForwarded) tags.add("Reenviado")
    if (!message.photo.isNullOrEmpty()) tags.add("Foto")
    if (message.video != null) tags.add("Video")
    if (message.animation != null) tags.add("GIF/Animación")
    if (message.sticker != null) tags.add("Sticker")
    if (message.document != null) {
      val fname = message.document.fileName?.takeIf { it.isNotBlank() }
      tags.add(if (fname != null) "Archivo ($fname)" else "Archivo")
    }
    if (message.voice != null) tags.add("Nota de voz")
    if (message.audio != null) {
      val fname = message.audio.fileName?.takeIf { it.isNotBlank() }
      tags.add(if (fname != null) "Audio ($fname)" else "Audio")
    }
    if (message.videoNote != null) tags.add("Videomensaje")
    return tags.takeIf { it.isNotEmpty() }?.joinToString(", ")
  }

  fun extractSnippet(message: TgMessage, maxLength: Int = MAX_SNIPPET_LENGTH): String? {
    val raw = message.text?.takeIf { it.isNotBlank() } ?: message.caption?.takeIf { it.isNotBlank() } ?: return null
    val normalized = raw.trim()
    return if (normalized.length > maxLength) {
      normalized.take(maxLength - 1).trimEnd() + "…"
    } else {
      normalized
    }
  }

  fun formatTimestamp(epochMillis: Long = System.currentTimeMillis()): String {
    val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
    return sdf.format(Date(epochMillis))
  }

  fun buildDetail(
    chatLabelHtml: String,
    targetUserHtml: String? = null,
    moderatorHtml: String? = null,
    reason: String? = null,
    warnProgress: String? = null,
    action: String? = null,
    result: String? = null,
    contentType: String? = null,
    detectedLinks: List<String> = emptyList(),
    messageId: Long? = null,
    messageLink: String? = null,
    messageSnippet: String? = null,
    recentTexts: List<String> = emptyList(),
    extras: List<Pair<String, String>> = emptyList(),
    botUsername: String? = null,
    hashtags: List<String> = emptyList(),
    timestampMillis: Long = System.currentTimeMillis(),
  ): String {
    val lines = mutableListOf<String>()
    lines.add("<b>Grupo:</b> $chatLabelHtml")
    if (!targetUserHtml.isNullOrBlank()) {
      lines.add("<b>Usuario:</b> $targetUserHtml")
    }
    if (!moderatorHtml.isNullOrBlank()) {
      lines.add("<b>Moderador:</b> $moderatorHtml")
    }
    if (!reason.isNullOrBlank()) {
      lines.add("<b>Motivo:</b> ${escapeHtml(reason)}")
    }
    if (!warnProgress.isNullOrBlank()) {
      lines.add("<b>Advertencias:</b> <code>${escapeHtml(warnProgress)}</code>")
    }
    if (!action.isNullOrBlank()) {
      lines.add("<b>Acción:</b> ${escapeHtml(action)}")
    }
    if (!result.isNullOrBlank()) {
      lines.add("<b>Resultado:</b> ${escapeHtml(result)}")
    }
    if (!contentType.isNullOrBlank()) {
      lines.add("<b>Tipo:</b> ${escapeHtml(contentType)}")
    }
    if (detectedLinks.isNotEmpty()) {
      val shown =
        detectedLinks.take(MAX_LINKS_SHOWN).joinToString(" · ") { link ->
          val clipped = if (link.length > MAX_LINK_LENGTH) link.take(MAX_LINK_LENGTH - 1) + "…" else link
          "<code>${escapeHtml(clipped)}</code>"
        }
      lines.add("<b>Enlaces:</b> $shown")
    }
    for ((k, v) in extras) {
      if (k.isNotBlank() && v.isNotBlank()) {
        lines.add("<b>${escapeHtml(k)}:</b> ${escapeHtml(v)}")
      }
    }
    if (messageId != null && messageId > 0L) {
      val linkSuffix = messageLink?.takeIf { it.isNotBlank() }?.let { " · <a href=\"$it\">Ver mensaje</a>" }.orEmpty()
      lines.add("<b>Mensaje:</b> <code>#$messageId</code>$linkSuffix")
    }
    if (!messageSnippet.isNullOrBlank()) {
      val clipped =
        if (messageSnippet.length > MAX_SNIPPET_LENGTH) {
          messageSnippet.take(MAX_SNIPPET_LENGTH - 1).trimEnd() + "…"
        } else {
          messageSnippet
        }
      lines.add("<b>Contenido:</b>\n<blockquote>${escapeHtml(clipped)}</blockquote>")
    }
    if (recentTexts.isNotEmpty()) {
      val history =
        recentTexts.takeLast(5).joinToString("\n") { raw ->
          val clipped = if (raw.length > 140) raw.take(139).trimEnd() + "…" else raw
          "• ${escapeHtml(clipped)}"
        }
      lines.add("<b>Últimos mensajes (${recentTexts.size.coerceAtMost(5)}):</b>\n<blockquote>$history</blockquote>")
    }
    val cleanBot = botUsername?.trim()?.removePrefix("@")?.takeIf { it.isNotBlank() }
    if (cleanBot != null) {
      lines.add("<b>Bot:</b> @${escapeHtml(cleanBot)}")
    }
    lines.add("<b>Fecha:</b> <code>${formatTimestamp(timestampMillis)}</code>")

    val cleanTags =
      hashtags
        .map { it.trim().removePrefix("#").lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_áéíóúñ]"), "") }
        .filter { it.isNotEmpty() }
        .distinct()
    if (cleanTags.isNotEmpty()) {
      lines.add(cleanTags.joinToString(" ") { "#$it" })
    }

    val full = lines.joinToString("\n")
    return if (full.length > MAX_LOG_LENGTH) full.take(MAX_LOG_LENGTH - 1) + "…" else full
  }
}
