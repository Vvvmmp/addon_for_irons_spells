# Deep Eldritch Items Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the Deep Eldritch item set:
- resources and the ritual;
- the Deepbound armor, book and amulet with the Dissolution set passive;
- the Corrupted Orb;
- the Hollow Vessel spell.

It also removes Eldritch Mimicry.

**Architecture:**
- **Items:**
  - every item is registered in `AddonItems`;
  - game rules live in small handler classes, each subscribed to the NeoForge game bus in `IronsAddon`;
  - state lives in data attachments (`AddonAttachments`).
- **Hooks into ISS:**
  - ISS public APIs where they exist: `SpellBook`, `CurioBaseItem`, `UpgradeOrbItem`, `PedestalTile`, `SpellOnCastEvent`, `MagicData`;
  - three small mixins where ISS hard-codes behaviour: concentration, the research screen spell list, and the learn packet.
- **Tests:** every behaviour is pinned by NeoForge gametests, which drive a `FakePlayer`.

**Tech Stack:**
- Minecraft 1.21.1 and NeoForge 21.1.268;
- ISS 1.21.1-3.16.4, GeckoLib 4.7.5.1, Curios;
- Java 21;
- Mixin, built into NeoForge, with MixinExtras.

**Spec:** `docs/superpowers/specs/2026-12-05-deep-eldritch-items-design.md`

## Global Constraints

- **Build environment:** `export JAVA_HOME=/opt/homebrew/opt/openjdk@21`.
- **Build:** `./gradlew build`.
- **Tests:** `./gradlew runGameTestServer --console=plain`. Pass bar: `All N required tests passed` with no failures.
- **Not a git repo.** There are no commit steps. The checkpoint at the end of each task is a green build plus green gametests. Commit only if the user asks.
- **Code style:**
  - mod id `irons_addon`, package `dev.ironsaddon`, resource ids via `IronsAddon.id(path)`;
  - attribute modifier ids are `IronsAddon.id(...)`, one fixed id per modifier.
- **Language:** every user-visible string gets keys in both `en_us.json` and `ru_ru.json`.
- **Recipes:**
  - ingredients from mods other than `minecraft`, `irons_spellbooks` or `irons_addon` get `"neoforge:conditions": [{"type":"neoforge:mod_loaded","modid":...}]`;
  - none are needed today, because all ingredients are vanilla or ISS.
- **Assets:**
  - item models use placeholder textures from `irons_spellbooks:item/...` or `minecraft:item/...` (`item/generated`);
  - no new item art: the user sends references later.
- **ISS item ids used:**
  - `irons_spellbooks:mithril_weave`, `dragonskin`, `arcane_essence`, `cinder_essence`, `ancient_knowledge_fragment`;
  - `irons_spellbooks:dead_king_phylactery_shard`, `upgrade_orb`, `netherite_spell_book`, `concentration_amulet`, `eldritch_manuscript`, `pedestal`.
- **Gametest template:** `irons_addon:floor_5x5`, already present.
  - Tests that need more room use `helper.setBlock` around it, or a new structure.
  - Test classes are `@GameTestHolder(IronsAddon.MODID)` and `@PrefixGameTestTemplate(false)`.

## Review Focus

1. **Taking off one set piece while dissolved** (or the amulet or book from Curios):
   - the mana cap and the regen penalty disappear on the next tick;
   - the player becomes damageable.
   - Pinned in Task 6: `dissolutionEndsWhenPieceRemoved`.
2. **Relog or death while dissolved:**
   - no permanent max-mana loss: the modifiers are transient and are recomputed every tick;
   - the reveal timer does not survive death.
   - Pinned in Task 6: `capModifierIsTransient`.
3. **Ritual items swapped mid-progress:**
   - the accumulated XP resets;
   - a ritual never completes with the wrong items.
   - Pinned in Task 3: `ritualProgressResetsWhenItemsChange`.
4. **Hollow Vessel owner dies or leaves:**
   - the double is removed without exploding;
   - mobs stop being forced onto it.
   - Pinned in Task 8: `vesselVanishesWithoutOwner`.
5. **Syphon in the main hand, or Echo from non-Warden sonic damage:** the player gets no Echo.
   - Pinned in Task 2: `syphonNeedsOffhand`.

---

## File Structure

