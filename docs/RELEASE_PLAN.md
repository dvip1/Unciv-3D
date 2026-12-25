# Release plan: a base others can build on

**Goal:** a small, beautiful, playable release of Unciv in 3D that strangers can download, and that artists, designers and programmers can add to.

**In one sentence:** the game you know from Unciv, with a 3D map and a desktop interface.

Written on 25 December 2026. Reviewed by Claude and by GPT 6.3 Astra. The claims about the code that the steps depend on were checked by reading it. Nothing here has been tried in a packaged app yet.

## Scope

| In | After the first public post |
|---|---|
| 3D map, interface, speed on weak computers | Rules, AI, new mechanics, trade routes |
| Handmade 3D models by pull request | Mods that bring their own 3D models |
| One tested download for Windows | Download for Linux, 3D on macOS and Android |
| Single player and hotseat | Online multiplayer |

**Rule while this plan runs:** no new panel, option or feature unless it is listed here. Taking something away is always allowed.

## Decisions for the owner

| # | Question | Recommendation | Needed for |
|---|---|---|---|
| 1 | Is there a Windows computer to test on? | **Yes**, a remote one. Which graphics card does it have? | Step 4 |
| 2 | May models be made by hand? `CLAUDE.md` says to change the scripts, never the files. | Yes. Otherwise no 3D artist can contribute. | Step 5 |
| 3 | May GitHub Actions run? `CLAUDE.md` says they stay off. | Yes, one workflow that builds and tests pull requests. | Step 6 |
| 4 | Is work made with AI welcome from others? | Yes, if they say so, have tested it and can explain it. | Step 6 |
| 5 | What does the app call itself? | "Unciv 3D", if Unciv's developers don't mind. | Step 2 |

A weak computer is needed as well, see step 4: about 2017 to 2019, with graphics inside the processor. Borrowed or used is fine.

---

## Step 1: Clean and correct (done)

- The AI and rules work is parked on the branch `experimental`. It exists **only on the owner's computer**, so back it up.
- Computer players follow Unciv's rules again: they judge tiles by their actual yield, nothing is remembered for them, and equal interceptors are chosen at random. The unused setting `enhancedAi` is gone.
- Fixed: previews of improvements that took a building out of the queue or moved citizens, rivers and fresh water in what is shown as adjacent, an air sweep naming an interceptor nobody saw, an endless search if two buildings of a mod need each other, headless tests saving settings.
- Tests are named after what they check, commits use the owner's GitHub address, and the documents agree with each other.

**Different from Unciv on purpose, for the release notes:** AI players drop from a trade offer what they meant to drop. A building can be queued behind one it needs. Messages, yields, defense and roads leave out what is out of sight. Copies of a game no longer share settings and roads. Orders for groups, trade suggestions and turn recap stay or go in step 3.

**Worth offering to Unciv:** the previews, the trade offers, the interceptor.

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

**Done when:** you have finished a game, and the five worst annoyances are gone.

**Early look:** now show a 30-second clip on Unciv's Discord. Say what it is, that bugs come to you, ask whether the name is fine, offer the fixes from step 1, and ask one question: what looks confusing? This costs little and may change what comes next.

## Step 4: Fast on weak computers

The big investment. Everybody whose computer can't run it is a player and a possible contributor lost. Unciv is praised for running on anything, so this has to be good.

**Targets**, in the crowded late game of `gameHarness --late` (40 cities, 222 units), 95% of frames below 16.7 ms:

| Computer | Setting | Size |
|---|---|---|
| **Weak:** laptop of about 2017 to 2019, like Intel UHD 620 with 8 GB | Low | 1080p |
| **Usual:** Radeon 860M laptop, on mains power | High | 1440p |
| **Strong:** RTX 5060 Ti | Ultra | 1440p |

The oldest that can work at all has OpenGL 3.3 (Intel: about 2012). Below that, and whenever 3D fails, the game goes on in 2D as now.

**Where we are:** Radeon 860M, High, 1440p, on battery, one run:

