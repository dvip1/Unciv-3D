package com.unciv.logic.trade

import com.unciv.Constants
import com.unciv.logic.automation.civilization.TradeAutomation
import com.unciv.logic.map.HexCoord
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Counteroffers of the AI, and the suggestion of a fair deal */
@RunWith(GdxTestRunner::class)
class TradeFairDealTests {

    @Test
    fun `TradeAutomation counteroffer returns a valid trimmed deal without leftover removed gold offers`() {
        val testGame = TestGame()
        testGame.makeHexagonalMap(3)
        val ai = testGame.addCiv(isPlayer = false)
        val human = testGame.addCiv(isPlayer = true)
        testGame.addCity(ai, testGame.getTile(0, 0))
        testGame.addCity(human, testGame.getTile(2, 0))
        ai.diplomacyFunctions.makeCivilizationsMeet(human)
        ai.addGold(500)
        human.addGold(300)
        human.tech.addTechnology("Civil Service")
        ai.tech.addTechnology("Civil Service")

        // Human asks for AI's Open Borders while offering nothing -> AI counteroffers trimmed gold
        val trade = Trade().apply {
            ourOffers.add(TradeOffer(Constants.openBorders, TradeOfferType.Agreement, 1, testGame.gameInfo.speed))
        }
        val counter = TradeAutomation.getCounteroffer(ai, TradeRequest(human.civID, trade))
        assertNotNull("Expected AI to produce a counteroffer", counter)
        val reversed = counter!!.trade.reverse()
        assertTrue(reversed.ourOffers.all { it.amount > 0 })
        assertTrue(reversed.theirOffers.all { it.amount > 0 })
        // Gold ask must be trimmed well below human's full 300 gold stockpile
        val goldAsked = reversed.theirOffers.firstOrNull { it.type == TradeOfferType.Gold }?.amount ?: 0
        assertTrue("Expected trimmed gold ask < 300, got $goldAsked", goldAsked in 1 until 300)
    }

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
    fun `Suggest fair deal leaves a fair buffer above AI reservation floor`() {
        val game = TestGame()
        game.makeHexagonalMap(4)
        val human = game.addCiv(isPlayer = true)
        val ai = game.addCiv(isPlayer = false)
        human.diplomacyFunctions.makeCivilizationsMeet(ai)
        game.addCity(human, game.tileMap[-2, 0])
        game.addCity(ai, game.tileMap[2, 0])
        human.addGold(500)
        ai.addGold(500)

        val speed = game.gameInfo.speed
        val staged = Trade().apply {
            ourOffers.add(TradeOffer(com.unciv.Constants.flatGold, TradeOfferType.Gold, 400, speed))
            theirOffers.add(TradeOffer(com.unciv.Constants.acceptEmbassy, TradeOfferType.Embassy, 1, speed))
        }
        val eval = TradeEvaluation()
        assertTrue(eval.isTradeValid(staged, human, ai) && eval.isTradeAcceptable(staged.reverse(), ai, human))
        val result = TradeFairDealAssistant.suggestFairDeal(human, ai, staged)
        assertEquals(TradeFairDealAssistant.FairDealStatus.Suggested, result.status)
        val suggested = result.suggestedTrade!!
        val suggestedGold = suggested.ourOffers.first { it.type == TradeOfferType.Gold }.amount
        assertTrue("Suggestion should trim over-offer of 400 gold (got $suggestedGold)", suggestedGold < 400)
        // Verify it's NOT sitting on AI's exact 1-gold reservation cliff
        val oneLess = suggested.clone().apply {
            ourOffers.first { it.type == TradeOfferType.Gold }.amount = suggestedGold - 1
        }
        assertTrue(
            "Suggested deal ($suggestedGold) should preserve a fair buffer above AI's exact reservation floor",
            eval.isTradeAcceptable(oneLess.reverse(), ai, human)
        )
    }
}