```
src/main/java/dev/ironsaddon/
  IronsAddon.java                  modify: register new registries + handlers, drop morph wiring
  client/IronsAddonClient.java     modify: drop morph wiring; register HollowVessel renderer
  client/DeepboundArmorRenderer.java   keep (spike)
  client/HollowVesselRenderer.java     create
  item/DeepboundArmorItem.java     modify: +toughness container
  item/SculkSyphonItem.java        create
  item/AwakenedManuscriptItem.java create
  item/DeepCodexItem.java          create (SpellBook subclass, only for stats/identity)
  item/EchoOfTheDeepAmulet.java    create (CurioBaseItem subclass)
  deep/DeepboundSet.java           create: set queries + dark power bonus
  deep/Dissolution.java            create: set passive (state, cap, immunity, reveal)
  deep/EchoCatcher.java            create: Syphon → Condensed Echo
  deep/AmuletEffects.java          create: silence + echo-vision
  ritual/RitualRecipe.java         create: recipe + serializer
  ritual/RitualHandler.java        create: XP capture + completion
  ritual/CodexUpgradeRecipe.java   create: shaped recipe that keeps the Codex's spells
  spells/HollowVesselSpell.java    create
  entity/HollowVesselEntity.java   create
  registry/AddonItems.java         modify
  registry/AddonSpells.java        modify
  registry/AddonAttachments.java   rewrite (morph attachments out, new ones in)
  registry/AddonRecipes.java       create
  registry/AddonEntities.java      create
  mixin/AbstractSpellMixin.java            create (concentration)
  mixin/EldritchResearchScreenMixin.java   create (hide addon spells)
  mixin/LearnSpellPacketMixin.java         create (refuse addon spells)
  gametest/TestSupport.java        create (shared helpers, moved out of the Mimicry tests)
  gametest/DeepItemsGameTests.java create
  gametest/DissolutionGameTests.java create
  gametest/RitualGameTests.java    create
  gametest/HollowVesselGameTests.java create
DELETE: morph/*, network/*, particle/*, registry/AddonParticles.java, spells/EldritchMimicrySpell.java,
        client/{ClientFormPowers,ClientKnowledge,ClientMorphHandler,FormProgressToast,FormRender,MorphPixelParticle}.java,
        gametest/EldritchMimicryGameTests.java, resources: particles/morph_pixel.json, textures of morph_pixel,
        data/irons_addon/tags/entity_type/mimicry*, mimicry lang keys
resources:
  irons_addon.mixins.json (src/main/resources), META-INF template: [[mixins]] entry
  data/irons_addon/recipe/*.json, data/irons_addon/irons_spellbooks/upgrade_orb_type/eldritch_power.json
  data/irons_addon/tags/damage_type/pierces_dissolution.json
  data/curios/tags/item/necklace.json, data/curios/tags/item/spellbook.json
```

---

### Task 1: Remove Mimicry, shared test support, armor stats

**Files:**
- Delete: the files listed under DELETE above. Remove their registrations from `IronsAddon`, `IronsAddonClient`, `AddonSpells` and `AddonAttachments`, and their keys from both lang files.
- Create: `gametest/TestSupport.java`.
- Modify: `item/DeepboundArmorItem.java`.
- Create: `gametest/DeepItemsGameTests.java`.

**Interfaces:**
- Produces, all `public static` in `TestSupport`:
  - `String FLOOR = "floor_5x5"`;
  - `void ensureIronsSpellConfig(GameTestHelper)`, moved verbatim from the Mimicry tests;
  - `ServerPlayer fakePlayer(GameTestHelper)`: a `FakePlayer` added to the level at relative (0.5, 2, 0.5), moved from `caster(...)`, without learning anything;
  - `void equipFullArmor(Player)`: puts the 4 Deepbound pieces in the armor slots.
- `DeepboundArmorItem` keeps its constructor `(ArmorItem.Type, Properties)`.

- [ ] **Step 1: Delete the Mimicry code and resources, and move the helpers into `TestSupport`**

  Delete the files. Then grep for `morph`, `Mimicry`, `FormKnowledge` and `MORPH_PIXEL`: no hits may remain outside `docs/`.

  The `AddonAttachments` class stays as an empty `DeferredRegister`. Later tasks add to it.

- [ ] **Step 2: Write the failing test `armorPieceStats` in `DeepItemsGameTests`**

  ```java
  @GameTest(template = TestSupport.FLOOR)
  public static void armorPieceStats(GameTestHelper helper) {
      ServerPlayer p = TestSupport.fakePlayer(helper);
      double toughness = p.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
      double mana = p.getAttributeValue(AttributeRegistry.MAX_MANA);
      double power = p.getAttributeValue(AttributeRegistry.ELDRITCH_SPELL_POWER);
      p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(AddonItems.DEEPBOUND_ROBE.get()));
      helper.assertValueEqual(p.getAttributeValue(Attributes.ARMOR_TOUGHNESS) - toughness, 3.0 + 2.0, "toughness");  // material 3 + 2
      helper.assertValueEqual(p.getAttributeValue(AttributeRegistry.MAX_MANA) - mana, 150.0, "mana");
      helper.assertTrue(Math.abs(p.getAttributeValue(AttributeRegistry.ELDRITCH_SPELL_POWER) - power - 0.05) < 1e-6, "power");
      helper.succeed();
  }
  ```

  Interpretation (spec "Netherite-level defence +2 toughness"): the `NETHERITE_BATTLEMAGE` material keeps its own toughness of 3, and each piece adds +2 on top.

- [ ] **Step 3: Run the tests and confirm this one fails**

  Run: `./gradlew runGameTestServer --console=plain`

  Expected: `armorPieceStats` fails on "toughness", with only 3 added.

- [ ] **Step 4: Implement the extra toughness**

  In `DeepboundArmorItem`, add `new AttributeContainer(Attributes.ARMOR_TOUGHNESS, 2, ADD_VALUE)` to the `super(...)` call.

- [ ] **Step 5: Run the build and tests again**

  Run: `./gradlew build && ./gradlew runGameTestServer --console=plain`

  Expected: `All 1 required tests passed`.

