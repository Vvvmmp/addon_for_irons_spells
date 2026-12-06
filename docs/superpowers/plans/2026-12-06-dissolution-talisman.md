# Dissolution Talisman Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Shrink the mod to one Curios talisman (`echo_of_the_deep`) that applies Dissolution while worn. Make every
exit from Dissolution leave nothing stuck, and fix the cube look.

**Architecture:**

- Today's `Dissolution` code is kept. Its trigger changes from "full Deepbound set" to "talisman worn". Everything else
  is deleted.
- The robustness work adds a login sanitiser, state resync, and an exit game test for each way out.
- The look work is done with the user in the loop, because it can only be judged in game.

**Tech Stack:** Minecraft 1.21.1, NeoForge, Iron's Spells 3.16.4, Curios, NeoForge game tests.

**Spec:** `docs/superpowers/specs/2026-12-06-dissolution-talisman-design.md`. The icon is
`docs/superpowers/specs/2026-12-06-dissolution-talisman-icon.png`.

## Global Constraints

- Mod id `irons_addon`, package `dev.ironsaddon`, repo root `/Users/vladislav/My_projects/addon_for_irons_spells`.
- Build: `export JAVA_HOME=/opt/homebrew/opt/openjdk@21; ./gradlew build`.
- Game tests: `bash .superpowers/sdd/2026-12-06-dissolution-talisman/gt.sh`.
  - It runs `runGameTestServer` into `gt.log` beside the script and prints the failures.
  - Pass line: `All N required tests passed`.
- Every new game test uses `@GameTest(template = TestSupport.FLOOR, batch = "dissolution_<name>")` unless the task says
  otherwise.
- The item id stays `irons_addon:echo_of_the_deep`. Rarity is `Rarity.EPIC`, stack size 1, fire resistant, Curios
  necklace slot.
- Lang changes go in both `en_us.json` and `ru_ru.json`.
- Delete tracked files with `git rm`. Never use `rm -rf`.
- Do not run `tools/gen_item_icons.py`.
- Commits:
  - one short imperative subject, at most ~60 characters;
  - no `Co-Authored-By` and no AI attribution.
- Dissolution constants stay as they are:
  - `REVEAL_TICKS = 80`, `MANA_CAP = 400`, regen −50%;
  - `FLY_SPEED = 0.03f`;
  - the `pierces_dissolution` damage tag;
  - Warden and `c:bosses` exempt.

## Review Focus

1. **A viewer who starts tracking a dissolved player late** sees the cube cloud, not the normal body. Covered in
   Task 3 (`dissolution_stateMatchesServer` plus the start-tracking handler kept).
2. **Death while dissolved in the air.** After respawn the player has no Dissolution flight or modifiers unless the
   talisman is still worn. Covered in Task 3 (`dissolution_respawnClean`).
3. **A talisman lying in the main inventory, not equipped,** does nothing. Covered in Task 1
   (`dissolution_talismanInInventoryDoesNothing`).
4. **A saved player whose flying state was written while dissolved,** loading without the talisman, logs in walking at
   normal fly speed. Covered in Task 3 (`dissolution_loginSanitises`).
5. **Switching survival ↔ creative while dissolved or revealed** never leaves flight on or off wrongly. Covered in
   Task 3 (`dissolution_gameModeSwitch`).

---

### Task 1: The talisman triggers Dissolution

**Files:**

- Modify:
  - `src/main/java/dev/ironsaddon/deep/Dissolution.java`
  - `src/main/java/dev/ironsaddon/item/EchoOfTheDeepAmulet.java`
  - `src/main/java/dev/ironsaddon/IronsAddon.java`
  - `src/main/resources/irons_addon.mixins.json`
  - `src/main/resources/data/irons_addon/recipe/echo_of_the_deep.json`
  - `src/main/resources/assets/irons_addon/lang/en_us.json`, `ru_ru.json`
  - `src/main/resources/assets/irons_addon/textures/item/echo_of_the_deep.png`, replaced by the spec's icon file
- Delete:
  - `src/main/java/dev/ironsaddon/deep/AmuletEffects.java`
  - `src/main/java/dev/ironsaddon/mixin/AbstractSpellMixin.java`
- Test:
  - `gametest/TestSupport.java`
  - `gametest/DissolutionGameTests.java`
  - `gametest/DissolutionFlightGameTests.java`
  - `gametest/DeepItemsGameTests.java`

**Interfaces:**

- Produces:
  - `public static boolean Dissolution.wearsTalisman(Player player)`: true when an equipped (not cosmetic) Curios stack
    is `AddonItems.ECHO_AMULET`. Use `CuriosApi.getCuriosInventory(player).flatMap(i -> i.findFirstCurio(...))`.
  - `public static void TestSupport.equipTalisman(ServerPlayer player)`: puts the talisman in `necklace` and ticks
    once.
  - Later tasks use both.

