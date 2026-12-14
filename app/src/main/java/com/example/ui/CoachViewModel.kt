package com.example.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.StrideApplication
import com.example.data.AiCoachRepository
import com.example.data.StreamCoachEvent
import com.example.domain.ChatRole
import com.example.domain.CoachChatMessage
import com.example.domain.CoachModelRouter
import com.example.domain.CoachModelTier
import com.example.domain.CoachRoutingSelection
import com.example.domain.CoachTurnUiState
import com.example.domain.DailyActivitySummary
import com.example.domain.MapPlacesUiState
import com.example.domain.UnitSystem
import com.example.domain.UserProfile
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Manages StrideMeter's multi-turn Gemini AI Coach chat state, multi-model routing
 * (gemini-4-carbon, gemini-4-neon, gemini-4-hydrogen, gemini-3.1-flash-lite),
 * and Google Maps Grounding outdoor place discovery.
 */
class CoachViewModel(application: Application) : AndroidViewModel(application) {
  private val app = application as StrideApplication
  private val aiRepo: AiCoachRepository by lazy { app.aiCoachRepository }

  private val _routingSelection = MutableStateFlow(CoachRoutingSelection.AUTO)
  val routingSelection: StateFlow<CoachRoutingSelection> = _routingSelection.asStateFlow()

  private val _messages =
    MutableStateFlow(
      listOf(
        CoachChatMessage(
          id = "welcome_coach",
          role = ChatRole.MODEL,
          text =
            "Hi! I'm your StrideMeter AI Coach. Ask me for nearby walking or running trails (Maps-grounded), a custom interval session, deeper pacing/recovery analysis, or a quick warmup tip.",
          modelTier = CoachModelTier.GENERAL_MAPS,
        )
      )
    )
  val messages: StateFlow<List<CoachChatMessage>> = _messages.asStateFlow()

  private val _turnState = MutableStateFlow<CoachTurnUiState>(CoachTurnUiState.Idle)
  val turnState: StateFlow<CoachTurnUiState> = _turnState.asStateFlow()

  private val _mapSearchQuery = MutableStateFlow("")
  val mapSearchQuery: StateFlow<String> = _mapSearchQuery.asStateFlow()

  private val _mapPlacesState = MutableStateFlow<MapPlacesUiState>(MapPlacesUiState.Idle)
  val mapPlacesState: StateFlow<MapPlacesUiState> = _mapPlacesState.asStateFlow()

  private var chatJob: Job? = null
  private var mapSearchJob: Job? = null

  fun selectRouting(selection: CoachRoutingSelection) {
    _routingSelection.value = selection
  }

  fun updateMapSearchQuery(query: String) {
    _mapSearchQuery.value = query
  }

  fun searchNearbyOutdoorPlaces(
    query: String,
    latitude: Double?,
    longitude: Double?,
    unitSystem: UnitSystem,
  ) {
    val cleanQuery = query.trim()
    if (cleanQuery.isEmpty()) return
    _mapSearchQuery.value = cleanQuery
    mapSearchJob?.cancel()
    mapSearchJob =
      viewModelScope.launch {
        _mapPlacesState.value = MapPlacesUiState.Loading(cleanQuery)
        try {
          val result =
            aiRepo.searchOutdoorPlacesWithMapsGrounding(
              query = cleanQuery,
              latitude = latitude,
              longitude = longitude,
              unitSystem = unitSystem,
            )
          _mapPlacesState.value =
            MapPlacesUiState.Success(
              query = cleanQuery,
              answerText = result.answerText,
              sources = result.sources,
            )
        } catch (e: TimeoutCancellationException) {
          _mapPlacesState.value =
            MapPlacesUiState.Error(
              "Google Maps Grounding request timed out after 60 seconds. Please try again."
            )
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Log.e(TAG, "Maps Grounding search error", e)
          _mapPlacesState.value =
            MapPlacesUiState.Error(
              e.localizedMessage ?: "Unable to fetch Google Maps grounded places right now."
            )
        }
      }
  }

