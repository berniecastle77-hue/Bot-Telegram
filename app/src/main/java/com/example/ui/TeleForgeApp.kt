package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AutoReplyEntity
import com.example.data.local.BotCommandEntity
import com.example.data.local.BotEntity
import com.example.data.local.ParseMode
import com.example.ui.components.AutoReplyEditorSheet
import com.example.ui.components.BotEditorSheet
import com.example.ui.components.BotNotesSheet
import com.example.ui.components.BotStatsSheet
import com.example.ui.components.BroadcastSheet
import com.example.ui.components.CommandEditorSheet
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.GiveawaysAndPollsSheet
import com.example.ui.components.GlobalBansSheet
import com.example.ui.components.JsonTransferDialog
import com.example.ui.components.ModerationSettingsSheet
import com.example.ui.components.ScheduledMessagesSheet
import com.example.ui.components.WarnsListSheet
import com.example.ui.screens.AutoRepliesScreen
import com.example.ui.screens.BotsScreen
import com.example.ui.screens.CommandsScreen
import com.example.ui.screens.SimulatorScreen

enum class TeleForgeTab(
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
) {
  BOTS("Bots", Icons.Rounded.SmartToy, Icons.Outlined.SmartToy, "nav_bots"),
  COMMANDS("Comandos", Icons.Rounded.Terminal, Icons.Outlined.Terminal, "nav_commands"),
  AUTO_REPLIES("Reglas", Icons.Rounded.Bolt, Icons.Outlined.Bolt, "nav_rules"),
  SIMULATOR("Probar", Icons.Rounded.Forum, Icons.Outlined.Forum, "nav_simulator"),
}

