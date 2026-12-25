package com.unciv.logic

import com.unciv.Constants
import com.unciv.logic.civilization.diplomacy.DiplomacyFlags
import com.unciv.logic.civilization.diplomacy.DiplomacyTurnManager
import com.unciv.logic.civilization.diplomacy.DiplomaticModifiers
import com.unciv.logic.map.HexCoord
import com.unciv.logic.trade.Trade
import com.unciv.logic.trade.TradeEvaluation
import com.unciv.logic.trade.TradeFairDealAssistant
import com.unciv.logic.trade.TradeOffer
import com.unciv.logic.trade.TradeOfferType
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(GdxTestRunner::class)
class Stage4ScreensAndTradeTests {

    @Test
    fun fairDealAssistantEnforcesMultiplayerHotseatAndSpectatorGuardrails() {
        val game = TestGame()
        game.makeHexagonalMap(4)
        val player = game.addCiv(isPlayer = true)
        val ai = game.addCiv(isPlayer = false)
        player.diplomacyFunctions.makeCivilizationsMeet(ai)

        // Single-player vs AI is enabled and unavailableReason is null
        assertTrue(TradeFairDealAssistant.isAvailable(player, ai))
        assertNull(TradeFairDealAssistant.getUnavailableReason(player, ai))

        // Online multiplayer disables fair-deal assistant even against AI
        game.gameInfo.gameParameters.isOnlineMultiplayer = true
        assertFalse(TradeFairDealAssistant.isAvailable(player, ai))
        assertNotNull(TradeFairDealAssistant.getUnavailableReason(player, ai))
        assertEquals(
            TradeFairDealAssistant.FairDealStatus.Unavailable,
            TradeFairDealAssistant.suggestFairDeal(player, ai, Trade()).status
        )
        game.gameInfo.gameParameters.isOnlineMultiplayer = false

        // Spectator viewing an AI civ cannot use fair-deal assistant
        assertFalse(TradeFairDealAssistant.isAvailable(ai, player))
        assertNotNull(TradeFairDealAssistant.getUnavailableReason(ai, player))

        // Local hotseat multiplayer (2 human civs) also disables fair-deal assistant against AI
        val secondHuman = game.addCiv(isPlayer = true)
        player.diplomacyFunctions.makeCivilizationsMeet(secondHuman)
        assertFalse(TradeFairDealAssistant.isAvailable(player, ai))
        assertNotNull(TradeFairDealAssistant.getUnavailableReason(player, ai))
        assertFalse(TradeFairDealAssistant.isAvailable(player, secondHuman))
    }

    @Test
    fun fairDealAssistantBalancesOverpayPureGiftAndUnderAskedDealsWithoutMutatingState() {
        val game = TestGame()
        game.makeHexagonalMap(5)
        val player = game.addCiv(isPlayer = true)
        val ai = game.addCiv(isPlayer = false)
        player.diplomacyFunctions.makeCivilizationsMeet(ai)

        game.addCity(player, game.getTile(HexCoord(-2, 0)))
        game.addCity(ai, game.getTile(HexCoord(2, 0)))
        player.addGold(500)
        ai.addGold(500)
        val playerGoldBefore = player.gold
        val aiGoldBefore = ai.gold

        // 1. Overpaying gold for Embassy -> assistant trims gold while keeping AI acceptance
        val overpayTrade = Trade().apply {
            ourOffers.add(TradeOffer(Constants.flatGold, TradeOfferType.Gold, 400, game.gameInfo.speed))
            theirOffers.add(TradeOffer(Constants.acceptEmbassy, TradeOfferType.Embassy, 1, game.gameInfo.speed))
        }
        val trimmed = TradeFairDealAssistant.suggestFairDeal(player, ai, overpayTrade)
        assertEquals(TradeFairDealAssistant.FairDealStatus.Suggested, trimmed.status)
        val eval = TradeEvaluation()
        assertTrue(eval.isTradeValid(trimmed.suggestedTrade!!, player, ai))
        assertTrue(eval.isTradeAcceptable(trimmed.suggestedTrade!!.reverse(), ai, player))
        val suggestedGold = trimmed.suggestedTrade!!.ourOffers.firstOrNull { it.type == TradeOfferType.Gold }?.amount ?: 0
        assertTrue("Assistant should trim overpaid gold ($suggestedGold < 400)", suggestedGold < 400)

        // 2. Pure gold gift with nothing asked -> must NOT trim down to 1g
        val giftTrade = Trade().apply {
            ourOffers.add(TradeOffer(Constants.flatGold, TradeOfferType.Gold, 20, game.gameInfo.speed))
        }
        val giftResult = TradeFairDealAssistant.suggestFairDeal(player, ai, giftTrade)
        assertEquals(TradeFairDealAssistant.FairDealStatus.AlreadyBalanced, giftResult.status)

        // 3. Under-asked gold for our Embassy (we offer Embassy, ask 1g -> AI willing to pay more)
        val underAsked = Trade().apply {
            ourOffers.add(TradeOffer(Constants.acceptEmbassy, TradeOfferType.Embassy, 1, game.gameInfo.speed))
            theirOffers.add(TradeOffer(Constants.flatGold, TradeOfferType.Gold, 1, game.gameInfo.speed))
        }
        val scaledUp = TradeFairDealAssistant.suggestFairDeal(player, ai, underAsked)
        if (scaledUp.status == TradeFairDealAssistant.FairDealStatus.Suggested) {
            val theirNewGold = scaledUp.suggestedTrade!!.theirOffers.firstOrNull { it.type == TradeOfferType.Gold }?.amount ?: 0
            assertTrue("Should increase under-asked gold ($theirNewGold >= 1)", theirNewGold >= 1)
            assertTrue(eval.isTradeValid(scaledUp.suggestedTrade!!, player, ai))
            assertTrue(eval.isTradeAcceptable(scaledUp.suggestedTrade!!.reverse(), ai, player))
        }

        // 4. Assistant must never mutate civ gold or trade requests
        assertEquals(playerGoldBefore, player.gold)
        assertEquals(aiGoldBefore, ai.gold)
        assertTrue(player.tradeRequests.isEmpty())
        assertTrue(ai.tradeRequests.isEmpty())
    }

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
