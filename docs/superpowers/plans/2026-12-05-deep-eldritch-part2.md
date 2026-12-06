# Deep Eldritch Part 2 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add four Eldritch utility spells, Dissolution flight with its particle body, and a choice screen for the
Awakened Manuscript.

The four spells:
- Deep Burrow;
- Abyssal Discord;
- Umbral Siphon;
- Stasis Cocoon.

**Architecture:**
- Every spell is an ISS `AbstractSpell` in `dev.ironsaddon.spells`.
- Its server state lives in NeoForge attachments (players) or mob effects (mobs). Mob effects reach clients for free.
- Game-bus listeners enforce the rules.
- Clients learn player-only state (dissolved, burrowed, carrying) through one small S2C payload.
- The Siphon zone is a real entity (`UmbralSiphonEntity`), so clients get it through normal entity sync.
- The cocoon's mob lives in the cast data of the ISS recast (`CocoonCastData`), which ISS saves with the player.
- Mixins and accessors only where no event exists:
  - block collision for Burrow;
  - the creeper fuse;
  - the melee cooldown for Madness.

**Tech Stack:** MC 1.21.1, NeoForge 21.1.268, ISS 1.21.1-3.16.4, Curios 9.5.1, Java 21, GameTest.

**Spec:** `docs/superpowers/specs/2026-12-05-deep-eldritch-part2-design.md`. Part 1 spec:
`docs/superpowers/specs/2026-12-05-deep-eldritch-items-design.md`.

## Global Constraints

- Mod id `irons_addon`, package `dev.ironsaddon`, `IronsAddon.id(path)` for resource locations.
- No git repo. A task's checkpoint is: `./gradlew build` green, and the full gametest suite green. There is no commit
  step.
  - Build: `export JAVA_HOME=/opt/homebrew/opt/openjdk@21; ./gradlew build`.
  - Gametests: `./gradlew runGameTestServer`. Expected: `All N required tests passed`.
- All four spells:
  - Eldritch school (`SchoolRegistry.ELDRITCH_RESOURCE`), 3 levels;
  - `requiresLearning() = true`, so they are taught only by the Awakened Manuscript;
  - registered in `AddonSpells`.
- "Ally" = `Allies.sidesWith(Mob, Player)`, the rule moved out of `HollowVesselEntity` in Task 3.
- "Boss" = tag `c:bosses`, or Warden, Ender Dragon, Wither, Elder Guardian: `Allies.isBoss(Entity)`.
- ISS recast facts (checked in 3.16.4 bytecode):
  - a recast cast charges no mana and adds no cooldown;
  - `onRecastFinished` applies the cooldown;
  - on player death ISS calls `removeAll(RecastResult.DEATH)`;
  - the `RecastResult` values are `TIMEOUT`, `COUNTERSPELL`, `DEATH`, `USED_ALL_RECASTS`, `COMMAND` and
    `USER_CANCEL`;
  - recasts and their cast data are saved in player NBT and survive dimension changes.
- Every cast reveals Dissolution through the existing `Dissolution.onSpellCast`. Hollow Vessel stays the only exception.
  Do not add exceptions.
- Gametests that spawn mobs or zones each get their own `batch` (`"<spell>_<testName>"`). Same-batch tests run in
  parallel about 10 blocks apart (part 1 ruling).
- New lang keys go into both `en_us.json` and `ru_ru.json`.

## Review Focus

1. **The cocoon must never duplicate or lose a mob.** Check every path:
   - logout, then login: the recast still exists in NBT after logout;
   - `/irons clear recasts` (COMMAND);
   - a recast in the same tick as the timeout;
   - death in the void.
   The mob exists exactly once, or exactly once as data.
2. **Burrow must not walk through protected blocks or grief.**
   - Obsidian, bedrock and block-entity blocks keep their collision even if tagged.
   - The pocket removes only `#burrowable` blocks, gives no drops, and respects a cancelled `BreakEvent`.
3. **Flight must not outlive Dissolution.** Removing the set mid-air or dying removes flight. Creative and spectator
   flight is untouched. Burrow's own flight modifier must not be removed by Dissolution's code, or the reverse.
4. **Madness must never target the caster or the caster's allies**, except through the provocation rule. That includes
   `HurtByTargetGoal` after a death burst and chain-infected mobs.
5. **Client-side movement must not desync.** The burrowed state reaches the client in the same tick, or the player
   rubber-bands. The user checks this in `runClient`.

Tests that pin these:
- `cocoonNeverDuplicates`, `cocoonReleasesOnLogout`, `cocoonReleasesOnCommandClear`;
- `burrowKeepsObsidianSolid`, `burrowPocketOnlyBurrowable`, `burrowPocketRespectsCancelledBreak`;
- `flightRemovedWhenSetRemoved`;
- `madnessNeverTargetsCasterAllies`, `chainInfectionOneJump`.

