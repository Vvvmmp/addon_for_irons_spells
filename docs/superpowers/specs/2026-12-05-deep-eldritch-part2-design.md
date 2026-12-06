# Deep Eldritch, part 2: four utility spells and Dissolution flight. Design

Status: revision 2. The spell sections were replaced by the user's detailed designs (2026-12-06). Builds on part 1 (`2026-12-05-deep-eldritch-items-design.md`), which is implemented.
Replaces the parked part-2 spells (Silence of the Deep, Abyssal Leech, Rift Sever): the user dropped them.

## Why

The user's verdict on the parked spells: "useless". In ISS, Lightning wins by convenience: Chain Lightning one-shots a
crowd, Thunderstorm kills everything around you. Eldritch has nothing like that, and a recoloured AoE nuke would make it
a "teal electromancer" (part 1 anti-goal). The user's answer: spells that solve real problems of plain survival play
with Eldritch flavour, not more damage:

- **Deep Burrow:** pass through rock like the Warden digging in. Mines, the Nether, escapes.
- **Abyssal Discord:** a crowd turns on itself. "One cast handles the crowd", done by chaos, not by DPS.
- **Umbral Siphon:** eat the light for mana, and switch on the Deepbound darkness bonus anywhere.
- **Stasis Cocoon:** freeze a dangerous mob, or carry a villager / shulker / allay without minecarts.

Plus a Dissolution change. A dissolved player has no body, so they can fly.

## Goals

- Four Eldritch spells: Deep Burrow, Abyssal Discord, Umbral Siphon, Stasis Cocoon. Each has 3 levels and is taught only
  by the Awakened Manuscript, like Hollow Vessel. The manuscript already accepts any spell in our namespace.
- Dissolution:
  - flight while dissolved;
  - the "particles drain to the ground" landing on reveal;
  - the body rendered as particles.
