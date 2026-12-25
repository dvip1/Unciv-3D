# Release plan: a base others can build on

**Goal:** a small, beautiful, playable release of Unciv in 3D that strangers can download, and that artists, designers and programmers can add to.

**In one sentence:** the game you know from Unciv, with a 3D map and a desktop interface.

Written on 25 December 2026. Reviewed by Claude and by GPT 6.3 Astra. The claims about the code that the steps depend on were checked by reading it. Nothing here has been tried in a packaged app yet.

## Scope

| In | After the first public post |
|---|---|
| 3D map, interface, performance | Rules, AI, new mechanics, trade routes |
| Handmade 3D models by pull request | Mods that bring their own 3D models |
| One tested download for Windows | Download for Linux, 3D on macOS and Android |
| Single player and hotseat | Online multiplayer |

**Rule while this plan runs:** no new panel, option or feature unless it is listed here. Taking something away is always allowed.

## Decisions for the owner

| # | Question | Recommendation | Needed for |
|---|---|---|---|
| 1 | Is there a Windows computer to test on? | If not, make the Linux download first. | Step 5 |
| 2 | May models be made by hand? `CLAUDE.md` says to change the scripts, never the files. | Yes. Otherwise no 3D artist can contribute. | Step 4 |
| 3 | May GitHub Actions run? `CLAUDE.md` says they stay off. | Yes, one workflow that builds and tests pull requests. | Step 5 |
| 4 | Is work made with AI welcome from others? | Yes, if they say so, have tested it and can explain it. | Step 5 |
| 5 | What does the app call itself? | "Unciv 3D", if Unciv's developers don't mind. | Step 2 |

---

## Step 1: Clean and correct

1. Keep the parked AI and rules work on a branch of its own, then move back. Nothing public is rewritten, as nine commits are not pushed yet.

       git branch experimental
       git reset --keep 528bd2846

   `experimental` exists only on this computer then, so back it up. Commit this plan afterwards.
2. Port by hand from the parked commits, with tests that don't need the "Expanded" rules:
   - Headless tests don't save settings (`GameSettings.save`) and don't start music (`GameInfo`)
   - Rivers **and** fresh water in `Tile.isShownAdjacentTo`
   - Previews of improvements must not change the real city. The preview works on a copy of the tile that still belongs to the real city, so previewing an improvement that a queued building is waiting for can remove that building from the queue. Unciv has this too, so offer them the fix.

   Leave out the changes to undo. They are only needed for boosts.
3. Go through the differences from Unciv:

   | Difference | What to do |
   |---|---|
   | Computer players judge tiles by what they can see (`TileView.getTileStats`) | **Revert** for automation, keep for display |
   | Computer players remember improvements out of sight, which makes saves larger | **Revert** |
   | Which interceptor wins a tie in an air sweep no longer changes on reload | **Revert** |
   | `enhancedAi` in `GameParameters`, used by nothing | **Remove**, also from `Stage1CorrectnessTests` |
   | AI trade offers really drop what they meant to drop | Keep, and offer it to Unciv |
   | A building can be queued behind one it needs | Keep. Guard against mods where two buildings need each other, which would never end. |
   | Combat messages hide units you can't see | Keep. One message still names an unseen interceptor that was destroyed. |
   | Pillaging, defense, yields and roads out of sight are hidden | Keep |
   | Copies of a game no longer share settings and roads | Keep, and test saving, loading and undo |
   | Orders for groups, trade suggestions, turn recap | Keep or cut in step 3 |

   What is kept goes into the release notes.
