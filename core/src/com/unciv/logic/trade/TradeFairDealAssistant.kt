package com.unciv.logic.trade

import com.unciv.Constants
import com.unciv.logic.automation.civilization.TradeAutomation
import com.unciv.logic.civilization.Civilization
import yairm210.purity.annotations.Readonly

/**
 * Single-player vs AI negotiation helper that proposes a balanced trade adjustment using
 * [TradeEvaluation] and [TradeAutomation] without exposing any raw internal valuation numbers.
 *
 * Always disabled in online multiplayer, local hotseat multiplayer, spectator mode, or human-vs-human deals.
 */
object TradeFairDealAssistant {

    enum class FairDealStatus {
        Suggested,
        AlreadyBalanced,
        NoFairDealFound,
        Unavailable
    }

    data class FairDealResult(
        val status: FairDealStatus,
        val suggestedTrade: Trade? = null
    )

    @Readonly
    private fun isMultiplayerGame(civ: Civilization): Boolean =
        civ.gameInfo.gameParameters.isOnlineMultiplayer ||
            civ.gameInfo.civilizations.count { it.isHuman() && !it.isSpectator } > 1

    @Readonly
    fun isAvailable(ourCiv: Civilization, theirCiv: Civilization): Boolean =
        !isMultiplayerGame(ourCiv)
            && ourCiv.isHuman()
            && !ourCiv.isSpectator
            && theirCiv.isAI()
            && theirCiv.isMajorCiv
            && ourCiv != theirCiv

    @Readonly
    fun getUnavailableReason(ourCiv: Civilization, theirCiv: Civilization): String? = when {
        isMultiplayerGame(ourCiv) -> "Not available in multiplayer"
        ourCiv.isSpectator || !ourCiv.isHuman() -> "Not available as spectator"
        !theirCiv.isAI() -> "Only available when trading with AI"
        ourCiv == theirCiv -> "Only available when trading with AI"
        else -> null
    }

    /**
     * Proposes a balanced adjustment to [stagedTrade] (from [ourCiv]'s perspective) without mutating game state.
     * Preserves normal trade submission and [TradeEvaluation.isTradeValid] revalidation.
     */
    fun suggestFairDeal(
        ourCiv: Civilization,
        theirCiv: Civilization,
        stagedTrade: Trade
    ): FairDealResult {
        if (!isAvailable(ourCiv, theirCiv)) return FairDealResult(FairDealStatus.Unavailable)
        if (stagedTrade.ourOffers.isEmpty() && stagedTrade.theirOffers.isEmpty())
            return FairDealResult(FairDealStatus.NoFairDealFound)

        val evaluation = TradeEvaluation()
        val workingTrade = applyResearchAgreementGoldTopUp(ourCiv, theirCiv, stagedTrade.clone())
        val theirPerspective = workingTrade.reverse()

        // Case 1: AI already accepts the staged deal. Check if we can trim excess gold or request fair gold/GPT.
        if (evaluation.isTradeValid(workingTrade, ourCiv, theirCiv) &&
            evaluation.isTradeAcceptable(theirPerspective, theirCiv, ourCiv)
        ) {
            val improved = tryBalanceAcceptedDeal(ourCiv, theirCiv, workingTrade, evaluation)
            if (improved != null && !improved.equalTrade(stagedTrade) &&
                evaluation.isTradeValid(improved, ourCiv, theirCiv) &&
                evaluation.isTradeAcceptable(improved.reverse(), theirCiv, ourCiv)
            ) {
                return FairDealResult(FairDealStatus.Suggested, improved)
            }
            if (!workingTrade.equalTrade(stagedTrade)) {
                return FairDealResult(FairDealStatus.Suggested, workingTrade)
            }
            return FairDealResult(FairDealStatus.AlreadyBalanced)
        }

        // Case 2: AI rejects the staged deal — strip partial player gold/GPT before asking TradeAutomation
        // so TradeAutomation.getCounteroffer can properly increase a partial gold offer instead of skipping it.
        val strippedForCounter = workingTrade.clone()
        val hadPartialOurGold = strippedForCounter.ourOffers.removeAll {
            it.type == TradeOfferType.Gold || it.type == TradeOfferType.Gold_Per_Turn
        }
        val counterBase = if (hadPartialOurGold && (strippedForCounter.ourOffers.isNotEmpty() || strippedForCounter.theirOffers.isNotEmpty()))
            strippedForCounter
        else workingTrade

        val counteroffer = TradeAutomation.getCounteroffer(theirCiv, TradeRequest(ourCiv.civID, counterBase.reverse()))
            ?: (if (counterBase !== workingTrade)
                TradeAutomation.getCounteroffer(theirCiv, TradeRequest(ourCiv.civID, workingTrade.reverse()))
            else null)
            ?: return FairDealResult(FairDealStatus.NoFairDealFound)

        val proposed = counteroffer.trade.reverse()
        if (!evaluation.isTradeValid(proposed, ourCiv, theirCiv) ||
            !evaluation.isTradeAcceptable(proposed.reverse(), theirCiv, ourCiv)
        ) {
            return FairDealResult(FairDealStatus.NoFairDealFound)
        }
        return FairDealResult(FairDealStatus.Suggested, proposed)
    }

