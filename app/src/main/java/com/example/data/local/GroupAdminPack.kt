package com.example.data.local

/**
 * Curated pack of 50 styled Telegram group-administration commands and 12 anti-spam auto-replies.
 * Uses Telegram HTML formatting (bold, italic, code, blockquotes) and inline keyboards with a
 * standard "Listo" button that deletes/closes the message.
 */
object GroupAdminPack {
  const val CLOSE_MESSAGE_CALLBACK = "tf_close"
  val CLOSE_BUTTON = InlineButton(text = "✅ Listo", callbackData = CLOSE_MESSAGE_CALLBACK)
  private const val DIV = "━━━━━━━━━━━━━━━━━━"

  private fun appendCloseButton(rawJson: String): String {
    val existing = InlineButtonCodec.decode(rawJson).toMutableList()
    if (existing.none { it.callbackData == CLOSE_MESSAGE_CALLBACK }) {
      existing.add(CLOSE_BUTTON)
    }
    return InlineButtonCodec.encode(existing)
  }

  fun buildCommands(botId: Long): List<BotCommandEntity> = listOf(
    // --- Bienvenida y Comunidad ---
    BotCommandEntity(
      botId = botId,
      command = "start",
      description = "Menú principal y bienvenida",
      responseTemplate =
        "🤖 <b>Panel de {grupo}</b>\n$DIV\n" +
          "<blockquote>👋 ¡Hola <b>{nombre}</b>! Soy tu asistente de moderación, bienvenida y control anti-spam para grupos de Telegram.</blockquote>\n" +
          "▸ Añádeme como <b>administrador</b> del grupo\n" +
          "▸ Pulsa un botón o escribe <code>/ayuda</code>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(
            InlineButton("📜 Reglas", callbackData = "/reglas"),
            InlineButton("🛡 Comandos", callbackData = "/ayuda"),
            InlineButton("🚨 Reportar", callbackData = "/report"),
            InlineButton("ℹ️ Mi info", callbackData = "/info"),
          )
        ),
      sortOrder = 0,
    ),
    BotCommandEntity(
      botId = botId,
      command = "ayuda",
      description = "Centro de comandos por categoría",
      responseTemplate =
        "🛡 <b>Centro de Ayuda · {grupo}</b>\n$DIV\n" +
          "<b>🔨 Moderación</b>\n" +
          "<blockquote><code>/ban</code> · <code>/unban</code> · <code>/kick</code> · <code>/mute</code> · <code>/unmute</code>\n" +
          "<code>/warn</code> · <code>/warns</code> · <code>/resetwarns</code> · <code>/promote</code> · <code>/demote</code></blockquote>\n" +
          "<b>📌 Mensajes y Chat</b>\n" +
          "<blockquote><code>/pin</code> · <code>/unpin</code> · <code>/del</code> · <code>/limpiar</code>\n" +
          "<code>/modo_lento</code> · <code>/silencio_noche</code> · <code>/titulo</code></blockquote>\n" +
          "<b>🔒 Anti-Spam y Filtros</b>\n" +
          "<blockquote><code>/antispam</code> · <code>/antilink</code> · <code>/flood</code> · <code>/filtro</code> · <code>/report</code></blockquote>\n" +
          "<b>👥 Comunidad y Avisos</b>\n" +
          "<blockquote><code>/reglas</code> · <code>/bienvenida</code> · <code>/bienvenida_vip</code> · <code>/despedida</code>\n" +
          "<code>/aviso</code> · <code>/evento</code> · <code>/mantenimiento</code> · <code>/horario</code> · <code>/canal</code>\n" +
          "<code>/redes</code> · <code>/faq</code> · <code>/miembros</code> · <code>/admins</code> · <code>/notas</code>\n" +
          "<code>/encuesta</code> · <code>/votar</code> · <code>/sorteo</code> · <code>/verificar</code> · <code>/estado</code></blockquote>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(
            InlineButton("📜 Ver reglas", callbackData = "/reglas"),
            InlineButton("🔒 Anti-spam", callbackData = "/antispam"),
          )
        ),
      sortOrder = 1,
    ),
    BotCommandEntity(
      botId = botId,
      command = "reglas",
      description = "Normas oficiales del grupo",
      responseTemplate =
        "📜 <b>Reglas de {grupo}</b>\n$DIV\n" +
          "<blockquote><b>1.</b> Trata con respeto a toda la comunidad.\n" +
          "<b>2.</b> Cero spam, cadenas o publicidad sin permiso.\n" +
          "<b>3.</b> No compartas enlaces sospechosos o de invitación.\n" +
          "<b>4.</b> Mantén los temas relevantes al grupo.\n" +
          "<b>5.</b> Usa <code>/report</code> si detectas un abuso.</blockquote>\n" +
          "<i>⚠️ Acumular 3 advertencias provoca expulsión automática del grupo.</i>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(
            InlineButton("🚨 Reportar", callbackData = "/report"),
            InlineButton("🛡 Comandos", callbackData = "/ayuda"),
          )
        ),
      sortOrder = 2,
    ),
    BotCommandEntity(
      botId = botId,
      command = "bienvenida",
      description = "Saludo para nuevos miembros",
      responseTemplate =
        "🎉 <b>¡Bienvenido/a a {grupo}!</b>\n$DIV\n" +
          "<blockquote>Nos alegra tenerte aquí, <b>{nombre}</b> ({usuario}).\nPreséntate con la comunidad y lee las normas para mantener un buen ambiente.</blockquote>\n" +
          "▸ Usa <code>/reglas</code> antes de publicar\n" +
          "▸ Escribe <code>/faq</code> para resolver dudas rápidas",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(
            InlineButton("📜 Leer reglas", callbackData = "/reglas"),
            InlineButton("❓ Preguntas", callbackData = "/faq"),
          )
        ),
      sortOrder = 3,
    ),
    BotCommandEntity(
      botId = botId,
      command = "despedida",
      description = "Mensaje al salir un miembro",
      responseTemplate =
        "👋 <b>Hasta pronto, {nombre}</b>\n$DIV\n" +
          "<i>Esperamos volver a verte pronto por <b>{grupo}</b>.</i>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 4,
    ),
    BotCommandEntity(
      botId = botId,
      command = "faq",
      description = "Preguntas frecuentes del grupo",
      responseTemplate =
        "❓ <b>Preguntas Frecuentes</b>\n$DIV\n" +
          "<blockquote><b>¿Cómo contacto a un admin?</b>\nResponde al mensaje con <code>/report motivo</code> o consulta <code>/admins</code>.\n\n" +
          "<b>¿Puedo compartir enlaces?</b>\nSolo si aportan al tema. Enlaces de invitación son filtrados.\n\n" +
          "<b>¿Cómo veo mi estado?</b>\nEscribe <code>/warns</code> o <code>/info</code>.</blockquote>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(
            InlineButton("🛡 Ver admins", callbackData = "/admins"),
            InlineButton("💬 Soporte", callbackData = "/soporte"),
          )
        ),
      sortOrder = 5,
    ),
    BotCommandEntity(
      botId = botId,
      command = "soporte",
      description = "Cómo pedir ayuda al equipo",
      responseTemplate =
        "🆘 <b>Soporte · {grupo}</b>\n$DIV\n" +
          "<blockquote>Describe tu problema en un solo mensaje con detalles claros.\nUn administrador o moderador te responderá lo antes posible.</blockquote>\n" +
          "▸ Hora de solicitud: <code>{hora}</code> · <code>{fecha}</code>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(InlineButton("🛡 Ver admins", callbackData = "/admins"))
        ),
      sortOrder = 6,
    ),
    BotCommandEntity(
      botId = botId,
      command = "link",
      description = "Comparte el enlace oficial del grupo",
      responseTemplate =
        "🔗 <b>Enlace oficial de {grupo}</b>\n$DIV\n" +
          "<blockquote>Edita este comando en TeleForge para pegar el enlace real de tu grupo o canal.</blockquote>\n" +
          "▸ Ejemplo: <code>https://t.me/tu_grupo</code>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 7,
    ),

    // --- Moderación ---
    BotCommandEntity(
      botId = botId,
      command = "ban",
      description = "Bloquea permanentemente al usuario",
      responseTemplate =
        "🔨 <b>Usuario Bloqueado</b>\n$DIV\n" +
          "<blockquote><b>Usuario:</b> {target}\n<b>Grupo:</b> {grupo}\n<b>Motivo:</b> {motivo}\n<b>Moderador:</b> {nombre}</blockquote>\n" +
          "<i>El usuario no podrá volver a entrar sin <code>/unban</code>.</i>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 8,
    ),
    BotCommandEntity(
      botId = botId,
      command = "unban",
      description = "Desbloquea a un usuario por ID",
      responseTemplate =
        "✅ <b>Bloqueo Levantado</b>\n$DIV\n" +
          "<blockquote><b>Usuario:</b> {target}\n<b>Grupo:</b> {grupo}\n<b>Aprobado por:</b> {nombre}</blockquote>\n" +
          "<i>Ya puede volver a unirse al grupo.</i>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 9,
    ),
    BotCommandEntity(
      botId = botId,
      command = "kick",
      description = "Expulsa sin bloquear",
      responseTemplate =
        "🚪 <b>Usuario Expulsado</b>\n$DIV\n" +
          "<blockquote><b>Usuario:</b> {target}\n<b>Motivo:</b> {motivo}\n<b>Acción por:</b> {nombre}</blockquote>\n" +
          "<i>Puede volver a entrar si cuenta con invitación.</i>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 10,
    ),
    BotCommandEntity(
      botId = botId,
      command = "mute",
      description = "Silencia temporalmente (ej. /mute 60)",
      responseTemplate =
        "🔇 <b>Usuario Silenciado</b>\n$DIV\n" +
          "<blockquote><b>Usuario:</b> {target}\n<b>Duración / nota:</b> {motivo}\n<b>Moderador:</b> {nombre}</blockquote>\n" +
          "<i>Usa <code>/unmute</code> para restaurar permisos.</i>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 11,
    ),
    BotCommandEntity(
      botId = botId,
      command = "unmute",
      description = "Restaura permiso de escribir",
      responseTemplate =
        "🔊 <b>Silencio Removido</b>\n$DIV\n" +
          "<blockquote><b>{target}</b> ya puede volver a participar en <b>{grupo}</b>.</blockquote>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 12,
    ),
    BotCommandEntity(
      botId = botId,
      command = "warn",
      description = "Añade advertencia (3 = expulsión)",
      responseTemplate =
        "⚠️ <b>Advertencia Registrada</b>\n$DIV\n" +
          "<blockquote><b>Usuario:</b> {target}\n<b>Motivo:</b> {motivo}\n<b>Moderador:</b> {nombre}</blockquote>\n" +
          "<i>Al llegar a <code>3/3</code> el usuario será expulsado automáticamente del grupo.</i>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(InlineButton("📜 Ver reglas", callbackData = "/reglas"))
        ),
      sortOrder = 13,
    ),
    BotCommandEntity(
      botId = botId,
      command = "warns",
      description = "Consulta advertencias de un usuario",
      responseTemplate =
        "📋 <b>Historial de Advertencias</b>\n$DIV\n" +
          "<blockquote><b>Usuario:</b> {target}\n<b>Grupo:</b> {grupo}</blockquote>\n" +
          "<i>En un grupo activo, responde al mensaje del usuario para ver su conteo exacto.</i>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 14,
    ),
    BotCommandEntity(
      botId = botId,
      command = "resetwarns",
      description = "Reinicia las advertencias a cero",
      responseTemplate =
        "🧹 <b>Advertencias Limpiadas</b>\n$DIV\n" +
          "<blockquote>Se reinició el contador de <b>{target}</b> en <b>{grupo}</b>.</blockquote>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 15,
    ),
    BotCommandEntity(
      botId = botId,
      command = "promote",
      description = "Plantilla para ascender a moderador",
      responseTemplate =
        "👑 <b>Nuevo Moderador</b>\n$DIV\n" +
          "<blockquote><b>{target}</b> ha sido designado como colaborador en <b>{grupo}</b>.\n<b>Autorizado por:</b> {nombre}</blockquote>\n" +
          "<i>Recuerda otorgar los permisos en la configuración de Telegram.</i>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 16,
    ),
    BotCommandEntity(
      botId = botId,
      command = "demote",
      description = "Aviso de retiro de permisos",
      responseTemplate =
        "📉 <b>Cambio de Rol</b>\n$DIV\n" +
          "<blockquote><b>{target}</b> ya no forma parte de la moderación de <b>{grupo}</b>.</blockquote>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 17,
    ),

    // --- Mensajes y Control del Chat ---
    BotCommandEntity(
      botId = botId,
      command = "pin",
      description = "Fija el mensaje respondido",
      responseTemplate =
        "📌 <b>Mensaje Fijado</b>\n$DIV\n" +
          "<blockquote><b>{nombre}</b> ha fijado un anuncio importante en <b>{grupo}</b>.</blockquote>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 18,
    ),
    BotCommandEntity(
      botId = botId,
      command = "unpin",
      description = "Desfija el mensaje respondido",
      responseTemplate =
        "📍 <b>Mensaje Desfijado</b>\n$DIV\n" +
          "<i>El anuncio ya no está fijado en la parte superior.</i>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 19,
    ),
    BotCommandEntity(
      botId = botId,
      command = "del",
      description = "Elimina el mensaje respondido",
      responseTemplate =
        "🗑 <b>Mensaje Eliminado</b>\n$DIV\n" +
          "<i>Acción ejecutada por {nombre}.</i>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 20,
    ),
    BotCommandEntity(
      botId = botId,
      command = "limpiar",
      description = "Aviso de limpieza de mensajes",
      responseTemplate =
        "🧼 <b>Limpieza del Chat</b>\n$DIV\n" +
          "<blockquote><b>{nombre}</b> solicitó despejar mensajes de spam ({args}).</blockquote>\n" +
          "<i>Responde directamente con <code>/del</code> para borrar cada mensaje en Telegram.</i>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 21,
    ),
    BotCommandEntity(
      botId = botId,
      command = "modo_lento",
      description = "Avisa del modo lento activo",
      responseTemplate =
        "🐢 <b>Modo Lento Activado</b>\n$DIV\n" +
          "<blockquote>Para mantener una charla ordenada en <b>{grupo}</b>, espera unos segundos entre mensajes.</blockquote>\n" +
          "▸ Intervalo sugerido: <code>{args}</code>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 22,
    ),
    BotCommandEntity(
      botId = botId,
      command = "silencio_noche",
      description = "Anuncia horario de descanso del chat",
      responseTemplate =
        "🌙 <b>Modo Nocturno</b>\n$DIV\n" +
          "<blockquote>El chat entra en pausa para descanso.\nLas consultas se retomarán a primera hora.</blockquote>\n" +
          "<i>¡Buenas noches a toda la comunidad de <b>{grupo}</b>!</i>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 23,
    ),
    BotCommandEntity(
      botId = botId,
      command = "titulo",
      description = "Muestra o define un título de rol",
      responseTemplate =
        "🏷 <b>Título Personalizado</b>\n$DIV\n" +
          "<blockquote><b>Usuario:</b> {target}\n<b>Etiqueta:</b> <code>{args}</code></blockquote>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 24,
    ),

    // --- Anti-Spam y Seguridad ---
    BotCommandEntity(
      botId = botId,
      command = "antispam",
      description = "Estado de los filtros anti-spam",
      responseTemplate =
        "🔒 <b>Protección Anti-Spam · {grupo}</b>\n$DIV\n" +
          "<blockquote>✅ Cualquier enlace se borra + warn (3/3 expulsión)\n" +
          "✅ Promociones cripto y estafas\n" +
          "✅ Detección de menciones <code>@admin</code>\n" +
          "✅ Aviso automático de normas</blockquote>\n" +
          "<i>Los administradores del grupo están exentos del filtro anti-enlaces.</i>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(
            InlineButton("🔗 Anti-links", callbackData = "/antilink"),
            InlineButton("🌊 Anti-flood", callbackData = "/flood"),
          )
        ),
      sortOrder = 25,
    ),
    BotCommandEntity(
      botId = botId,
      command = "antilink",
      description = "Política automática anti-enlaces",
      responseTemplate =
        "🔗 <b>Política Anti-Enlaces · {grupo}</b>\n$DIV\n" +
          "<blockquote>Todo mensaje o pie de foto con enlaces (<code>http</code>, <code>www</code>, <code>t.me</code>, dominios o enlaces ocultos) se <b>elimina automáticamente</b> y suma <b>1 advertencia</b>.</blockquote>\n" +
          "<i>⚠️ Al alcanzar <code>3/3</code> advertencias el usuario es expulsado del grupo.</i>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 26,
    ),
    BotCommandEntity(
      botId = botId,
      command = "flood",
      description = "Recordatorio contra envío masivo",
      responseTemplate =
        "🌊 <b>Aviso Anti-Flood</b>\n$DIV\n" +
          "<blockquote>Evita enviar varios mensajes cortos seguidos o stickers repetidos.\nReúne tu idea en un solo mensaje.</blockquote>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 27,
    ),
    BotCommandEntity(
      botId = botId,
      command = "filtro",
      description = "Indica los filtros activos por palabra",
      responseTemplate =
        "🧩 <b>Filtros Inteligentes</b>\n$DIV\n" +
          "<blockquote>Este bot responde automáticamente a palabras clave y expresiones regulares configuradas en TeleForge.</blockquote>\n" +
          "▸ Filtro consultado: <code>{args}</code>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 28,
    ),
    BotCommandEntity(
      botId = botId,
      command = "report",
      description = "Reporta un mensaje a los admins",
      responseTemplate =
        "🚨 <b>Nuevo Reporte Enviado</b>\n$DIV\n" +
          "<blockquote><b>Reportado por:</b> {nombre} ({usuario})\n" +
          "<b>Usuario señalado:</b> {target}\n" +
          "<b>Motivo:</b> {motivo}\n" +
          "<b>Hora:</b> <code>{hora}</code></blockquote>\n" +
          "<i>El equipo de administración revisará este caso.</i>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(InlineButton("🛡 Ver admins", callbackData = "/admins"))
        ),
      sortOrder = 29,
    ),

    // --- Info y Comunidad ---
    BotCommandEntity(
      botId = botId,
      command = "miembros",
      description = "Total de miembros del grupo",
      responseTemplate =
        "👥 <b>Comunidad {grupo}</b>\n$DIV\n" +
          "<blockquote>Usa este comando en un grupo real de Telegram para obtener el conteo exacto de participantes en tiempo real.</blockquote>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 30,
    ),
    BotCommandEntity(
      botId = botId,
      command = "admins",
      description = "Lista de administradores",
      responseTemplate =
        "🛡 <b>Administradores de {grupo}</b>\n$DIV\n" +
          "<blockquote>En un grupo activo mostraré la lista real con el creador y moderadores actuales.</blockquote>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 31,
    ),
    BotCommandEntity(
      botId = botId,
      command = "info",
      description = "Ficha de usuario y chat",
      responseTemplate =
        "ℹ️ <b>Ficha de Información</b>\n$DIV\n" +
          "<blockquote><b>Nombre:</b> {nombre}\n" +
          "<b>Usuario:</b> {usuario}\n" +
          "<b>Grupo:</b> {grupo}\n" +
          "<b>Chat ID:</b> <code>{chat_id}</code>\n" +
          "<b>Registro:</b> <code>{fecha} · {hora}</code></blockquote>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 32,
    ),
    BotCommandEntity(
      botId = botId,
      command = "id",
      description = "Devuelve el ID numérico del chat",
      responseTemplate =
        "🆔 <b>Identificadores</b>\n$DIV\n" +
          "<blockquote><b>Chat ID:</b> <code>{chat_id}</code>\n" +
          "<b>Usuario:</b> <code>{usuario}</code></blockquote>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 33,
    ),
    BotCommandEntity(
      botId = botId,
      command = "encuesta",
      description = "Lanza una plantilla de encuesta",
      responseTemplate =
        "📊 <b>Encuesta de {grupo}</b>\n$DIV\n" +
          "<blockquote><b>Tema:</b> {args}\n\n" +
          "Reacciona con:\n" +
          "👍 Sí / De acuerdo\n" +
          "👎 No / Prefiero otra opción\n" +
          "🤔 Me da igual</blockquote>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 34,
    ),
    BotCommandEntity(
      botId = botId,
      command = "sorteo",
      description = "Anuncia un sorteo o dinámica",
      responseTemplate =
        "🎁 <b>¡Sorteo en {grupo}!</b>\n$DIV\n" +
          "<blockquote><b>Premio:</b> {args}\n" +
          "<b>Cómo participar:</b> Reacciona a este mensaje y sigue las /reglas.\n" +
          "<b>Fecha:</b> <code>{fecha}</code></blockquote>\n" +
          "<i>¡Mucha suerte a todos los participantes!</i>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(InlineButton("📜 Ver reglas", callbackData = "/reglas"))
        ),
      sortOrder = 35,
    ),
    BotCommandEntity(
      botId = botId,
      command = "notas",
      description = "Índice de notas y recursos útiles",
      responseTemplate =
        "🗒 <b>Notas de {grupo}</b>\n$DIV\n" +
          "<blockquote>▸ <code>/reglas</code> — Normas oficiales\n" +
          "▸ <code>/faq</code> — Dudas frecuentes\n" +
          "▸ <code>/link</code> — Enlace del grupo\n" +
          "▸ <code>/soporte</code> — Ayuda rápida</blockquote>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 36,
    ),

    // --- Nuevos Comandos de Gestión, Avisos y Comunidad ---
    BotCommandEntity(
      botId = botId,
      command = "aviso",
      description = "Publica un anuncio oficial destacado",
      responseTemplate =
        "📢 <b>Anuncio Oficial · {grupo}</b>\n$DIV\n" +
          "<blockquote>{args}</blockquote>\n" +
          "<i>Publicado por <b>{nombre}</b> · {fecha} {hora}</i>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(
            InlineButton("📜 Reglas", callbackData = "/reglas"),
            InlineButton("📣 Canal", callbackData = "/canal"),
          )
        ),
      sortOrder = 37,
    ),
    BotCommandEntity(
      botId = botId,
      command = "mantenimiento",
      description = "Avisa de una pausa o mantenimiento",
      responseTemplate =
        "🛠 <b>Mantenimiento Programado</b>\n$DIV\n" +
          "<blockquote>El grupo o servicio estará en pausa temporal.\n<b>Detalle:</b> {args}</blockquote>\n" +
          "<i>Gracias por tu paciencia. Avisaremos cuando todo vuelva a la normalidad.</i>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 38,
    ),
    BotCommandEntity(
      botId = botId,
      command = "verificar",
      description = "Guía de verificación para nuevos miembros",
      responseTemplate =
        "🔐 <b>Verificación de Acceso · {grupo}</b>\n$DIV\n" +
          "<blockquote>Hola <b>{nombre}</b>, para participar sin restricciones:\n\n" +
          "<b>1.</b> Lee las normas en <code>/reglas</code>\n" +
          "<b>2.</b> Evita spam o enlaces de invitación\n" +
          "<b>3.</b> Pulsa el botón de abajo para confirmar</blockquote>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(
            InlineButton("📜 Leer reglas", callbackData = "/reglas"),
            InlineButton("🛡 Comandos", callbackData = "/ayuda"),
          )
        ),
      sortOrder = 39,
    ),
    BotCommandEntity(
      botId = botId,
      command = "apelacion",
      description = "Plantilla para apelar sanciones",
      responseTemplate =
        "⚖️ <b>Solicitud de Apelación</b>\n$DIV\n" +
          "<blockquote><b>Usuario:</b> {nombre} ({usuario})\n" +
          "<b>Grupo:</b> {grupo}\n" +
          "<b>Motivo de apelación:</b> {args}</blockquote>\n" +
          "<i>Un administrador revisará tu caso con respeto y objetividad.</i>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(InlineButton("🛡 Ver admins", callbackData = "/admins"))
        ),
      sortOrder = 40,
    ),
    BotCommandEntity(
      botId = botId,
      command = "privacidad",
      description = "Información sobre privacidad del bot",
      responseTemplate =
        "🔏 <b>Privacidad · {grupo}</b>\n$DIV\n" +
          "<blockquote>Este bot solo procesa los comandos y mensajes necesarios para moderar y responder dentro del grupo.</blockquote>\n" +
          "<i>No vendemos ni compartimos datos personales con terceros.</i>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 41,
    ),
    BotCommandEntity(
      botId = botId,
      command = "horario",
      description = "Horarios de atención y moderación",
      responseTemplate =
        "🕒 <b>Horario de Atención · {grupo}</b>\n$DIV\n" +
          "<blockquote><b>Lunes a Viernes:</b> 09:00 – 19:00\n" +
          "<b>Sábados:</b> 10:00 – 14:00\n" +
          "<b>Domingos:</b> Solo emergencias con <code>/report</code></blockquote>\n" +
          "<i>Hora actual registrada: <code>{hora}</code></i>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(InlineButton("🆘 Soporte", callbackData = "/soporte"))
        ),
      sortOrder = 42,
    ),
    BotCommandEntity(
      botId = botId,
      command = "canal",
      description = "Enlace al canal oficial de anuncios",
      responseTemplate =
        "📣 <b>Canal Oficial de {grupo}</b>\n$DIV\n" +
          "<blockquote>Edita este comando en TeleForge para agregar el enlace de tu canal de novedades, guías o lanzamientos.</blockquote>\n" +
          "▸ Ejemplo: <code>https://t.me/tu_canal</code>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 43,
    ),
    BotCommandEntity(
      botId = botId,
      command = "redes",
      description = "Comparte redes sociales oficiales",
      responseTemplate =
        "🌐 <b>Redes Oficiales · {grupo}</b>\n$DIV\n" +
          "<blockquote>Síguenos en nuestras plataformas para no perderte ninguna novedad:\n\n" +
          "▸ <b>Instagram / X:</b> @tu_comunidad\n" +
          "▸ <b>YouTube:</b> Tu Canal\n" +
          "▸ <b>Web:</b> tusitio.com</blockquote>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(InlineButton("📣 Canal oficial", callbackData = "/canal"))
        ),
      sortOrder = 44,
    ),
    BotCommandEntity(
      botId = botId,
      command = "votar",
      description = "Lanza una votación de 3 opciones",
      responseTemplate =
        "🗳 <b>Votación Rápida · {grupo}</b>\n$DIV\n" +
          "<blockquote><b>Pregunta:</b> {args}\n\n" +
          "1️⃣ Opción A\n" +
          "2️⃣ Opción B\n" +
          "3️⃣ Opción C</blockquote>\n" +
          "<i>Reacciona con el emoji de tu voto.</i>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 45,
    ),
    BotCommandEntity(
      botId = botId,
      command = "evento",
      description = "Anuncia un directo o reunión",
      responseTemplate =
        "📅 <b>Próximo Evento · {grupo}</b>\n$DIV\n" +
          "<blockquote><b>Tema:</b> {args}\n" +
          "<b>Fecha de aviso:</b> <code>{fecha}</code>\n" +
          "<b>Organiza:</b> {nombre}</blockquote>\n" +
          "<i>¡Activa las notificaciones del grupo para no perdértelo!</i>",
      parseMode = ParseMode.HTML.name,
      sortOrder = 46,
    ),
    BotCommandEntity(
      botId = botId,
      command = "normas_media",
      description = "Reglas sobre fotos, videos y stickers",
      responseTemplate =
        "🖼 <b>Normas Multimedia · {grupo}</b>\n$DIV\n" +
          "<blockquote>✅ Memes y stickers con respeto\n" +
          "✅ Fotos o capturas útiles para resolver dudas\n" +
          "🚫 Contenido NSFW, gore o violento\n" +
          "🚫 Flood de GIFs o audios sin contexto</blockquote>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(InlineButton("📜 Todas las reglas", callbackData = "/reglas"))
        ),
      sortOrder = 47,
    ),
    BotCommandEntity(
      botId = botId,
      command = "bienvenida_vip",
      description = "Saludo especial para miembros destacados",
      responseTemplate =
        "🌟 <b>¡Bienvenido/a VIP, {nombre}!</b>\n$DIV\n" +
          "<blockquote>Qué gran honor tenerte en <b>{grupo}</b> ({usuario}).\nTu aporte hace crecer a toda la comunidad.</blockquote>\n" +
          "<i>Si necesitas algo, el equipo de admins está disponible con <code>/soporte</code>.</i>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(InlineButton("🛡 Ver admins", callbackData = "/admins"))
        ),
      sortOrder = 48,
    ),
    BotCommandEntity(
      botId = botId,
      command = "estado",
      description = "Estado actual del bot y del chat",
      responseTemplate =
        "📡 <b>Estado del Bot</b>\n$DIV\n" +
          "<blockquote>🟢 <b>Servicio:</b> Activo\n" +
          "👥 <b>Grupo:</b> {grupo}\n" +
          "🆔 <b>Chat ID:</b> <code>{chat_id}</code>\n" +
          "⏱ <b>Fecha:</b> <code>{fecha} · {hora}</code></blockquote>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(InlineButton("🛡 Comandos", callbackData = "/ayuda"))
        ),
      sortOrder = 49,
    ),
  ).map { it.copy(buttonsJson = appendCloseButton(it.buttonsJson)) }

  fun buildAutoReplies(botId: Long): List<AutoReplyEntity> = listOf(
    AutoReplyEntity(
      botId = botId,
      name = "Anti-enlaces de invitación (Regex)",
      triggerPattern = "(https?://)?(t\\.me|telegram\\.me)/(joinchat/|\\+)[A-Za-z0-9_-]+",
      matchType = MatchType.REGEX.name,
      responseTemplate =
        "🚫 <b>Enlace bloqueado</b>\n$DIV\n" +
          "<blockquote>⚠️ <b>{nombre}</b>, no está permitido compartir invitaciones a otros grupos en <b>{grupo}</b>.</blockquote>\n" +
          "<i>Consulta las /reglas para evitar advertencias.</i>",
      parseMode = ParseMode.HTML.name,
      priority = 98,
    ),
    AutoReplyEntity(
      botId = botId,
      name = "Anti-spam cripto / estafas",
      triggerPattern = "dinero facil, dinero fácil, duplica tu dinero, gana sin invertir, airdrop gratis, señal vip",
      matchType = MatchType.CONTAINS.name,
      responseTemplate =
        "🛑 <b>Filtro Anti-Spam</b>\n$DIV\n" +
          "<blockquote>Este tipo de promociones están prohibidas en <b>{grupo}</b>.\nEl equipo de moderación revisará el mensaje.</blockquote>",
      parseMode = ParseMode.HTML.name,
      priority = 92,
    ),
    AutoReplyEntity(
      botId = botId,
      name = "Acortadores sospechosos (Regex)",
      triggerPattern = "(https?://)?(bit\\.ly|tinyurl\\.com|cutt\\.ly|rb\\.gy)/[A-Za-z0-9_-]+",
      matchType = MatchType.REGEX.name,
      responseTemplate =
        "⚠️ <b>Enlace acortado detectado</b>\n$DIV\n" +
          "<blockquote>Por seguridad, <b>{nombre}</b>, comparte el enlace completo sin acortadores.</blockquote>",
      parseMode = ParseMode.HTML.name,
      priority = 85,
    ),
    AutoReplyEntity(
      botId = botId,
      name = "Consulta de normas",
      triggerPattern = "cuales son las reglas, cuáles son las reglas, normas del grupo, se puede spam, donde estan las reglas",
      matchType = MatchType.CONTAINS.name,
      responseTemplate =
        "📜 <b>Normas rápidas</b>\n$DIV\n" +
          "<blockquote>Puedes consultar todas las reglas de <b>{grupo}</b> con <code>/reglas</code>.</blockquote>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(InlineButton("📜 Abrir reglas", callbackData = "/reglas"))
        ),
      priority = 72,
    ),
    AutoReplyEntity(
      botId = botId,
      name = "Llamar a un admin",
      triggerPattern = "@admin, @admins, necesito un admin, llamen al admin",
      matchType = MatchType.CONTAINS.name,
      responseTemplate =
        "🚨 <b>Aviso al equipo</b>\n$DIV\n" +
          "<blockquote><b>{nombre}</b>, responde al mensaje conflictivo con <code>/report motivo</code> para notificar correctamente.</blockquote>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(InlineButton("🛡 Ver admins", callbackData = "/admins"))
        ),
      priority = 68,
    ),
    AutoReplyEntity(
      botId = botId,
      name = "Dudas / FAQ",
      triggerPattern = "como funciona, cómo funciona, tengo una duda, preguntas frecuentes",
      matchType = MatchType.CONTAINS.name,
      responseTemplate =
        "❓ <b>¿Tienes dudas?</b>\n$DIV\n" +
          "<blockquote>Revisa <code>/faq</code> para respuestas rápidas o escribe <code>/soporte</code> si necesitas ayuda personalizada.</blockquote>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(InlineButton("❓ Ver FAQ", callbackData = "/faq"))
        ),
      priority = 55,
    ),
    AutoReplyEntity(
      botId = botId,
      name = "Despedida cortés",
      triggerPattern = "gracias, muchas gracias, mil gracias",
      matchType = MatchType.CONTAINS.name,
      responseTemplate =
        "🙌 ¡Con gusto, <b>{nombre}</b>! Cualquier cosa escribe <code>/ayuda</code>.",
      parseMode = ParseMode.HTML.name,
      priority = 45,
    ),
    AutoReplyEntity(
      botId = botId,
      name = "Saludo de la comunidad",
      triggerPattern = "hola, buenas, buenos dias, buenos días, buenas tardes, buenas noches",
      matchType = MatchType.STARTS_WITH.name,
      responseTemplate =
        "👋 <b>¡Hola {nombre}!</b>\n" +
          "<i>Bienvenido/a a <b>{grupo}</b>. Escribe <code>/ayuda</code> si necesitas algo.</i>",
      parseMode = ParseMode.HTML.name,
      priority = 40,
    ),
    AutoReplyEntity(
      botId = botId,
      name = "Enlaces externos WhatsApp / Discord (Regex)",
      triggerPattern = "(https?://)?(chat\\.whatsapp\\.com|discord\\.gg|discord\\.com/invite)/[A-Za-z0-9_-]+",
      matchType = MatchType.REGEX.name,
      responseTemplate =
        "🚫 <b>Invitación externa bloqueada</b>\n$DIV\n" +
          "<blockquote>⚠️ <b>{nombre}</b>, evita compartir invitaciones a WhatsApp o Discord en <b>{grupo}</b>.</blockquote>",
      parseMode = ParseMode.HTML.name,
      priority = 96,
    ),
    AutoReplyEntity(
      botId = botId,
      name = "Posible spam telefónico (Regex)",
      triggerPattern = "\\+?[0-9][0-9\\s-]{9,14}[0-9]",
      matchType = MatchType.REGEX.name,
      responseTemplate =
        "⚠️ <b>Protección de privacidad</b>\n$DIV\n" +
          "<blockquote>Por seguridad en <b>{grupo}</b>, evita publicar números telefónicos en el chat público.</blockquote>",
      parseMode = ParseMode.HTML.name,
      priority = 78,
    ),
    AutoReplyEntity(
      botId = botId,
      name = "Pedir enlace del grupo",
      triggerPattern = "cual es el link, cuál es el link, enlace del grupo, link oficial, invitacion del grupo",
      matchType = MatchType.CONTAINS.name,
      responseTemplate =
        "🔗 <b>Enlace del grupo</b>\n$DIV\n" +
          "<blockquote>Puedes copiar o compartir el enlace oficial usando <code>/link</code>.</blockquote>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(InlineButton("🔗 Ver enlace", callbackData = "/link"))
        ),
      priority = 64,
    ),
    AutoReplyEntity(
      botId = botId,
      name = "Consulta de horario",
      triggerPattern = "horario, estan atendiendo, están atendiendo, a que hora abren, a qué hora abren",
      matchType = MatchType.CONTAINS.name,
      responseTemplate =
        "🕒 <b>Horario de atención</b>\n$DIV\n" +
          "<blockquote>Consulta nuestros horarios actualizados con el comando <code>/horario</code>.</blockquote>",
      parseMode = ParseMode.HTML.name,
      buttonsJson =
        InlineButtonCodec.encode(
          listOf(InlineButton("🕒 Ver horario", callbackData = "/horario"))
        ),
      priority = 52,
    ),
  ).map { it.copy(buttonsJson = appendCloseButton(it.buttonsJson)) }
}
