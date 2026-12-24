package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.text.HtmlCompat
import com.example.data.local.ParseMode
import com.example.ui.theme.JetBrainsMonoFontFamily

private sealed interface RichBlock {
  data class Paragraph(val text: String) : RichBlock

  data class Quote(val text: String) : RichBlock
}

private fun splitIntoBlocks(rawHtml: String): List<RichBlock> {
  val regex = Regex("<blockquote>([\\s\\S]*?)</blockquote>", RegexOption.IGNORE_CASE)
  val blocks = mutableListOf<RichBlock>()
  var cursor = 0
  regex.findAll(rawHtml).forEach { match ->
    if (match.range.first > cursor) {
      val before = rawHtml.substring(cursor, match.range.first).trim('\n')
      if (before.isNotEmpty()) blocks.add(RichBlock.Paragraph(before))
    }
    val quoteContent = match.groupValues[1].trim()
    if (quoteContent.isNotEmpty()) blocks.add(RichBlock.Quote(quoteContent))
    cursor = match.range.last + 1
  }
  if (cursor < rawHtml.length) {
    val tail = rawHtml.substring(cursor).trim('\n')
    if (tail.isNotEmpty()) blocks.add(RichBlock.Paragraph(tail))
  }
  return if (blocks.isEmpty()) listOf(RichBlock.Paragraph(rawHtml)) else blocks
}

private fun parseTelegramHtmlSpan(
  raw: String,
  codeBg: Color,
  codeColor: Color,
  linkColor: Color,
): AnnotatedString = buildAnnotatedString {
  val tokenRegex =
    Regex(
      "(</?(?:b|strong|i|em|u|s|del|code|pre|a(?:\\s+href=\"[^\"]*\")?|tg-spoiler)>)",
      RegexOption.IGNORE_CASE,
    )

  var boldDepth = 0
  var italicDepth = 0
  var underlineDepth = 0
  var strikeDepth = 0
  var codeDepth = 0
  var linkDepth = 0

  fun currentSpanStyle(): SpanStyle? {
    val hasAny =
      boldDepth > 0 ||
        italicDepth > 0 ||
        underlineDepth > 0 ||
        strikeDepth > 0 ||
        codeDepth > 0 ||
        linkDepth > 0
    if (!hasAny) return null

    val decorations = mutableListOf<TextDecoration>()
    if (underlineDepth > 0 || linkDepth > 0) decorations.add(TextDecoration.Underline)
    if (strikeDepth > 0) decorations.add(TextDecoration.LineThrough)

    return SpanStyle(
      fontWeight = if (boldDepth > 0) FontWeight.Bold else null,
      fontStyle = if (italicDepth > 0) FontStyle.Italic else null,
      fontFamily = if (codeDepth > 0) JetBrainsMonoFontFamily else null,
      fontSize = if (codeDepth > 0) 12.5.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
      background = if (codeDepth > 0) codeBg else Color.Unspecified,
      color =
        when {
          linkDepth > 0 -> linkColor
          codeDepth > 0 -> codeColor
          else -> Color.Unspecified
        },
      textDecoration = if (decorations.isNotEmpty()) TextDecoration.combine(decorations) else null,
    )
  }

  fun decodeEntities(input: String): String =
    input
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&amp;", "&")
      .replace("&quot;", "\"")
      .replace("&#39;", "'")

  var cursor = 0
  tokenRegex.findAll(raw).forEach { match ->
    if (match.range.first > cursor) {
      val chunk = decodeEntities(raw.substring(cursor, match.range.first))
      val style = currentSpanStyle()
      if (style != null) {
        val start = length
        append(chunk)
        addStyle(style, start, length)
      } else {
        append(chunk)
      }
    }
    val tag = match.value.lowercase()
    when {
      tag == "<b>" || tag == "<strong>" -> boldDepth++
      tag == "</b>" || tag == "</strong>" -> boldDepth = (boldDepth - 1).coerceAtLeast(0)
      tag == "<i>" || tag == "<em>" -> italicDepth++
      tag == "</i>" || tag == "</em>" -> italicDepth = (italicDepth - 1).coerceAtLeast(0)
      tag == "<u>" -> underlineDepth++
      tag == "</u>" -> underlineDepth = (underlineDepth - 1).coerceAtLeast(0)
      tag == "<s>" || tag == "<del>" -> strikeDepth++
      tag == "</s>" || tag == "</del>" -> strikeDepth = (strikeDepth - 1).coerceAtLeast(0)
      tag == "<code>" || tag == "<pre>" -> codeDepth++
      tag == "</code>" || tag == "</pre>" -> codeDepth = (codeDepth - 1).coerceAtLeast(0)
      tag.startsWith("<a") -> linkDepth++
      tag == "</a>" -> linkDepth = (linkDepth - 1).coerceAtLeast(0)
    }
    cursor = match.range.last + 1
  }

  if (cursor < raw.length) {
    val tail = decodeEntities(raw.substring(cursor))
    val style = currentSpanStyle()
    if (style != null) {
      val start = length
      append(tail)
      addStyle(style, start, length)
    } else {
      append(tail)
    }
  }
}

/**
 * Renders Telegram HTML/Markdown bot messages with native bold, italic, code pills, and blockquotes.
 */
@Composable
fun TelegramRichText(
  text: String,
  parseMode: ParseMode,
  modifier: Modifier = Modifier,
  style: TextStyle = MaterialTheme.typography.bodyMedium,
  color: Color = MaterialTheme.colorScheme.onSurface,
) {
  val codeBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
  val codeColor = MaterialTheme.colorScheme.primary
  val quoteAccent = MaterialTheme.colorScheme.primary
  val quoteBg = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)

  if (parseMode != ParseMode.HTML) {
    Text(text = text, style = style, color = color, modifier = modifier)
    return
  }

  val blocks = remember(text) { splitIntoBlocks(text) }

  Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    blocks.forEach { block ->
      when (block) {
        is RichBlock.Paragraph -> {
          val annotated =
            remember(block.text, codeBg, codeColor) {
              parseTelegramHtmlSpan(block.text, codeBg, codeColor, codeColor)
            }
          Text(text = annotated, style = style, color = color)
        }
        is RichBlock.Quote -> {
          val annotated =
            remember(block.text, codeBg, codeColor) {
              parseTelegramHtmlSpan(block.text, codeBg, codeColor, codeColor)
            }
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .height(IntrinsicSize.Min)
                .clip(RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 10.dp, bottomEnd = 10.dp))
                .background(quoteBg),
          ) {
            Box(
              modifier = Modifier.width(3.5.dp).fillMaxHeight().background(quoteAccent)
            )
            Text(
              text = annotated,
              style = style.copy(lineHeight = 19.sp),
              color = color.copy(alpha = 0.92f),
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            )
          }
        }
      }
    }
  }
}

/**
 * Strips raw HTML tags cleanly for compact list-card previews.
 */
@Composable
fun TelegramPreviewText(
  text: String,
  parseMode: ParseMode,
  maxLines: Int = 2,
  style: TextStyle = MaterialTheme.typography.bodyMedium,
  color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
  val clean =
    remember(text, parseMode) {
      if (parseMode == ParseMode.HTML) {
        HtmlCompat.fromHtml(
            text.replace("\n", " "),
            HtmlCompat.FROM_HTML_MODE_COMPACT,
          )
          .toString()
          .replace(Regex("\\s+"), " ")
          .trim()
      } else {
        text.replace("\n", " ").trim()
      }
    }
  Text(
    text = clean,
    style = style,
    color = color,
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis,
  )
}
