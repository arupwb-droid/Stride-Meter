package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.ChatRole
import com.example.domain.CoachChatMessage
import com.example.domain.CoachRoutingSelection
import com.example.domain.CoachTurnUiState
import com.example.ui.components.MapsGroundingSourcesCard

private val COACH_STARTER_PROMPTS =
  listOf(
    "Parks or trails near me" to CoachRoutingSelection.GENERAL_MAPS,
    "Analyze my pacing & recovery" to CoachRoutingSelection.DEEP_REASONING,
    "Build a 25-min interval plan" to CoachRoutingSelection.COMPLEX_INTERACTIVE,
    "Quick 2-min warmup tip" to CoachRoutingSelection.FAST_QUICK,
  )

@Composable
fun CoachChatScreen(
  messages: List<CoachChatMessage>,
  routingSelection: CoachRoutingSelection,
  turnState: CoachTurnUiState,
  onSelectRouting: (CoachRoutingSelection) -> Unit,
  onSendMessage: (String, CoachRoutingSelection?) -> Unit,
  onClearChat: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var draftText by rememberSaveable { mutableStateOf("") }
  val listState = rememberLazyListState()
  val keyboardController = LocalSoftwareKeyboardController.current
  val isBusy = turnState is CoachTurnUiState.Loading || turnState is CoachTurnUiState.Streaming

  LaunchedEffect(messages.size, messages.lastOrNull()?.text?.length) {
    if (messages.isNotEmpty()) {
      listState.animateScrollToItem(messages.lastIndex)
    }
  }

  Column(
    modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(modifier = Modifier.widthIn(max = 680.dp).fillMaxSize()) {
      // Header + New Chat
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
          Icon(
            imageVector = Icons.Filled.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Column {
            Text(
              text = stringResource(R.string.coach_screen_title),
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
              text = "Multi-turn Gemini Coach • ${routingSelection.label}",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        IconButton(
          onClick = onClearChat,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("coach_clear_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.Refresh,
            contentDescription = "Start new conversation",
          )
        }
      }

      Spacer(modifier = Modifier.height(6.dp))

      // Model / Task Routing Selector Chips
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        CoachRoutingSelection.entries.forEach { selection ->
          FilterChip(
            selected = routingSelection == selection,
            onClick = { onSelectRouting(selection) },
            label = { Text(selection.label) },
            modifier = Modifier.testTag("coach_mode_${selection.name.lowercase()}"),
          )
        }
      }

      Spacer(modifier = Modifier.height(6.dp))

      // Quick Task Starter Prompts
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        COACH_STARTER_PROMPTS.forEachIndexed { index, (prompt, suggestedMode) ->
          AssistChip(
            onClick = {
              if (!isBusy) {
                keyboardController?.hide()
                val overrideMode =
                  if (routingSelection == CoachRoutingSelection.AUTO) suggestedMode else null
                onSendMessage(prompt, overrideMode)
              }
            },
            label = { Text(prompt) },
            modifier = Modifier.testTag("coach_starter_chip_$index"),
          )
        }
      }

      Spacer(modifier = Modifier.height(8.dp))

      // Scrollable Multi-Turn Conversation History
      LazyColumn(
        state = listState,
        modifier = Modifier.weight(1f).fillMaxWidth().testTag("coach_message_list"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        items(messages, key = { it.id }) { msg ->
          CoachMessageBubble(message = msg)
        }
      }

      Spacer(modifier = Modifier.height(8.dp))

      // Message Input Composer
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = draftText,
          onValueChange = { draftText = it },
          placeholder = { Text(stringResource(R.string.coach_input_placeholder)) },
          maxLines = 3,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
          keyboardActions =
            KeyboardActions(
              onSend = {
                if (draftText.isNotBlank() && !isBusy) {
                  keyboardController?.hide()
                  val toSend = draftText
                  draftText = ""
                  onSendMessage(toSend, null)
                }
              }
            ),
          modifier = Modifier.weight(1f).testTag("coach_message_input"),
        )
        FilledIconButton(
          onClick = {
            if (draftText.isNotBlank() && !isBusy) {
              keyboardController?.hide()
              val toSend = draftText
              draftText = ""
              onSendMessage(toSend, null)
            }
          },
          enabled = draftText.isNotBlank() && !isBusy,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("coach_send_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.Send,
            contentDescription = "Send message",
          )
        }
      }
    }
  }
}

@Composable
private fun CoachMessageBubble(message: CoachChatMessage) {
  val isUser = message.role == ChatRole.USER

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
  ) {
    Surface(
      shape =
        RoundedCornerShape(
          topStart = 18.dp,
          topEnd = 18.dp,
          bottomStart = if (isUser) 18.dp else 4.dp,
          bottomEnd = if (isUser) 4.dp else 18.dp,
        ),
      color =
        when {
          message.errorMessage != null -> MaterialTheme.colorScheme.errorContainer
          isUser -> MaterialTheme.colorScheme.primaryContainer
          else -> MaterialTheme.colorScheme.surface
        },
      border =
        if (!isUser && message.errorMessage == null) {
          BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
        } else {
          null
        },
      modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(if (isUser) 0.85f else 0.94f),
    ) {
      Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
        if (!isUser && message.modelTier != null) {
          Text(
            text = "${message.modelTier.roleTitle} • ${message.modelTier.modelName}",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color =
              if (message.errorMessage != null) MaterialTheme.colorScheme.onErrorContainer
              else MaterialTheme.colorScheme.primary,
          )
          Spacer(modifier = Modifier.height(4.dp))
        }

        if (message.isStreaming && message.text.isBlank()) {
          LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text = "Thinking...",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else if (message.errorMessage != null) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.Warning,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = message.errorMessage,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onErrorContainer,
            )
          }
        } else {
          Text(
            text = message.text,
            style = MaterialTheme.typography.bodyMedium,
            color =
              if (isUser) MaterialTheme.colorScheme.onPrimaryContainer
              else MaterialTheme.colorScheme.onSurface,
          )
          if (message.isStreaming) {
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
          }
        }

        if (message.groundingSources.isNotEmpty()) {
          Spacer(modifier = Modifier.height(10.dp))
          MapsGroundingSourcesCard(
            sources = message.groundingSources,
            initiallyExpanded = true,
          )
        }
      }
    }
  }
}