---

### Task 2: Resources, Syphon and Condensed Echo

**Files:**
- Create: `item/SculkSyphonItem.java`, `deep/EchoCatcher.java`.
- Modify: `registry/AddonItems.java`, `IronsAddon.java`, lang files.
- Create: item models and recipes `data/irons_addon/recipe/{sculk_syphon,deepbound_weave}.json`.
- Test: `gametest/DeepItemsGameTests.java`.

**Interfaces:**
- Produces in `AddonItems`, all `DeferredItem<Item>`:
  - `SCULK_SYPHON`: `SculkSyphonItem`, stack size 1, rarity RARE;
  - `CONDENSED_ECHO`: plain `Item`, rarity EPIC;
  - `DEEPBOUND_WEAVE`: plain `Item`, rarity EPIC;
  - `DEEPBONE_INGOT`: plain `Item`, rarity EPIC, fire resistant.
- Produces `EchoCatcher.onIncomingDamage(LivingIncomingDamageEvent)`, registered at `EventPriority.HIGHEST`.
- Consumes `Dissolution.isDissolved(Player)` from Task 6. Until then, add a stub in `deep/Dissolution.java` that returns `false`. Task 6 replaces it.

**Recipes:**
- **Syphon:** shaped.
  ```
  C E C
  E S E
  C A C
  ```
  C = `minecraft:copper_ingot`, E = `minecraft:echo_shard`, S = `minecraft:sculk_sensor`, A = `irons_spellbooks:arcane_essence`.
- **Weave:** shaped, yields 1.
  ```
  E M E
  D C D
  E M E
  ```
  M = `irons_spellbooks:mithril_weave`, D = `irons_spellbooks:dragonskin`, C = `irons_addon:condensed_echo`, E = `minecraft:echo_shard`.

- [ ] **Step 1: Write the failing tests `syphonCatchesSonicBoom` and `syphonNeedsOffhand`**

  - **`syphonCatchesSonicBoom`:**
    1. Fake player with the Syphon in `OFF_HAND`.
    2. Spawn a `Warden` with `helper.spawnWithNoFreeWill`.
    3. Call `player.hurt(player.damageSources().sonicBoom(warden), 1f)`.
    4. Assert the player's inventory contains exactly 1 `CONDENSED_ECHO` and the Syphon is still in the offhand.
  - **`syphonNeedsOffhand`:**
    1. Run the same setup with the Syphon in `MAIN_HAND`. Assert 0 Echo.
    2. Run it again with the Syphon in the offhand, but with damage `sonicBoom(player2)` where `player2` is a second fake player (the source is not a Warden). Assert 0 Echo.

- [ ] **Step 2: Run them and confirm they fail**

  Expected: both fail because the item is missing, or show 0 Echo.

- [ ] **Step 3: Implement the items, recipes, models and lang entries, then `EchoCatcher.onIncomingDamage`**

  The Echo is granted when all of these hold:
  - the victim is a `Player`;
  - the source `is(DamageTypes.SONIC_BOOM)`;
  - `source.getEntity() instanceof Warden`;
  - the offhand item is `SCULK_SYPHON`;
  - `!Dissolution.isDissolved(player)`.

  Grant it with `player.getInventory().add(...)`; if that returns false, `player.drop(...)`.

  Then play `SoundEvents.SCULK_CATALYST_BLOOM` at the player and do not touch the event. Shroud, Evasion and the shield still decide whether the hit lands: we run at HIGHEST, before them, so a dodged or blocked hit still counts.

  Tooltip key `item.irons_addon.sculk_syphon.desc`: "Hold in your offhand and survive the Warden's sonic boom to condense its echo."

- [ ] **Step 4: Run the build and tests**

  Expected: everything passes.

---

### Task 3: Pedestal ritual (Deepbone Ingot, Awakened Manuscript item)

**Files:**
- Create: `ritual/RitualRecipe.java`, `ritual/RitualHandler.java`, `registry/AddonRecipes.java`.
- Create: recipes `data/irons_addon/recipe/ritual_deepbone_ingot.json`, `ritual_awakened_manuscript.json`.
- Modify: `AddonAttachments` (add `RITUAL_XP`), `AddonItems` (add `AWAKENED_MANUSCRIPT` as a plain `Item` for now; it gets its behaviour in Task 4), `IronsAddon`.
- Test: `gametest/RitualGameTests.java`.

**Interfaces:**
- **`RitualRecipe`:**
  - `record RitualRecipe(Ingredient center, List<Ingredient> sides /* exactly 4, order-free */, ItemStack result, int experience /* default 150 */) implements Recipe<RitualInput>`;
  - `RitualInput(ItemStack center, List<ItemStack> sides) implements RecipeInput`;
  - matching: center matches, and the sides match the 4 ingredients as a bijection, in any order.
- **`AddonRecipes`:**
  - `RECIPE_TYPES` with `RITUAL`;
  - `RECIPE_SERIALIZERS` with `RITUAL` and `CODEX_UPGRADE` (Task 5).
- **`AddonAttachments`:**
  - `RITUAL_XP: DeferredHolder<AttachmentType<?>, AttachmentType<RitualProgress>>`, attached to the center `PedestalTile`;
  - `record RitualProgress(ResourceLocation recipe, int xp)`, empty = `null` recipe and 0;
  - serializable, with a codec.