@Composable
fun TeleForgeApp(
  viewModel: BotViewModel,
  darkTheme: Boolean,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val simMessages by viewModel.simMessagesByBot.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()

  var currentTab by remember { mutableStateOf(TeleForgeTab.BOTS) }

  // Modal sheet/dialog state
  var showBotEditor by remember { mutableStateOf(false) }
  var editingBot by remember { mutableStateOf<BotEntity?>(null) }

  var showCommandEditor by remember { mutableStateOf(false) }
  var editingCommand by remember { mutableStateOf<BotCommandEntity?>(null) }

  var showRuleEditor by remember { mutableStateOf(false) }
  var editingRule by remember { mutableStateOf<AutoReplyEntity?>(null) }

  val context = LocalContext.current
  var jsonBot by remember { mutableStateOf<BotEntity?>(null) }
  var securityBot by remember { mutableStateOf<BotEntity?>(null) }
  var statsBot by remember { mutableStateOf<BotEntity?>(null) }
  var warnsBot by remember { mutableStateOf<BotEntity?>(null) }
  var showGlobalBans by remember { mutableStateOf(false) }
  var scheduledBot by remember { mutableStateOf<BotEntity?>(null) }
  var broadcastBot by remember { mutableStateOf<BotEntity?>(null) }
  var pollsBot by remember { mutableStateOf<BotEntity?>(null) }
  var notesBot by remember { mutableStateOf<BotEntity?>(null) }
  var pendingStartBot by remember { mutableStateOf<BotEntity?>(null) }
  var botToDelete by remember { mutableStateOf<BotEntity?>(null) }
  var commandToDelete by remember { mutableStateOf<BotCommandEntity?>(null) }
  var ruleToDelete by remember { mutableStateOf<AutoReplyEntity?>(null) }

  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      val bot = pendingStartBot
      pendingStartBot = null
      if (bot != null) {
        viewModel.toggleBotRunning(bot)
        if (!granted) {
          scope.launch {
            snackbarHostState.showSnackbar("Sin permiso de notificaciones, Android puede ocultar el aviso del bot activo.")
          }
        }
      }
    }

  val handleToggleRunning: (BotEntity) -> Unit = { bot ->
    val isCurrentlyActive = uiState.activeBotIds.contains(bot.id)
    if (!isCurrentlyActive &&
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      viewModel.hasToken(bot) &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED
    ) {
      pendingStartBot = bot
      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    } else {
      viewModel.toggleBotRunning(bot)
    }
  }

  BackHandler(enabled = currentTab != TeleForgeTab.BOTS) {
    currentTab = TeleForgeTab.BOTS
  }

  LaunchedEffect(Unit) {
    viewModel.messages.collect { message ->
      snackbarHostState.showSnackbar(message)
    }
  }

  val openNewBot = {
    editingBot = null
    viewModel.clearVerifyStatus()
    showBotEditor = true
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 600.dp

    Row(modifier = Modifier.fillMaxSize()) {
      if (useRail) {
        NavigationRail(
          containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
          Spacer(modifier = Modifier.weight(0.2f))
          TeleForgeTab.entries.forEach { tab ->
            val selected = currentTab == tab
            NavigationRailItem(
              selected = selected,
              onClick = { currentTab = tab },
              icon = {
                Icon(
                  imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                  contentDescription = tab.label,
                )
              },
              label = { Text(tab.label) },
              modifier = Modifier.testTag(tab.testTag),
            )
          }
          Spacer(modifier = Modifier.weight(1f))
        }
      }

      Scaffold(
        modifier = Modifier.weight(1f),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
          if (!useRail) {
            NavigationBar(
              containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
              modifier = Modifier.navigationBarsPadding(),
            ) {
              TeleForgeTab.entries.forEach { tab ->
                val selected = currentTab == tab
                NavigationBarItem(
                  selected = selected,
                  onClick = { currentTab = tab },
                  icon = {
                    Icon(
                      imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                      contentDescription = tab.label,
                    )
                  },
                  label = { Text(tab.label, maxLines = 1) },
                  modifier = Modifier.testTag(tab.testTag),
                )
              }
            }
          }
        },
        floatingActionButton = {
          when (currentTab) {
            TeleForgeTab.BOTS -> {
              if (uiState.bots.isNotEmpty()) {
                ExtendedFloatingActionButton(
                  onClick = openNewBot,
                  icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                  text = { Text("Nuevo bot") },
                  containerColor = MaterialTheme.colorScheme.primary,
                  contentColor = MaterialTheme.colorScheme.onPrimary,
                  modifier = Modifier.testTag("fab_new_bot"),
                )
              }
            }
            TeleForgeTab.COMMANDS -> {
              if (uiState.selectedBot != null && uiState.selectedCommands.isNotEmpty()) {
                ExtendedFloatingActionButton(
                  onClick = {
                    editingCommand = null
                    showCommandEditor = true
                  },
                  icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                  text = { Text("Comando") },
                  containerColor = MaterialTheme.colorScheme.primary,
                  contentColor = MaterialTheme.colorScheme.onPrimary,
                  modifier = Modifier.testTag("fab_new_command"),
                )
              }
            }
            TeleForgeTab.AUTO_REPLIES -> {
              if (uiState.selectedBot != null && uiState.selectedAutoReplies.isNotEmpty()) {
                ExtendedFloatingActionButton(
                  onClick = {
                    editingRule = null
                    showRuleEditor = true
                  },
                  icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                  text = { Text("Regla") },
                  containerColor = MaterialTheme.colorScheme.primary,
                  contentColor = MaterialTheme.colorScheme.onPrimary,
                  modifier = Modifier.testTag("fab_new_rule"),
                )
              }
            }
            TeleForgeTab.SIMULATOR -> Unit
          }
        },
      ) { innerPadding ->
        Crossfade(
          targetState = currentTab,
          label = "tabTransition",
          modifier =
            Modifier.fillMaxSize()
              .widthIn(max = if (useRail) 840.dp else 640.dp)
              .padding(horizontal = 0.dp),
        ) { tab ->
          when (tab) {
            TeleForgeTab.BOTS ->
              BotsScreen(
                uiState = uiState,
                darkTheme = darkTheme,
                onToggleTheme = { viewModel.toggleTheme() },
                onCreateBot = openNewBot,
                onLoadDemo = { viewModel.loadDemoTemplate() },
                onSelectBot = { viewModel.selectBot(it) },
                onEditBot = { bot ->
                  editingBot = bot
                  viewModel.clearVerifyStatus()
                  showBotEditor = true
                },
                onToggleRunning = handleToggleRunning,
                onOpenSecurity = { securityBot = it },
                onOpenStats = { statsBot = it },
                onOpenWarns = { warnsBot = it },
                onOpenGlobalBans = { showGlobalBans = true },
                onOpenScheduled = { scheduledBot = it },
                onOpenBroadcast = { broadcastBot = it },
                onOpenPolls = { pollsBot = it },
                onOpenNotes = { notesBot = it },
                onOpenJson = { jsonBot = it },
                onOpenSimulator = { bot ->
                  viewModel.selectBot(bot.id)
                  currentTab = TeleForgeTab.SIMULATOR
                },
                onDeleteBot = { botToDelete = it },
                contentPadding = innerPadding,
              )

            TeleForgeTab.COMMANDS ->
              CommandsScreen(
                uiState = uiState,
                onSelectBot = { viewModel.selectBot(it) },
                onCreateBot = openNewBot,
                onAddCommand = {
                  editingCommand = null
                  showCommandEditor = true
                },
                onEditCommand = { cmd ->
                  editingCommand = cmd
                  showCommandEditor = true
                },
                onToggleCommand = { viewModel.toggleCommand(it) },
                onDeleteCommand = { commandToDelete = it },
                onSyncToTelegram = { viewModel.syncCommandsToTelegram(it) },
                onInstallAdminPack = { viewModel.installGroupAdminPack(it) },
                contentPadding = innerPadding,
              )

            TeleForgeTab.AUTO_REPLIES ->
              AutoRepliesScreen(
                uiState = uiState,
                onSelectBot = { viewModel.selectBot(it) },
                onCreateBot = openNewBot,
                onAddRule = {
                  editingRule = null
                  showRuleEditor = true
                },
                onEditRule = { rule ->
                  editingRule = rule
                  showRuleEditor = true
                },
                onToggleRule = { viewModel.toggleAutoReply(it) },
                onDeleteRule = { ruleToDelete = it },
                contentPadding = innerPadding,
              )

            TeleForgeTab.SIMULATOR ->
              SimulatorScreen(
                uiState = uiState,
                simMessagesByBot = simMessages,
                onSelectBot = { viewModel.selectBot(it) },
                onCreateBot = openNewBot,
                onSendSimulated = { viewModel.sendSimulatedMessage(it) },
                onInlineButtonClick = { id, data -> viewModel.editSimMessage(id, data) },
                onDismissMessage = { viewModel.dismissSimMessage(it) },
                onClearSimulator = { viewModel.clearSimulatorChat() },
                onClearLogs = { viewModel.clearLogs() },
                onNotify = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                contentPadding = innerPadding,
              )
          }
        }
      }
    }
  }

  // Sheets & Dialogs
  if (showBotEditor) {
    BotEditorSheet(
      existingBot = editingBot,
      maskedExistingToken = editingBot?.let { viewModel.getMaskedToken(it) }.orEmpty(),
      isVerifying = uiState.isVerifyingToken,
      verifiedUser = uiState.verifiedPreviewUser,
      verifyMessage = uiState.verifyMessage,
      verifyIsError = uiState.verifyIsError,
      onVerifyToken = { viewModel.verifyToken(it) },
      onClearVerify = { viewModel.clearVerifyStatus() },
      onSave = { name, token, desc, fallback, fallbackEnabled, mode ->
        viewModel.saveBot(
          existing = editingBot,
          name = name,
          plainToken = token,
          description = desc,
          fallbackReply = fallback,
          fallbackEnabled = fallbackEnabled,
          defaultParseMode = mode,
          onSuccess = { showBotEditor = false },
        )
      },
      onDismiss = { showBotEditor = false },
    )
  }

  val activeBot = uiState.selectedBot
  if (showCommandEditor && activeBot != null) {
    CommandEditorSheet(
      existingCommand = editingCommand,
      defaultParseMode = ParseMode.fromKey(activeBot.defaultParseMode),
      onSave = { cmd, desc, reply, mode, buttonsJson, mediaType, mediaSource, enabled ->
        viewModel.saveCommand(
          existing = editingCommand,
          botId = activeBot.id,
          command = cmd,
          description = desc,
          responseTemplate = reply,
          parseMode = mode,
          buttonsJson = buttonsJson,
          mediaType = mediaType,
          mediaSource = mediaSource,
          isEnabled = enabled,
          onSuccess = { showCommandEditor = false },
        )
      },
      onDismiss = { showCommandEditor = false },
    )
  }

  if (showRuleEditor && activeBot != null) {
    AutoReplyEditorSheet(
      existingRule = editingRule,
      defaultParseMode = ParseMode.fromKey(activeBot.defaultParseMode),
      onSave = { name, pattern, type, reply, mode, buttonsJson, mediaType, mediaSource, caseSensitive, priority, enabled ->
        viewModel.saveAutoReply(
          existing = editingRule,
          botId = activeBot.id,
          name = name,
          triggerPattern = pattern,
          matchType = type,
          responseTemplate = reply,
          parseMode = mode,
          buttonsJson = buttonsJson,
          mediaType = mediaType,
          mediaSource = mediaSource,
          caseSensitive = caseSensitive,
          priority = priority,
          isEnabled = enabled,
          onSuccess = { showRuleEditor = false },
        )
      },
      onDismiss = { showRuleEditor = false },
    )
  }

  jsonBot?.let { bot ->
    val exportText = remember(bot, uiState.allCommands, uiState.allAutoReplies) {
      viewModel.buildExportJson(bot)
    }
    JsonTransferDialog(
      botName = bot.name,
      exportJson = exportText,
      onImportJson = { raw ->
        viewModel.importConfigJson(bot.id, raw) { jsonBot = null }
      },
      onNotify = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
      onDismiss = { jsonBot = null },
    )
  }

  securityBot?.let { bot ->
    ModerationSettingsSheet(
      bot = bot,
      onSave = { updated ->
        viewModel.updateBotModeration(updated) { securityBot = null }
      },
      onTestLogChannel = { rawChatId, onResult ->
        viewModel.testLogChannel(bot, rawChatId, onResult)
      },
      onDismiss = { securityBot = null },
    )
  }

  if (showGlobalBans) {
    GlobalBansSheet(
      globalBans = uiState.allGlobalBans,
      onAddGlobalBan = { userId, name, reason ->
        viewModel.addGlobalBan(userId, name, reason)
      },
      onRemoveGlobalBan = { userId ->
        viewModel.removeGlobalBan(userId)
      },
      onDismiss = { showGlobalBans = false },
    )
  }

  statsBot?.let { bot ->
    BotStatsSheet(
      bot = bot,
      commands = uiState.allCommands.filter { it.botId == bot.id },
      logs = uiState.allLogs.filter { it.botId == bot.id },
      warns = uiState.allWarns.filter { it.botId == bot.id },
      onDismiss = { statsBot = null },
    )
  }

  warnsBot?.let { bot ->
    WarnsListSheet(
      bot = bot,
      warns = uiState.allWarns.filter { it.botId == bot.id },
      onPardonWarn = { viewModel.pardonWarn(it) },
      onClearAll = { viewModel.clearAllWarns(bot.id) },
      onDismiss = { warnsBot = null },
    )
  }

  scheduledBot?.let { bot ->
    ScheduledMessagesSheet(
      bot = bot,
      messages = uiState.allScheduledMessages.filter { it.botId == bot.id },
      onSave = { existing, msg -> viewModel.saveScheduledMessage(existing, msg) },
      onToggle = { viewModel.toggleScheduledMessage(it) },
      onSendNow = { viewModel.sendScheduledNow(bot, it) },
      onDelete = { viewModel.deleteScheduledMessage(it) },
      onDismiss = { scheduledBot = null },
    )
  }

  broadcastBot?.let { bot ->
    val known = remember(bot.id, uiState.allLogs) { viewModel.knownChatIdsFor(bot.id) }
    BroadcastSheet(
      bot = bot,
      knownChatIds = known,
      onSend = { ids, text, includeClose ->
        viewModel.sendBroadcast(bot, ids, text, includeClose) { broadcastBot = null }
      },
      onDismiss = { broadcastBot = null },
    )
  }

  pollsBot?.let { bot ->
    val known = remember(bot.id, uiState.allLogs) { viewModel.knownChatIdsFor(bot.id) }
    GiveawaysAndPollsSheet(
      bot = bot,
      knownChatIds = known,
      giveaways = uiState.allGiveaways.filter { it.botId == bot.id },
      onSendPoll = { chatId, q, opts, anon, multi ->
        viewModel.sendPoll(bot, chatId, q, opts, anon, multi)
      },
      onCreateGiveaway = { chatId, prize ->
        viewModel.createGiveaway(bot, chatId, prize)
      },
      onPickWinner = { viewModel.pickGiveawayWinner(bot, it) },
      onDeleteGiveaway = { viewModel.deleteGiveaway(it) },
      onDismiss = { pollsBot = null },
    )
  }

  notesBot?.let { bot ->
    BotNotesSheet(
      bot = bot,
      notes = uiState.allNotes.filter { it.botId == bot.id },
      onSaveNote = { key, content -> viewModel.saveNote(bot.id, key, content) },
      onDeleteNote = { viewModel.deleteNote(it) },
      onDismiss = { notesBot = null },
    )
  }

  botToDelete?.let { bot ->
    ConfirmDeleteDialog(
      title = "Eliminar bot",
      message = "Se eliminará «${bot.name}» junto con todos sus comandos, reglas y registro local.",
      onConfirm = {
        viewModel.deleteBot(bot)
        botToDelete = null
      },
      onDismiss = { botToDelete = null },
    )
  }

  commandToDelete?.let { cmd ->
    ConfirmDeleteDialog(
      title = "Eliminar comando",
      message = "¿Seguro que deseas eliminar /${cmd.command}?",
      onConfirm = {
        viewModel.deleteCommand(cmd)
        commandToDelete = null
      },
      onDismiss = { commandToDelete = null },
    )
  }

  ruleToDelete?.let { rule ->
    ConfirmDeleteDialog(
      title = "Eliminar regla",
      message = "¿Seguro que deseas eliminar «${rule.name}»?",
      onConfirm = {
        viewModel.deleteAutoReply(rule)
        ruleToDelete = null
      },
      onDismiss = { ruleToDelete = null },
    )
  }
}
