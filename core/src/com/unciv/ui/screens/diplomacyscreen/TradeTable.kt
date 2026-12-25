package com.unciv.ui.screens.diplomacyscreen

import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.Constants
import com.unciv.logic.trade.TradeFairDealAssistant.FairDealStatus
import com.unciv.logic.trade.TradeOfferType
import com.unciv.models.translations.tr
import com.unciv.ui.components.extensions.disable
import com.unciv.ui.components.extensions.enableUnless
import com.unciv.ui.components.extensions.isEnabled
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.onClick
import com.unciv.ui.popups.ToastPopup
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.view.CivView
import com.unciv.view.ForeignCivView

class TradeTable(
    private val civ: CivView,
    private val otherCivilization: ForeignCivView,
    private val diplomacyScreen: DiplomacyScreen
): Table(BaseScreen.skin) {
    internal val tradeView = civ.getTradeView(otherCivilization)
    internal val offerColumnsTable = OfferColumnsTable(tradeView, diplomacyScreen, civ, otherCivilization) { onChange() }
    // This is so that after a trade has been traded, we can switch out the offersToDisplay to start anew - this is the easiest way
    private val offerColumnsTableWrapper = Table()

    val offerTradeText = "{Offer trade}\n({They'll decide on their turn})"
    private val offerButton = offerTradeText.toTextButton()
    private val fairDealButton = "Suggest fair deal".toTextButton()

    private val nothingToOffer get() = "Add something to the trade first"

    private fun retractOffer() {
        tradeView.tryRetractOffer()
        offerButton.setText(offerTradeText.tr())
    }

    init {
        offerColumnsTableWrapper.add(offerColumnsTable)
        add(offerColumnsTableWrapper).row()

        val lowerTable = Table().apply { defaults().pad(10f) }

        if (tradeView.tryLoadOurPendingOffer())
            offerColumnsTable.update()

        if (tradeView.hasPendingOfferFromUs()) offerButton.setText("Retract offer".tr())
        else offerButton.apply { disable(nothingToOffer) }.setText(offerTradeText.tr())

        offerButton.onClick {
            if (tradeView.hasPendingOfferFromUs()) {
                retractOffer()
                return@onClick
            }
            // If there is a research agreement trade, make sure both civilizations should be able to pay for it.
            // If not lets add an extra gold offer to satisfy this.
            // There must be enough gold to add to the offer to satisfy this, otherwise the research agreement button would be disabled
            if (tradeView.ourStagedOffers().any { it.name == Constants.researchAgreement}) {
                val researchCost = civ.getResearchAgreementCost(otherCivilization)
                val currentPlayerOfferedGold = tradeView.ourStagedOffers().firstOrNull { it.type == TradeOfferType.Gold }?.amount ?: 0
                val otherCivOfferedGold = tradeView.theirStagedOffers().firstOrNull { it.type == TradeOfferType.Gold }?.amount ?: 0
                val newCurrentPlayerGold = civ.gold + otherCivOfferedGold - researchCost
                val newOtherCivGold = otherCivilization.gold + currentPlayerOfferedGold - researchCost
                // Check if we require more gold from them
                if (newCurrentPlayerGold < 0) {
                    offerColumnsTable.addOffer( tradeView.theirAvailableOffers().first { it.type == TradeOfferType.Gold }
                            .copy(amount = -newCurrentPlayerGold), tradeView.theirStagedOffers(), tradeView.ourStagedOffers())
                }
                // Check if they require more gold from us
                if (newOtherCivGold < 0) {
                    offerColumnsTable.addOffer( tradeView.ourAvailableOffers().first { it.type == TradeOfferType.Gold }
                            .copy(amount = -newOtherCivGold), tradeView.ourStagedOffers(), tradeView.theirStagedOffers())
                }
            }

            tradeView.tryProposeStagedTrade()
            offerButton.setText("Retract offer".tr())
        }

        fairDealButton.onClick {
            val result = tradeView.suggestFairDeal()
            when (result.status) {
                FairDealStatus.Suggested -> {
                    onChange()
                    ToastPopup("Deal adjusted", diplomacyScreen)
                }
                FairDealStatus.AlreadyBalanced -> ToastPopup("Deal is already balanced", diplomacyScreen)
                FairDealStatus.NoFairDealFound -> ToastPopup("No balanced deal found with available items", diplomacyScreen)
                FairDealStatus.Unavailable -> Unit
            }
        }
        updateFairDealButtonState()

        // Between players there is nobody to judge what is fair, so it isn't there at all
        if (tradeView.canSuggestFairDeal()) lowerTable.add(fairDealButton)
        lowerTable.add(offerButton)

        lowerTable.pack()
        lowerTable.y = 10f
        add(lowerTable)
        pack()
    }

    fun refreshButtons() {
        val isEmpty = tradeView.theirStagedOffers().size == 0 && tradeView.ourStagedOffers().size == 0
        offerButton.enableUnless(if (isEmpty) nothingToOffer else null)
        updateFairDealButtonState()
    }

    private fun updateFairDealButtonState() {
        val isEmpty = tradeView.theirStagedOffers().size == 0 && tradeView.ourStagedOffers().size == 0
        val reason = when {
            diplomacyScreen.isNotPlayersTurn() -> diplomacyScreen.getChangeStateProblem()
            isEmpty -> nothingToOffer
            else -> null
        }
        fairDealButton.enableUnless(reason)
    }

    private fun onChange() {
        offerColumnsTable.update()
        retractOffer()
        refreshButtons()
    }

    fun enableOfferButton(isEnabled: Boolean) {
        offerButton.isEnabled = isEnabled
    }
}