- **`RitualHandler`:**
  - `static Optional<BlockPos> findRitual(ServerLevel, BlockPos around)`: the center of the nearest valid ritual within 8 blocks;
  - `static void onExperienceDrop(LivingExperienceDropEvent)`.

**Structure and layout:**
- **Center:** an `irons_spellbooks:pedestal` at P, with `minecraft:sculk_catalyst` at P.below().
- **Sides:** pedestals at P ± 2 on the x and z axes.
- **Range:** a kill counts if the dying mob is within 8 blocks of P and `event.getAttackingPlayer() != null`.
  - Scan with `BlockPos.betweenClosedStream(box ±8)`, filtering for `PedestalTile` above a catalyst.
  - Rituals are rare and kills are cheap enough. If profiling ever shows a problem, cache the positions.

**Completion:**
- **Item change:** if the matched recipe id differs from the stored one, reset the progress to (id, 0).
- **XP:** add `event.getDroppedExperience()` to the progress, then call `event.setDroppedExperience(0)`. The catalyst eats it.
- **Finish:** when xp ≥ `experience`:
  - the center gets `result.copy()`;
  - the sides get `ItemStack.EMPTY`;
  - the progress clears;
  - `ParticleTypes.SCULK_SOUL` ×20 rise from the center, and `SoundEvents.SCULK_CATALYST_BLOOM` plays.

**Recipes:**

| Recipe | Center | Sides |
|---|---|---|
| Deepbone | `minecraft:netherite_ingot` | `bone_block`, `bone_block`, `echo_shard`, `echo_shard` |
| Manuscript | `irons_spellbooks:eldritch_manuscript` | `irons_addon:condensed_echo`, `irons_spellbooks:cinder_essence`, `minecraft:disc_fragment_5`, `irons_spellbooks:ancient_knowledge_fragment` |

Both recipes need 150 XP.

- [ ] **Step 1: Write the failing tests**

  The helper `buildRitual(helper, center, sides...)` sets the catalyst, the 5 pedestals and their held items.

  - **`ritualCompletesWithKillXp`:**
    1. Deepbone layout.
    2. Fake player kills mobs next to the center: post a `LivingExperienceDropEvent` with 150 XP and that player as the attacker. Using a real zombie with `hurt(playerAttack, 1000)` is preferred if it is reliable.
    3. Assert the center holds `DEEPBONE_INGOT` and all sides are empty.
  - **`ritualIgnoresKillsWithoutPlayer`:** the same with attacker `null`. Assert the center still holds the netherite ingot.
  - **`ritualProgressResetsWhenItemsChange`:**
    1. Grant 100 XP.
    2. Swap one side to `minecraft:dirt`, then back.
    3. Grant 100 XP.
    4. Assert it is not complete, because only 100 XP counted after the reset.
  - **`ritualSidesAreOrderFree`:** the manuscript layout with the sides rotated. Assert it completes into `AWAKENED_MANUSCRIPT`.

- [ ] **Step 2: Run them and confirm they fail**

- [ ] **Step 3: Implement the recipe type, serializer, attachment, handler, JSON files and lang entries**

  Register `RitualHandler::onExperienceDrop` in `IronsAddon`.

- [ ] **Step 4: Run the build and tests**

---

### Task 4: Awakened Manuscript teaches addon spells (+ mixin setup)

**Files:**
- Create: `item/AwakenedManuscriptItem.java`.
- Create: `src/main/resources/irons_addon.mixins.json`. It must declare the package `dev.ironsaddon.mixin`, `"compatibilityLevel": "JAVA_21"`, `"mixins": [...]` and `"client": [...]`.
- Modify: `src/main/templates/META-INF/neoforge.mods.toml`, adding:
  ```toml
  [[mixins]]
  config="irons_addon.mixins.json"
  ```
- Create: `mixin/EldritchResearchScreenMixin.java` (client) and `mixin/LearnSpellPacketMixin.java` (common).
- Modify: `AddonItems`, which swaps `AWAKENED_MANUSCRIPT` to the new class with stack size 16 and rarity EPIC.
- Test: `gametest/DeepItemsGameTests.java`.

**Interfaces:**
- **`AwakenedManuscriptItem.use`:**
  - teaches the first spell in `AddonSpells.SPELLS.getEntries()` order that the player has not learned yet;
  - uses `MagicData.getPlayerMagicData(p).getSyncedData().learnSpell(spell)`;
  - consumes 1 unless the player is in creative;
  - plays `SoundRegistry.LEARN_ELDRITCH_SPELL`;
  - message `message.irons_addon.learned_spell` with the spell's display name;
  - if nothing is left to learn: `message.irons_addon.nothing_to_learn`, no item is consumed, returns `fail`.
