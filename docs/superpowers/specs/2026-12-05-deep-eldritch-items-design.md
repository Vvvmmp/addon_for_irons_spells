# Deep Eldritch: items, set and Hollow Vessel. Design

Status: draft for approval. Part 1 of the Eldritch expansion. The other spells come later (Silence of the Deep, Abyssal Leech, Rift Sever).

## Why

In Iron's Spells 'n Spellbooks (ISS) Eldritch is endgame magic, and its progression is dull: you crouch through Ancient City chests and run from the Warden. The addon turns Eldritch into "forbidden knowledge of the Deep":

- you get its gear by dealing with the Warden and sculk directly;
- the gear gives strong power that other schools do not have, such as permanent immunity, at a clear price.

We extend the existing Eldritch school and do not add a new one.

## Goals

- Resources and two crafting methods:
  - Sculk Syphon and Condensed Echo;
  - a pedestal ritual that makes the Deepbone Ingot and the Awakened Manuscript.
- The Deepbound full set, six pieces with a set passive called Dissolution:
  - 4 armor pieces;
  - the Echo of the Deep amulet;
  - the upgraded Ancient Codex.
- The Corrupted Upgrade Orb.
- The Hollow Vessel spell, which summons a decoy double.
- Every new item has an animated icon in the style of the Ancient Codex. *In this work icons are static ISS placeholders; animation (`.mcmeta`) comes with the art pass, after the user sends references.*

## Non-goals

- No staff.
- No transformations or "DNA". The Signet of the Hollow ring is dropped.
- No new magic school.
- Silence of the Deep, Abyssal Leech and Rift Sever are not in this document.
- Item icons are drawn later from the user's references. Until then, placeholders from ISS are used.

## Anti-goals

The design fails, even if everything technically works, if any of these happens:

- **A "teal electromancer".** Eldritch gear must not be just extra percentages like the other schools have.
- **Dissolution as an "immortal and also kills everything" button.** Defense and attack must stay mutually exclusive.
- **Easy farming.** Condensed Echo comes only from catching the Warden's sonic boom with the Syphon. No Warden behaviour or drop changes are needed.
- **Grind.** The amount of Echo for the set must stay around 15–20 hits, not a hundred.
- **Visual noise.** Not everything should be Warden-teal. The base palette is bone, dark cloth and the grey smoke of Abyssal Shroud. Teal is reserved for accents.

## Constraints

- **Platform:** Minecraft 1.21.1, NeoForge, ISS 1.21.1-3.16.4, GeckoLib 4.7.5.1, Curios. Mod id `irons_addon`, package `dev.ironsaddon`.
- **Arcane Anvil:** recipes are hard-coded in ISS with two slots, so it cannot take custom recipes. That is why we use a ritual.
- **Curios slots:** necklace 1, ring 2, spellbook 1. The amulet takes the only necklace slot, so it absorbs the role of the Vibrational Lens from the original design.
- **Recipes from other mods:** they only load when that mod is present (condition `neoforge:mod_loaded`).
- **Verification:** `./gradlew build` and `./gradlew runGameTestServer`. The current baseline is the Mimicry gametests (40 `@GameTest` methods in `EldritchMimicryGameTests`). Visuals are checked by eye in `runClient`.

## Approaches

### 1. Crafting Deepbone and the manuscript

- **(a) Arcane Anvil.** Ruled out: it cannot take custom recipes.
- **(b) Crafting table.** Simple, but it breaks the "forbidden knowledge" idea.
- **(c) Pedestal ritual over a Sculk Catalyst, powered by kills.** **Chosen by the user.** It reuses the ISS pedestal block and the vanilla catalyst, and it makes you fight.

### 2. Armor model

- **(a) Vanilla flat armor layer.** It cannot represent torn cloth, ribs, a mask or animation.
- **(b) GeckoLib through `ExtendedArmorItem` from ISS.** **Chosen.** This is how all ISS armor works. A visual spike has already been built on it and checked in the game.

### 3. Strong immunity for the full set

- **(a) Permanent Abyssal Shroud.** Ruled out: its dodge is a teleport, which is awkward for a permanent effect.
- **(b) A toggle button.** Ruled out by the user.
- **(c) Always on while the set is worn, but attacking reveals you, and defense has a mana cap.** **Chosen by the user.**