---

## File Structure

```
src/main/java/dev/ironsaddon/
  deep/Allies.java                    create  (T3) sidesWith, isBoss, isOwnedByOther
  deep/Dissolution.java               modify  (T2) flight, landing on reveal, state broadcast
  deep/DissolvedLanding.java          create  (T2) landing position search
  deep/DeepboundSet.java              modify  (T6) inDarkness true inside a Siphon zone
  item/AwakenedManuscriptItem.java    modify  (T1) choice screen
  network/AddonNetwork.java           create  (T1) payload registration
  network/LearnAddonSpellPayload.java create  (T1) C2S
  network/PlayerStatePayload.java     create  (T2) S2C: entity id, dissolved, burrowed, carrying
  registry/AddonEffects.java          create  (T3,T5) STASIS, MADNESS
  registry/AddonAttachments.java      modify  (T2,T3,T7) WAS_DISSOLVED, STASIS_PREV, LAST_SAFE_POS, BURROW
  registry/AddonEntities.java         modify  (T6) UMBRAL_SIPHON entity type
  spells/StasisCocoonSpell.java       create  (T3,T4)
  spells/AbyssalDiscordSpell.java     create  (T5)
  spells/UmbralSiphonSpell.java       create  (T6)
  spells/DeepBurrowSpell.java         create  (T7)
  cocoon/Cocoon.java                  create  (T3,T4) targeting, stasis, releaseCocoon
  cocoon/CocoonCastData.java          create  (T4) ICastDataSerializable holding the mob tag
  discord/Madness.java                create  (T5) effect logic, targeting, burst, chain
  siphon/UmbralSiphonEntity.java      create  (T6) zone entity, synced radius/caster/end
  siphon/SiphonMath.java              create  (T6) light sampling, mana formula, scorched-light lock
  burrow/Burrow.java                  create  (T7) state, ticks, three end paths
  mixin/BlockStateCollisionMixin.java create  (T7)
  mixin/CreeperAccessor.java          create  (T3) swell
  mixin/MeleeAttackGoalAccessor.java  create  (T5) ticksUntilNextAttack
  client/ManuscriptScreen.java        create  (T1)
  client/ClientState.java             create  (T2) dissolved/burrowed/carrying ids
  client/ClientRender.java            create  (T2,T3,T4,T6,T7) hide body, particles, cocoons, fog, vignette
  gametest/*GameTests.java            create  one class per task
src/main/resources/
  data/irons_addon/tags/block/burrowable.json         (T7)
  data/irons_addon/tags/entity_type/cocoon_carry.json (T4)
  assets/irons_addon/textures/gui/spell_icons/*.png   already installed (user's icons)
  assets/irons_addon/textures/misc/burrow_vignette.png (T7)
  irons_addon.mixins.json                             (T3,T5,T7)
```

---

### Task 1: Awakened Manuscript choice screen

**Files:**
- Create:
  - `network/AddonNetwork.java`
  - `network/LearnAddonSpellPayload.java`
  - `client/ManuscriptScreen.java`
  - `gametest/ManuscriptGameTests.java`
- Modify:
  - `item/AwakenedManuscriptItem.java`
  - `IronsAddon.java` (register the network on the mod bus)
  - the lang files

**Interfaces:**
- Produces:
  - `AddonNetwork.register(RegisterPayloadHandlersEvent)`. Later tasks add their payloads here.
  - `LearnAddonSpellPayload(ResourceLocation spell, InteractionHand hand)` with a `STREAM_CODEC` and
    `static void handle(LearnAddonSpellPayload, IPayloadContext)`.
  - `AwakenedManuscriptItem.learnable(Player) -> List<AbstractSpell>`. These are the enabled addon spells not yet
    learned, in registration order. It replaces `nextToLearn`.

- [ ] **Step 1: Write the failing tests** in `ManuscriptGameTests`. Each one builds a payload and calls `handle` with
  `TestSupport.context(player)`:
  - `learnsChosenSpell`: the manuscript is in the main hand and the spell is Hollow Vessel. Expect the spell learned
    and the manuscript count 0.
  - `refusesLearnedSpell`: Hollow Vessel is already learned. Expect the stack unchanged.
  - `refusesNonAddonSpell`: the payload names `irons_spellbooks:fireball`. Expect it not learned and the stack
    unchanged.
  - `refusesWithoutManuscript`: the hand is empty. Expect it not learned.
  - `learnableListsOnlyUnlearned`: after learning Hollow Vessel, `learnable(p)` does not contain it.