4. Set a git name and e-mail that belong to your GitHub account. Commits use `dvip@localhost.com` now.
5. Tidy up: rename our tests after what they check (not `tests/.../audit/Fallout*`, those are Unciv's), move the README pictures to `docs/images`, remove `OVERNIGHT.md`, keep `DEPTH_AND_SIMPLICITY_PLAN.md` only on `experimental`, and fix the links to it.

**Done when:** all tests pass, and the scripted games in 3D, 2D and hotseat have 0 failures.

## Step 2: An app of its own

Before anybody else gets a build. Two things can go wrong for others here: their saves, and Unciv's developers getting our bug reports.

1. **Own folder for saves and settings**, for example `%APPDATA%/Unciv3D` and `~/.local/share/Unciv3D`. Now it is whatever folder the app is started in.
2. **Never look for saves elsewhere.** On desktop the game also reads `SaveFiles` in the home folder, and cleaning up old autosaves deletes there too. So somebody who keeps Unciv's saves there could lose some. Test it with files put there on purpose.
3. **Online multiplayer off:** `supportsOnlineMultiplayer = false` in `DesktopGame`, and hide its page in the options. Hiding buttons alone is not enough, as the game contacts Unciv's community server at the start.
4. **Discord status off.** It uses Unciv's application ID.
5. **Own name:** window title, icon, splash banner, file and executable names, version (`0.1.0, based on Unciv 5.0.9`), user agent, Linux start script (it uses Unciv's folder). Keep the number that says which saves are compatible.
6. **Own links:** crash screen, About page, menus, issue templates, and `LoadGameScreen`, which asks players to e-mail broken saves to Unciv's developer. Unciv stays credited.
7. **3D on for new players only**, set in `DesktopLauncher` when there are no settings yet.

**Done when:** a search for "Unciv" in everything a player sees finds only what is meant as credit, and saves placed elsewhere are untouched after 20 turns.

## Step 3: One great turn

Only first start, map, units, city, technology tree and end of turn.

1. **Take away.** Go through turn recap, drawers, deal assistant, breakdowns and checklist. Keep, hide one click deeper, or remove.
2. **Play one full game** into the late eras. Write down every annoyance with turn and screenshot. Fix nothing while playing. Then fix the five worst.
3. **Performance.** First numbers from `gameHarness --late` (40 cities, 222 units), 2560x1440, High, Radeon 860M, on battery:

   | Zoom | Median | Draw calls | Triangles |
   |---|---|---|---|
   | near | 15.2 ms | 388 | 1.60M |
   | middle | 16.6 ms | 612 | 1.78M |
   | far | 16.2 ms | 1,055 | 2.29M |

   Our own code needs about 1 ms of that. The rest is the graphics card **and** the driver, and the test can't tell them apart yet. With 40 frames it is too short for more than a median.
   - Improve the test: choose the quality, at least 500 frames for each zoom, a moving camera, and the time from "next turn" until you can play again
   - Find the cause: if a smaller window is much faster, it's the graphics card, if not, the number of draw calls
   - Improve the most expensive thing, compare pictures, measure again on mains power
   - Make Medium really lighter. Now it differs from High only in antialiasing (2x instead of 4x), with the same shadows and detail (`QualitySettings`).
   - Choose what new players start with from these numbers

**Done when:** you have finished a game, and 95% of frames are below 16.7 ms at 1440p on mains power with the setting new players get. **Then stop.**

**Early look:** now show a 30-second clip on Unciv's Discord. Say what it is, that bugs come to you, ask whether the name is fine, offer the general fixes, and ask one question: what looks confusing? This costs little and may change what comes next.

## Step 4: A way in for artists

Mods with their own models would need safe loading, checks, memory handling and a change to how mods are downloaded. That is too much before anybody has asked for it. A pull request with one model is enough to start.

1. Replace **one** weak model with a handmade one yourself, from Blender to the game. Write down every obstacle, and remove the worst.
2. Put that `.blend` file and a small export script into the repository. The script has to set which vertices belong to which limb and to the team colors. This hides in the transparency of the vertex colors, and nobody can paint it by hand.
3. `docs/3D_MODELS.md`, one page: size, direction, triangle limit, names, colors, no textures of your own, how to see it in the game.

**Done when:** somebody else can replace a model with that page alone.

## Step 5: Ready for visitors

1. **Download for Windows:** `./gradlew :desktop:dist :desktop:zipWindows64`, from a fresh checkout so that no saves or mods of yours get in (the exclusion in `desktop/build.gradle.kts` says `MultiplayerFiles`, but the folder is called `MultiplayerGames`). Add license, credits and a link to the source. Test on a computer without Java: start, 20 turns, save, load, a newer version over the old one.
2. **Automatic tests:** delete the workflows inherited from Unciv, which publish to stores and Docker and close old issues. Add one that builds and tests with read access only. Then turn Actions on.
3. **README:** clip, download, three sentences, how to help. Unciv's README moves behind a link. Keep the line that this has nothing to do with Unciv's team, Firaxis or 2K.
4. **`CONTRIBUTING.md`**, one page: what fits, how to build (`git clone --depth 1`, the whole history is 1.4 GB), how to test, where to change what, license and source of models and sounds, how AI was and may be used.
5. **Three issues**, small, real, and checked against the code on that day:
   - 3D artist: replace one named model
   - Sound: something of its own for adding a unit to the queue, which plays the promotion sound now
   - Anyone: one annoyance left from the full game

   And one pinned thread: "Play 100 turns and tell us the three worst annoyances."
6. **Three testers** play 30 minutes from the download without help. Fix what stops them.

**Done when:** those three got through, and somebody else built the game from the README.

## Step 6: Show it

1. Read each subreddit's rules on self-promotion and AI first. Start where Unciv players are, then r/4Xgaming. r/civ comes once the first complaints are fixed.
2. **The post:** 30 seconds of play, map and interface. Download and source. **One** request: "I'm looking for people who make better unit models than I can."
3. Say plainly: made with a lot of AI help, played and maintained by you, based on Unciv. No online multiplayer, and mods and macOS are hardly tested. Windows will warn about an unknown publisher.
4. **Keep the two weeks after free.** Answer within a day, merge the first good contribution quickly, publish one update that names those who helped.

**Worked if, after a month:** somebody else has had something merged, and people finish games. Stars don't count.

## After that

What people ask for decides. The likely candidates:

- **Mods with their own 3D models.** Needs limits on size, checked indices and attributes, paths that stay inside the mod, a fixed order when two mods replace the same unit, freeing memory, and falling back per unit. The mod download also has to know the folder `models3d`.
- Download for Linux, and online multiplayer if Unciv's developers agree
- Color themes, fewer `Hud3D.isActive` checks (117 in 29 files; don't add new ones)
- The AI and rules work on `experimental`

## Risks

| Risk | Answer |
|---|---|
| Promising more than works | Say what is untested. Don't call it extensible before somebody has extended it. |
| Polishing forever | Each step has an end. When it is reached, go on. |
| New features creep in | The scope table. Ideas go into an issue, not into the code. |
| Dismissed as made by AI | Be open about it, have played it, be able to explain the code, small commits from now on. |
| Merging Unciv's changes gets hard | Merge once a month, offer general fixes to them. |
