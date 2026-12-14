package com.example.data

import android.util.Log
import com.example.domain.ChatRole
import com.example.domain.CoachChatMessage
import com.example.domain.CoachModelTier
import com.example.domain.DailyActivitySummary
import com.example.domain.FitnessCalculator
import com.example.domain.MapsGroundingSource
import com.example.domain.UnitSystem
import com.example.domain.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.LatLng
import com.google.firebase.ai.type.RetrievalConfig
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.ToolConfig
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.retrievalConfig
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

sealed interface StreamCoachEvent {
  data class Chunk(
    val accumulatedText: String,
    val sources: List<MapsGroundingSource>,
  ) : StreamCoachEvent

  data class Completed(
    val finalText: String,
    val sources: List<MapsGroundingSource>,
  ) : StreamCoachEvent
}

data class MapsGroundedPlacesResult(
  val answerText: String,
  val sources: List<MapsGroundingSource>,
)

/**
 * Coordinates Gemini inference via Firebase AI Logic (App Check attested, no client API key).
 * Lazily initializes GenerativeModel instances across the 4 StrideMeter task tiers and enforces
 * 60-second timeouts, cooperative CancellationException handling, and transparent errors.
 */
class AiCoachRepository {
  private val aiBackend by lazy {
    Firebase.ai(backend = GenerativeBackend.googleAI())
  }

  private val deepReasoningModel by lazy {
    aiBackend.generativeModel(
      modelName = CoachModelTier.DEEP_REASONING.modelName,
      systemInstruction = buildSystemInstruction(CoachModelTier.DEEP_REASONING),
    )
  }

  private val complexInteractiveModel by lazy {
    aiBackend.generativeModel(
      modelName = CoachModelTier.COMPLEX_INTERACTIVE.modelName,
      systemInstruction = buildSystemInstruction(CoachModelTier.COMPLEX_INTERACTIVE),
    )
  }

  private val fastQuickModel by lazy {
    aiBackend.generativeModel(
      modelName = CoachModelTier.FAST_QUICK.modelName,
      systemInstruction = buildSystemInstruction(CoachModelTier.FAST_QUICK),
    )
  }

  private val defaultMapsGroundedModel by lazy {
    aiBackend.generativeModel(
      modelName = CoachModelTier.GENERAL_MAPS.modelName,
      systemInstruction = buildSystemInstruction(CoachModelTier.GENERAL_MAPS),
      tools = listOf(Tool.googleMaps()),
    )
  }

  private fun getModelForTier(
    tier: CoachModelTier,
    latitude: Double?,
    longitude: Double?,
  ): GenerativeModel {
    return when (tier) {
      CoachModelTier.DEEP_REASONING -> deepReasoningModel
      CoachModelTier.COMPLEX_INTERACTIVE -> complexInteractiveModel
      CoachModelTier.FAST_QUICK -> fastQuickModel
      CoachModelTier.GENERAL_MAPS -> {
        if (latitude != null && longitude != null) {
          val retrievalCfg = retrievalConfig {
            latLng = LatLng(latitude = latitude, longitude = longitude)
            languageCode = Locale.getDefault().toLanguageTag().ifBlank { "en-US" }
          }
          aiBackend.generativeModel(
            modelName = CoachModelTier.GENERAL_MAPS.modelName,
            systemInstruction = buildSystemInstruction(CoachModelTier.GENERAL_MAPS),
            tools = listOf(Tool.googleMaps()),
            toolConfig = ToolConfig(retrievalConfig = retrievalCfg),
          )
        } else {
          defaultMapsGroundedModel
        }
      }
    }
  }