- **Produces:** `static boolean AwakenedManuscriptItem.isAddonSpell(AbstractSpell s)`, i.e. `s.getSpellResource().getNamespace().equals(IronsAddon.MODID)`.
- **Research screen mixin:** redirects `SpellRegistry.getEnabledSpells()` inside `EldritchResearchScreen#init`, filtering out `isAddonSpell`. The ordinary manuscript must not show them.
- **Learn packet mixin:**
  - `@WrapOperation` on the `SyncedSpellData.learnSpell(AbstractSpell)` call inside `LearnSpellPacket.lambda$handle$...`, skipping the call when `isAddonSpell`;
  - if lambda targeting proves fragile, use `@Inject` at the HEAD of `handle` that cancels when the packet's spell is an addon spell;
  - this closes the server-side hole for modified clients.

- [ ] **Step 1: Write the failing tests**

  - **`awakenedManuscriptTeachesHollowVessel`:**
    1. Fake player with the manuscript in the main hand.
    2. Call `item.use(level, player, MAIN_HAND)`.
    3. Assert `isSpellLearned(AddonSpells.HOLLOW_VESSEL.get())` and that the stack count dropped by 1.
  - **`awakenedManuscriptNothingLeft`:** the spell is already learned, so `use` returns `fail` and the count is unchanged.

  `HOLLOW_VESSEL` must exist for this task. Register a minimal `HollowVesselSpell`, Eldritch and Legendary with max level 3, whose `onCast` only calls super. Task 8 fills it in.

- [ ] **Step 2: Run them and confirm they fail**

- [ ] **Step 3: Implement the item, mixin config, both mixins and lang entries**

- [ ] **Step 4: Run the build and tests**

  `runClient` smoke check (manual): open an ordinary Eldritch Manuscript. Hollow Vessel must not be listed.

---

### Task 5: Codex of the Deep (book) and Corrupted Orb

**Files:**
- Create: `item/DeepCodexItem.java`, `ritual/CodexUpgradeRecipe.java`.
- Create: recipes `data/irons_addon/recipe/{deep_codex,corrupted_upgrade_orb}.json`.
- Create: `data/irons_addon/irons_spellbooks/upgrade_orb_type/eldritch_power.json`:
  ```json
  {"amount":0.05,"attribute":"irons_spellbooks:eldritch_spell_power","containerItem":{"count":1,"id":"irons_addon:corrupted_upgrade_orb"},"operation":"add_multiplied_base"}
  ```
- Create: `data/curios/tags/item/spellbook.json` with `irons_addon:deep_codex`, if ISS books are not tagged via a class. Check ISS's own `curios/tags/item/spellbook.json` and mirror it.
- Modify: `AddonItems`, `AddonRecipes`, lang files.
- Test: `gametest/DeepItemsGameTests.java`.

**Interfaces:**
- **`DEEP_CODEX`:** `new DeepCodexItem()`, which extends `SpellBook`.
  - Constructor: `SpellBook(12, props.stacksTo(1).rarity(EPIC).fireResistant())`.
  - Attributes via `.withSpellbookAttributes(...)`:
    - `COOLDOWN_REDUCTION` 0.20, `ADD_MULTIPLIED_BASE`;
    - `MAX_MANA` 200, `ADD_VALUE`;
    - `ELDRITCH_SPELL_POWER` 0.10, `ADD_MULTIPLIED_BASE`.
  - Display name "Codex of the Deep" / "Кодекс Глубин".
- **`CORRUPTED_UPGRADE_ORB`:** `new UpgradeOrbItem(props.rarity(EPIC).fireResistant().component(ComponentRegistry.UPGRADE_ORB_TYPE, ResourceKey.create(UpgradeOrbTypeRegistry.UPGRADE_ORB_REGISTRY_KEY, IronsAddon.id("eldritch_power"))))`.
- **`CodexUpgradeRecipe extends ShapedRecipe`:**
  - `assemble` copies `ComponentRegistry.SPELL_CONTAINER` from the grid's `netherite_spell_book` into the result;
  - the serializer wraps `ShapedRecipe.Serializer`'s codecs.
- **Recipes:**
  - **Codex:**
    ```
    W E W
    D C D
    W F W
    ```
    W = `deepbound_weave`, E = `condensed_echo`, D = `deepbone_ingot`, C = `irons_spellbooks:netherite_spell_book`, F = `minecraft:disc_fragment_5`.
  - **Orb:** shaped.
    ```
    S E S
    E U E
    S E S
    ```
    S = `minecraft:echo_shard` (4), E = `condensed_echo` (4), U = `irons_spellbooks:upgrade_orb`.

- [ ] **Step 1: Write the failing tests**

  - **`codexUpgradeKeepsSpells`:**
    1. Build a `netherite_spell_book` stack whose `ISpellContainer` holds `SpellRegistry.FIREBALL_SPELL` at level 3.
    2. Make a `CraftingInput` with the recipe layout and call `recipe.assemble(...)`.
    3. Assert the result is `DEEP_CODEX` and its container has Fireball at level 3 with max 12 slots.
  - **`corruptedOrbType`:** the registry lookup of `irons_addon:eldritch_power` resolves to the `eldritch_spell_power` attribute with amount 0.05.

- [ ] **Step 2: Run them and confirm they fail**

- [ ] **Step 3: Implement**

  Note: if the ISS container rejects 12 → 12 copying because the slot count lives in the component, also set the max slots to 12. Assert that in the test.

- [ ] **Step 4: Run the build and tests**

---

