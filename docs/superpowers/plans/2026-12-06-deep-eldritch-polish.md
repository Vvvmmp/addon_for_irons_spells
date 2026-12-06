# Deep Eldritch Polish Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Rework what the player sees after the first playtest, and remove Deep Burrow:

- voxel disintegration for Dissolution;
- mobs ignore a dissolved player;
- the addon's spells join Iron's own Eldritch tree;
- a living Stasis Cocoon.

**Architecture:**

- The server side changes go into the existing classes:
  - the target listener `AddonEntities.onChangeTarget`;
  - `Dissolution`;
  - Cocoon.
- The client side gets a new `client/dissolve/` package.
  - It captures the player's rendered quads: skin, armour of any model, GeckoLib included.
  - It turns them into small coloured cubes.
- Pure maths sits in common code (`deep/DissolveMath`), so gametests can check it.
- Burrow and the Awakened Manuscript are deleted outright.

**Tech Stack:** MC 1.21.1, NeoForge, Iron's Spells 3.16.4, GeckoLib, Mixin, NeoForge gametests.

**Spec:** `docs/superpowers/specs/2026-12-06-deep-eldritch-polish-design.md`. Parts 1 and 2 are background:
`2026-12-05-deep-eldritch-items-design.md` and `2026-12-05-deep-eldritch-part2-design.md`.

## Global Constraints

- **Build:** `export JAVA_HOME=/opt/homebrew/opt/openjdk@21; ./gradlew build`. It must be green after every task.
- **Gametests:**
  - Run `bash /private/tmp/claude-501/s/425643987200/scratchpad/gt.sh`.
  - Then `grep -E "failed at|required tests" /private/tmp/claude-501/s/425643987200/scratchpad/gt.log`.
  - Expected: `All N required tests passed`.
- **Mod id:** modid `irons_addon`, package `dev.ironsaddon`.
- **Lang:** every lang key exists in both `en_us.json` and `ru_ru.json`. Check with `bash tools/check_lang.sh`.
- **Client code:**
  - It stays under `dev.ironsaddon.client`, or in a client-only mixin.
  - No common class may load a client class on a dedicated server.
- **Cube colours:** the cubes take the real skin and armour colours, with no teal tint. The only extra colour is
  occasional teal sculk sparks.
- **Boss exemption:** the Warden and `c:bosses` are exempt from the "mobs ignore a dissolved player" rule.
- **Do not regenerate icons** with `tools/gen_item_icons.py`. The item icons were drawn by the user.
- **Commits:** short imperative subject, no AI attribution.

## Review Focus

1. **A dedicated server must start.** Deleting Burrow and adding mixins must not leave a common class that references
   `dev.ironsaddon.client`. Check with `./gradlew runServer` until the line "Done".
2. **Inventory preview of a dissolved player.** It must show the cube figure. Nothing must be rendered at world
   coordinates, and nothing may crash when there is no level light or partial tick.
3. **Players saved mid-burrow under the old build** must load without leftover flight.
4. **The Hollow Vessel redirect still works when the player is revealed.** The new target rule must not cancel the
   Vessel's redirect.
5. **Frame cost.** Ten dissolved players in view must not create per-frame garbage proportional to texture size. The
   texture pixels are downloaded once per texture and cached.

---

### Task 1: Remove Deep Burrow

**Files:**

- **Delete:**
  - `burrow/Burrow.java`
  - `spells/DeepBurrowSpell.java`
  - `gametest/BurrowGameTests.java`
  - `mixin/BlockStateCollisionMixin.java`
  - `mixin/LocalPlayerBurrowFlightMixin.java`
  - `mixin/PlayerFlyingSpeedMixin.java`. Its only use is Burrow. Confirm with grep before deleting.
  - `data/irons_addon/tags/block/burrowable.json`
  - `textures/misc/burrow_vignette.png`
  - the `deep_burrow` spell icon
