package com.unciv.logic.civilization

import com.unciv.Constants
import com.unciv.logic.GameInfo
import com.unciv.logic.civilization.managers.ReligionState
import com.unciv.logic.map.HexCoord
import yairm210.purity.annotations.Readonly
import java.util.WeakHashMap

/**
 * Unified classification of turn-flow items so NextTurnButton, NextTurnMenu (Turn Checklist),
 * and turn-start presentation all share one source of truth.
 */
enum class TurnDecisionKind {
    /** Non-player or transport states (Working, Waiting, AutoPlay, RetryUpload). */
    System,
    /** Must be resolved before ending the turn (incoming trade offers, free great person). */
    Mandatory,
    /** Pending empire decisions the player may act on now or defer (production, tech, policy, idle units, spies, religion). */
    Deferrable,
    /** Ready to advance the turn. */
    TurnEnd
}

/**
 * Canonical identifiers for actionable turn decisions shared between core logic and WorldScreen UI.
 */
enum class TurnDecisionId(val kind: TurnDecisionKind) {
    ReviewTrade(TurnDecisionKind.Mandatory),
    PickGreatPerson(TurnDecisionKind.Mandatory),
    PickConstruction(TurnDecisionKind.Deferrable),
    PickTech(TurnDecisionKind.Deferrable),
    PickPolicy(TurnDecisionKind.Deferrable),
    MoveSpies(TurnDecisionKind.Deferrable),
    FoundPantheon(TurnDecisionKind.Deferrable),
    ExpandPantheon(TurnDecisionKind.Deferrable),
    FoundReligion(TurnDecisionKind.Deferrable),
    EnhanceReligion(TurnDecisionKind.Deferrable),
    ReformReligion(TurnDecisionKind.Deferrable),
    WorldCongressVote(TurnDecisionKind.Deferrable),
    NextUnit(TurnDecisionKind.Deferrable),
    MoveAutomatedUnits(TurnDecisionKind.Deferrable)
}

/**
 * Single authoritative core turn-decision model used by NextTurnAction, NextTurnButton, and NextTurnMenu.
 */
data class TurnDecisionSummary(
    val decisions: List<TurnDecisionId>
) {
    val mandatory: List<TurnDecisionId> get() = decisions.filter { it.kind == TurnDecisionKind.Mandatory }
    val deferrable: List<TurnDecisionId> get() = decisions.filter { it.kind == TurnDecisionKind.Deferrable }
    val hasMandatoryBlocker: Boolean get() = decisions.any { it.kind == TurnDecisionKind.Mandatory }
    val firstMandatoryBlocker: TurnDecisionId? get() = decisions.firstOrNull { it.kind == TurnDecisionKind.Mandatory }

    companion object {
        @Readonly
        fun from(
            civ: Civilization,
            checkForDueUnits: Boolean = true,
            automatedUnitsMoveOnTurnStart: Boolean = false
        ): TurnDecisionSummary {
            val pending = ArrayList<TurnDecisionId>()

            if (civ.tradeRequests.isNotEmpty()) pending.add(TurnDecisionId.ReviewTrade)
            if (civ.greatPeople.freeGreatPeople > 0) pending.add(TurnDecisionId.PickGreatPerson)

            if (civ.cities.any { !it.isPuppet && it.cityConstructions.currentConstructionName().isEmpty() })
                pending.add(TurnDecisionId.PickConstruction)
            if (civ.shouldOpenTechPicker())
                pending.add(TurnDecisionId.PickTech)
            if (civ.policies.shouldShowPolicyPicker())
                pending.add(TurnDecisionId.PickPolicy)
            if (civ.gameInfo.isEspionageEnabled() && civ.espionageManager.shouldShowMoveSpies())
                pending.add(TurnDecisionId.MoveSpies)
            if (civ.religionManager.religionState != ReligionState.Pantheon && civ.religionManager.canFoundOrExpandPantheon())
                pending.add(TurnDecisionId.FoundPantheon)
            if (civ.religionManager.religionState == ReligionState.Pantheon && civ.religionManager.canFoundOrExpandPantheon())
                pending.add(TurnDecisionId.ExpandPantheon)
            if (civ.religionManager.religionState == ReligionState.FoundingReligion)
                pending.add(TurnDecisionId.FoundReligion)
            if (civ.religionManager.religionState == ReligionState.EnhancingReligion)
                pending.add(TurnDecisionId.EnhanceReligion)
            if (civ.religionManager.hasFreeBeliefs())
                pending.add(TurnDecisionId.ReformReligion)
            if (civ.mayVoteForDiplomaticVictory())
                pending.add(TurnDecisionId.WorldCongressVote)
            if (checkForDueUnits && civ.units.getCivUnits().any { it.due && it.isIdle() })
                pending.add(TurnDecisionId.NextUnit)
            if (!civ.isSpectator && !automatedUnitsMoveOnTurnStart && !civ.hasMovedAutomatedUnits) {
                val hasAutomated = civ.units.getCivUnits().any {
                    it.currentMovement > Constants.minimumMovementEpsilon
                        && (it.isAutomated() || it.isExploring() || it.isMoving())
                }
                if (hasAutomated) pending.add(TurnDecisionId.MoveAutomatedUnits)
            }

            return TurnDecisionSummary(pending)
        }
    }
}