    private fun applyResearchAgreementGoldTopUp(ourCiv: Civilization, theirCiv: Civilization, trade: Trade): Trade {
        if (trade.ourOffers.none { it.name == Constants.researchAgreement }) return trade
        val cost = ourCiv.diplomacyFunctions.getResearchAgreementCost(theirCiv)
        val ourGoldOffered = trade.ourOffers.firstOrNull { it.type == TradeOfferType.Gold }?.amount ?: 0
        val theirGoldOffered = trade.theirOffers.firstOrNull { it.type == TradeOfferType.Gold }?.amount ?: 0
        val newOurGold = ourCiv.gold + theirGoldOffered - cost
        val newTheirGold = theirCiv.gold + ourGoldOffered - cost
        val speed = ourCiv.gameInfo.speed
        if (newOurGold < 0 && theirCiv.gold >= -newOurGold) {
            val existing = trade.theirOffers.firstOrNull { it.type == TradeOfferType.Gold }
            if (existing != null) existing.amount += -newOurGold
            else trade.theirOffers.add(TradeOffer(Constants.flatGold, TradeOfferType.Gold, -newOurGold, speed))
        }
        if (newTheirGold < 0 && ourCiv.gold >= -newTheirGold) {
            val existing = trade.ourOffers.firstOrNull { it.type == TradeOfferType.Gold }
            if (existing != null) existing.amount += -newTheirGold
            else trade.ourOffers.add(TradeOffer(Constants.flatGold, TradeOfferType.Gold, -newTheirGold, speed))
        }
        return trade
    }