- [ ] **Step 1: Write the failing tests** in `DissolutionGameTests`:
  - `talismanAloneDissolves`: a fake player gets only `equipTalisman`, with no armour and no codex. Assert
    `Dissolution.isDissolved(p)`.
  - `talismanInInventoryDoesNothing`: the talisman goes in main inventory slot 0, then one tick. Assert
    `!Dissolution.isDissolved(p)` and no `Dissolution.FLIGHT_ID` modifier on `NeoForgeMod.CREATIVE_FLIGHT`.
  - `endsWhenTalismanRemoved` replaces `dissolutionEndsWhenPieceRemoved`. Dissolved, then the necklace slot is
    cleared, then one tick. Assert:
    - not dissolved;
    - no `MANA_CAP_ID`, `REGEN_ID` or `FLIGHT_ID` modifiers.
  - `anyCastReveals` replaces `hollowVesselCastDoesNotReveal`. Posting a `SpellOnCastEvent` for
    `SpellRegistry.FIREBALL_SPELL` reveals the player.
- [ ] **Step 2: Write the failing recipe test.** In `DeepItemsGameTests`, `talismanRecipe` gets recipe
  `irons_addon:echo_of_the_deep` and asserts:
  - the result is `AddonItems.ECHO_AMULET`;
  - the 9 ingredients match, in any order: `irons_spellbooks:concentration_amulet` ×1,
    `irons_spellbooks:eldritch_manuscript` ×2, `minecraft:nether_star` ×1, `irons_spellbooks:mithril_ingot` ×2,
    `irons_spellbooks:dragonskin` ×2, `minecraft:echo_shard` ×1.
- [ ] **Step 3: Switch the existing Dissolution tests to the talisman.**
  - The `dissolved(helper)` helpers in `DissolutionGameTests` and `DissolutionFlightGameTests` call `equipTalisman`
    instead of `equipFullSet`.
  - Delete `amuletPreventsInterruption`, `amuletSilencesSteps` and `amuletTurnsDarknessIntoEchoVision`.
  - Run gt.sh. Expected: the new tests fail, because Dissolution still needs the full set.
- [ ] **Step 4: Implement.**
  - `Dissolution.isDissolved` becomes `wearsTalisman(player) && gameTime >= REVEALED_UNTIL`.
  - `refuses(...)` uses `wearsTalisman` instead of `DeepboundSet.hasFullSet`.
  - Remove the Hollow Vessel special cases:
    - the `HollowVesselEntity` check in `attributedPlayer`;
    - the `AddonSpells.HOLLOW_VESSEL` check in `onSpellCast`, so any cast reveals;
    - their imports.
  - Delete `AmuletEffects`, together with its two listener lines in `IronsAddon`.
  - Delete `AbstractSpellMixin` and remove it from `irons_addon.mixins.json`.
  - Rewrite the class Javadoc of `EchoOfTheDeepAmulet`. The item itself keeps `CurioBaseItem`, EPIC and fire resistant.
- [ ] **Step 5: Write the recipe** in `echo_of_the_deep.json`:

  ```json
  {"type": "minecraft:crafting_shaped", "category": "equipment",
   "pattern": ["MSM", "DAD", "IEI"],
   "key": {"M": {"item": "irons_spellbooks:eldritch_manuscript"}, "S": {"item": "minecraft:nether_star"},
           "D": {"item": "irons_spellbooks:dragonskin"}, "A": {"item": "irons_spellbooks:concentration_amulet"},
           "I": {"item": "irons_spellbooks:mithril_ingot"}, "E": {"item": "minecraft:echo_shard"}},
   "result": {"id": "irons_addon:echo_of_the_deep", "count": 1}}
  ```

- [ ] **Step 6: Tooltip and icon.**
  - Set `item.irons_addon.echo_of_the_deep.desc` in en_us to: "While worn you are dissolved: untouchable, unseen by
    mobs, able to fly. Your own attack or spell reveals you for a moment."
  - Set it in ru_ru to: "Пока надет, вы растворены: неуязвимы, незаметны для мобов и можете летать. Ваша атака или
    заклинание ненадолго проявляет вас."
  - Copy the spec's icon PNG over `textures/item/echo_of_the_deep.png`.
- [ ] **Step 7: Build and run gt.sh.** Expected: `BUILD SUCCESSFUL`, and all required tests pass.
- [ ] **Step 8: Commit** with the subject `Talisman alone triggers Dissolution`.

### Task 2: Remove everything else

**Files:**

