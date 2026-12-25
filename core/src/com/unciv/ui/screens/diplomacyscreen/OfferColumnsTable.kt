package com.unciv.ui.screens.diplomacyscreen

import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.Constants
import com.unciv.logic.trade.TradeOffer
import com.unciv.logic.trade.TradeOffersList
import com.unciv.logic.trade.TradeOfferType
import com.unciv.models.translations.tr
import com.unciv.ui.components.extensions.addSeparator
import com.unciv.ui.components.extensions.surroundWithCircle
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.popups.AskNumberPopup
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.worldscreen.hud3d.MenuFrame
import com.unciv.view.ForeignCivView
import com.unciv.view.TradeView

/** This is the class that holds the 4 columns of the offers (ours/theirs/ offered/available) in trade */
class OfferColumnsTable(
    private val tradeView: TradeView,
    screen: DiplomacyScreen,
    private val ourCiv: ForeignCivView,
    private val theirCiv: ForeignCivView,
    private val onChange: () -> Unit
): Table(BaseScreen.skin) {

    fun addOffer(offer: TradeOffer, offerList: TradeOffersList, correspondingOfferList: TradeOffersList) {
        offerList.add(offer.copy())
        if (offer.type == TradeOfferType.Treaty) correspondingOfferList.add(offer.copy())
        onChange()
    }

    private fun offerClickImplementation(
        offer: TradeOffer,
        invert: Boolean,
        list: TradeOffersList,
        counterList: TradeOffersList,
        civ: ForeignCivView
    ) {
        when (offer.type) {
            TradeOfferType.Gold -> openGoldSelectionPopup(offer, list, civ.gold)
            TradeOfferType.Gold_Per_Turn -> openGoldSelectionPopup(offer, list, civ.getGoldPerTurn())
            else -> addOffer(if (invert) offer.copy(amount = -offer.amount) else offer, list, counterList)
        }
    }

    private fun adjustGoldOffer(offer: TradeOffer, delta: Int, stagedList: TradeOffersList, maxGold: Int) {
        if (maxGold <= 0 && delta > 0) return
        val existing = stagedList.firstOrNull { it.type == offer.type }
        val currentAmount = existing?.amount ?: 0
        val newAmount = (currentAmount + delta).coerceIn(0, maxGold.coerceAtLeast(0))
        if (newAmount == currentAmount) return
        if (newAmount == 0) {
            if (existing != null) stagedList.remove(existing)
        } else if (existing == null) {
            stagedList.add(offer.copy(amount = newAmount))
        } else {
            existing.amount = newAmount
        }
        onChange()
    }

    private val ourAvailableOffersTable = OffersListScroll(
        "OurAvail",
        onOfferClicked = { offerClickImplementation(it, false, tradeView.ourStagedOffers(), tradeView.theirStagedOffers(), ourCiv) },
        onGoldDelta = { offer, delta ->
            val max = if (offer.type == TradeOfferType.Gold) ourCiv.gold else ourCiv.getGoldPerTurn()
            adjustGoldOffer(offer, delta, tradeView.ourStagedOffers(), max)
        }
    )
    private val ourOffersTable = OffersListScroll(
        "OurTrade",
        onOfferClicked = { offerClickImplementation(it, true, tradeView.ourStagedOffers(), tradeView.theirStagedOffers(), ourCiv) },
        onGoldDelta = { offer, delta ->
            val max = if (offer.type == TradeOfferType.Gold) ourCiv.gold else ourCiv.getGoldPerTurn()
            adjustGoldOffer(offer, delta, tradeView.ourStagedOffers(), max)
        }
    )
    private val theirOffersTable = OffersListScroll(
        "TheirTrade",
        onOfferClicked = { offerClickImplementation(it, true, tradeView.theirStagedOffers(), tradeView.ourStagedOffers(), theirCiv) },
        onGoldDelta = { offer, delta ->
            val max = if (offer.type == TradeOfferType.Gold) theirCiv.gold else theirCiv.getGoldPerTurn()
            adjustGoldOffer(offer, delta, tradeView.theirStagedOffers(), max)
        }
    )
    private val theirAvailableOffersTable = OffersListScroll(
        "TheirAvail",
        onOfferClicked = { offerClickImplementation(it, false, tradeView.theirStagedOffers(), tradeView.ourStagedOffers(), theirCiv) },
        onGoldDelta = { offer, delta ->
            val max = if (offer.type == TradeOfferType.Gold) theirCiv.gold else theirCiv.getGoldPerTurn()
            adjustGoldOffer(offer, delta, tradeView.theirStagedOffers(), max)
        }
    )

    init {
        defaults().pad(5f)

        val isPortraitMode = screen.isNarrowerThan4to3()

        val columnWidth = screen.getTradeColumnsWidth() - 20f // Subtract padding: ours and OffersListScroll's

        if (!isPortraitMode) {
            // Budget vertical height explicitly so lower TradeTable buttons never clip inside MenuFrame
            val contentHeight = if (MenuFrame.isFor(screen))
                (screen.stage.height - MenuFrame.TITLE_HEIGHT - 175f).coerceAtLeast(220f)
            else
                (screen.stage.height - 140f).coerceAtLeast(240f)
            val availableHeight = contentHeight * 0.56f
            val stagedHeight = contentHeight * 0.44f

            // In landscape, arrange in 4 panels: ours left / theirs right ; items top / offers bottom.
            add("Our items".tr())
            add("[${theirCiv.civName}]'s items".tr()).row()

            add(ourAvailableOffersTable).size(columnWidth, availableHeight)
            add(theirAvailableOffersTable).size(columnWidth, availableHeight).row()

            addSeparator().height(2f)

            add("Our trade offer".tr())
            add("[${theirCiv.civName}]'s trade offer".tr()).row()
            add(ourOffersTable).size(columnWidth, stagedHeight)
            add(theirOffersTable).size(columnWidth, stagedHeight)
        } else {
            // In portrait, this will arrange the items lists vertically
            // and the offers still side-by-side below that
            add("Our items".tr()).colspan(2).row()
            add(ourAvailableOffersTable).height(screen.stage.height / 4f).colspan(2).row()

            addSeparator().height(2f)

            add("[${theirCiv.civName}]'s items".tr()).colspan(2).row()
            add(theirAvailableOffersTable).height(screen.stage.height / 4f).colspan(2).row()

            addSeparator().height(5f)

            add("Our trade offer".tr())
            add("[${theirCiv.civName}]'s trade offer".tr()).row()
            add(ourOffersTable).height(screen.stage.height / 4f).width(columnWidth)
            add(theirOffersTable).height(screen.stage.height / 4f).width(columnWidth)
        }
        pack()
        update()
    }

    fun update() {
        val ourFilteredOffers = tradeView.ourAvailableOffers().without(tradeView.ourStagedOffers())
        val theirFilteredOffers = tradeView.theirAvailableOffers().without(tradeView.theirStagedOffers())
        val ourUntradables = ourCiv.getPerTurnResourcesWithOriginsForTrade()
            .removeAll(Constants.tradable)
        val theirUntradables = theirCiv.getPerTurnResourcesWithOriginsForTrade()
            .removeAll(Constants.tradable)
        ourAvailableOffersTable.update(ourFilteredOffers, tradeView.theirAvailableOffers(), ourUntradables, ourCiv, theirCiv)
        ourOffersTable.update(tradeView.ourStagedOffers(), tradeView.theirAvailableOffers(), ourCiv = ourCiv, theirCiv = theirCiv)
        theirOffersTable.update(tradeView.theirStagedOffers(), tradeView.ourAvailableOffers(), ourCiv = ourCiv, theirCiv = theirCiv)
        theirAvailableOffersTable.update(theirFilteredOffers, tradeView.ourAvailableOffers(), theirUntradables, ourCiv, theirCiv)
    }

    private fun openGoldSelectionPopup(offer: TradeOffer, ourOffers: TradeOffersList, maxGold: Int) {
        val existingGoldOffer = ourOffers.firstOrNull { it.type == offer.type }
        if (existingGoldOffer != null)
            offer.amount = existingGoldOffer.amount
        AskNumberPopup(
            stage,
            label = "Enter the amount of gold",
            icon = ImageGetter.getStatIcon("Gold").surroundWithCircle(80f),
            defaultValue = offer.amount,
            amountButtons =
            if (offer.type == TradeOfferType.Gold) listOf(50, 500)
            else listOf(5, 15),
            bounds = IntRange(0, maxGold),
            actionOnOk = { userInput ->
                offer.amount = userInput
                if (existingGoldOffer == null)
                    ourOffers.add(offer)
                else existingGoldOffer.amount = offer.amount
                if (offer.amount == 0) ourOffers.remove(offer)
                onChange()
            }
        ).open()
    }
}
