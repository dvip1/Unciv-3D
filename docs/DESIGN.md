# Design of the interface

How screens look and behave while the world map is shown in 3D. The model is Civ VI: calm, dark panels, clear order, the map stays in view.

## Principles

- **Same place everywhere:** title at the top left, close at the top right, reset or delete at the bottom left, the main button at the bottom right.
- **One main button** per screen, in the prominent style. Dangerous ones are red and stand apart.
- **Gold** marks headings and what is selected or important. Ordinary panels have steel edges.
- **Rows:** name at the left, control in a column of fixed width at the right. Never center lists or check boxes.
- **Sections** start with a small gold heading in capitals and a line.
- **Say why:** a disabled button or option gives its reason.
- **Mouse first:** compact buttons, explanations on hover, keys for everything common. Escape always goes back.

## Where it is in the code

In `core/src/com/unciv/ui`:

| What | Where |
|---|---|
| Colors, whether the look is active | `screens/worldscreen/hud3d/Hud3D.kt` |
| Shapes of panels and buttons | `hud3d/PanelShape.kt` |
| Title, buttons, headings and rows of menus | `hud3d/MenuFrame.kt` |
| Arrangement of the game screen | `hud3d/HudLayout3D.kt` |
| Row with name, control, explanation, default | `popups/options/OptionRow.kt` |
| Reasons of disabled buttons | `disable(reason)`, `enableUnless(reason)` |

## When it applies

- `Hud3D.isActive`: only with the 3D map and the default skin.
- `MenuFrame.isFor(screen)`: also needs a wide window. Small and upright ones keep the arrangement of Unciv. `isForNewGame` needs even more width.
- The options are the exception: their new arrangement is used everywhere, with tabs at the top if there is little room.

## Traps

- `getCloseButton` also binds Escape. For an × inside of a list use `IconCircleButton`.
- `Button.getMinWidth` is its preferred width. Give the cell `minWidth(0f)` if texts may be long.
- `Hud3D.markSelected` is not for a `TextButton`, use `MenuFrame.getSelectedStyle`.

## Checking a change

Scripted games take pictures and click through the screens, with settings and saves of their own. Never pass a real folder as `--data-dir`.

    renderer-3d/dev/headless.sh ./gradlew :renderer-3d:gameHarness -Pharness.args="--data-dir=/tmp/unciv-data --out=/tmp/shots --menus"

| Option | Checks |
|---|---|
| `--menus`, `--menus=screens` | All menus, or all but the options |
| `--hud` | Game screen in several window sizes |
| `--city` | City screen |
| `--screens` | Pictures of the other screens |
| `--reasons` | Reasons of disabled buttons |
| `--turn` | What comes up during an ordinary turn: messages, decisions, panels beside the map, a deal |
| `--whole-game` | A game to the last era, played by the computer (some minutes) |
| `--2d`, `--hotseat` | The flat map, two players |
| `--ui=Small`, `--window=700x1000` | Together with the others: size of the interface and the window |

Look at the pictures, not only at the result. Then run the unit tests. `TranslationTests` fails if a text is in `template.properties` twice.