- [ ] **Step 2: Run the gametests.** Expected: compile failure (the payload does not exist).
- [ ] **Step 3: Implement.**
  - `use()`:
    - On the client, if `learnable` is not empty, open `ManuscriptScreen(hand)`. If it is empty, show
      `nothing_to_learn`.
    - On the server, return `success` without learning.
  - The screen lists `learnable(player)` as buttons. Each button shows the spell icon
    (`spell.getSpellIconResource()`), the display name, and the `.guide` text as a tooltip. A click sends the payload
    and closes the screen.
  - The handler validates all four rules from the spec on the server thread. Then it learns the spell, plays
    `LEARN_ELDRITCH_SPELL`, shows `learned_spell` and shrinks the stack unless the player is in creative.
- [ ] **Step 4: Run the gametests.** Expected: all pass, and the old tests still pass.
- [ ] **Step 5: Checkpoint.** Build and suite are green.

### Task 2: Dissolution flight, landing, particle body

**Files:**
- Create:
  - `deep/DissolvedLanding.java`
  - `network/PlayerStatePayload.java`
  - `client/ClientState.java`
  - `client/ClientRender.java`
  - `gametest/DissolutionFlightGameTests.java`
- Modify:
  - `deep/Dissolution.java`
  - `registry/AddonAttachments.java`
  - `network/AddonNetwork.java`
  - `client/IronsAddonClient.java`

**Interfaces:**
- Produces:
  - `DissolvedLanding.find(Level, Vec3 from) -> Optional<Vec3>`. It scans straight down to `level.getMinBuildHeight()`.
    It returns the top of the first block with a non-empty collision shape, or the bottom of the topmost fluid block
    of water or lava. Whichever comes first going down wins. It returns empty if there is nothing.
  - `PlayerStatePayload(int entityId, boolean dissolved, boolean burrowed, boolean carrying)`. All three flags exist
    from the start: T4 and T7 only set theirs.
  - `Dissolution.broadcastState(ServerPlayer)`. It sends to the player and to everyone tracking them. Task 7 reuses it
    for `burrowed`.
  - Attachment `WAS_DISSOLVED` (Boolean, transient). It is used to detect the dissolved→revealed transition.
  - `Dissolution.FLIGHT_ID = id("dissolution_flight")`, a modifier on `NeoForgeMod.CREATIVE_FLIGHT`.
  - `Dissolution.FLY_SPEED = 0.03f`, which is 60% of creative 0.05.

- [ ] **Step 1: Write the failing tests:**
  - `flightWhileDissolved`: equip the full set and tick once. Expect the `CREATIVE_FLIGHT` value > 0 and
    `getAbilities().mayfly`.
  - `flightRemovedOnReveal`: call `Dissolution.reveal(p)` and tick. Expect `mayfly` false.
  - `flightRemovedWhenSetRemoved`: remove the helmet and tick. Expect `mayfly` false.
  - `creativeKeepsFlight`: a creative-mode player wears the set, is revealed and ticked. Expect `mayfly` still true.
  - `landsOnBlockBelow`: the player is dissolved and flying at y+5 over a stone floor. Reveal and tick. Expect
    `onGround()`, or Y equal to the floor top ±0.01, and `fallDistance == 0`.
  - `landsInWaterSurface`: water 3 deep below. Expect Y equal to the top water block's bottom.
  - `noLandingOverVoid`: `DissolvedLanding.find` from a column with no blocks returns empty.
- [ ] **Step 2: Run.** Expected: FAIL.
- [ ] **Step 3: Implement** in `Dissolution.onPlayerTick`, server side:
  - **Dissolved:** add the flight modifier if missing, and set flying speed to `FLY_SPEED`.
  - **Not dissolved and the modifier is present:** remove it.
  - **On the true→false transition of `WAS_DISSOLVED` while `!onGround()`:**
    - teleport to `DissolvedLanding.find`, if present;
    - reset `fallDistance`;
    - send `SCULK_SOUL` particles along the column;
    - set `abilities.flying = false` unless creative or spectator, and restore speed 0.05;
    - call `onUpdateAbilities()`.
  - Broadcast `PlayerStatePayload` on every transition, and on `PlayerEvent.StartTracking` of a player.
  - **Client:**
    - `ClientState` holds the dissolved ids;
    - `RenderPlayerEvent.Pre` is canceled for dissolved players;
    - `RenderHandEvent` is canceled for the local dissolved player;
    - a client tick spawns a body-shaped cloud for each dissolved player in view: `LARGE_SMOKE` plus an occasional
      `SCULK_SOUL`;
    - also remove the old server-side smoke in `onPlayerTick`.
- [ ] **Step 4: Run.** Expected: pass.
- [ ] **Step 5: Checkpoint.**

### Task 3: Allies helper, effects registry, Stasis Cocoon — stasis

**Files:**
- Create:
  - `deep/Allies.java`
  - `registry/AddonEffects.java`
  - `cocoon/Cocoon.java`
  - `spells/StasisCocoonSpell.java`
  - `mixin/CreeperAccessor.java`
  - `gametest/CocoonGameTests.java`
