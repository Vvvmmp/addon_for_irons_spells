# Dissolution Talisman: the mod shrinks to one item. Design

## Why

The user is reworking the whole mod (2026-12-06). Everything extra is removed. The mod keeps one legendary Curios
talisman. While it is worn, the player is under Dissolution, a constant effect. The logic must be rock solid: no bugs
and no stuck states.

This replaces the Deep Eldritch content of the earlier specs:

- `2026-12-05-deep-eldritch-items-design.md`
- `2026-12-05-deep-eldritch-part2-design.md`
- `2026-12-06-deep-eldritch-polish-design.md`

Dissolution's rules come from those specs and are kept unless this document says otherwise.

## Goals

1. **One item: the talisman.** It is crafted, worn in the Curios necklace slot, and while worn it applies Dissolution.
2. **Dissolution works as today, with a new trigger.**
   - Today it is triggered by the full Deepbound set. Now it is triggered by wearing the talisman.
   - It still has the revealed phase (user's choice "А").
3. **Nothing sticks.** Leaving Dissolution in any way always restores the normal player:
   - unequipping;
   - death;
   - logout and login;
   - changing dimension;
   - switching game mode;
   - a server restart.

   "Normal" means: no flight, normal flying speed, normal max mana and regeneration, mobs can target, pushing works.
4. **The cube look works.**
   - It no longer breaks up when the cursor moves.
   - The figure crouches while flying with sneak held.

## Non-goals

- No new abilities, and no balance changes to Dissolution beyond the trigger.
- No migration of removed items. Old worlds lose them on load, which is accepted by removing them.

## Anti-goals

- **A stuck state.** Examples: flight left after unequipping, a mana cap that stays, or a player invisible to others
  after reveal. This is the failure that matters most.
- **Frame drops** from the cube cloud. The rule from the polish spec stands.

## Approaches

1. **Keep today's Dissolution code and cut everything around it (chosen).**
   - Its state is already derived each tick, from "the set is worn" and "the reveal timer has run out". It does not
     depend on a remembered flag being right.
   - It has game tests, so only the trigger changes.
2. **Rewrite Dissolution from scratch around the talisman.** Rejected: slower, and it would bring back bugs that are
   already fixed.

## The talisman

- **Item.**
  - The existing `irons_addon:echo_of_the_deep` item is kept, in the Curios necklace slot, stack size 1, fire
    resistant.
  - Keeping the id means talismans already crafted survive. This is the builder's call.
  - Rarity is Epic, the highest vanilla rarity, so the name shows purple. "Legendary" in the user's words is met this
    way. This is the builder's call.
- **Name and tooltip.**
  - The name stays "Echo of the Deep" / "Эхо Глубин". This is the builder's call.
  - The tooltip is rewritten to describe Dissolution only: untouchable, flight, revealed for a moment by your own
    attack or cast.
- **Icon.** The user supplied a new 16×16 icon. It is saved as `docs/superpowers/specs/2026-12-06-dissolution-talisman-icon.png`.
  It replaces `textures/item/echo_of_the_deep.png`.
- **Recipe.**
  - Shaped crafting, 3×3, `category: equipment`.
  - Ingredients:
    - `irons_spellbooks:concentration_amulet` ×1, in the centre;
    - `irons_spellbooks:eldritch_manuscript` ×2;
    - `minecraft:nether_star` ×1;
    - `irons_spellbooks:mithril_ingot` ×2;
    - `irons_spellbooks:dragonskin` ×2;
    - `minecraft:echo_shard` ×1, the user's choice, replacing the heavy core.
  - The layout is the builder's call, symmetric where it can be.
- **Dropped from the talisman** (user: "только растворение"):
  - silent steps;
  - Darkness turned into Planar Sight;
  - uninterruptible casting (user: "убрать").

## Dissolution

**Trigger.** The player is dissolved when both of these hold:

- the talisman is in a Curios slot;
- the reveal timer has run out.

**Dissolved.** Unchanged from the earlier specs:

- Immune to all damage except void, `/kill` and starvation (the `pierces_dissolution` tag).
- Max mana is capped at 400, and mana regeneration is −50%.
- Creative-style flight at about 60% of creative speed.
- Mobs do not pick the player as a target. Those targeting the player drop the target when the player dissolves.
  The Warden and `c:bosses` are exempt.
- No pushing or collision with entities, in either direction.
- The body is drawn as the cube cloud, for every viewer, in the inventory preview and on the first-person arm.
  Held items and the name tag are hidden.

**Revealed.** Unchanged:

- Triggered by any damage whose source is the player, or by casting any spell.
- Lasts 4 s (80 ticks). The timer restarts on each new attack.
- The player is vulnerable, with normal mana.
- On reveal the player lands:
  - The cubes stream down and the player is put on the first block below, with no fall damage.
  - Over the End void there is nothing to land on, so the player falls.
- The Hollow Vessel exception goes away with the spell.

**Unequipping (user's choice "А").** Taking the talisman off ends Dissolution exactly like a reveal, including the
landing.

Edge cases (builder's calls):

- **Landing happens only on the dissolved → not-dissolved transition, so it never happens twice.** Unequipping during
  a reveal changes nothing: the player is already revealed.
- **Re-equipping during a reveal does not restart the timer.** The player dissolves when the timer runs out.
- **What counts as worn.** The talisman counts when it is in a real Curios slot it can go into, the necklace slot.
  Cosmetic slots do not count.
- **The server decides; the client only renders.** The client follows the synced flag.

**Untouched sources.** Creative and spectator flight are never taken away. Flight from another mod's attribute
modifier is not taken away either, as today.

A player who still may fly, such as one in creative, is not landed: the landing applies only to a player who is left
without flight.

## Removed

Everything except the talisman and Dissolution goes.

- **Items:**
  - the Deepbound armour (mask, robe, leggings, boots) and its GeckoLib renderer and model;
  - Deepbound Weave, Deepbone Ingot, Condensed Echo;
  - Sculk Syphon;
  - the upgraded Ancient Codex (`deep_codex`) and the Corrupted Upgrade Orb.
- **The set logic:** `DeepboundSet`, the set bonuses, and its darkness checks.
- **The ritual:** the handler, the recipe types, and the ritual and codex-upgrade recipes.
- **All four spells:** Hollow Vessel, Stasis Cocoon, Abyssal Discord, Umbral Siphon. With them go:
  - their entities and renderers;
  - their effects, attachments, maths, payloads and tags;
  - their Eldritch-tree game test.
- **Echo of the Deep's old effects:**
  - `AmuletEffects`;
  - the concentration mixin (`AbstractSpellMixin`): the user chose to drop uninterruptible casting.
- **Mixins and accessors used only by removed code,** for example the creeper and melee-goal accessors. Each is kept if
  Dissolution still uses it.
- **Assets:** textures, models, lang keys, loot or tag entries, and icons of everything above.
- **Game tests:** those for removed features. The Dissolution, flight and maths tests are kept and switched to the
  talisman.
- **Kept:** `LegacyCleanup` (the burrow flight reset on login), for one more version as ruled before.

## Robustness

The goal is that no exit from Dissolution leaves anything behind.

- **Derived state.**
  - "Dissolved" is computed, never stored as truth.
  - The only stored values are:
    - the reveal deadline (game time);
    - the last-seen state, used only to detect the transition (to land, drop targets, and sync).
  - Modifiers are transient: flight, mana cap, regen.
- **Login sanitiser (builder's call).**
  - Flying speed and `abilities.flying` are saved with the player. So, on login, a player who is not dissolved and has
    no other flight source is put back to the default flying speed and not flying.
  - This also covers a crash while dissolved and a talisman lost while offline.
  - It extends `LegacyCleanup`.
- **Revealing damage.** What reveals the player is unchanged from part 1: the existing attribution covers melee,
  projectiles, spells, damage over time, summons and pets.
- **Every exit gets a game test.** Each checks no flight modifier, normal flying speed, no mana-cap and regen modifiers,
  mobs can target, and clients told "not dissolved". The exits:
  - unequip on the ground;
  - unequip in the air (lands);
  - death and respawn;
  - leaving and rejoining (the attachment and modifiers after a reload);
  - changing dimension;
  - creative ↔ survival while dissolved;
  - the talisman put on while already in creative flight.
- **Client sync.**
  - The dissolved flag is sent on change, on start tracking, on login, on respawn and on dimension change.
  - The client clears it on logout.
  - A missed packet must not leave a player invisible. This is the builder's call on how, for example a periodic
    resync.

## Cube look: bugs to fix

- **Cubes twitch when the camera turns** (user's report: "кубики дёргаются при повороте камеры").
  - Seen in game after two fixes: cubes turned to their quad's frame, and outer layers deduplicated.
  - The root cause is not known yet. It must be found before fixing (systematic debugging), not guessed.
  - Rotating the camera or the body by mouse must leave the figure steady.
- **No crouch in flight.**
  - While the cube figure is flying with sneak held, it is drawn in the crouching pose.
  - Vanilla does not crouch flying players.
  - Render-only, so gameplay and the hitbox are unchanged. This is the builder's call.

## Left to the builder

- The recipe layout.
- The tooltip wording.
- The client resync mechanism.
- The crouch rendering.
- Cube-look tuning once the break-up is fixed.
