package com.example.domain

enum class CoachModelTier(
  val modelName: String,
  val shortLabel: String,
  val roleTitle: String,
  val description: String,
  val usesMapsGrounding: Boolean,
) {
  GENERAL_MAPS(
    modelName = "gemini-4-hydrogen",
    shortLabel = "Hydrogen + Maps",
    roleTitle = "Outdoor Route & Place Guide",
    description = "General fitness coaching & Google Maps Grounding",
    usesMapsGrounding = true,
  ),
  DEEP_REASONING(
    modelName = "gemini-4-carbon",
    shortLabel = "Carbon Deep",
    roleTitle = "Training & Physiology Analyst",
    description = "Deep reasoning for pacing, recovery & weekly strategy",
    usesMapsGrounding = false,
  ),
  COMPLEX_INTERACTIVE(
    modelName = "gemini-4-neon",
    shortLabel = "Neon Interactive",
    roleTitle = "Interactive Workout Architect",
    description = "Multi-step interactive walk/run sessions & drills",
    usesMapsGrounding = false,
  ),
  FAST_QUICK(
    modelName = "gemini-3.1-flash-lite",
    shortLabel = "Flash-Lite Fast",
    roleTitle = "Rapid Stride Assistant",
    description = "Fast tips, warmups & instant activity check-ins",
    usesMapsGrounding = false,
  ),
}

enum class CoachRoutingSelection(val label: String) {
  AUTO("Auto Route"),
  GENERAL_MAPS("Hydrogen + Maps"),
  DEEP_REASONING("Carbon (Deep)"),
  COMPLEX_INTERACTIVE("Neon (Interactive)"),
  FAST_QUICK("Flash-Lite (Fast)"),
}

object CoachModelRouter {
  private val mapsKeywords =
    listOf(
      "near me",
      "nearby",
      "park",
      "trail",
      "track",
      "loop",
      "route",
      "where to walk",
      "where to run",
      "greenway",
      "path",
      "map",
      "neighborhood",
      "around here",
      "places",
      "scenic",
      "outdoor spot",
      "water fountain",
      "stadium",
      "beach",
      "lake",
    )

  private val deepKeywords =
    listOf(
      "analyze",
      "analysis",
      "why",
      "explain",
      "physiology",
      "heart rate",
      "vo2",
      "cadence",
      "biomechanics",
      "overtraining",
      "recovery",
      "multi-week",
      "compare",
      "strategy",
      "tradeoff",
      "plateau",
      "breakdown",
      "science",
      "injury",
      "calorie",
    )

  private val interactiveKeywords =
    listOf(
      "build",
      "plan",
      "schedule",
      "interval",
      "workout",
      "coach me",
      "step-by-step",
      "interactive",
      "routine",
      "customize",
      "guided",
      "challenge",
      "session",
      "drill",
      "week",
    )

  private val fastKeywords =
    listOf(
      "quick",
      "tip",
      "warmup",
      "warm-up",
      "stretch",
      "cooldown",
      "cool-down",
      "summary",
      "summarize",
      "short",
      "fast",
      "checklist",
      "remind",
    )

  fun resolveTier(prompt: String, selection: CoachRoutingSelection): CoachModelTier {
    return when (selection) {
      CoachRoutingSelection.GENERAL_MAPS -> CoachModelTier.GENERAL_MAPS
      CoachRoutingSelection.DEEP_REASONING -> CoachModelTier.DEEP_REASONING
      CoachRoutingSelection.COMPLEX_INTERACTIVE -> CoachModelTier.COMPLEX_INTERACTIVE
      CoachRoutingSelection.FAST_QUICK -> CoachModelTier.FAST_QUICK
      CoachRoutingSelection.AUTO -> {
        val normalized = prompt.trim().lowercase()
        when {
          mapsKeywords.any { normalized.contains(it) } -> CoachModelTier.GENERAL_MAPS
          deepKeywords.any { normalized.contains(it) } -> CoachModelTier.DEEP_REASONING
          interactiveKeywords.any { normalized.contains(it) } -> CoachModelTier.COMPLEX_INTERACTIVE
          fastKeywords.any { normalized.contains(it) } || normalized.length <= 42 ->
            CoachModelTier.FAST_QUICK
          else -> CoachModelTier.GENERAL_MAPS
        }
      }
    }
  }
}

data class MapsGroundingSource(
  val title: String,
  val uri: String,
  val placeId: String? = null,
)

enum class ChatRole {
  USER,
  MODEL,
}

data class CoachChatMessage(
  val id: String,
  val role: ChatRole,
  val text: String,
  val modelTier: CoachModelTier? = null,
  val groundingSources: List<MapsGroundingSource> = emptyList(),
  val isStreaming: Boolean = false,
  val errorMessage: String? = null,
)

sealed interface CoachTurnUiState {
  data object Idle : CoachTurnUiState

  data class Loading(val modelTier: CoachModelTier) : CoachTurnUiState

  data class Streaming(val modelTier: CoachModelTier, val text: String) : CoachTurnUiState

  data class Success(val modelTier: CoachModelTier, val text: String) : CoachTurnUiState

  data class Error(val message: String, val modelTier: CoachModelTier) : CoachTurnUiState
}

sealed interface MapPlacesUiState {
  data object Idle : MapPlacesUiState

  data class Loading(val query: String) : MapPlacesUiState

  data class Success(
    val query: String,
    val answerText: String,
    val sources: List<MapsGroundingSource>,
  ) : MapPlacesUiState

  data class Error(val message: String) : MapPlacesUiState
}