- **Awakened Manuscript with a choice (user's decision).**
  - Right-click opens a screen listing the addon spells the player has not learned yet: icon, name and a short
    description.
  - Picking one learns it and consumes the manuscript.
  - The server validates the choice: the spell is an addon spell, not learned, enabled, and the manuscript is in hand.
  - It replaces today's strict registration order.
- Spell icons: drawn by the user and already installed in `textures/gui/spell_icons/`.

## Non-goals

- Silence of the Deep, Abyssal Leech, Rift Sever: dropped.
- Real light changes in the world. Umbral Siphon imitates darkness (user's decision).
- Changes to part 1 items, recipes, or Hollow Vessel.

## Anti-goals

- **A recoloured nuke.** None of the four spells is a big-damage AoE. Discord's death pulses are capped at 20 damage,
  and the mobs do the killing.
- **Endless chain reactions on farms.** Discord's infection jumps at most once from the original cast.
- **X-ray.** Deep Burrow must not let you scout ores or structures through rock.
- **Free storage / duplication.** A cocooned mob is not a pocket item: it is on a timer and drains mana, and it can never
  exist twice.
- **Griefing.** Deep Burrow's exit pocket must not destroy player-made or valuable blocks. It must not hand out free
  mined drops either.
- **Immortal flying turret.** Attacking from the air always ends dissolved flight on the spot.

## Constraints

- Same platform as part 1: MC 1.21.1, NeoForge, ISS 1.21.1-3.16.4, Curios, GeckoLib. Mod id `irons_addon`.
- Ally check: reuse Hollow Vessel's `sidesWith(mob, owner)`. It covers `isAlliedTo` (teams), ISS summons
  (`IMagicSummon`) and tamed pets (`OwnableEntity`). Move it somewhere shared.
- "Enemy" means a `Mob` the player could fight. Bosses are excluded everywhere: tag `c:bosses`, plus the Warden and the
  Ender Dragon explicitly.
- Every spell cast reveals Dissolution, per the existing rule. Hollow Vessel stays the only exception.
- Verification: `./gradlew build` plus the gametest suite. It currently has 37 tests, all green. Movement, camera,
  rendering and audio-visual parts are checked by the user in `runClient`.

## Approaches

One sensible way: everything goes into this mod on top of the ISS spell API (`AbstractSpell`), using the same patterns
as Hollow Vessel. Those patterns are attachments for per-player state, game-bus listeners, and a mixin only where no
event exists.

The real choices are per mechanic and are recorded below:

- **Burrow collision.** Per-entity empty collision shape for tagged blocks (chosen) vs spectator-style `noPhysics`.
  `noPhysics` lets you through *everything*, including obsidian and bedrock, and the anti-goal forbids that.
- **Cocoon carry.** Store the mob's NBT in the cast data of the ISS recast (user's decision) and remove it from the
  world, vs a real entity following the player. A following entity breaks across portals and chunk unloads, and it can
  be killed or duplicated.
- **Siphon darkness.** Imitation (user's decision) vs real light-engine edits. Real edits would break builds and fight
  the lighting engine.

## Dissolution: flight and look

**Flight.**

- While dissolved, the player can fly. This is creative-style flight: double-jump to start, sneak or jump to go down or up.
- Flying speed is clearly below creative. Builder's call: about 60% of creative.
- On revealing, flight is removed. On dissolving again, flight comes back.
- *Builder's ruling:* revealed means having a body, so **every** reveal ends flight and triggers the landing. That
  includes reveals from the player's pets, summons and harmful effects. Hollow Vessel's cast and burst still don't
  reveal (part 1), so they can be used from the air. That is the part 1 exception the user accepted.

**Landing on reveal (user's rule).** If the player is not on the ground when revealed by their own attack or cast:

- Their particles stream quickly straight down, and they land on the first block below:
  - a solid block: they stand on top of it;
  - water or lava: they end up in the top block of that liquid.
- There is no fall damage, because fall distance is reset.
- If there is no block down to the world bottom (the End void), nothing happens. Flight ends and they fall.
- The move happens immediately on reveal. The streaming particles are cosmetic and last about 0.3 s.

**Look (user's statement: "when dissolved you are particles").**

- While dissolved, the player's body is not rendered, for everyone: no skin, armor, held items or name tag.
- The player is shown as a drifting cloud of particles in the body's shape: Shroud grey smoke plus a little sculk soul.
- The dissolved state must be synced to clients so all viewers can render this.
- Revealed means the normal body.
- The first-person hand is the builder's call. Hiding it is fine.

## Spells

All four are Eldritch school, 3 levels. Values come from the user's designs unless marked *builder's call*. Values given
as "a / b / c" are for levels 1 / 2 / 3.

### Stasis Cocoon

*Rarity Epic, instant cast at the mob in the crosshair (up to 16 blocks).*

**Targets and mode.**

- Never allowed:
  - bosses (`c:bosses`, Warden, Ender Dragon, Wither, Elder Guardian);
  - players;
  - another player's tamed pets and ISS summons.
- **Stasis** is the default for a hostile (`Enemy`) non-boss mob. It is kept from revision 1, because the user's text
  only overrides it with Shift.
- **Carry** applies to:
  - a peaceful or neutral mob;
  - a hostile non-boss mob when the caster holds **Shift**;
  - a mob in tag `irons_addon:cocoon_carry` (shulker by default; *builder's call*, since a shulker is `Enemy` but is the
    main carry case).
- Carry requires `maxHealth ≤ 40 / 80 / 140`. That covers villagers, shulkers, allays, sniffers, animals and charged
  creepers.

**Stasis** (6 / 8 / 10 s), unchanged from revision 1:

- the mob is frozen: no AI, movement or gravity;
- it is invulnerable, and a creeper's fuse is reset;
- a sculk cocoon is rendered around it;
- everything is restored at the end.

**Carry: the ISS recast.**

- `getRecastCount = 2`.
- **First cast:**
  - Riders, vehicle and leash are dropped first.
  - The whole mob is saved to a `CompoundTag`: type, HP, villager trades, shulker colour, name, inventory.
  - The tag goes into our own `ICastDataSerializable` on a `RecastInstance` with 2 charges.
  - The recast timer is 60 / 90 / 120 s. Eldritch spell power extends it, capped at 180 s.
  - The mob is then removed with `discard()`, never `kill()`, so there is no loot.
  - The recast instance is saved with the player, so the mob lives as data.
- **Second cast (recast):**
  - A raycast 4 blocks ahead. The mob spawns at the nearest point free of solid blocks, falling back to the player's
    position.
  - It gets 2 s of fall-damage immunity.
  - The cast ends the recast with ISS's `USED_ALL_RECASTS`, and the normal cooldown starts.
  - ISS charges no mana and no cooldown for a recast; the cooldown starts when the recast finishes. That was checked in
    ISS 3.16.4.
- **Upkeep:**
  - 6 / 5 / 4 mana per second while carrying.
  - A client-side cocoon with no hitbox follows behind the caster: −1.1 blocks horizontally, smoothly interpolated.

**Release.** Every path goes through one server method `releaseCocoon(player, castData, reason)`:

| Trigger | Where the mob appears | Extra |
|---|---|---|
| Recast (`USED_ALL_RECASTS`) | the aimed point | — |
| Timer (`TIMEOUT`) | at the player's feet or behind them | sculk particles |
| Mana below the tick cost | next to the player | bone-crack sound |
| One hit of ≥ 25% of the player's max HP (after armour) | next to the player | the mob gets Slowness II for 2 s |
| Player death (`LivingDeathEvent`, ISS `DEATH`) | the death position | released before the player's data is cleared |
| Logout (`PlayerLoggedOutEvent`) | the player's position | — |
| Counterspell (`COUNTERSPELL`) | next to the player | — |
| Switching to spectator | next to the player | — |
| Death in the void | the last safe position the player stood on | — |

- **Dimension change does NOT release.** The data stays in the recast, and the client cocoon is re-created in the new
  world.
- **Inside rock** (with Deep Burrow): the mob never spawns in stone. It goes to the nearest air pocket within 5 blocks,
  or else to Burrow's entry point.
- **Never two.** The mob is removed before its data is stored. The data is cleared before the mob is spawned. A second
  release with empty data does nothing.

Mana: 50 + 10 per level *(builder's call)*. Cooldown: 20 s *(builder's call)*, counted from the end of stasis or carry.

### Abyssal Discord

*Rarity Epic, instant.*

**The wave.**

- Radius 8 / 10 / 12 around the caster.
- Madness lasts 8 / 11 / 14 s.
- *Builder's call:* the wave is centred on the caster, not the aimed point. The user allowed either.
- **Immune:** bosses (`c:bosses`, Warden), invulnerable entities, and the caster's allies.
- **Other players** (PvP) get only Darkness for 3 s, with no loss of control. This excludes the caster and their allies
  by team.

**Abyssal Madness** (a new harmful mob effect).

- **On application:**
  - `setTarget(null)`;
  - Brain memories `ATTACK_TARGET` and `ANGRY_AT` are cleared. This matters for piglins, brutes and hoglins.
- **Speed:** movement and attack speed +20% / +25% / +35%.
  - *Builder's ruling:* vanilla mobs ignore the attack-speed attribute, because melee uses a fixed 20-tick interval.
  - So the attack bonus is applied by shortening the mob's melee cooldown: an accessor on `MeleeAttackGoal`, and the
    attack interval for brain-driven mobs.
  - The movement bonus is an attribute modifier.
- **Targeting:** a priority-0 goal plus a `LivingChangeTargetEvent` filter.
  - Valid targets: any living `Mob` within 14 blocks, except itself, the caster, and the caster's allies (pets, golems,
    summons).
  - Priority 1: the nearest other mad mob.
  - Priority 2: the nearest hostile or neutral mob.
- **Friendly fire:** a mad mob ignores `isAlliedTo` with other mobs, so raid members and bastion piglins hurt each other.
- **Peaceful mobs** with no attack panic and run around.
- **Creepers:** a mad creeper explodes with `Level.ExplosionInteraction.NONE`, so no blocks break. Its blast is sculk
  damage to the mobs around it.
- **Provocation:** if the caster directly hits a mad mob, Madness is removed from that mob and it turns on the caster.
  This exception overrides "never targets the caster".

**Death burst** (a mob dies with Madness).

- Radius 3.5 / 4.5 / 5.5.
- Damage `(4 / 6 / 8 + 12% of the dead mob's maxHealth)`, capped at **20**, scaled by eldritch spell power.
- Eldritch magic damage. It breaks no blocks and does not remove drops or XP. It never hurts the caster or their allies.
- **Chain infection:**
  - Living mobs in the burst either get +2 s on their current Madness, or are infected for 4 s.
  - A generation flag on the effect allows at most **one jump** from the original cast.
  - An infected mob is generation 1, and its death burst does not infect.

Mana: 70 + 10 per level *(builder's call)*. Cooldown: 30 s *(builder's call)*.

### Umbral Siphon

*Rarity Rare, instant. Implemented as a stationary `UmbralSiphonEntity` at the cast point.*

**The zone.** Radius 8 / 11 / 14, duration 10 / 14 / 18 s.

**Mana, calculated once at activation.**

- Sample a 3D grid with a 2-block step inside the sphere, air blocks only (about 40–80 checks).
- Light at each point: `L = max(blockLight, skyLight × k_day)`.
  - `k_day` is 1.0 by day and 0.25 at night. Thunder counts as night.
  - In the Nether and the End, `skyLight = 0`.
- `Sources` = blocks in the sphere with `lightEmission ≥ 8`: torches, lanterns, lava, glowstone.
- `ManaGain = C × (0.2 + 1.3 × L_avg / 15) + min(Sources × 8, 120)`.
  - `C` is the cast's mana cost. *Builder's call:* **C = 100**. It reproduces the user's numbers: a dark cave returns
    20%, and a bright place returns +50…+170 net.
- The mana arrives smoothly over the first 3 s, while light particles stream to the caster.
- **Scorched light:** the zone's position gets a hidden 20 s lock. A new Siphon whose centre is within the old radius
  restores no mana.
  - The spell cooldown stays 35 s (user confirmed), so the lock mostly matters against other casters.

**Inside the zone.**

- **Deepbound:** inside an active zone, `DeepboundSet.inDarkness` is true, even at noon.
- **Fog, client-only:** `ViewportEvent.RenderFog` and `ComputeFogColor` give a dense spherical fog of colour `#040B10`.
  - Other players see 4–5 blocks.
  - The caster sees 14–16 blocks, with nearby silhouettes slightly lit.
  - Along the dome's edge at the ground, a dark teal haze. Fading sparks fly from nearby torches and the sky to the
    centre.
  - The real light engine is never changed.
- **Stealth:**
  - `LivingVisibilityEvent` multiplies a player's visibility inside the zone by 0.18.
  - In `LivingChangeTargetEvent`, a mob may not pick a player inside the zone as a target from farther than
    4.5 / 4.0 / 3.5 blocks, unless that player hurt this mob in the last 4 s. The mob's existing aggro is dropped.
  - Glowing or burning on the player doubles these distances.
  - The Warden ignores all of this.

### Deep Burrow

*Rarity Epic, instant. **Recast** (ISS, 2 charges) is the manual cancel: builder's ruling for the user's "manual
cancel".*

**Burrowable blocks.**

- Tag `irons_addon:burrowable`, extendable by packs. It contains:
  - `#minecraft:base_stone_overworld`, `#minecraft:base_stone_nether`;
  - `#minecraft:dirt`, `#minecraft:sand`, `#minecraft:terracotta`;
  - gravel, clay, mud, soul sand and soul soil, end stone;
  - sandstone, sculk, calcite, dripstone block. Sandstone and terracotta stay passable (user confirmed 2026-12-06);
  - `#c:ores`.
- **Never passable**, even if tagged:
  - bedrock, obsidian, crying obsidian;
  - any block with a block entity;
  - fluids;
  - man-made building blocks such as bricks, planks and iron. These are already outside the tag.
- The cast requires standing on a burrowable block. Otherwise it fails without spending mana.

**Inside rock.**

- No gravity and no in-wall suffocation.
- The player swims in 3 axes in the look direction. Space goes up, Shift goes down.
- Speed is 0.45 / 0.55 / 0.65 of normal walking speed.
- Mobs drop their target on entry and cannot target the player while in rock (revision 1, kept).

**Mana and limits.**

- Entry: 35 / 45 / 55 mana.
- Upkeep: 18 / 15 / 12 mana/s, deducted every 5 ticks.
- Hard limit: 5 / 7 / 10 s.
- **Crack buffer:** a 1-block gap does not end the dive. The player must be out of rock for 0.5 s (10 ticks) before
  the end triggers.

**Three ways to end.**

1. **Surfacing into air**, or a manual cancel next to a cavity:
   - a short dash in the movement direction;
   - a sonic push with radius 3.5: 3 / 4 / 5 damage plus knockback to non-allies;
   - no blocks broken.
2. **Forced exit with a pocket**, when the cancel happens deep in rock or the timer ends with rock around:
   - If there is empty space within 2 blocks, the player is pushed smoothly into it.
   - Otherwise a safe pocket is carved: 1×2 blocks, or 3×3×2 at level 3 *(builder's call: the height is 2)*.
     - Only `#burrowable` blocks are removed, with no drops.
     - Each block is checked with a `BlockEvent.BreakEvent` first, so claim mods can refuse.
     - A refused break falls through to (3).
   - Penalty: +30 mana is taken, and Slowness for 1.5 s.
3. **Emergency eject**, when mana runs out in rock, a claim refuses the pocket, or the player is stuck at a
   non-passable block:
   - Search for free air straight up, up to 12 blocks. If there is solid rock above, return to the entry point
     (`entryPos`).
   - Penalty:
     - 4 / 5 / 6 magic crushing damage *(builder's call: by level)*;
     - Darkness and Weakness for 4 s;
     - the cooldown is +30%.
   - The player is guaranteed not to end up stuck in a wall.

**Anti-x-ray, client.**

- **Fog:** while the eyes are inside a burrowable block, `ViewportEvent.RenderFog` with `near 0`, `far 1.8`,
  `FogShape.SPHERE`, colour `#03080C`.
- **Vignette:** `RenderBlockScreenEffectEvent` replaces the vanilla wall overlay with a dark, translucent sculk
  vignette, with cyan veins flowing at the screen edges.
- **Echo hints:**
  - faint cyan particles on rock→air boundaries within 3–4 blocks;
  - within 1–2 blocks of lava, the screen edges pulse crimson-cyan.

Cooldown: 20 s *(builder's call)*, +30% after an emergency eject.

## Icons

Drawn by the user (16×16) and installed as `textures/gui/spell_icons/<spell id>.png`:

- `deep_burrow`;
- `umbral_siphon`;
- `abyssal_discord`;
- `stasis_cocoon`.

## Left to the builder

- Numbers marked *builder's call*, and the exact particles and sounds.
- Madness target-selection details beyond the rules above.
- Code structure: the shared ally helper, attachments, effects, mixins.
- Gametests:
  - each spell's server logic: targets, eligibility, timers, mana, every release and end path, no duplication;
  - flight grant and removal, and the reveal landing position.
- Rendering, camera and audio are checked by the user in `runClient`.
