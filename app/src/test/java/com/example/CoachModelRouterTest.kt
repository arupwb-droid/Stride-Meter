package com.example

import com.example.domain.CoachModelRouter
import com.example.domain.CoachModelTier
import com.example.domain.CoachRoutingSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachModelRouterTest {

  @Test
  fun `auto routing selects gemini-4-hydrogen with maps grounding for park and route prompts`() {
    val tier =
      CoachModelRouter.resolveTier(
        prompt = "Find flat parks and running trails near me",
        selection = CoachRoutingSelection.AUTO,
      )
    assertEquals(CoachModelTier.GENERAL_MAPS, tier)
    assertEquals("gemini-4-hydrogen", tier.modelName)
    assertTrue(tier.usesMapsGrounding)
  }

  @Test
  fun `auto routing selects gemini-4-carbon for deep physiology and recovery reasoning`() {
    val tier =
      CoachModelRouter.resolveTier(
        prompt = "Analyze why my cadence drops and explain recovery strategy",
        selection = CoachRoutingSelection.AUTO,
      )
    assertEquals(CoachModelTier.DEEP_REASONING, tier)
    assertEquals("gemini-4-carbon", tier.modelName)
    assertFalse(tier.usesMapsGrounding)
  }

  @Test
  fun `auto routing selects gemini-4-neon for complex interactive workout building`() {
    val tier =
      CoachModelRouter.resolveTier(
        prompt = "Build a step-by-step 30 minute walk and run interval workout",
        selection = CoachRoutingSelection.AUTO,
      )
    assertEquals(CoachModelTier.COMPLEX_INTERACTIVE, tier)
    assertEquals("gemini-4-neon", tier.modelName)
  }

  @Test
  fun `auto routing selects gemini-3_1-flash-lite for fast tips and warmups`() {
    val tier =
      CoachModelRouter.resolveTier(
        prompt = "Quick 2 minute warmup tip before walking",
        selection = CoachRoutingSelection.AUTO,
      )
    assertEquals(CoachModelTier.FAST_QUICK, tier)
    assertEquals("gemini-3.1-flash-lite", tier.modelName)
  }

  @Test
  fun `explicit routing selection overrides auto detection`() {
    assertEquals(
      CoachModelTier.DEEP_REASONING,
      CoachModelRouter.resolveTier("Parks near me", CoachRoutingSelection.DEEP_REASONING),
    )
    assertEquals(
      CoachModelTier.FAST_QUICK,
      CoachModelRouter.resolveTier("Analyze recovery", CoachRoutingSelection.FAST_QUICK),
    )
    assertEquals(
      CoachModelTier.COMPLEX_INTERACTIVE,
      CoachModelRouter.resolveTier("Quick tip", CoachRoutingSelection.COMPLEX_INTERACTIVE),
    )
    assertEquals(
      CoachModelTier.GENERAL_MAPS,
      CoachModelRouter.resolveTier("Build plan", CoachRoutingSelection.GENERAL_MAPS),
    )
  }
}