### Task 6: Deepbound set: dark bonus and Dissolution

**Files:**
- Create: `deep/DeepboundSet.java`.
- Create: `deep/Dissolution.java`, replacing the Task 2 stub.
- Create: `data/irons_addon/tags/damage_type/pierces_dissolution.json` with `minecraft:out_of_world`, `minecraft:generic_kill`, `minecraft:starve`.
- Modify: `AddonAttachments` (add `REVEALED_UNTIL: AttachmentType<Long>`, default `0L`, not serialized), `IronsAddon`.
- Test: `gametest/DissolutionGameTests.java`.

**Interfaces:**
- **`DeepboundSet`:**
  - `static int armorPieces(LivingEntity)`;
  - `static boolean hasFullSet(Player)`: 4 armor pieces, plus `ECHO_AMULET` in the Curios necklace slot (Task 7; until then compare to a stub `AddonItems.ECHO_AMULET` registered here as a `CurioBaseItem`), plus `DEEP_CODEX` in the Curios spellbook slot;
  - use `CuriosApi.getCuriosInventory(p).flatMap(i -> i.findFirstCurio(item)).isPresent()`;
  - `static boolean inDarkness(Player)`: `level.getMaxLocalRawBrightness(blockPosition()) <= 7 || hasEffect(MobEffects.DARKNESS)`;
  - `static void onPlayerTick(PlayerTickEvent.Post)`, server only, every 10 ticks: sets or removes the transient modifier `irons_addon:deepbound_dark` on `ELDRITCH_SPELL_POWER` = `0.05 × armorPieces`, `ADD_MULTIPLIED_BASE`, when `inDarkness`.
- **`Dissolution`:**
  - `static final int REVEAL_TICKS = 80`;
  - `static final double DISSOLVED_MANA_CAP = 400`;
  - `static boolean isDissolved(Player)`: `hasFullSet && level.getGameTime() >= REVEALED_UNTIL`;
  - `static void reveal(Player)`: `REVEALED_UNTIL = gameTime + REVEAL_TICKS`.
- **Event handlers:**
  - **`onPlayerTick(PlayerTickEvent.Post)`, server, every tick:**
    - **Dissolved:**
      - transient `irons_addon:dissolution_cap` on `MAX_MANA`, `ADD_VALUE`, amount `min(0, 400 − valueWithoutThisModifier)`;
      - transient `irons_addon:dissolution_regen` on `MANA_REGEN`, −0.5, `ADD_MULTIPLIED_TOTAL`;
      - if `MagicData.getMana() > 400`, call `setMana(400)`;
      - every 4 ticks, `serverLevel.sendParticles(ParticleTypes.LARGE_SMOKE, ...)` ×2 around the body. This is the grey Shroud look.
    - **Otherwise:** remove both modifiers.
  - **`onIncomingDamage(LivingIncomingDamageEvent)`, `EventPriority.HIGH`:**
    1. **Immunity:** if the victim is a dissolved player and the source is not `is(tag pierces_dissolution)`, call `setCanceled(true)` and return.
    2. **Reveal:** `Player attacker = attributedPlayer(source)`. If non-null and not the victim, call `reveal(attacker)`.
  - **`static @Nullable Player attributedPlayer(DamageSource)`:**
    - take `source.getEntity()`;
    - a `Player` is returned as is;
    - an `IMagicSummon` resolves to its `getSummoner()`;
    - an `OwnableEntity` resolves to its `getOwner()`;
    - a `HollowVesselEntity` (Task 8) returns `null`; until then skip that check.
  - **`onSpellCast(SpellOnCastEvent)`:** reveal the player unless `getSpellId()` equals `AddonSpells.HOLLOW_VESSEL.getId().toString()`.

Projectiles fired before dissolving reveal on hit, because their owner is the player. Damage over time and zones reveal through `source.getEntity()`.

- [ ] **Step 1: Write the failing tests in `DissolutionGameTests`**

  The helper `fullSet(player)` equips the armor, then inserts the amulet and codex through `CuriosApi...getStacksHandler("necklace" / "spellbook").getStacks().setStackInSlot(0, ...)`.

  - **`dissolvedIgnoresDamage`:** `hurt(damageSources().generic(), 10)` → health unchanged.
  - **`dissolvedStillDiesToVoidKillStarve`:** for each of `fellOutOfWorld()`, `genericKill()`, `starve()`, health drops.
  - **`dissolvedManaCapped`:** set mana 1000, tick 2 → max mana ≤ 400 and mana ≤ 400. Regen: `MANA_REGEN` value is 0.5 × the base.
  - **`attackReveals`:**
    1. Spawn a zombie.
    2. `zombie.hurt(damageSources().playerAttack(player), 1)`.
    3. Assert `!isDissolved`, then `player.hurt(generic, 4)` lowers health.
    4. After 81 ticks (`helper.runAfterDelay`), `isDissolved` again.
  - **`petAttackReveals`:** a tamed wolf (`wolf.tame(player)`) deals `mobAttack(wolf)` to a zombie → the player is revealed.
  - **`hollowVesselCastDoesNotReveal`:** post a `SpellOnCastEvent` with Hollow Vessel's id → still dissolved. A Fireball id → revealed.
  - **`revealGivesFullMana`:** when revealed, `MAX_MANA` has no `dissolution_cap` modifier.
  - **`dissolutionEndsWhenPieceRemoved`:** clear the necklace slot, tick 1 → not dissolved, and both modifiers are gone.
  - **`capModifierIsTransient`:** the modifier is added with `addTransientModifier`, so `AttributeInstance.save()` contains no `irons_addon:dissolution_cap`.
  - **`darkBonus`:**
    1. Full armor (amulet and book not needed).
    2. Darkness effect, tick 10 → `ELDRITCH_SPELL_POWER` includes modifier `deepbound_dark` = 0.20.
    3. Remove Darkness at light 15 (place the test with a light block, or rely on daylight in the template) → the modifier is gone.