- Modify:
  - `entity/HollowVesselEntity.java` (use `Allies.sidesWith`)
  - `IronsAddon.java`
  - `AddonSpells`
  - `AddonAttachments`
  - `irons_addon.mixins.json`
  - the lang files

**Interfaces:**
- Produces:
  - `Allies.sidesWith(Mob, Player)`: the body moved from `HollowVesselEntity`.
  - `Allies.isBoss(Entity)`.
  - `Allies.isOwnedByOther(Entity, Player)`: true for an `IMagicSummon` with another summoner, or an `OwnableEntity`
    with a non-null owner that is not this player.
  - `AddonEffects.EFFECTS` and `AddonEffects.STASIS`: neutral, with no HUD icon.
  - `Cocoon.target(Player, double range = 16) -> Optional<Mob>`.
  - `Cocoon.mode(Mob, Player caster, int level) -> Optional<Mode {STASIS, CARRY}>`. Empty means refused.
    - Refused: bosses, `isOwnedByOther`.
    - STASIS: `Enemy`, not in `#irons_addon:cocoon_carry`, caster not crouching.
    - Otherwise CARRY, but only if `maxHealth ≤ carryMaxHealth(level)` = 40 / 80 / 140. If not, refused.
  - `Cocoon.stasisTicks(level) = (4 + 2·level)·20`.
  - Attachment `STASIS_PREV` on the mob: the saved `noAi`, `noGravity` and `invulnerable`.
  - `StasisCocoonSpell`: id `stasis_cocoon`, Epic, mana 50 + 10/level, cooldown 20 s, INSTANT.

- [ ] **Step 1: Write the failing tests** (own batch each):
  - `stasisFreezesEnemy`: a zombie gets STASIS and `isNoAi()`. A player hit leaves its health unchanged.
  - `stasisResetsCreeperFuse`: a creeper with swell 20 gets swell 0 and stays at 0 for 20 ticks.
  - `stasisRestoresAfterTimeout`: when the effect ends, `isNoAi()` is back to its old value and the mob takes damage
    again.
  - `cocoonRefusesBoss`: a Warden is refused. Mana is unchanged and there is no cooldown.
  - `cocoonRefusesOthersPet`: a wolf tamed by another player is refused.
  - `carryRefusesTooHeavy`: at level 1, an iron golem (100 HP) gives `mode` empty. At level 3 it gives CARRY.
  - `shiftCarriesHostile`: a crouching caster gives `mode(zombie)` == CARRY.
- [ ] **Step 2: Run.** Expected: FAIL (compile).
- [ ] **Step 3: Implement.**
  - Stasis per spec revision 2. A refusal happens in `checkPreCastConditions`: it shows a message and returns false.
  - Restore the mob on `MobEffectEvent.Remove` and `MobEffectEvent.Expired`.
  - Client: a sculk cocoon render over entities with STASIS.
- [ ] **Step 4: Run.** Expected: pass, and the vessel tests still pass.
- [ ] **Step 5: Checkpoint.**

### Task 4: Stasis Cocoon — carry via ISS recast

**Files:**
- Create:
  - `cocoon/CocoonCastData.java`
  - `data/irons_addon/tags/entity_type/cocoon_carry.json` (`minecraft:shulker`)
- Modify:
  - `cocoon/Cocoon.java`
  - `spells/StasisCocoonSpell.java`
  - `AddonAttachments` (`LAST_SAFE_POS`)
  - `network/PlayerStatePayload.java` (sets `carrying`)
  - `client/ClientRender.java`
  - `gametest/CocoonGameTests.java`

**Interfaces:**
- Consumes:
  - from T3: `Cocoon.mode` and `Allies`;
  - from T2: `Dissolution.broadcastState`, which is extended to send `carrying`.
- Produces:
  - `CocoonCastData implements ICastDataSerializable`.
    - Field `CompoundTag mob`, nullable.
    - `reset()` sets it to null.
    - NBT and buffer serialization. The buffer side sends only the entity type id, for the client render.
  - `StasisCocoonSpell.getRecastCount(level, entity) = 2`.
  - `Cocoon.carryTicks(level, power) = min(180·20, (30 + 30·level)·20 · power)`, where power is the eldritch spell
    power multiplier.
  - `Cocoon.upkeep(level) = 7 − level` mana/s.
  - `Cocoon.releaseCocoon(ServerPlayer, CocoonCastData, Reason, @Nullable Vec3 at) -> Optional<Entity>`.
    - It reads and nulls `mob` first. If `mob` was already null, it returns empty.
    - `Reason`: `RECAST, TIMEOUT, NO_MANA, BIG_HIT, DEATH, LOGOUT, COUNTERSPELL, SPECTATOR, VOID`.
  - `Cocoon.safeSpot(ServerLevel, Vec3 preferred, @Nullable Vec3 burrowEntry) -> Vec3`.
    - The nearest point within 5 blocks where the mob's bounding box fits without solid collision.
    - Else `burrowEntry`, if not null.
    - Else the player's position.

