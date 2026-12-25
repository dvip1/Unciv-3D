package com.unciv.logic.civilization.diplomacy

import com.unciv.Constants
import com.unciv.logic.trade.Trade
import com.unciv.logic.trade.TradeOffer
import com.unciv.logic.trade.TradeOfferType
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The change per turn that is shown matches what the next turn does */
@RunWith(GdxTestRunner::class)
class DiplomaticModifierDecayTests {

    @Test
    fun diplomaticModifierPerTurnDeltaMatchesActualTurnDecayAcrossModifiersAndSpeeds() {
        val game = TestGame()
        game.makeHexagonalMap(3)
        val civA = game.addCiv(isPlayer = true)
        val civB = game.addCiv(isPlayer = false)
        civA.diplomacyFunctions.makeCivilizationsMeet(civB)
        val diplo = civB.getDiplomacyManager(civA)!!
        val reverseDiplo = civA.getDiplomacyManager(civB)!!

        // Set up multiple modifiers including OpenBorders >= 10 (uncapped!), GaveUsGifts, and expired DoF
        val obTrade = Trade().apply {
            ourOffers.add(TradeOffer(Constants.openBorders, TradeOfferType.Agreement, 1, game.gameInfo.speed))
            theirOffers.add(TradeOffer(Constants.openBorders, TradeOfferType.Agreement, 1, game.gameInfo.speed))
        }
        diplo.trades.add(obTrade)
        reverseDiplo.trades.add(obTrade.reverse())
        diplo.updateHasOpenBorders()
        reverseDiplo.updateHasOpenBorders()
        diplo.setModifier(DiplomaticModifiers.OpenBorders, 12f)
        diplo.setModifier(DiplomaticModifiers.WarMongerer, -20f)
        diplo.setModifier(DiplomaticModifiers.YearsOfPeace, 5f)
        diplo.setModifier(DiplomaticModifiers.GaveUsGifts, 40f)
        diplo.setModifier(DiplomaticModifiers.DeclarationOfFriendship, 15f)
        diplo.removeFlag(DiplomacyFlags.DeclarationOfFriendship)

        val tracked = listOf(
            DiplomaticModifiers.OpenBorders,
            DiplomaticModifiers.WarMongerer,
            DiplomaticModifiers.YearsOfPeace,
            DiplomaticModifiers.GaveUsGifts,
            DiplomaticModifiers.DeclarationOfFriendship
        )
        val predicted = tracked.associateWith { DiplomacyTurnManager.getModifierPerTurnDelta(diplo, it) }
        val before = tracked.associateWith { diplo.diplomaticModifiers[it.name] ?: 0f }

        assertTrue("OpenBorders >= 10 should still grow positively when open borders active", predicted[DiplomaticModifiers.OpenBorders]!! > 0f)
        assertTrue("Warmongerer negative should decay positively toward zero", predicted[DiplomaticModifiers.WarMongerer]!! > 0f)
        assertTrue("GaveUsGifts should decay negatively", predicted[DiplomaticModifiers.GaveUsGifts]!! < 0f)
        assertTrue("Expired DeclarationOfFriendship should decay negatively", predicted[DiplomaticModifiers.DeclarationOfFriendship]!! < 0f)

        with(DiplomacyTurnManager) { diplo.nextTurn() }

        for (mod in tracked) {
            val actual = (diplo.diplomaticModifiers[mod.name] ?: 0f) - before[mod]!!
            assertTrue(
                "Predicted delta for $mod (${predicted[mod]}) must match actual ($actual)",
                abs(predicted[mod]!! - actual) < 0.01f
            )
        }
    }
}