- [ ] **Step 2: Run them and confirm they fail**

- [ ] **Step 3: Implement `DeepboundSet` and `Dissolution`, and register their handlers in `IronsAddon`**

- [ ] **Step 4: Run the build and tests**

---

### Task 7: Echo of the Deep amulet (concentration, silence, echo-vision)

**Files:**
- Create: `item/EchoOfTheDeepAmulet.java`, `deep/AmuletEffects.java`, `mixin/AbstractSpellMixin.java`.
- Create: `data/curios/tags/item/necklace.json` with `irons_addon:echo_of_the_deep`.
- Create: recipe `data/irons_addon/recipe/echo_of_the_deep.json`.
- Modify: `AddonItems` (replace the Task 6 stub; the field name stays `ECHO_AMULET`, id `echo_of_the_deep`, stack size 1, rarity EPIC, fire resistant), the mixin config, `IronsAddon`, lang files.
- Test: `gametest/DeepItemsGameTests.java`.

**Interfaces:**
- **`AbstractSpellMixin`:** `@Inject(method = "canBeInterrupted", at = @At("HEAD"), cancellable = true)` → `setReturnValue(false)` when `AddonItems.ECHO_AMULET.get()` `isEquippedBy(player)`.
- **`AmuletEffects.onGameEvent(VanillaGameEvent)`:** cancel when all hold:
  - the cause is a `Player` wearing the amulet;
  - the event is `GameEvent.STEP`, `GameEvent.HIT_GROUND`, `GameEvent.SWIM` or `GameEvent.SPLASH`.
- **`AmuletEffects.onPlayerTick(PlayerTickEvent.Post)`**, server only, every 10 ticks: if the wearer has `MobEffects.DARKNESS`:
  - remove it;
  - add `MobEffectRegistry.PLANAR_SIGHT` for 60 ticks, ambient, no particles, no icon.

  Why this reuses ISS: Planar Sight is ISS's own echolocation. It gives a dim fog and teal-violet outlines on living entities through walls, through ISS's client mixins. The rest of the spec's "24 blocks, sound-making only" filter is not reproduced exactly: ISS outlines all living entities within 18 blocks vertically. This is a deliberate simplification. Mention it to the user at hand-off.
- **Recipe:**
  ```
  E S E
  H A H
  E D E
  ```
  E = `condensed_echo`, S = `minecraft:nether_star`, H = `minecraft:heart_of_the_sea`, A = `irons_spellbooks:concentration_amulet`, D = `deepbone_ingot`.

- [ ] **Step 1: Write the failing tests**

  - **`amuletPreventsInterruption`:** with the amulet in the necklace slot, `SpellRegistry.getSpell(<any LONG cast ISS spell, e.g. "irons_spellbooks:blaze_storm"... pick a LONG one via getCastType()>).canBeInterrupted(player)` is false; without the amulet it is true.
  - **`amuletSilencesSteps`:** `VanillaGameEvent` posted for `GameEvent.STEP` with the wearer as the cause → `isCanceled()`; with a non-wearer → not canceled.
  - **`amuletTurnsDarknessIntoEchoVision`:** the wearer gets Darkness, tick 10 → no Darkness, has `PLANAR_SIGHT`.

- [ ] **Step 2: Run them and confirm they fail**

- [ ] **Step 3: Implement**

- [ ] **Step 4: Run the build and tests**

  Manual `runClient` check: near a Warden, with the amulet on, the screen does not go black and mobs are outlined.

---

### Task 8: Hollow Vessel spell and entity

**Files:**
- Modify: `spells/HollowVesselSpell.java`, from the Task 4 stub.
- Create: `entity/HollowVesselEntity.java`, `registry/AddonEntities.java`, `client/HollowVesselRenderer.java`.
- Modify: `AddonAttachments` (add `VESSEL: AttachmentType<Optional<UUID>>`, transient), `Dissolution.attributedPlayer` (return `null` for the vessel), `IronsAddon`, `IronsAddonClient`, lang files.
- Test: `gametest/HollowVesselGameTests.java`.

**Interfaces:**
- **`HollowVesselSpell`:**
  - `CastType.INSTANT`;
  - min rarity LEGENDARY, max level 3;
  - school `SchoolRegistry.ELDRITCH_RESOURCE`;
  - cooldown 30 s;
  - mana `baseManaCost = 60`, `manaCostPerLevel = 10`;
  - spell power: `baseSpellPower = 8`, `spellPowerPerLevel = 4` (12/16/20). This is the explosion's base damage.