- [ ] **Step 1: Write the failing tests:**
  - `carriesVillager`:
    - cast at a villager with an offer;
    - the villager is gone from the level and the player has a recast for `stasis_cocoon` with a non-null tag;
    - after a recast, a villager with the same UUID and the same offer exists 1–4 blocks ahead.
  - `cocoonNeverDuplicates`:
    - after pickup, no entity has that UUID;
    - after release, exactly one has it;
    - a second `releaseCocoon` on the same data returns empty.
  - `recastIsFreeAndCooldownAfter`:
    - the recast leaves mana unchanged;
    - there is no cooldown while carrying;
    - there is a cooldown after the release.
  - `cocoonReleasesOnTimeout`: `removeRecast(instance, TIMEOUT)`. The mob is spawned next to the player.
  - `cocoonReleasesWhenManaOut`: at level 1 with mana 5, the mob is released after 20 ticks.
  - `cocoonReleasesOnBigHit`:
    - a hit of 25% max HP after armor releases, and the mob gets Slowness II;
    - a hit of 20% does not release.
  - `cocoonReleasesOnDeath`: kill the player. The mob is at the death position, once.
  - `cocoonReleasesOnLogout`: call the handler with a `PlayerLoggedOutEvent`. The mob spawns, and the recast is gone.
  - `cocoonReleasesOnCommandClear`: `removeAll(COMMAND)` releases.
  - `cocoonReleasesOnSpectator`: `setGameMode(SPECTATOR)` releases.
  - `cocoonSurvivesDimensionChange`: teleport to the nether test dimension (if the gametest server allows it). The
    recast and the tag are kept.
  - `releaseInRockUsesAirPocket`:
    - the player stands in a stone column with air 3 blocks away;
    - the mob is spawned in the air, not in stone.
  - `shulkerIsCarried`: a shulker that is not crouched gives CARRY.
- [ ] **Step 2: Run.** Expected: FAIL.
- [ ] **Step 3: Implement.**
  - **First cast**, from `onCast` when there is no recast:
    - eject the passengers, stop riding, drop the leash;
    - save the mob;
    - `discard()`;
    - `addRecast(new RecastInstance(id, level, 2, carryTicks, source, data))`.
  - **Second cast**, from `onCast` when a recast exists:
    - store the aimed point, a raycast 4 blocks ahead;
    - ISS then decrements the count and finishes the recast with `USED_ALL_RECASTS`.
  - **`onRecastFinished`:**
    - map the `RecastResult` to a `Reason`;
    - call `releaseCocoon`;
    - then call `super`, for the cooldown.
  - **Upkeep** in the player tick: every 20 ticks take `upkeep(level)` mana. If mana is below that, remove the recast
    with `USER_CANCEL` → `NO_MANA`.
  - **Events:**
    - `LivingDamageEvent.Post` ≥ 25% → `BIG_HIT`;
    - `PlayerLoggedOutEvent` → `LOGOUT`;
    - `PlayerChangeGameModeEvent` to spectator → `SPECTATOR`;
    - void death → spawn at `LAST_SAFE_POS`.
  - `LAST_SAFE_POS` is updated each second while `onGround()`.
  - Every release path except `RECAST` and `DEATH` removes the recast itself before releasing, so `onRecastFinished`
    finds null data and does nothing.
  - **Client:**
    - a cocoon 1.1 blocks behind the back of players with `carrying = true`;
    - interpolated with partial ticks;
    - no entity.
- [ ] **Step 4: Run.** Expected: pass.
- [ ] **Step 5: Checkpoint.**

### Task 5: Abyssal Discord and Madness

**Files:**
- Create:
  - `discord/Madness.java`
  - `spells/AbyssalDiscordSpell.java`
  - `mixin/MeleeAttackGoalAccessor.java`
  - `gametest/DiscordGameTests.java`
- Modify:
  - `AddonEffects` (MADNESS)
  - `AddonAttachments` (mob: `MADNESS_CASTER` Optional<UUID>, `MADNESS_GEN` Integer, `MADNESS_LEVEL` Integer)
  - `IronsAddon.java`
  - `irons_addon.mixins.json`
  - the lang files

