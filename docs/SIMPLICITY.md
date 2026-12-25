# Simplicity: depth without clutter

The goal is a game as deep as Civ VI and just as clear to play. Rich strategy should come from interesting decisions and systems that interact, not from wrestling with the interface, hunting through menus, or repeating chores every turn.

## Principles

- **Surface the choice, tuck away the math:** Show what the player needs to decide right now. Put breakdowns, formulas and secondary details in a hover tooltip or one click deeper.
- **Subtract before adding:** When reworking a screen or feature, look for redundant buttons, duplicate labels, extra confirmation popups or seldom-used options to merge or remove first.
- **Fewer clicks for common work:** Keep actions close to the map. Prefer direct interaction (drag to reorder, click tiles on the 3D map, group unit orders, one-click jump to what blocks end of turn) over jumping between full-screen menus.
- **Show on the map before writing a table:** Use the 3D world — city growth, yields, routes, borders, unit animations and highlights — so the state of the game reads at a glance.
- **Explain every "why":** A player should never have to guess why something happened or why something is blocked. Disabled buttons say why, tooltips show where a yield or bonus comes from, and diplomacy explains why leaders like or hate you.
- **Sensible defaults:** Good defaults beat a wall of settings. Only add an option when players genuinely need both behaviors.
- **Cut late-game tedium:** Repetitive per-unit or per-city chores belong behind group orders, smart automation, or clearer turn-end summaries — not more manual clicks.

## Adding depth without adding friction

Before adding a new mechanic (see [plan, sections 5 and 7](IMPROVEMENT_PLAN.md#5-ai-and-depth-of-play-biggest-effort-needs-its-own-plan)), check it against four questions:

1. **Does it create a real choice?** If one option is almost always right, it is busywork, not depth.
2. **Can a player grasp it in one turn?** Core rules should be obvious from the map and a short tooltip, without reading a wiki.
3. **Does it stay fast in the late game?** No mechanic should multiply clicks per turn as an empire grows.
4. **Can the AI play it well?** Systems the AI ignores make the game feel shallower, not deeper.

## What not to simplify away

- Never strip out strategic depth, rules, or moddability to make a screen look cleaner — hide complexity until needed rather than deleting it.
- Keep 2D mode, existing saves, and mods working unchanged.

For the concrete harshness audit and six-stage execution plan, see [DEPTH_AND_SIMPLICITY_PLAN.md](DEPTH_AND_SIMPLICITY_PLAN.md).