/**
 * A single bounded, strictly viewer-safe entry in the turn-start recap.
 * [safeLocation] is guaranteed to be visible to the viewing civilization (or one of its own cities/units),
 * never leaking fogged or unexplored enemy coordinates.
 */
data class TurnRecapEntry(
    val text: String,
    val category: NotificationCategory,
    val icons: List<String>,
    val safeLocation: HexCoord?,
    val count: Int = 1
)

object TurnRecapBuilder {
    const val MAX_RECAP_ENTRIES = 16
    private const val MAX_DISTINCT_GROUPS = 64

    @Readonly
    private fun categoryPriority(category: NotificationCategory): Int = when (category) {
        NotificationCategory.War -> 0
        NotificationCategory.Diplomacy -> 1
        NotificationCategory.Trade -> 2
        NotificationCategory.Cities -> 3
        NotificationCategory.Production -> 4
        NotificationCategory.Espionage -> 5
        NotificationCategory.Religion -> 6
        NotificationCategory.Units -> 7
        NotificationCategory.General -> 8
    }

    /**
     * Converts purely informational turn-start alerts ([AlertType.isTurnRecapInformational]) into
     * viewer-safe recap entries, skipping any alert already represented in [civ.notifications] so
     * Tech completion, Wonder completion, and Golden Age never duplicate in the recap.
     */
    fun informationalAlertsToRecap(civ: Civilization): List<TurnRecapEntry> {
        val existingTexts = civ.notifications.map { it.text }.toHashSet()
        val entries = ArrayList<TurnRecapEntry>()
        for (alert in civ.popupAlerts) {
            if (!alert.type.isTurnRecapInformational) continue
            when (alert.type) {
                AlertType.TechResearched -> {
                    val text = "Research of [${alert.value}] has completed!"
                    if (text in existingTexts) continue
                    entries.add(
                        TurnRecapEntry(
                            text = text,
                            category = NotificationCategory.General,
                            icons = listOf("TechIcons/${alert.value}"),
                            safeLocation = null
                        )
                    )
                }
                AlertType.WonderBuilt -> {
                    val wonderPrefix = "[${alert.value}] has been built in ["
                    if (existingTexts.any { it.startsWith(wonderPrefix) }) continue
                    val city = civ.cities.firstOrNull { it.cityConstructions.isBuilt(alert.value) }
                    val text = if (city != null) "[${alert.value}] has been built in [${city.name}]"
                        else "[${alert.value}] has been built in a faraway land"
                    entries.add(
                        TurnRecapEntry(
                            text = text,
                            category = NotificationCategory.Production,
                            icons = listOf("BuildingIcons/${alert.value}"),
                            safeLocation = city?.location
                        )
                    )
                }
                AlertType.GoldenAge -> {
                    val text = "You have entered a Golden Age!"
                    if (text in existingTexts) continue
                    entries.add(
                        TurnRecapEntry(
                            text = text,
                            category = NotificationCategory.General,
                            icons = listOf(NotificationIcon.Happiness),
                            safeLocation = civ.getCapital()?.location
                        )
                    )
                }
                else -> Unit
            }
        }
        return entries
    }

    /**
     * Captures a bounded viewer-safe recap including purely informational alerts, and consumes those
     * informational alerts from [civ.popupAlerts] so they do not interrupt turn start with modal popups.
     * Actionable alerts and ruleset tutorial/story events are preserved untouched.
     */
    fun captureAndConsumeInformationalAlerts(
        civ: Civilization,
        maxEntries: Int = MAX_RECAP_ENTRIES
    ): List<TurnRecapEntry> {
        val alertEntries = informationalAlertsToRecap(civ)
        civ.popupAlerts.removeAll { it.type.isTurnRecapInformational }
        return buildViewerSafeRecap(civ, maxEntries, extraEntries = alertEntries)
    }