**Interfaces:**
- Produces:
  - `AbyssalDiscordSpell`: id `abyssal_discord`, Epic, mana 70 + 10/level, cooldown 30 s, INSTANT.
    - `radius(level) = 6 + 2·level`.
    - `durationTicks(level) = (5 + 3·level)·20`.
  - `Madness.apply(Mob, ServerPlayer caster, int level, int generation, int ticks)`.
  - `Madness.speedBonus(level)` = 0.20 / 0.25 / 0.35.
  - `Madness.burstRadius(level) = 2.5 + level`.
  - `Madness.burstDamage(level, deadMaxHp, power) = min(20, (2 + 2·level + 0.12·deadMaxHp) · power)`.
  - `Madness.immune(Entity, Player caster)`: a boss, invulnerable, a player, or `Allies.sidesWith`.

- [ ] **Step 1: Write the failing tests** (own batch each):
  - `discordMaddensCrowd`:
    - 3 zombies and a cow within 6 blocks: all 4 get MADNESS;
    - the zombies' `ATTACK_TARGET` memory or target is null after the cast.
  - `maddenedFightEachOther`: after 40 ticks, each mad zombie targets another zombie.
  - `madnessNeverTargetsCasterAllies`:
    - the caster's tamed wolf is nearby;
    - no mad mob targets the wolf or the caster, including after the wolf hits one.
  - `provocationTurnsOnCaster`: the caster hits a mad zombie. Its MADNESS is removed and its target is the caster.
  - `madnessBurst`:
    - kill a mad zombie (20 HP) at level 1;
    - a zombie within 3 blocks takes `min(20, 4 + 2.4)` damage ±0.5;
    - the caster's wolf takes none.
  - `chainInfectionOneJump`:
    - a burst infects a healthy zombie with gen 1 for 80 ticks;
    - when that gen-1 zombie dies, its burst does not infect a third zombie.
  - `discordIgnoresBosses`: a Warden gets nothing.
  - `discordDarkensOtherPlayers`: a second fake player in range gets Darkness 60 ticks and no MADNESS.
  - `madCreeperNoBlockDamage`: a mad creeper explodes. The stone floor is intact.
  - `madMeleeFaster`: a mad zombie's `ticksUntilNextAttack` after an attack is ≤ 20 / 1.2.
- [ ] **Step 2: Run.** Expected: FAIL.
- [ ] **Step 3: Implement.**
  - **Target goal:** a priority-0 `Goal` added on application and removed on effect end. It re-picks every 10 ticks.
    - First choice: the nearest other mad mob within 14.
    - Second choice: the nearest hostile or neutral mob.
    - Never the caster or `sidesWith` allies.
    - For brain mobs, set the `ATTACK_TARGET` memory instead.
  - **Target event:** `LivingChangeTargetEvent` refuses the caster, the caster's allies, and players. The exception is
    the provocation rule: a direct hit by the caster removes the effect first.
  - **Friendly fire:** `LivingIncomingDamageEvent` and `isAlliedTo` handling. If both mobs are mad, the damage
    proceeds. Use the raider/piglin damage-cancel paths if they exist; otherwise record a ruling.
  - **Melee:** in `LivingDamageEvent.Post`, when the attacker is a mad mob, scale its melee goal's
    `ticksUntilNextAttack` down by `1/(1+bonus)` through the accessor.
  - **Panic:** peaceful mobs (no `ATTACK_DAMAGE`) get a `PanicGoal`-like random flee each 20 ticks.
  - **Creeper:** a mad creeper with a target within 3 blocks explodes via `level.explode(..., ExplosionInteraction.NONE)`
    and then `discard()`.
  - **Burst** on `LivingDeathEvent`:
    - eldritch damage via `DamageSources.applyDamage` with the spell's damage source;
    - chain to gen-0 sources only.
- [ ] **Step 4: Run.** Expected: pass.
- [ ] **Step 5: Checkpoint.**

### Task 6: Umbral Siphon

**Files:**
- Create:
  - `siphon/UmbralSiphonEntity.java`
  - `siphon/SiphonMath.java`
  - `spells/UmbralSiphonSpell.java`
  - `gametest/SiphonGameTests.java`
- Modify:
  - `AddonEntities` (entity type, client renderer that draws nothing but particles)
  - `deep/DeepboundSet.java`
  - `client/ClientRender.java`
  - `IronsAddon.java`
  - the lang files