- Delete. Each item has its tests, assets and data.
  - **Packages:**
    - `cocoon/`
    - `discord/`
    - `siphon/`
    - `ritual/`
    - `entity/`
    - `spells/`
  - **Items:**
    - `item/DeepCodexItem.java`
    - `item/DeepboundArmorItem.java`
    - `item/SculkSyphonItem.java`
  - **Deep package:**
    - `deep/DeepboundSet.java`
    - `deep/EchoCatcher.java`
    - `deep/Allies.java`, unless Dissolution uses it (check first)
    - `deep/CocoonMath.java`
  - **Client:**
    - `client/CocoonRenderer.java`
    - `client/DeepboundArmorRenderer.java`
    - `client/HollowVesselRenderer.java`
  - **Registries:**
    - `registry/AddonSpells.java`
    - `registry/AddonEntities.java`
    - `registry/AddonEffects.java`
    - `registry/AddonRecipes.java`
  - **Mixins:**
    - `mixin/CreeperAccessor.java`
    - `mixin/MeleeAttackGoalAccessor.java`
    - `mixin/LivingEntityAccessor.java`
    - Delete each one only if nothing kept uses it.
  - **Game tests:**
    - `CocoonGameTests`
    - `CocoonMathGameTests`
    - `DiscordGameTests`
    - `HollowVesselGameTests`
    - `SiphonGameTests`
    - `RitualGameTests`
    - `EldritchTreeGameTests`
    - every test in `DeepItemsGameTests` except `talismanRecipe`
    - `DissolutionGameTests.darkBonus`
  - **Resources:**
    - all recipes except `echo_of_the_deep.json`;
    - `upgrade_orb_type/`;
    - `tags/entity_type/cocoon_carry.json`;
    - `data/curios/tags/item/spellbook.json`;
    - the geo, animation, armour, entity, spell-icon and mob-effect textures;
    - every item model and texture except `echo_of_the_deep`.
- Modify:
  - `IronsAddon.java`: only Dissolution, LegacyCleanup, attachments, items and network stay registered. Route
    `LivingChangeTargetEvent` straight to `Dissolution.refusesTarget`.
  - `registry/AddonItems.java`: only `ECHO_AMULET` stays, plus the tab.
  - `registry/AddonAttachments.java`: only `REVEALED_UNTIL` and `WAS_DISSOLVED` stay.
  - `network/PlayerStatePayload.java`: the `carrying` field goes.
  - `network/AddonNetwork.java`: only `PlayerStatePayload` stays.
  - `client/ClientState.java`, `client/ClientRender.java`, `client/IronsAddonClient.java`: cocoon, siphon, vessel,
    effect and entity rendering go.
  - `client/dissolve/QuadCapture.java`, `DissolveRenderer.java`: only GeckoLib-armour-specific code goes.
  - `data/curios/tags/item/necklace.json`: only `irons_addon:echo_of_the_deep`.
  - The lang files keep only the talisman's two keys, plus the creative tab key if there is one.
  - `build.gradle`: remove the GeckoLib dependency only if nothing uses it any more.
- Test: `gametest/DeepItemsGameTests.java`, renamed `TalismanGameTests.java`.

**Interfaces:**

- Consumes `Dissolution.wearsTalisman` and `TestSupport.equipTalisman` from Task 1.
- Produces `Dissolution.state(player)` returning `new PlayerStatePayload(id, isDissolved(player))`.

- [ ] **Step 1: Write the failing test.** In `TalismanGameTests`, `onlyTalismanRegistered` asserts that:
  - `AddonItems.ITEMS.getEntries()` holds exactly one entry, with id `irons_addon:echo_of_the_deep`;
  - no `irons_addon` id is in Iron's `SpellRegistry.REGISTRY`.
- [ ] **Step 2: Run gt.sh.** Expected: FAIL on `onlyTalismanRegistered`.
- [ ] **Step 3: Delete and trim** as listed above. Remove `TestSupport.equipFullSet` and `equipFullArmor`.
- [ ] **Step 4: Check for leftovers.** Run:

  ```
  grep -rnE "Cocoon|Madness|Discord|Siphon|Vessel|Ritual|Deepbound|DeepCodex|deepbone|condensed_echo|Syphon|AddonSpells|AddonEntities|AddonEffects" src/main
  ```

  Expected: no hits, except `LegacyCleanup`'s burrow comments. Also check that no lang key names a removed item.
- [ ] **Step 5: Build, run gt.sh, then `./gradlew runServer` until "Done".** Expected:
  - all tests pass;
  - the server starts with no missing-registry or mixin errors in the log.
- [ ] **Step 6: Commit** with the subject `Remove everything but the talisman`.

### Task 3: Nothing sticks

**Files:**

- Modify:
  - `src/main/java/dev/ironsaddon/deep/Dissolution.java`
  - `src/main/java/dev/ironsaddon/IronsAddon.java`
- Test: `gametest/DissolutionFlightGameTests.java`, `gametest/DissolutionGameTests.java`

**Interfaces:**