- **Modify:**
  - `IronsAddon.java`: remove the listeners at lines 75–82.
  - `registry/AddonAttachments.java`: remove `BURROW`.
  - `registry/AddonSpells.java`: remove `DEEP_BURROW`.
  - `registry/AddonEntities.java`: remove the `Burrow.refusesTarget` rule.
  - `cocoon/Cocoon.java`:
    - `safeSpot` loses its `burrowEntry` parameter and falls back to `playerPos`;
    - drop the `isEjectPenalty` check.
  - `spells/StasisCocoonSpell.java`: remove the burrow guard.
  - `deep/Dissolution.java`: remove the burrow checks.
  - `network/PlayerStatePayload.java`: drop the `burrowed` field.
  - `client/ClientState.java`: remove `isBurrowed`.
  - `client/ClientRender.java`: remove the burrow fog, vignette, overlay and `burrowTick`.
  - `discord/Madness.java`: fix the comment at line 434.
  - `irons_addon.mixins.json`
  - both lang files
  - `tools/check_lang.sh`, if it lists keys
- **Create:** `deep/LegacyCleanup.java`.

**Interfaces:**

- **Produces:**
  - `PlayerStatePayload(int entityId, boolean dissolved, boolean carrying)`;
  - `Cocoon.safeSpot(ServerLevel, Entity, Vec3 preferred, Vec3 playerPos)`;
  - `LegacyCleanup.onLoggedIn(PlayerEvent.PlayerLoggedInEvent)`.

- [ ] **Step 1: Write `LegacyCleanup.onLoggedIn`.**
  - Remove the `CREATIVE_FLIGHT` modifier `irons_addon:burrow_flight` if present.
  - If the player then has no other source of `mayFly()`, set `flying=false` and send `onUpdateAbilities()`.
  - Register it in `IronsAddon`.
  - Add the gametest `legacyBurrowFlightRemovedOnLogin` in `DissolutionFlightGameTests`:
    - add the modifier to a fake player;
    - fire `PlayerLoggedInEvent`;
    - assert the modifier is gone and `mayFly()` is false.
- [ ] **Step 2: Delete and modify the files listed above.**
  - Afterwards `grep -rni burrow src/main` must hit only `LegacyCleanup` and its test.
  - Cocoon's rock rule stays: the nearest air pocket within 5 blocks, else `playerPos`.
- [ ] **Step 3: Run the build and the gametests.**
  - Expected: green. The count drops by the number of Burrow tests, plus one new test.
- [ ] **Step 4: Check the dedicated server.**
  - Run `./gradlew runServer` until the line "Done", then stop it.
  - On first run, accept the EULA in `run/eula.txt` (set `eula=true` locally, never commit it).
- [ ] **Step 5: Commit:** `Remove Deep Burrow`.

### Task 2: Learn addon spells in Iron's Eldritch tree

**Files:**

- **Delete:**
  - `item/AwakenedManuscriptItem.java`
  - `client/ManuscriptScreen.java`
  - `network/LearnAddonSpellPayload.java`
  - `mixin/EldritchResearchScreenMixin.java`
  - `mixin/LearnSpellPacketMixin.java`
  - `mixin/LearnSpellPacketAccessor.java`
  - `gametest/ManuscriptGameTests.java`
  - `data/irons_addon/recipe/ritual_awakened_manuscript.json`
  - the `awakened_manuscript` item model, texture and lang keys
  - the `nothing_to_learn` message keys
- **Modify:**
  - `registry/AddonItems.java`: remove the item and its creative-tab entry.
  - `network/AddonNetwork.java`
  - `client/ClientHooks.java`: delete it if `openManuscript` was its only member.
  - `irons_addon.mixins.json`
  - any advancement or recipe that names the manuscript
- **Create:** `gametest/EldritchTreeGameTests.java`.

- [ ] **Step 1: Write the failing test.**
  - `EldritchTreeGameTests.learnsAddonSpellThroughIronsPacket`:
    - a fake player holds `irons_spellbooks:eldritch_manuscript` in the main hand;
    - `new LearnSpellPacket(InteractionHand.MAIN_HAND, "irons_addon:umbral_siphon").handle(...)` runs with
      `TestSupport.context(player)`;
    - assert `MagicData.getPlayerMagicData(player).getSyncedData().isSpellLearned(AddonSpells.UMBRAL_SIPHON.get())`.
  - Check the packet's real constructor and handle signature in the ISS jar.