**Interfaces:**
- Produces:
  - `UmbralSiphonEntity`.
    - Synced: `radius` (float), `casterId` (Optional<UUID>), `level` (int).
    - Server: `lifeTicks`, `pendingMana` (float), `ownerUUID`.
    - It discards itself when `lifeTicks` ends.
    - Static `UmbralSiphonEntity.zoneAt(Level, Vec3) -> Optional<UmbralSiphonEntity>`: an entity query in a 14-block
      box, then a distance check.
  - `SiphonMath.effectiveLight(Level, BlockPos)`: `max(block, sky·kDay)`.
    - `kDay` = 1.0 if `level.isDay()` and not thundering, else 0.25.
    - Sky is 0 when `!dimensionType().hasSkyLight()`.
  - `SiphonMath.sample(ServerLevel, Vec3 c, double r) -> Sample(double avgLight, int sources)`.
    - Grid step 2, air only.
    - Sources: blocks in the sphere with `getLightEmission() ≥ 8`.
  - `SiphonMath.manaGain(double avgLight, int sources) = 100·(0.2 + 1.3·avg/15) + min(sources·8, 120)`.
  - `SiphonMath.scorched(ServerLevel, Vec3) -> boolean` and `markScorched(ServerLevel, Vec3, double r)`.
    - Kept in memory per level.
    - Each entry expires after 400 ticks.
  - `UmbralSiphonSpell`: id `umbral_siphon`, Rare, **mana 100**, cooldown 35 s, INSTANT.
    - `radius(level)` = 8 / 11 / 14 (`5 + 3·level`).
    - `durationTicks(level) = (6 + 4·level)·20`.
  - `UmbralSiphonSpell.noticeRange(level)` = 4.5 / 4.0 / 3.5.

- [ ] **Step 1: Write the failing tests:**
  - `manaGainFormula`:
    - `manaGain(0, 0) == 20`;
    - `manaGain(15, 0) == 150`;
    - `manaGain(15, 20) == 270`;
    - `manaGain(7.5, 3) == 109`.
  - `effectiveLightNightSky`: at time 18000, open sky and no blocks, light ≈ 15·0.25.
  - `siphonGivesManaOverThreeSeconds`:
    - mana exactly 100 (the cost), cast in an area with glowstone;
    - after 60 ticks, mana equals `manaGain(sample)` ±2;
    - after 10 ticks it is about a sixth of that.
  - `scorchedLightGivesNothing`: a second Siphon at the same point within 20 s gives 0 gain. After 400 ticks it gives
    the full gain again.
  - `zoneCountsAsDark`: in a lit area, `inDarkness` is true inside the zone and false outside.
  - `zoneLimitsMobSight`:
    - level 1: a zombie at 8 blocks cannot target a player inside the zone;
    - at 4 blocks it can;
    - a player who hit the zombie 2 s ago can be targeted from 8.
  - `glowingDoublesNotice`: a glowing player at 8 blocks can be targeted (4.5·2 = 9).
  - `wardenIgnoresZone`: a Warden is not restricted.
- [ ] **Step 2: Run.** Expected: FAIL.
- [ ] **Step 3: Implement.**
  - The cast spawns the entity at the caster's feet. It takes the sample and marks the spot scorched.
  - `pendingMana` = the gain, or 0 if scorched. The entity pays it out over 60 ticks.
  - Visibility: `LivingEvent.LivingVisibilityEvent` ×0.18 inside the zone.
  - Target rule in `onChangeTarget`, plus a 10-tick sweep that drops existing aggro.
  - Track "hurt by this player in 4 s" via `mob.getLastHurtByMob()` and `getLastHurtByMobTimestamp()`.
  - Client:
    - fog colour `#040B10`;
    - far 4.5 for others and 15 for the caster;
    - edge haze and incoming sparks as particles from the entity's client tick.
- [ ] **Step 4: Run.** Expected: pass.
- [ ] **Step 5: Checkpoint.**

### Task 7: Deep Burrow

**Files:**
- Create:
  - `burrow/Burrow.java`
  - `spells/DeepBurrowSpell.java`
  - `mixin/BlockStateCollisionMixin.java`
  - `data/irons_addon/tags/block/burrowable.json`
  - `textures/misc/burrow_vignette.png` (generated by a small script in `tools/`)
  - `gametest/BurrowGameTests.java`
- Modify:
  - `AddonAttachments` (`BURROW`)
  - `Dissolution` (send `burrowed`)
  - `ClientRender`
  - `irons_addon.mixins.json`
  - `IronsAddon.java`
  - the lang files

**Interfaces:**
- Produces:
  - `record BurrowState(long endTime, Vec3 entry, int level, int outOfRockTicks)`. The `BURROW` attachment is
    transient.
  - `Burrow.passable(BlockState)`:
    - `is(BURROWABLE)`;
    - and not a block entity;
    - and the fluid state is empty;
    - and not bedrock, obsidian or crying obsidian.
  - `Burrow.isBurrowed(Entity)`: on the server via the attachment, on the client via `ClientState`.
  - `Burrow.end(ServerPlayer, End {SURFACED, POCKET, EJECT})`.
  - `DeepBurrowSpell`: id `deep_burrow`, Epic, INSTANT, cooldown 20 s.
    - `getManaCost` = 35 / 45 / 55.
    - `getRecastCount = 2`: the recast is the manual cancel.
    - `upkeep(level)` = 18 / 15 / 12 mana/s, taken as a quarter every 5 ticks.
    - `maxTicks(level)` = 100 / 140 / 200.
    - `speed(level)` = 0.45 / 0.55 / 0.65 × walking speed.
  - `Burrow.CRACK_BUFFER = 10` ticks.