    /**
     * Builds a bounded, prioritized, deduplicated, strictly viewer-safe recap from [civ]'s current-turn notifications.
     */
    fun buildViewerSafeRecap(
        civ: Civilization,
        maxEntries: Int = MAX_RECAP_ENTRIES,
        extraEntries: List<TurnRecapEntry> = emptyList()
    ): List<TurnRecapEntry> {
        if ((civ.notifications.isEmpty() && extraEntries.isEmpty()) || maxEntries <= 0) return emptyList()

        data class GroupKey(val category: NotificationCategory, val text: String)
        val grouped = LinkedHashMap<GroupKey, TurnRecapEntry>()
        val groupCap = maxEntries.coerceAtLeast(1) * 4

        fun addBounded(entry: TurnRecapEntry) {
            val key = GroupKey(entry.category, entry.text)
            val existing = grouped[key]
            if (existing != null) {
                grouped[key] = existing.copy(
                    safeLocation = existing.safeLocation ?: entry.safeLocation,
                    count = existing.count + entry.count
                )
            } else if (grouped.size < groupCap.coerceAtMost(MAX_DISTINCT_GROUPS)) {
                grouped[key] = entry
            } else {
                // Replace lowest-priority entry only if the incoming entry is strictly higher priority
                val incomingPriority = categoryPriority(entry.category)
                val worstEntry = grouped.entries.maxByOrNull { categoryPriority(it.key.category) }
                if (worstEntry != null && incomingPriority < categoryPriority(worstEntry.key.category)) {
                    grouped.remove(worstEntry.key)
                    grouped[key] = entry
                }
            }
        }

        for (entry in extraEntries) addBounded(entry)
        for (notification in civ.notifications) {
            val safeLoc = notification.actions.firstNotNullOfOrNull { it.viewerSafeLocation(civ) }
            addBounded(
                TurnRecapEntry(
                    text = notification.text,
                    category = notification.category,
                    icons = notification.icons.toList(),
                    safeLocation = safeLoc,
                    count = 1
                )
            )
        }

        return grouped.values
            .sortedBy { categoryPriority(it.category) }
            .take(maxEntries)
    }
}

/**
 * In-memory session cache holding the turn-start recap snapshot and dismissal state scoped to
 * the live [GameInfo] object instance plus `(turn, civID)`.
 *
 * Keying on the live [GameInfo] instance guarantees that reloading an earlier save and replaying
 * to the same turn never replays an abandoned timeline's recap, and cache hits during screen
 * rebuilds/resizes never delete newly-added mid-turn popup alerts.
 */
object TurnRecapSessionCache {
    private data class TurnCivKey(val turn: Int, val civId: String)
    private data class Snapshot(val entries: List<TurnRecapEntry>, var dismissed: Boolean = false)

    private const val MAX_CACHED_KEYS_PER_GAME = 8
    private val cache = WeakHashMap<GameInfo, LinkedHashMap<TurnCivKey, Snapshot>>()

    fun getOrCapture(
        civ: Civilization,
        consumeInformationalAlerts: Boolean
    ): Pair<List<TurnRecapEntry>, Boolean> {
        val gameMap = cache.getOrPut(civ.gameInfo) { LinkedHashMap() }
        val key = TurnCivKey(civ.gameInfo.turns, civ.civID)
        gameMap[key]?.let { existing ->
            return existing.entries to existing.dismissed
        }
        val entries = if (consumeInformationalAlerts) {
            TurnRecapBuilder.captureAndConsumeInformationalAlerts(civ)
        } else {
            TurnRecapBuilder.buildViewerSafeRecap(civ)
        }
        while (gameMap.size >= MAX_CACHED_KEYS_PER_GAME) {
            gameMap.remove(gameMap.keys.first())
        }
        gameMap[key] = Snapshot(entries, dismissed = false)
        return entries to false
    }

    fun setDismissed(civ: Civilization, dismissed: Boolean) {
        val key = TurnCivKey(civ.gameInfo.turns, civ.civID)
        cache[civ.gameInfo]?.get(key)?.dismissed = dismissed
    }

    fun isDismissed(civ: Civilization): Boolean {
        val key = TurnCivKey(civ.gameInfo.turns, civ.civID)
        return cache[civ.gameInfo]?.get(key)?.dismissed ?: false
    }

    /**
     * Carries the turn-start recap snapshot and dismissal state across an in-turn Undo restore
     * (which loads a cloned [GameInfo] instance) without affecting real save reloads.
     */
    fun transfer(from: GameInfo, to: GameInfo) {
        val existing = cache[from] ?: return
        val copied = LinkedHashMap<TurnCivKey, Snapshot>(existing.size)
        for ((key, snap) in existing) {
            copied[key] = Snapshot(snap.entries, snap.dismissed)
        }
        cache[to] = copied
    }

    fun clear() {
        cache.clear()
    }
}