## Resources

### Sculk Syphon

Crafted from Echo Shard, Sculk Sensor, copper ingots and Arcane Essence. The exact layout is up to the builder. Stack size 1.

### Condensed Echo

The Warden trial stays the only source (user's decision). Hold the Syphon in your offhand and catch the Warden's `sonic_boom`:

- **1 caught hit = 1 Condensed Echo** (user's decision; replaces the original "3 charges").
- A hit counts if it actually reached the player, or was blocked by a shield or dodged (Abyssal Shroud, Evasion). A hit fully absorbed by Dissolution does **not** count.
- The Syphon itself is not consumed.
- Whether the hit itself goes through is unchanged: the player still needs Shroud, a shield or a totem.
- No extra world loot for this set: what is needed from the Ancient City (Disc Fragment, Ancient Knowledge Fragment) is already in the recipes.
- Target budget: about 15–20 caught hits for the full set without orbs.

### Ritual (Deepbone Ingot, Awakened Manuscript)

**Structure:**

- An ISS pedestal stands on top of a Sculk Catalyst. This is the center.
- Four ISS pedestals stand around it on the sides, at a distance chosen by the builder (for example, 2 blocks along the cardinal directions).
- Ingredients go on the pedestals. Pedestal ingredients are not consumed until the ritual completes.

**Power:**

- The ritual is powered by XP from mobs that **the player** kills within 8 blocks of the center.
- Other kinds of XP do not count: bottles, ore, smelting.
- 150 XP completes the ritual. This number comes from the original design.

**Result:**

- When it completes, the center item is replaced by the result and the side items are consumed.
- Particles and the catalyst's sound play.
- Progress resets if the items are changed.

**Recipes:**

| Result | Center | Sides (4) |
|---|---|---|
| Awakened Manuscript | Eldritch Manuscript | Condensed Echo, Cinder Essence, Disc Fragment 5, Ancient Knowledge Fragment |
| Deepbone Ingot | Netherite Ingot | Bone Block ×2, Echo Shard ×2 *(draft, builder's call; no Condensed Echo, the ritual is gate enough)* |

**What the Awakened Manuscript is for** (from the original design): it opens the addon's spells for learning, the way the ordinary Eldritch Manuscript opens ISS Eldritch spells; the old manuscript does not see them. Hollow Vessel is learned through it. *Builder: look at how ISS learns Eldritch spells via the manuscript and hook in there.*

Recipes should be data-driven, a custom recipe type in `data/irons_addon/recipe/`, so they can be added without code.

### Deepbound Weave (intermediate)

A shaped craft from Mithril Weave, Condensed Echo, Dragonskin and Echo Shard. The exact layout is up to the builder.

## Deepbound set

### Armor: Deepbound Mask, Robe, Leggings, Boots

**Stats, per piece:**

- defense: same as netherite battlemage armor in ISS (`NETHERITE_BATTLEMAGE`), plus 2 toughness;
- +150 max mana;
- +5% Eldritch power;
- another +5% Eldritch power in the dark: block light ≤ 7 at the player's position, or while affected by Darkness. The dark condition comes from the original design.

There is no cooldown reduction.

**Recipes:**

- Deepbound Weave and Deepbone Ingot in the vanilla shape of each armor piece.
- The Mask also takes a Dead King Phylactery Shard (`irons_spellbooks`).
- The layout is up to the builder.

**Look** (already built as the spike; the generator is described below):

- Torn dark cloth that only partly covers the skin and fades into grey smoke.
- Bone ribs and sternum on the chest, a spine on the back, flat bone pauldrons.
- A narrow eyeless bone mask from the brow to the upper lip: front only, on a leather strap, with a sculk crack.
- No helmet, no tendrils, no cape.
- The souls behind the ribs and the marks on the wraps glow in the dark with the Warden's double heartbeat. This is the glow layer `RenderType.eyes`.
- The cloth flaps on the belt and the strips on the hips move with the player's steps. This is computed in the renderer from leg rotation and walk speed.
- Sleeves narrow for slim (Alex) skins.

### Book: the upgraded Ancient Codex

Recipe:

```
W E W
D C D
W F W
```

- W: Deepbound Weave
- E: Condensed Echo
- D: Deepbone Ingot
- C: Ancient Codex (`irons_spellbooks:netherite_spell_book`)
- F: Disc Fragment 5

Spells are carried over from the Codex.

Stats: 12 slots, +200 mana, +20% cooldown reduction, +10% Eldritch power. The name is up to the builder (for example, "Codex of the Deep").

### Amulet: Echo of the Deep

Recipe:

```
E S E
H A H
E D E
```

- E: Condensed Echo
- S: Nether Star
- H: Heart of the Sea
- A: Amulet of Concentration
- D: Deepbone Ingot

Necklace slot. No stats.

Effects:

- **Concentration:** long casts cannot be interrupted. Same as the ISS Amulet of Concentration.
- **Echo-vision** (only while affected by Darkness; it is not a permanent wallhack): instead of the Darkness blindness, the world stays dim, and creatures making sound within 24 blocks are outlined in teal through walls.
- **Silence:** the player's steps and landings do not trigger Sculk Sensors, Shriekers or the Warden.

### Set passive: Dissolution

Active while **all 6 pieces** are worn: 4 armor pieces, the amulet in the necklace slot, and the book in the spellbook slot.

**Dissolved (default state):**

- Immune to all damage except void, `/kill` and starvation.
- Max mana is limited to 400.
- Mana regeneration is −50%.

**Revealed:**

- Triggered by any damage whose source is the player (user's decision): melee, projectiles (including ones fired before dissolving), spells, damage over time and zones, summons and tamed pets. Also triggered by casting any spell except the exceptions below.
- Lasts ~4 s, and the timer restarts on each new attack.
- The player is vulnerable as usual, with full max mana and normal regeneration.

**Returning to dissolved:** mana above 400 burns off.

**Exceptions:** casting Hollow Vessel and its explosion do not reveal the player.

There must be a visual difference between the states. The proposal is smoky semi-transparency plus Shroud particles while dissolved. The details are up to the builder.

## Corrupted Upgrade Orb

- A data-driven ISS orb type: `data/irons_addon/irons_spellbooks/upgrade_orb_type/eldritch.json`.
- Effect: `irons_spellbooks:eldritch_spell_power`, +0.05, `add_multiplied_base`.
- No downsides.
- Recipe: Upgrade Orb + 4 Echo Shard + 4 Condensed Echo (shapeless or shaped, builder's call).

## Hollow Vessel (spell)

- Eldritch school, Legendary rarity, 3 levels.
- Summons a double of the player at the cast position:
  - it looks like the player's skin, cracked with sculk and semi-transparent;
  - it does not move and does not attack.
- Mobs within 16 blocks switch their target to it.
- Only one double at a time. A new cast replaces the old one.

**Health and lifetime by level:**

| Level | Health | Lifetime |
|---|---|---|
| 1 | 20 | 8 s |
| 2 | 40 | 12 s |
| 3 | 60 | 16 s |

**Explosion:**

- When the double dies or its lifetime ends, it releases an echo explosion.
- The explosion deals area Eldritch damage and applies a short Darkness.
- The more hits the double took, the stronger the explosion.
- Base numbers, radius and scaling are up to the builder, measured against ISS Sonic Boom: 20 + 8 per level.

Mana cost and cooldown are up to the builder.

## What happens to the current code

- The existing Eldritch Mimicry spell (transformation, kill progress, `morph` package, its payloads, attachments, client code and gametests) is **removed as part of this work** (user's decision). Verification is rebuilt on new gametests for the new mechanics.
- The armor spike (`DeepboundArmorItem`, `DeepboundArmorRenderer`, `AddonItems`, the geo, textures and animation) becomes the base for the armor. Its stats and recipes are added on top of it.
- The geo and textures are generated by the script `tools/gen_deepbound_armor.py` (run: `python tools/gen_deepbound_armor.py src/main/resources/assets/irons_addon`, requires Pillow).

## Left to the builder

- Exact recipe layouts for the Syphon, Weave, armor and Deepbone.
- Ritual geometry and its effects.
- Hollow Vessel numbers: mana, cooldown, explosion.
- The look of Dissolution.
- The book's name.
- The test structure: gametests on the Dissolution logic, the ritual and the Syphon, in the style of the existing 39 tests.