- Consumes the Task 1 helpers.
- Produces these listeners, registered in `IronsAddon`:
  - `Dissolution.onLoggedIn(PlayerEvent.PlayerLoggedInEvent)`
  - `onRespawn(PlayerEvent.PlayerRespawnEvent)`
  - `onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent)`

- [ ] **Step 1: Write the failing tests.**
  - `unequipInAirLands`:
    - dissolved, flying, 4 blocks above the floor; the necklace slot is cleared; one tick;
    - assert the player stands on the floor (feet Y = floor top), `abilities.flying == false`, and
      `fallDistance == 0`.
  - `reequipDuringRevealKeepsTimer`:
    - dissolved, then `reveal`; record `REVEALED_UNTIL`; unequip, tick, re-equip, tick;
    - assert `REVEALED_UNTIL` is unchanged and the player is still not dissolved;
    - after the deadline (tick past it), assert the player is dissolved;
    - assert the landing ran once only: the player is on the floor after the first reveal, and nothing moves them later.
  - `loginSanitises`:
    - no talisman; `abilities.flying = true`; `setFlyingSpeed(Dissolution.FLY_SPEED)`;
    - call `Dissolution.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(p))`;
    - assert `flying == false` and fly speed `0.05f`.
    - Second half, in creative: `flying` stays true.
  - `respawnClean`:
    - a dissolved player `old`; a fresh fake player `fresh` gets `fresh.restoreFrom(old, false)`; one tick;
    - assert `fresh` has no `FLIGHT_ID`, `MANA_CAP_ID` or `REGEN_ID` modifier, and fly speed `0.05f`.
  - `gameModeSwitch`:
    - dissolved, survival: assert flying is allowed.
    - Then `reveal` while in the air, in creative. Then `setGameMode(SURVIVAL)` and one tick. Assert
      `mayFly() == false` and `flying == false`.
    - Then wait out the reveal. Assert `mayFly()` and fly speed `FLY_SPEED`.
  - `stateMatchesServer`: for a dissolved player and then a revealed one, `Dissolution.state(p).dissolved()` equals
    `Dissolution.isDissolved(p)`.
- [ ] **Step 2: Run gt.sh.** Expected:
  - `loginSanitises` fails, since `onLoggedIn` does not exist yet, so this is a compile error;
  - every other new test either passes (already correct) or fails.
  - Record which, in the report.
- [ ] **Step 3: Implement.**
  - `onLoggedIn`: when `!isDissolved(p)` and the fly speed is `FLY_SPEED`, set it to `0.05f`. If `!p.mayFly()`, set
    `flying = false`. Then `onUpdateAbilities()`. Then `broadcastState`.
  - `onRespawn` and `onChangedDimension`: `broadcastState` for the player.
  - In `onPlayerTick`, every 100 ticks (`tickCount % 100 == 0`), call `broadcastState` too, as a resync against a
    missed packet.
  - Fix whatever the failing tests from Step 2 expose, and name the cause in the report.
- [ ] **Step 4: Run gt.sh.** Expected: all pass.
- [ ] **Step 5: Commit** with the subject `Make every exit from Dissolution clean`.

### Task 4: Cube look, with the user in the loop

The controller does this task itself, not a subagent: only the user can see the result.

**Files:** `client/dissolve/DissolveRenderer.java`, a new client mixin `mixin/client/PlayerRendererMixin.java`, and
`irons_addon.mixins.json` (its `client` list).

- [ ] **Step 1: Crouch while flying.**
  - Inject at the TAIL of `PlayerRenderer#setModelProperties(AbstractClientPlayer)`.
  - The condition: `DissolveRenderer.isCapturing() && DissolvedState.isDissolved(player) && player.isShiftKeyDown() &&
    !player.onGround()`.
  - When it holds, set `getModel().crouching = true`.
  - Use the shift flag and `onGround`, not `abilities.flying`: abilities are not synced to other clients.
- [ ] **Step 2: Find the camera-turn twitch** with superpowers:systematic-debugging.
  - The user's report: cubes twitch while the camera turns.
  - The world-aligned cube cause is already excluded: cubes take their quad's frame.
  - List what in `renderBody` and `draw` changes from frame to frame with only the mouse moving, and test each against
    the code:
    - head and body rotation interpolation;
    - the dedup at the neck;
    - face culling against `CAMERA`;
    - the trail sample;
    - the cube order.
  - If a cause is not clear from the code, add a temporary debug toggle, for example freezing jitter, trail or dedup,
    and ask the user which toggle stops the twitch.
- [ ] **Step 3: Fix the cause.** Build. Ask the user to check both the twitch and the crouch in game.
- [ ] **Step 4:** After the user's OK, remove any debug toggle and commit with the subject
  `Fix cube twitch on camera turn; crouch in flight`.