  private fun getPlaceLookupModel(latitude: Double, longitude: Double): GenerativeModel {
    val retrievalCfg = retrievalConfig {
      latLng = LatLng(latitude = latitude, longitude = longitude)
      languageCode = Locale.getDefault().toLanguageTag().ifBlank { "en-US" }
    }
    return aiBackend.generativeModel(
      modelName = CoachModelTier.GENERAL_MAPS.modelName,
      systemInstruction =
        content {
          text(
            "You are a concise Google Maps reverse-place lookup assistant. Given GPS coordinates, return ONLY the single closest named landmark, shop, market, park, station, institution, or road labeled on Google Maps (2 to 6 words with neighborhood, no full sentences, no coordinates, no markdown)."
          )
        },
      tools = listOf(Tool.googleMaps()),
      toolConfig = ToolConfig(retrievalConfig = retrievalCfg),
    )
  }

  /**
   * Queries Grounding with Google Maps using gemini-4-hydrogen and the googleMaps tool to find
   * real outdoor walking/running parks, tracks, trails, or landmarks near the user or query area.
   */
  suspend fun searchOutdoorPlacesWithMapsGrounding(
    query: String,
    latitude: Double?,
    longitude: Double?,
    unitSystem: UnitSystem,
  ): MapsGroundedPlacesResult {
    val cleanQuery = query.trim()
    require(cleanQuery.isNotEmpty()) { "Search query cannot be empty." }

    val model = getModelForTier(CoachModelTier.GENERAL_MAPS, latitude, longitude)
    val unitHint = if (unitSystem == UnitSystem.IMPERIAL) "miles/feet" else "km/meters"
    val locationHint =
      if (latitude != null && longitude != null) {
        "User GPS coordinates are available near (%.4f, %.4f). ".format(
          Locale.US,
          latitude,
          longitude,
        )
      } else {
        "No live GPS fix is currently active; rely on any place/city mentioned in the query or ask concisely if a neighborhood is needed. "
      }

    val prompt =
      """
      ${locationHint}Recommend great real-world outdoor walking or running places for this request: "$cleanQuery".
      Keep distances in $unitHint. Highlight surface/terrain if helpful, safety/lighting notes when known, and why each spot fits walking or running.
      """
        .trimIndent()

    return try {
      val response = withTimeout(INFERENCE_TIMEOUT_MS) { model.generateContent(prompt) }
      val text = response.text?.trim().orEmpty()
      val sources = extractMapsGroundingSources(response)
      if (text.isBlank() && sources.isEmpty()) {
        throw IllegalStateException("Gemini returned an empty Maps Grounding response.")
      }
      MapsGroundedPlacesResult(
        answerText = text.ifBlank { "Here are grounded places found on Google Maps:" },
        sources = sources,
      )
    } catch (e: TimeoutCancellationException) {
      Log.e(TAG, "Maps Grounding search timed out", e)
      throw e
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "Maps Grounding search failed", e)
      throw e
    }
  }

  /**
   * Resolves the nearest labeled place/landmark/street noted on Google Maps for a coordinate
   * using gemini-4-hydrogen with Google Maps Grounding (no raw coordinates returned).
   */
  suspend fun resolveNearestGoogleMapsPlaceName(
    latitude: Double,
    longitude: Double,
  ): String? {
    val model = getPlaceLookupModel(latitude, longitude)
    val prompt =
      String.format(
        Locale.US,
        "Identify the single nearest named place, landmark, market, store, hospital, park, transit stop, or road labeled on Google Maps at or near (%.5f, %.5f). Prefer a recognizable named place with locality (for example: 'Jadavpur Supermarket, Jadavpur') rather than a plot number. Reply with ONLY that short name.",
        latitude,
        longitude,
      )
    return try {
      val response = withTimeout(PLACE_LOOKUP_TIMEOUT_MS) { model.generateContent(prompt) }
      val chunkTitle =
        response.candidates
          .firstOrNull()
          ?.groundingMetadata
          ?.groundingChunks
          ?.mapNotNull { it.maps?.title?.let(::cleanMapsPlaceLabel) }
          ?.firstOrNull()
      if (!chunkTitle.isNullOrBlank()) {
        return chunkTitle
      }
      val textLabel =
        response.text
          ?.lineSequence()
          ?.mapNotNull(::cleanMapsPlaceLabel)
          ?.firstOrNull()
      textLabel
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Google Maps place lookup failed", e)
      null
    }
  }

  private fun cleanMapsPlaceLabel(raw: String): String? {
    var cleaned =
      raw
        .trim()
        .removePrefix("- ")
        .removePrefix("* ")
        .replace(Regex("^(nearest|closest)\\s+(place|landmark|location)\\s*[:\\-]\\s*", RegexOption.IGNORE_CASE), "")
        .trim('"', '*', '`', '.', '-', ' ')
        .take(64)
        .trim()
    if (!isCleanPlaceLabel(cleaned)) return null
    return cleaned
  }

  private fun isCleanPlaceLabel(label: String): Boolean {
    if (label.isBlank() || label.length < 2) return false
    val trimmed = label.trim()
    val rawCoordRegex = Regex("^-?\\d+(\\.\\d+)?\\s*,\\s*-?\\d+(\\.\\d+)?$")
    if (rawCoordRegex.matches(trimmed)) return false
    val lower = trimmed.lowercase(Locale.US)
    val rejectedFragments =
      listOf(
        "cannot ",
        "can't ",
        "unable to",
        "sorry",
        "no named",
        "no specific",
        "not available",
        "unknown",
        "nearby google maps area",
        "location unavailable",
        "latitude",
        "longitude",
      )
    if (rejectedFragments.any { lower.contains(it) }) return false
    return true
  }

  /**
   * Streams a multi-turn response while preserving full conversation history across model switches.
   */
  fun streamChatTurn(
    userPrompt: String,
    tier: CoachModelTier,
    priorMessages: List<CoachChatMessage>,
    summary: DailyActivitySummary?,
    profile: UserProfile?,
    latitude: Double?,
    longitude: Double?,
  ): Flow<StreamCoachEvent> = flow {
    val model = getModelForTier(tier, latitude, longitude)
    val history = buildChatHistory(priorMessages)
    val promptWithStats = buildContextualPrompt(userPrompt, summary, profile, latitude, longitude)

    val chat = model.startChat(history = history)
    val textBuilder = StringBuilder()
    val collectedSources = LinkedHashMap<String, MapsGroundingSource>()

    try {
      withTimeout(INFERENCE_TIMEOUT_MS) {
        chat.sendMessageStream(promptWithStats).collect { chunk ->
          val piece = chunk.text.orEmpty()
          if (piece.isNotEmpty()) {
            textBuilder.append(piece)
          }
          extractMapsGroundingSources(chunk).forEach { source ->
            val key = source.placeId ?: source.uri
            collectedSources[key] = source
          }
          emit(
            StreamCoachEvent.Chunk(
              accumulatedText = textBuilder.toString(),
              sources = collectedSources.values.toList(),
            )
          )
        }
      }

      val finalText = textBuilder.toString().trim()
      val finalSources = collectedSources.values.toList()
      if (finalText.isBlank() && finalSources.isEmpty()) {
        throw IllegalStateException("Model returned an empty response.")
      }
      emit(
        StreamCoachEvent.Completed(
          finalText = finalText.ifBlank { "See the Google Maps places below." },
          sources = finalSources,
        )
      )
    } catch (e: TimeoutCancellationException) {
      Log.e(TAG, "Chat streaming timed out for ${tier.modelName}", e)
      throw e
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "Chat streaming failed for ${tier.modelName}", e)
      throw e
    }
  }

  private fun buildChatHistory(messages: List<CoachChatMessage>): List<Content> {
    return messages
      .filter { !it.isStreaming && it.errorMessage == null && it.text.isNotBlank() }
      .takeLast(MAX_HISTORY_MESSAGES)
      .map { msg ->
        val role = if (msg.role == ChatRole.USER) "user" else "model"
        content(role) { text(msg.text) }
      }
  }

  private fun buildContextualPrompt(
    userPrompt: String,
    summary: DailyActivitySummary?,
    profile: UserProfile?,
    latitude: Double?,
    longitude: Double?,
  ): String {
    if (summary == null && profile == null && latitude == null) {
      return userPrompt
    }
    val unitSystem = profile?.unitSystem ?: UnitSystem.METRIC
    val contextParts = mutableListOf<String>()
    if (summary != null) {
      val totalDist = FitnessCalculator.formatDistance(summary.distanceMeters, unitSystem)
      val outDist = FitnessCalculator.formatDistance(summary.outdoorDistanceMeters, unitSystem)
      contextParts +=
        "Today (${summary.date}): ${summary.steps}/${summary.goalSteps} steps, $totalDist total, " +
          "${summary.outdoorSteps} outdoor steps ($outDist), ${summary.indoorSteps} indoor steps, " +
          "${summary.activeMinutes}/${summary.goalActiveMinutes} active min" +
          (summary.caloriesKcal?.let { ", ~${it.toInt()} kcal est." } ?: "")
    }
    if (latitude != null && longitude != null) {
      contextParts +=
        String.format(Locale.US, "Approx GPS: %.4f, %.4f", latitude, longitude)
    }
    return if (contextParts.isEmpty()) {
      userPrompt
    } else {
      "[StrideMeter Snapshot — ${contextParts.joinToString(" | ")}]\n$userPrompt"
    }
  }

  private fun extractMapsGroundingSources(
    response: GenerateContentResponse
  ): List<MapsGroundingSource> {
    val groundingChunks =
      response.candidates.firstOrNull()?.groundingMetadata?.groundingChunks ?: return emptyList()
    val deduped = LinkedHashMap<String, MapsGroundingSource>()
    for (chunk in groundingChunks) {
      val maps = chunk.maps ?: continue
      val title = maps.title?.trim().orEmpty()
      val uri = maps.uri?.trim().orEmpty()
      val placeId = maps.placeId?.trim()?.takeIf { it.isNotEmpty() }
      if (title.isNotEmpty() && uri.isNotEmpty()) {
        val key = placeId ?: uri
        deduped[key] = MapsGroundingSource(title = title, uri = uri, placeId = placeId)
      }
    }
    return deduped.values.toList()
  }

  private fun buildSystemInstruction(tier: CoachModelTier): Content {
    val roleGuidance =
      when (tier) {
        CoachModelTier.GENERAL_MAPS ->
          """
          You are StrideMeter's Outdoor Route & Place Guide. Help beginners and everyday walkers/runners find great outdoor routes, parks, and trails using Google Maps Grounding when place information is needed, and answer general fitness questions clearly.
          """
            .trimIndent()
        CoachModelTier.DEEP_REASONING ->
          """
          You are StrideMeter's Training & Physiology Analyst. Provide thoughtful, evidence-grounded reasoning about pacing, aerobic progression, recovery, stride efficiency, and weekly consistency. Explain trade-offs clearly without medical diagnoses.
          """
            .trimIndent()
        CoachModelTier.COMPLEX_INTERACTIVE ->
          """
          You are StrideMeter's Interactive Workout Architect. Design structured, adaptable walk/run sessions, interval progressions, and interactive step-by-step plans that respond cleanly to the user's feedback and today's activity totals.
          """
            .trimIndent()
        CoachModelTier.FAST_QUICK ->
          """
          You are StrideMeter's Rapid Stride Assistant. Give crisp, ultra-concise, practical answers (warmups, form cues, quick motivation, or one-minute activity check-ins) in just a few sentences or short bullets.
          """
            .trimIndent()
      }

    return content {
      text(
        """
        $roleGuidance
        Rules:
        - Treat step counts, stride distances, and calories as informational estimates, never medical or nutritional advice.
        - Stay practical, supportive, and mobile-friendly (concise formatting, no giant tables).
        - If the user asks about nearby places or routes without GPS coordinates or a city name, politely ask which neighborhood or city to search.
        """
          .trimIndent()
      )
    }
  }

  companion object {
    private const val TAG = "AiCoachRepository"
    private const val INFERENCE_TIMEOUT_MS = 60_000L
    private const val PLACE_LOOKUP_TIMEOUT_MS = 14_000L
    private const val MAX_HISTORY_MESSAGES = 20
  }
}
