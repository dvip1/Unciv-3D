# Release plan: a base others can build on

**Goal:** a small, beautiful, playable release of Unciv in 3D that strangers can download, and that artists, designers and programmers can add to.

**In one sentence:** the game you know from Unciv, with a 3D map and a desktop interface.

Written on 25 December 2026. Reviewed by Claude and by GPT 6.3 Astra. The claims about the code that the steps depend on were checked by reading it.

## Continue here

Last worked on: 26 December 2026.

- **Done:** steps 1 and 2, and the first half of [step 3](#step-3-one-great-turn).
- **Next, for the owner:** play one full game and write down what annoys.
- **Next, for whoever codes:** [measure properly](#1-measure-properly-first), which doesn't have to wait for that game. Then the five worst annoyances.
- **Still open:** a weak computer to test on, and the name NoCiv in the trademark registers.
- **On another computer:** clone `https://github.com/dvip1/NoCiv.git`, then `./gradlew :desktop:run`. It needs JDK 21 or newer (25 is in use here), and the Android SDK only for Android. Saves and settings don't come along: from the sources they are in `android/assets`. The branch `experimental` is only on the owner's laptop.
- **How we work:** large things in the main thread, small ones by helpers. Test windows run invisibly with `renderer-3d/dev/headless.sh` (Linux with GNOME's `mutter`), not on the owner's desktop. The checks are listed in [Design](DESIGN.md#checking-a-change). Speed counts a lot: 60 frames per second on weak computers, with code that stays simple.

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
| 1 | Is there a Windows computer to test on? | **Yes**, a remote one with a 12th generation i5. Good for testing the Windows version, but not the weak computer of step 4. | Step 4 |
| 2 | May models be made by hand? `CLAUDE.md` says to change the scripts, never the files. | Yes. Otherwise no 3D artist can contribute. | Step 5 |
| 3 | May GitHub Actions run? `CLAUDE.md` says they stay off. | Yes, one workflow that builds and tests pull requests. | Step 6 |
| 4 | Is work made with AI welcome from others? | Yes, if they say so, have tested it and can explain it. | Step 6 |
| 5 | What does the app call itself? | **NoCiv.** Look it up in the trademark registers before step 7. | Done |

A weak computer is needed as well, see step 4: about 2017 to 2019, with graphics inside the processor. Borrowed or used is fine.

---

## Step 1: Clean and correct (done)

- The AI and rules work is parked on the branch `experimental`. It exists **only on the owner's computer**, so back it up.
- Computer players follow Unciv's rules again: they judge tiles by their actual yield, nothing is remembered for them, and equal interceptors are chosen at random. The unused setting `enhancedAi` is gone.
- Fixed: previews of improvements that took a building out of the queue or moved citizens, rivers and fresh water in what is shown as adjacent, an air sweep naming an interceptor nobody saw, an endless search if two buildings of a mod need each other, headless tests saving settings.
- Tests are named after what they check, commits use the owner's GitHub address, and the documents agree with each other.

**Different from Unciv on purpose, for the release notes:** AI players drop from a trade offer what they meant to drop. A building can be queued behind one it needs. Messages, yields, defense and roads leave out what is out of sight. Copies of a game no longer share settings and roads. There are orders for groups, and suggestions for a fair deal with the AI.

**Worth offering to Unciv:** the previews, the trade offers, the interceptor.

## Step 2: An app of its own (done)

- The app is called **NoCiv**, version 0.1.0. Name, version and links are in one place, `AppInfo.kt`, plus `appName` in `BuildConfig.kt`. For another name, also run `extraImages/make_branding.py` for the banner and rename the files in `desktop/linuxFilesForJar`.
- An installed game keeps everything in a folder of its own (`%APPDATA%/NoCiv`, `~/.local/share/NoCiv`, `~/Library/Application Support/NoCiv`), and never looks for saves in the home folder. Run from the sources, it still uses `android/assets`.
- Online multiplayer and the Discord status are off, and nothing links to Unciv's Discord, issues or e-mail any more. Unciv is credited on the About page and in crash reports. Its version number stays, as it says which saves can be read.
- 3D is on for new players. Everybody else keeps the map they had.
- `./gradlew :renderer-3d:newPlayerCheck` plays the built jar as a new player: 20 turns, with saves of "another game" in the home folder.

**Left as it is:** Unciv's texts and translations still say "Unciv" in the files, and our name is put in when they are shown. Mods are still found by Unciv's topics on GitHub. The Android version was not touched. The packaged Windows version is not tested yet, see step 6.

## Step 3: One great turn

Only first start, map, units, city, technology tree and end of turn.

1. **Take away (done).**

   | What | Decision |
   |---|---|
   | Turn recap | Removed. It repeated the messages at the right, and kept Unciv's popups for a new technology, wonder or golden age from showing. These are back. |
   | List of decisions (right click on "Next turn") | Kept. It crashed whenever there was something to decide, which is fixed. |
   | Panels for improvements and promotions beside the map | Kept, as the map stays in view. Letter keys work in there now, like in the full screen. Technologies that are far away are only on the full screen. |
   | Suggest a fair deal | Kept, but only there when trading with the AI. |
   | Where numbers come from | Kept, only on hover. |
   | Orders for groups | Kept, only there with Shift and click. |

   `gameHarness --turn` plays such a turn and takes pictures of all of these.
2. **Play one full game** into the late eras. Write down every annoyance with turn and screenshot. Fix nothing while playing. Then fix the five worst.

   The computer played whole games already (`gameHarness --whole-game`), with every popup and screen shown, from the first settler to a victory and from the Modern era on. Nothing crashed. What showed up:
   - [x] The progress of what a city builds pushed its picture and the X out of the panel.
   - [ ] With ten cities or more, messages fill the whole right side, mostly "has started working on". Is it one of the five?

**Done when:** you have finished a game, and the five worst annoyances are gone.

**Early look:** now show a 30-second clip on Unciv's Discord. Say what it is, that bugs come to you, offer the fixes from step 1, and ask one question: what looks confusing? This costs little and may change what comes next.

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

1. **Download for Windows:** `./gradlew :desktop:dist :desktop:zipWindows64`, from a fresh checkout so that no saves or mods of yours get in. Add license, credits and a link to the source. Test on a computer without Java: start, 20 turns, save, load, a newer version over the old one.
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