| Zoom | Median | Draw calls | Triangles |
|---|---|---|---|
| near | 15.2 ms | 388 | 1.60M |
| middle | 16.6 ms | 612 | 1.78M |
| far | 16.2 ms | 1,055 | 2.29M |

Our own code needs about 1 ms of that. The rest is the graphics card and its driver, which the test can't tell apart yet. By its specifications a UHD 620 has roughly a seventh of the computing power, so **Low at 1080p has to come down to about 2 ms here**. That is a rough guide until there is a real weak computer.

### 1. Measure properly first

- [ ] Benchmark with a chosen quality and size, at least 500 frames for each zoom, a moving camera, and median, 95% and worst frame
- [ ] Time on the graphics card for each part (shadows, props, ground, water, smoke, final picture), separate from the driver
- [ ] Time from "next turn" until you can play again, time to load, and memory. Old computers have slow processors, too.
- [ ] Results go into `docs/PERFORMANCE.md`, with computer, date and commit
- [ ] Write down the numbers of all computers we have before changing anything

### 2. Make Low really low

Now Low has smaller shadow maps, no antialiasing and simpler models closer up, but it draws the same passes with the same shaders in full size. Medium differs from High only in antialiasing. Candidates, to be ordered by what the measurements say:

| Idea | Helps |
|---|---|
| Draw the 3D picture smaller than the window and enlarge it. Interface and texts stay sharp. | Graphics card, probably the most |
| Low without the second shadow map, or with simple round shadows only | Both |
| Cheaper ground and water on Low: fewer texture reads, no refraction, no cloud shadows. The ground reads 7 textures, water 13 in its code. | Graphics card |
| Without antialiasing, don't copy the finished picture once more | Graphics card |
| Fewer draw calls when zoomed out: join props of neighboring chunks | Driver, old processors |
| Simpler models far away, also for units, which have only one level now | Triangles |
| Draw near chunks first, so hidden pixels are skipped | Graphics card |
| Smaller texture formats | Memory, shared with the processor on weak laptops |

### 3. Choose the setting by itself

- [ ] At the first start, measure for a moment and choose the quality. The player can change it, and it never changes on its own later.

### Keep it maintainable

- **One change at a time**, with numbers and pictures before and after. A change that gains less than 5% of the frame at the setting it is for goes out again, unless it makes the code simpler.
- **Quality is one table.** What a setting does is in `QualitySettings` and nowhere else. No special cases for a single graphics card, except for a proven driver bug with a link to it.
- **Shaders stay one source** with a few named switches, not a copy for each setting.
- **Low still looks good.** It is what many see first. If a saving makes the map harder to read, it's not worth it.
- **Fog of war and 2D** stay as they are.
- **Budgets for models** follow from this: triangles for a unit, a building, a prop. Step 5 gives them to artists.
- Run the benchmark before every release. More than 10% slower needs a reason.

**Done when:** all three targets are met on real computers, one of them with Windows. If two changes in a row gain less than 5% and a target is still missed, stop and decide: lower what Low shows, or accept the number. Don't go on polishing blindly.

## Step 5: A way in for artists

Mods with their own models would need safe loading, checks, memory handling and a change to how mods are downloaded. That is too much before anybody has asked for it. A pull request with one model is enough to start.

1. Replace **one** weak model with a handmade one yourself, from Blender to the game. Write down every obstacle, and remove the worst.
2. Put that `.blend` file and a small export script into the repository. The script has to set which vertices belong to which limb and to the team colors. This hides in the transparency of the vertex colors, and nobody can paint it by hand.
3. `docs/3D_MODELS.md`, one page: size, direction, triangle limit (from step 4), names, colors, no textures of your own, how to see it in the game.

**Done when:** somebody else can replace a model with that page alone.

## Step 6: Ready for visitors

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

## Step 7: Show it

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
| Polishing forever | Each step has an end. When it is reached, go on. Step 4 is the largest, so it has targets in numbers and a rule for when to stop. |
| New features creep in | The scope table. Ideas go into an issue, not into the code. |
| Dismissed as made by AI | Be open about it, have played it, be able to explain the code, small commits from now on. |
| Merging Unciv's changes gets hard | Merge once a month, offer general fixes to them. |