    /**
     * When AI already accepts [stagedTrade]:
     * - If player is gifting pure gold/GPT with nothing on AI's side, leave untouched (already a gift).
     * - If player offered gold/GPT alongside non-empty asks, trims excess gold/GPT down to the minimum AI still accepts.
     * - If player offered non-gold items (with zero or under-asked gold/GPT from AI), scales AI GPT/gold upward while AI still accepts.
     */
    private fun tryBalanceAcceptedDeal(
        ourCiv: Civilization,
        theirCiv: Civilization,
        stagedTrade: Trade,
        evaluation: TradeEvaluation
    ): Trade? {
        val candidate = stagedTrade.clone()
        var changed = false

        val isPureGoldGift = candidate.theirOffers.isEmpty() &&
            candidate.ourOffers.all { it.type == TradeOfferType.Gold || it.type == TradeOfferType.Gold_Per_Turn }
        if (isPureGoldGift) return null

        // 1. Trim any excess lump gold / GPT on our side when asking for something from AI
        if (candidate.theirOffers.isNotEmpty()) {
            for (offerType in listOf(TradeOfferType.Gold, TradeOfferType.Gold_Per_Turn)) {
                val ourOffer = candidate.ourOffers.firstOrNull { it.type == offerType } ?: continue
                val originalAmount = ourOffer.amount
                if (originalAmount <= 0) continue

                var low = 0
                var high = originalAmount
                var best = originalAmount
                while (low <= high) {
                    val mid = (low + high) / 2
                    val test = candidate.clone()
                    val testOffer = test.ourOffers.first { it.type == offerType }
                    if (mid == 0) test.ourOffers.remove(testOffer) else testOffer.amount = mid
                    val stillValid = (test.ourOffers.isNotEmpty() || test.theirOffers.isNotEmpty())
                        && evaluation.isTradeValid(test, ourCiv, theirCiv)
                        && evaluation.isTradeAcceptable(test.reverse(), theirCiv, ourCiv)
                    if (stillValid) {
                        best = mid
                        high = mid - 1
                    } else {
                        low = mid + 1
                    }
                }
                if (best < originalAmount) {
                    if (best == 0) candidate.ourOffers.remove(ourOffer) else ourOffer.amount = best
                    changed = true
                }
            }
            if (changed) return candidate
        }

        // 2. If player offered items (and is not offering gold/GPT), scale AI GPT & lump gold upward while AI still accepts
        if (candidate.ourOffers.isNotEmpty() &&
            candidate.ourOffers.none { it.type == TradeOfferType.Gold || it.type == TradeOfferType.Gold_Per_Turn }
        ) {
            val speed = ourCiv.gameInfo.speed
            val maxTheirGpt = theirCiv.stats.statsForNextTurn.gold.toInt().coerceAtLeast(0)
            val existingGpt = candidate.theirOffers.firstOrNull { it.type == TradeOfferType.Gold_Per_Turn }
            val startGpt = existingGpt?.amount ?: 0
            if (maxTheirGpt > startGpt) {
                var low = startGpt + 1
                var high = maxTheirGpt
                var bestGpt = startGpt
                while (low <= high) {
                    val mid = (low + high) / 2
                    val test = candidate.clone()
                    val testOffer = test.theirOffers.firstOrNull { it.type == TradeOfferType.Gold_Per_Turn }
                    if (testOffer != null) testOffer.amount = mid
                    else test.theirOffers.add(TradeOffer(Constants.goldPerTurn, TradeOfferType.Gold_Per_Turn, mid, speed))
                    if (evaluation.isTradeValid(test, ourCiv, theirCiv) &&
                        evaluation.isTradeAcceptable(test.reverse(), theirCiv, ourCiv)
                    ) {
                        bestGpt = mid
                        low = mid + 1
                    } else {
                        high = mid - 1
                    }
                }
                if (bestGpt > startGpt) {
                    if (existingGpt != null) existingGpt.amount = bestGpt
                    else candidate.theirOffers.add(TradeOffer(Constants.goldPerTurn, TradeOfferType.Gold_Per_Turn, bestGpt, speed))
                    changed = true
                }
            }

            val maxTheirGold = theirCiv.gold.coerceAtLeast(0)
            val existingGold = candidate.theirOffers.firstOrNull { it.type == TradeOfferType.Gold }
            val startGold = existingGold?.amount ?: 0
            if (maxTheirGold > startGold) {
                var low = startGold + 1
                var high = maxTheirGold
                var bestGold = startGold
                while (low <= high) {
                    val mid = (low + high) / 2
                    val test = candidate.clone()
                    val testOffer = test.theirOffers.firstOrNull { it.type == TradeOfferType.Gold }
                    if (testOffer != null) testOffer.amount = mid
                    else test.theirOffers.add(TradeOffer(Constants.flatGold, TradeOfferType.Gold, mid, speed))
                    if (evaluation.isTradeValid(test, ourCiv, theirCiv) &&
                        evaluation.isTradeAcceptable(test.reverse(), theirCiv, ourCiv)
                    ) {
                        bestGold = mid
                        low = mid + 1
                    } else {
                        high = mid - 1
                    }
                }
                if (bestGold > startGold) {
                    if (existingGold != null) existingGold.amount = bestGold
                    else candidate.theirOffers.add(TradeOffer(Constants.flatGold, TradeOfferType.Gold, bestGold, speed))
                    changed = true
                }
            }
        }

        return if (changed) candidate else null
    }
}
