# Deep Eldritch, polish pass after the first playtest. Design

## Why

The user played the build (2026-12-06). The mechanics work. The look is too ordinary and some parts read as raw.
This pass reworks what the player sees and removes Deep Burrow.

## Goals

1. **Dissolution looks like disintegration.** A reference video shows the body falling apart into small cubes in
   the skin's colours, with the cubes trailing behind when the body moves.
2. **Mobs leave a dissolved player alone** (user's option "в").
3. **The addon's spells are learned in Iron's own Eldritch research tree.** The Awakened Manuscript is dropped.
4. **The Stasis Cocoon looks alive,** both standing and carried.
5. **Deep Burrow is removed** completely.

## Non-goals

- No rarity change. Iron's Spells always makes a spell's max level Legendary. The user saw only level-3 scrolls.
  For level 1: Hollow Vessel is Legendary, Cocoon and Discord are Epic, Siphon is Rare. Kept.
- No new spells, and no balance changes beyond goal 2.

## Anti-goals

- **A glowing tinted ghost.** The cubes take the real colours of the skin and the armour, with no teal tint
  (user's decision).
- **Frame drops.** A dissolved player in view must not cost noticeably more than a normal one.

## 1. Dissolution: voxel disintegration

**Look.**

- While dissolved, the normal body is not drawn. Instead the body is made of small cubes, about 2×2 skin pixels each.
- Each cube takes its colour from what is really drawn at that point: the skin, or the armour over it, including the
  Deepbound armour.
- The cubes hold the body's shape and pose, but each one drifts and jitters slightly.
- When the player moves, the cubes lag behind and stream as a trail, then settle back into the shape.
- A few teal sculk sparks flicker among the cubes. These are the only non-skin colour.
- **Flowing around entities (user's rule).**
  - A dissolved player passes through mobs and other entities: no push and no collision either way.
  - The cubes never overlap an entity's body. A cube that would end up inside a nearby entity's hitbox is pushed
    smoothly out to its surface.
  - So walking through a skeleton, the cube cloud parts and wraps around it, then closes again behind it.
  - This is client-side, per cube, against the hitboxes of entities within a few blocks.

**Transitions.**

- Dissolving: the body crumbles into cubes over about 0.5 s.
- Revealing: the cubes fly together into the body over about 0.3 s. Then the normal body is drawn.
- The existing landing on reveal stays: the player drops to the ground as before. During the drop, the cubes stream
  down.

**Where it shows.**

- In the world, for every viewer, including third-person view of yourself.
- In the inventory's player preview, as the same cube figure. Currently the body just disappears there, and that is
  wrong.
- First-person hand: builder's call. Showing the hand as cubes is preferred.
- Held items and the name tag stay hidden, as now.

**Approach (builder's call where not stated).**

- Render-time voxels, not world particles: they hold the pose exactly and cost no network traffic.
- The vanilla player model's cubes and the armour model's cubes are walked once per skin or armour texture. Surface
  texels become cube instances, which are cached.
- Each frame:
  - the cached instances are posed with the model's bone transforms;
  - a per-cube noise offset is added;
  - a lag offset is added from the player's recent motion.
- They are drawn in one batched buffer.
- The Deepbound armour is a GeckoLib model. Its baked bones and cubes are walked the same way.
- Other armour types with vanilla models are walked through the vanilla armour layer.

## 2. Mobs and a dissolved player

- A mob does not pick a dissolved player as a new target.
- If the player hits a mob while revealed, that mob may target and attack the player as normal, but only while the
  player stays revealed.
- When the player dissolves again, every mob targeting them drops the target.
- Does not apply to the Warden or bosses (`c:bosses`). They target as normal.
- Implemented as one more rule in the shared target listener.

## 3. Learning: Iron's own Eldritch tree (user's decision)

There is no separate manuscript. The addon's spells join the existing Eldritch research tree of the ordinary Eldritch
Manuscript.

- Iron's research screen already lists every enabled Eldritch-school spell. Today two addon mixins hide ours: the
  research-screen mixin and the learn-packet mixin. Removing them puts the 4 addon spells into the tree, learned the
  same way as Iron's own.
- **Removed:**
  - the Awakened Manuscript item, its texture, recipe and lang keys;
  - its ritual recipe `ritual_awakened_manuscript`;
  - `ManuscriptScreen`;
  - `LearnAddonSpellPayload`;
  - the two mixins;
  - `ManuscriptGameTests`, replaced by a test that the addon spells are learnable through Iron's packet.
- **Kept:** the ritual itself, for the Deepbone Ingot.
- **Cost, accepted:** the spells are no longer gated behind Condensed Echo. An ordinary Eldritch Manuscript from the
  Ancient City is enough.
- Builder's check: the tree lays out more nodes cleanly. If it does not, an addon mixin adjusts the node positions
  only.

## 4. Stasis Cocoon look

**Standing cocoon (stasis).**

- Living sculk veins wrap the mob, not a plain block-like shell.
- The veins pulse with the Warden's double heartbeat.
- The frozen mob is visible through gaps.
- Soul particles circle the cocoon, and sculk cracks creep over the ground beneath it.
- On release, the cocoon opens like petals and crumbles.

**Carried cocoon.**

- A small cocoon floats behind the caster, sways and pulses.
- A thin glowing thread joins it to the caster.
- It leaves a faint particle trail.

## 5. Removing Deep Burrow

The following are removed:

- the spell;
- the burrow package;
- its attachment and payloads;
- its mixins:
  - the client flight mixin,
  - the collision mixin,
  - the flying-speed mixin (only if used only by Burrow);
- the client fog, the vignette and the vignette texture;
- its gametests;
- its tag, lang keys and icon.

Other things that mention Burrow:

- The `burrow_flight` login cleanup is kept for one version, so players saved mid-burrow load safely.
- Stasis Cocoon's release-inside-rock rule stays, because rock can trap a release without Burrow too.
- The "no casts while burrowed" rule goes.

## Left to the builder

- Cube size, jitter amplitude and trail length, tuned in game.
- Cube deflection radius and smoothing around entities.
- Cocoon model and animation details.
