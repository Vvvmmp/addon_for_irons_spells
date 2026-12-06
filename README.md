# Echo of the Deep

An addon for [Iron's Spells 'n Spellbooks](https://modrinth.com/mod/irons-spells-n-spellbooks) that adds one
legendary Curios talisman: **Echo of the Deep**.

Download: [Modrinth](https://modrinth.com/mod/echo-of-the-deep-addon)

## Dissolution

While the talisman is worn in the necklace slot, you are **dissolved**: your body becomes a drifting cloud of cubes.

- **Untouchable:** immune to damage, except the void, `/kill` and starvation.
- **Unseen by mobs:** they won't target you. The Warden and bosses still can.
- **Flight** at about 60% of creative speed. Hold sneak to crouch in the air.
- **No pushing** or collision with entities.
- **The cost:** max mana is capped at 400, mana regeneration is −50%.

Any attack or spell you cast **reveals** you for 4 seconds: you become vulnerable, your mana returns to normal and
you land on the ground. Taking the talisman off ends Dissolution the same way.

## Requirements

- Minecraft 1.21.1, NeoForge 21.1.268+
- Iron's Spells 'n Spellbooks 3.16.4+
- Curios API

## Building

Requires JDK 21.

```sh
./gradlew build          # jar in build/libs/
./gradlew runGameTestServer   # game tests
```

## License

All rights reserved, see [LICENSE](LICENSE).