- [ ] **Step 2: Run the test.** Expected: FAIL, because `LearnSpellPacketMixin` refuses addon spells.
- [ ] **Step 3: Delete and modify the files listed above.**
- [ ] **Step 4: Run the build and the gametests.** Expected: PASS, and `bash tools/check_lang.sh` is clean.
- [ ] **Step 5: Commit:** `Learn addon spells in Iron's Eldritch tree`.

### Task 3: Mobs ignore a dissolved player, and the player passes through mobs

**Files:**

- **Modify:**
  - `deep/Dissolution.java`:
    - add `refusesTarget`;
    - on the transition to dissolved, drop existing targets.
  - `registry/AddonEntities.java`: add the rule to `onChangeTarget`, and to its javadoc list.
- **Create:**
  - `mixin/LivingEntityPushMixin.java` (common)
  - `deep/DissolvedState.java`: a side-safe "is this player drawn dissolved" holder.
    - The server reads the attachment.
    - The client reads a static map that `ClientState` fills.
    - It has no client imports.
- **Test:** `gametest/DissolutionGameTests.java`

**Interfaces:**

- **Produces:**
  - `Dissolution.refusesTarget(LivingChangeTargetEvent): boolean`;
  - `DissolvedState.isDissolved(Player): boolean`, valid on both sides.

**Rule (spec section 2):**

- If the proposed target is a player wearing the full set, refuse when either is true:
  - the player is dissolved;
  - the player is revealed and `mob.getLastHurtByMob() != player`.
- Exempt the Warden and `c:bosses`.
- The rule checks the original proposal. A cancel ends the event, so the Hollow Vessel redirect only runs when not
  refused.
  - So a revealed player's Vessel still draws the mob they hit.
  - Builder: confirm that a mob refused this way is not redirected to the Vessel. That is acceptable, because a mob
    that ignores the player has no reason to go for the Vessel.

- [ ] **Step 1: Write the failing tests** in `DissolutionGameTests`:
  - `dissolvedPlayerIsNotTargeted`: a zombie runs `setTarget(dissolved player)`. Assert `getTarget() == null`.
  - `revealedPlayerTargetedOnlyByMobHeHit`:
    - reveal the player;
    - zombie A has `setLastHurtByMob(player)`, zombie B does not;
    - both run `setTarget(player)`;
    - assert A targets the player and B has no target.
  - `wardenStillTargetsDissolved`: a Warden runs `setTarget(dissolved player)`. Assert it targets the player.
  - `dissolvingDropsExistingTargets`:
    - a revealed player is targeted by a zombie that they hit;
    - tick past `Dissolution.REVEAL_TICKS`;
    - assert the zombie has no target, and its brain's `ATTACK_TARGET` memory is absent.
  - `dissolvedPlayerIsNotPushable`: assert `player.isPushable()` is false while dissolved and true while revealed.
- [ ] **Step 2: Run the tests.** Expected: the 4 new non-Warden tests fail.
- [ ] **Step 3: Implement the target rule.**
  - Implement `refusesTarget` and wire it into the listener.
  - In `Dissolution.onPlayerTick`, on the revealed→dissolved edge:
    - find every `Mob` within 48 blocks whose target is the player;
    - clear its target and its brain memories `ATTACK_TARGET` and `ANGRY_AT`;
    - skip exempt mobs.
- [ ] **Step 4: Implement the push mixin.**
  - `LivingEntityPushMixin` targets `LivingEntity`. While `DissolvedState.isDissolved(player)` is true:
    - `isPushable` returns false for a dissolved player;
    - `pushEntities` is cancelled for a dissolved player, so the player does not push mobs.
  - `ClientState` writes into `DissolvedState`'s client map when a `PlayerStatePayload` arrives.
- [ ] **Step 5: Run the build and the gametests.** Expected: PASS.
- [ ] **Step 6: Commit:** `Mobs ignore dissolved players; no pushing`.

### Task 4: Voxel disintegration renderer

**Files:**

- **Create:**
  - `deep/DissolveMath.java` (common, pure)
  - `client/dissolve/QuadCapture.java`: a `MultiBufferSource` wrapper that records quads.
  - `client/dissolve/TexturePixels.java`: a per-texture `NativeImage` download cache.
  - `client/dissolve/DissolveRenderer.java`
  - `gametest/DissolveMathGameTests.java`