  fun sendChatMessage(
    rawPrompt: String,
    summary: DailyActivitySummary?,
    profile: UserProfile?,
    latitude: Double?,
    longitude: Double?,
    forcedSelection: CoachRoutingSelection? = null,
  ) {
    val prompt = rawPrompt.trim()
    if (prompt.isEmpty()) return

    val effectiveSelection = forcedSelection ?: _routingSelection.value
    val resolvedTier = CoachModelRouter.resolveTier(prompt, effectiveSelection)

    chatJob?.cancel()

    val priorHistory =
      _messages.value.filter { it.id != "welcome_coach" && !it.isStreaming && it.errorMessage == null }

    val userMessage =
      CoachChatMessage(
        id = UUID.randomUUID().toString(),
        role = ChatRole.USER,
        text = prompt,
      )
    val modelPlaceholderId = UUID.randomUUID().toString()
    val modelPlaceholder =
      CoachChatMessage(
        id = modelPlaceholderId,
        role = ChatRole.MODEL,
        text = "",
        modelTier = resolvedTier,
        isStreaming = true,
      )

    _messages.value = _messages.value + userMessage + modelPlaceholder
    _turnState.value = CoachTurnUiState.Loading(resolvedTier)

    chatJob =
      viewModelScope.launch {
        try {
          aiRepo
            .streamChatTurn(
              userPrompt = prompt,
              tier = resolvedTier,
              priorMessages = priorHistory,
              summary = summary,
              profile = profile,
              latitude = latitude,
              longitude = longitude,
            )
            .collect { event ->
              when (event) {
                is StreamCoachEvent.Chunk -> {
                  _turnState.value =
                    CoachTurnUiState.Streaming(resolvedTier, event.accumulatedText)
                  updateModelMessage(modelPlaceholderId) { msg ->
                    msg.copy(
                      text = event.accumulatedText,
                      groundingSources = event.sources,
                      isStreaming = true,
                    )
                  }
                }
                is StreamCoachEvent.Completed -> {
                  _turnState.value = CoachTurnUiState.Success(resolvedTier, event.finalText)
                  updateModelMessage(modelPlaceholderId) { msg ->
                    msg.copy(
                      text = event.finalText,
                      groundingSources = event.sources,
                      isStreaming = false,
                      errorMessage = null,
                    )
                  }
                }
              }
            }
        } catch (e: TimeoutCancellationException) {
          val msg = "Response timed out after 60 seconds (${resolvedTier.modelName}). Please retry."
          _turnState.value = CoachTurnUiState.Error(msg, resolvedTier)
          updateModelMessage(modelPlaceholderId) {
            it.copy(text = msg, isStreaming = false, errorMessage = msg)
          }
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Log.e(TAG, "Chat turn error", e)
          val msg = e.localizedMessage ?: "Failed to reach ${resolvedTier.modelName}."
          _turnState.value = CoachTurnUiState.Error(msg, resolvedTier)
          updateModelMessage(modelPlaceholderId) {
            it.copy(text = msg, isStreaming = false, errorMessage = msg)
          }
        }
      }
  }

  fun clearConversation() {
    chatJob?.cancel()
    _turnState.value = CoachTurnUiState.Idle
    _messages.value =
      listOf(
        CoachChatMessage(
          id = "welcome_coach",
          role = ChatRole.MODEL,
          text =
            "New coaching session started. Ask about nearby trails, interval workouts, pacing/recovery analysis, or a quick warmup tip.",
          modelTier = CoachModelTier.GENERAL_MAPS,
        )
      )
  }

  private fun updateModelMessage(
    messageId: String,
    transform: (CoachChatMessage) -> CoachChatMessage,
  ) {
    _messages.value =
      _messages.value.map { msg -> if (msg.id == messageId) transform(msg) else msg }
  }

  companion object {
    private const val TAG = "CoachViewModel"
  }
}