- **`static float health(int level)`:** 20 × level → 20/40/60.
- **`static int lifetimeTicks(int level)`:** (4 + 4 × level) × 20 → 8/12/16 s.
- **`onCast`:**
  - discard the caster's previous vessel silently, with no explosion;
  - spawn a new one at the caster's position and rotation;
  - record its UUID in `VESSEL`.
  - It does not reveal: excluded in Task 6.
- **`HollowVesselEntity extends PathfinderMob`:**
  - no AI goals, `setNoAi(true)`;
  - invulnerable to fall damage and drowning;
  - pushable = false.
  - **Fields:** owner UUID, lifetime, hits absorbed, explosion damage. These sync to clients through the owner UUID for the skin.
  - **`static HollowVesselEntity create(ServerLevel, ServerPlayer owner, int level, float explosionDamage)`.**
  - **Each tick:**
    - if the owner is absent, dead or in another dimension → `discard()`, no explosion;
    - every 10 ticks, every `Mob` that is an `Enemy` within 16 blocks gets `setTarget(this)`;
    - when the lifetime is over → `explode()`.
  - **`hurt`:** `hitsAbsorbed++`; on death → `explode()`.
  - **`explode()`:**
    - deals `explosionDamage × min(1.5, 0.5 + 0.1 × hitsAbsorbed)` within radius 5 to every `LivingEntity` except the owner and the owner's allies (`isAlliedTo`);
    - damage source: `spell.getDamageSource(this, owner)` (Eldritch);
    - applies `MobEffects.DARKNESS` for 60 ticks;
    - particles: `SCULK_SOUL` and `SONIC_BOOM` ×1; sound `SoundEvents.WARDEN_SONIC_BOOM` at volume 0.6;
    - then `discard()`.
- **`Dissolution.attributedPlayer`:** returns `null` when `source.getEntity()` or `source.getDirectEntity()` is a `HollowVesselEntity`.
- **`AddonEntities.onChangeTarget(LivingChangeTargetEvent)`:** if the new target is a player who has a live vessel within 16 blocks of the mob, set the new target to the vessel.
- **Renderer:**
  - `HumanoidMobRenderer`-style, with `PlayerModel` (slim per the owner's skin) and the owner's skin texture from `Minecraft.getInstance().getSkinManager()`;
  - render type `RenderType.entityTranslucent`, alpha 0.55;
  - plus a second pass with an `irons_addon:textures/entity/hollow_vessel_cracks.png` overlay: 64×64, a sculk-crack pattern, generated by a small script in `tools/` next to the armor generator.

- [ ] **Step 1: Write the failing tests**

  - **`vesselStatsByLevel`:** `health(1..3) == 20/40/60` and `lifetimeTicks(1..3) == 160/240/320`.
  - **`vesselTakesAggro`:**
    1. Zombie targeting the player.
    2. Cast level 1: call `spell.onCast(level, 1, player, CastSource.SPELLBOOK, magicData)`.
    3. After 11 ticks, `zombie.getTarget()` is the vessel.
  - **`oneVesselAtATime`:** cast twice → exactly 1 `HollowVesselEntity` in the area.
  - **`vesselExplodesOnExpiry`:**
    1. Level 1, with a zombie at 2 blocks with its AI frozen.
    2. Wait 161 ticks.
    3. The zombie's health drops and it has Darkness. The owner standing at 2 blocks is untouched.
  - **`explosionScalesWithHits`:** two vessels with equal damage. Hit one 5 times (`hurt(generic, 0.01f)`), then compare the damage dealt to identical zombies → the hit one deals more.
  - **`vesselVanishesWithoutOwner`:** remove the owner (`player.discard()`), tick 2 → the vessel is gone and the nearby zombie took no damage.
  - **`vesselDoesNotRevealDissolved`:** with the full set dissolved, cast, then the explosion damages a zombie → `isDissolved` is still true.

- [ ] **Step 2: Run them and confirm they fail**

- [ ] **Step 3: Implement the spell, entity, registration, renderer, texture script and lang entries**

  Lang entries: spell name and description, and the entity name.

- [ ] **Step 4: Run the build and tests**

  Manual `runClient` check:
  - the double looks like the player's skin, semi-transparent, with cracks;
  - mobs go for it;
  - the explosion is audible and visible.

---

### Task 9: Final pass

- [ ] **Step 1:** Grep the lang files for every new `item.irons_addon.*`, `spell.irons_addon.*` and `entity.irons_addon.*` id in both languages. No keys may be missing.

  Run: `python3 -c` with a small script that compares the key sets of `en_us.json` and `ru_ru.json` and lists the registered item ids from `AddonItems`.

  Expected: no differences.

- [ ] **Step 2: Run the build and tests**

  Run: `./gradlew build && ./gradlew runGameTestServer --console=plain`

  Expected: all tests pass. The count should be about 30.

- [ ] **Step 3:** Hand off to the user with a `runClient` checklist:
  - armor in the dark;
  - catching a Warden sonic boom with the Syphon;
  - the ritual;
  - the Codex recipe keeping spells;
  - the amulet near a Warden;
  - Dissolution;
  - Hollow Vessel.