- **Modify:**
  - `client/ClientRender.java`:
    - remove the smoke cloud in `onClientTick`;
    - `onRenderPlayer` hands off to `DissolveRenderer`;
    - `onRenderHand` likewise, or keeps cancelling (builder's call).
  - `client/ClientState.java`: record the game time when each player's dissolved flag last changed.
  - `client/IronsAddonClient.java`: register the listeners.

**Interfaces:**

- **Produces, in `DissolveMath`:**
  - `static Vec3 jitter(int cubeIndex, float time, float amplitude)`: a deterministic offset with every component in
    `[-amplitude, amplitude]`.
  - `static Vec3 deflect(Vec3 point, AABB box, double margin)`:
    - a point outside `box.inflate(margin)` comes back unchanged;
    - a point inside is moved along the nearest face to `margin` outside that face.
  - `static double trailLag(double heightInBody, double bodyHeight)`: in `[0, 1]`. The feet lag most, the head least.
  - `static float transition(long changedAt, long now, float partialTick, int durationTicks)`: in `[0, 1]`, clamped.

**Approach (decided):**

1. **Capture.**
   - `RenderPlayerEvent.Pre` for a player that is dissolved, or still within the reveal transition:
     - cancel the event;
     - re-render the player through `event.getRenderer().render(...)` with a `QuadCapture` buffer source;
     - guard against recursion with a thread-local flag.
   - `QuadCapture` records, per quad, the posed vertex positions and UVs and the `RenderType`'s texture.
   - The texture is read from the `RenderType`'s `RenderStateShard.TextureStateShard`.
   - This covers the skin, vanilla armour layers and the GeckoLib Deepbound armour alike.
2. **Voxelize.**
   - Each quad is split into cells of 2×2 texels.
   - Each cell's colour is the texture pixel at the cell centre, from `TexturePixels`.
     - Pixels are downloaded once per texture id with `NativeImage.downloadTexture`, then cached.
     - The cache is cleared on resource reload.
   - Cells with alpha below 128 are skipped.
   - The cell's position is the bilinear centre of the quad, and its size is the cell's world size.
3. **Offsets** for each cube, in this order:
   - `jitter`, with amplitude 0.03;
   - trail: `-velocity × trailLag × 3 ticks`;
   - dissolve or reveal scatter: `transition` × a random outward vector of 0.6;
   - `deflect` against every `LivingEntity` within 4 blocks, other than the player, with margin 0.05.
4. **Draw.**
   - Each cube is a coloured axis-aligned box, drawn in one batch, with the event's packed light.
   - Builder's call: the `RenderType`, for example `RenderType.entitySolid` with a white texture.
   - In the inventory preview there is no level or velocity context: skip trail and deflect there. Detect it by the
     renderer being invoked from `InventoryScreen.renderEntityInInventory`, or by `mc.screen` not being null while the
     entity is the local player.
5. **Transitions.**
   - Dissolving: cubes scatter in over 10 ticks.
   - Revealing: cubes converge over 6 ticks, then the normal body is drawn.
   - The landing drop keeps working: the cubes follow the player's interpolated position.
6. **Sparks.** About one `ParticleTypes.SCULK_CHARGE_POP` per 10 ticks per dissolved player, within 64 blocks. Not in
   first person.

- [ ] **Step 1: Write the failing tests** in `DissolveMathGameTests`:
  - `jitterBounded`: for 1000 indices and times, every component of `jitter(i, t, 0.03f)` is within ±0.03.
  - `jitterDeterministic`: two calls with the same arguments return the same value.
  - `deflectOutsideUnchanged`: a point 1 block outside a 1×2×1 box is unchanged.
  - `deflectInsidePushedOut`: the point (0.1, 1, 0) inside the box `(-0.3, 0, -0.3)–(0.3, 2, 0.3)` comes back at
    `x = 0.35` (nearest face +x, margin 0.05), with y and z unchanged.
  - `trailLagFeetMost`: `trailLag(0, 1.8) == 1` and `trailLag(1.8, 1.8) == 0`.
  - `transitionClamped`: the value is 0 at `changedAt`, 1 at `changedAt + duration` and later, and 0.5 halfway.
- [ ] **Step 2: Run the tests.** Expected: FAIL (they do not compile until `DissolveMath` exists, so create empty
  stubs first).
- [ ] **Step 3: Implement `DissolveMath`.** Run the tests. Expected: PASS.
- [ ] **Step 4: Implement the client classes** and wire them up, following the approach above.
- [ ] **Step 5: Run the build, the gametests and the dedicated-server check** (`./gradlew runServer` until "Done").
- [ ] **Step 6: Commit:** `Dissolution renders as skin-coloured cubes`.
- [ ] **Step 7: Hand over for an in-game check by the user.** Things to look at:
  - the world, third person;
  - the inventory preview;
  - dissolving and revealing;
  - walking through a skeleton;
  - the Deepbound armour colours.

### Task 5: Living Stasis Cocoon

**Files:**

- **Create:**
  - `client/CocoonRenderer.java`: holds the standing and carried cocoon drawing, moved out of `ClientRender`.
  - `deep/CocoonMath.java` (common, pure)
  - `gametest/CocoonMathGameTests.java`
- **Modify:**
  - `client/ClientRender.java`: remove `box`, `quad`, the stasis `onRenderLiving` and the carried part of
    `onRenderLevel`.
  - `client/IronsAddonClient.java`

**Interfaces:**

- **Produces, in `CocoonMath`:**
  - `static float heartbeat(float ticks)`:
    - the Warden-like double beat, period 40 ticks;
    - output in `[0, 1]`;
    - peaks at about tick 0 and tick 8 of each period;
    - near 0 from tick 16 to 40.
  - `static float sway(float ticks)`: in `[-1, 1]`, smooth, period 60 ticks.

**Look (spec section 4; values are the builder's call unless given):**

- **Standing cocoon.**
  - Wrap the mob in 5–7 helical vein strips. Each strip is a ribbon of quads about 0.12 wide, winding around the
    mob's box, with gaps between strips so the mob shows through.
    - The texture is `minecraft:block/sculk_vein`.
    - The glow is `RenderType.eyes` on the same strips, with brightness `0.4 + 0.6 × heartbeat`.
  - Soul particles orbit the mob: `ParticleTypes.SCULK_SOUL`, rarely.
  - Ground cracks: a flat `sculk_vein` decal under the mob, alpha fading in over the first 20 ticks.
  - Release: when the client sees the `STASIS` effect removed, the strips peel outward like petals for 10 ticks and
    fade out.
    - Keep that per entity id in a client map.
    - Remove the entry when its 10 ticks end, or when the entity is gone.
- **Carried cocoon.**
  - The same strips at scale 0.6, hanging 1.1 blocks behind the back.
    - Bob: `sin` with amplitude 0.08.
    - Sway: `sway × 8°`.
  - The glow pulses with `heartbeat`.
  - Thread: a thin strip 0.03 wide from the player's back at chest height to the cocoon's top, sagging in a curve, in
    `RenderType.eyes` with a teal colour.
  - Trail: one `SCULK_SOUL` or `SCULK_CHARGE_POP` every 8 ticks while moving.

- [ ] **Step 1: Write the failing tests** in `CocoonMathGameTests`:
  - `heartbeatRange`: every value is in [0, 1] over 0..200 ticks.
  - `heartbeatDoubleBeat`: `heartbeat(0)` and `heartbeat(8)` are each above 0.7; `heartbeat(4)` is below both;
    `heartbeat(25)` is below 0.1.
  - `heartbeatPeriodic`: `heartbeat(t) == heartbeat(t + 40)`.
  - `swayRange`: every value is in [-1, 1].
- [ ] **Step 2: Run the tests.** Expected: FAIL (create empty stubs first).
- [ ] **Step 3: Implement `CocoonMath`.** Run the tests. Expected: PASS.
- [ ] **Step 4: Implement `CocoonRenderer`** and move the drawing out of `ClientRender`.
- [ ] **Step 5: Run the build, the gametests and the dedicated-server check.**
- [ ] **Step 6: Commit:** `Living stasis cocoon`.
- [ ] **Step 7: Hand over for an in-game check by the user:**
  - stasis on a zombie;
  - releasing it;
  - carrying a villager while walking.