- The tag holds exactly the entries in spec revision 2 under "Burrowable blocks".

- [ ] **Step 1: Write the failing tests** (own batch each):
  - `burrowNeedsBurrowableFloor`: on obsidian it is refused with no mana spent. On stone it succeeds.
  - `burrowedPassesStone`: the stone collision shape for the player is empty while burrowed and full otherwise.
  - `burrowKeepsObsidianSolid`: obsidian, bedrock and a chest keep collision. The test adds the chest to the tag at
    runtime if possible; otherwise it checks the `hasBlockEntity` rule through `passable`.
  - `burrowDrainsMana`: level 1, 20 ticks in stone: mana dropped by 18 ±1.
  - `crackBufferKeepsDive`: eyes in air for 5 ticks, then back in stone: still burrowed. After 10 ticks in air:
    ended with SURFACED.
  - `surfacePushes`: on SURFACED, a zombie within 3 blocks takes 3 damage and gets velocity away from the player.
  - `timerEndPushesIntoNearbyAir`: the timer ends in stone with air 2 blocks away. The player is now in that air and
    no blocks were removed.
  - `burrowPocketOnlyBurrowable`:
    - level 3, solid stone around, plus a chest and an obsidian block inside the 3×3×2 area;
    - only stone is removed, there are no `ItemEntity`s, and the chest and obsidian stay;
    - mana dropped by 30, and the player has Slowness.
  - `burrowPocketRespectsCancelledBreak`:
    - a test listener cancels `BreakEvent`;
    - the result is EJECT, not a pocket, and no blocks are removed.
  - `ejectGoesUpOrBack`:
    - mana 0 in stone with air 6 blocks above → the player is in that air;
    - solid for 12 blocks above → the player is at `entry`;
    - in both cases: crushing damage 4 at level 1, Darkness and Weakness 80 ticks, and the cooldown is 26 s
      (20 · 1.3).
  - `burrowNoSuffocation`: `IN_WALL` damage is cancelled while burrowed.
  - `burrowDropsAggro`: a zombie loses its target on entry and cannot re-target while the player is in rock.
  - `recastCancels`: a recast while in stone with air nearby gives POCKET-path behaviour (push into air).
- [ ] **Step 2: Run.** Expected: FAIL.
- [ ] **Step 3: Implement.**
  - **Collision mixin** per the plan revision 1 note: HEAD of
    `BlockStateBase#getCollisionShape(BlockGetter, BlockPos, CollisionContext)`. Return empty for a burrowed entity
    on a `passable` state.
  - **Movement:**
    - `CREATIVE_FLIGHT` modifier `id("burrow_flight")`, separate from `dissolution_flight`;
    - `abilities.flying = true`;
    - flying speed from `speed(level)`;
    - vanilla flight already gives Space/Shift vertical movement.
  - **End paths** exactly per spec revision 2. The pocket:
    - for each passable block, post `BlockEvent.BreakEvent`;
    - any cancel → EJECT;
    - otherwise `level.removeBlock(pos, false)`.
  - **Emergency eject:** the cooldown +30% via `MagicManager.addCooldown` with a scaled value, after ISS's own
    cooldown.
  - **Client:**
    - fog near 0, far 1.8, sphere, colour `#03080C`;
    - `RenderBlockScreenEffectEvent` cancelled, and the sculk vignette drawn in `RenderGuiLayerEvent`;
    - echo particles on rock/air boundaries within 4 blocks, every 10 ticks;
    - a lava pulse when lava is within 2 blocks.
- [ ] **Step 4: Run.** Expected: pass.
- [ ] **Step 5: Checkpoint.**

### Task 8: Lang pass and final suite

The icons are already installed: `textures/gui/spell_icons/{deep_burrow,umbral_siphon,abyssal_discord,stasis_cocoon}.png`.

- [ ] **Step 1:** Check that each spell's `getSpellIconResource()` resolves to these files. Expected: no missing-texture
  warnings in the `runGameTestServer` log.
- [ ] **Step 2:** Lang check. Every `spell.irons_addon.*`, `effect.irons_addon.*`, `entity.irons_addon.*` and
  `message.irons_addon.*` key used in code exists in both `en_us` and `ru_ru`. Use a grep script.
- [ ] **Step 3: Checkpoint.** Build and full suite green. Hand the user the list of `runClient` checks:
  - flight, landing and the particle body;
  - the manuscript screen;
  - the cocoon visuals;
  - Madness behaviour in a real crowd;
  - the Siphon fog;
  - Burrow movement, fog, vignette and the desync check.
