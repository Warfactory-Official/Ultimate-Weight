# Warfactory: Ultimate Weight

**Inventory weight that makes you plan your loadout, without reudant itration wating tick time**

Everything you carry has a weight. The heavier your pack, the slower you move, the lower you jump, and
the faster you tire. Overload yourself completely and you cannot pick up or move anything more until
you drop something. Backpacks, shulker boxes, drawers and other containers count what is inside them.

Built for modpacks and servers, and tuned to stay cheap even with a full inventory of nested
backpacks.

## Supported versions

| Minecraft | Loaders |
|---|---|
| 1.20.1 | Forge, Fabric |
| 1.21.1 | NeoForge, LexForge, Fabric |
| 26.1, 26.2, 26.3 | NeoForge, Fabric |

## Installing

1. Download the jar for your Minecraft version and loader.
2. Put it in `mods/`, on the server and on every client.
3. Start the game once. The config is written to `config/wfweight/`.

## What you get

### Weight
Every item has a weight in kilograms, shown in its tooltip. A stack shows both the per-item and the
full-stack weight. A small HUD next to the hotbar shows your total load.

### Load slows you down
The more of your capacity you use, the harder moving gets. With the defaults (120 kg of capacity):

| Load | Speed | Jump |
|---|---|---|
| 50% | 92% | 96% |
| 75% | 78% | 86% |
| 100% | 55% | 65% |
| 120% | 18% | 25% |

Heavy loads also make falls hurt more. At 220 kg you are hard-locked: pickups and transfers are
refused until you lighten up.

### Stamina
Sprinting and jumping spend stamina, and it comes back while you rest. A heavy load makes everything
cost more. Run out and you are exhausted until you recover.

### Containers count
A shulker box weighs what it holds, nested boxes included. Backpacks, crates, drawers and any other
container that exposes its inventory are weighed with their contents. Backpacks worn in an equipment
slot count too.

### Optional crushing damage
Turn on overweight damage and anyone far past their capacity takes damage over time. Armour does not
help. It is **off by default**.

### Made for packs
Everything is configurable: per-item weights, tags, carry capacity, movement penalties, stamina,
inventory caps per item group, and bonuses for worn gear that lets you carry more. Spectators are
exempt from weight limits, and creative players never take overweight damage.

## Compatible mods

None of these are required. Support turns on only when the mod is present.

| Mod | 1.20.1 | 1.21.1 | 26.1 | 26.2 | 26.3 |
|---|:-:|:-:|:-:|:-:|:-:|
| Curios | ✓ | ✓ | ✓ | ✓ | ✓ |
| Sophisticated Backpacks | ✓ | ✓ | ✓ | ✓ | ✓ |
| Traveler's Backpack | ✓ | ✓ | ✓ | ✓ | ✓ |
| Storage Drawers | ✓ | ✓ | ✓ | ✓ | ✓ |
| KubeJS | | ✓ | ✓ | | |
| GregTechCEu Modern | ✓ | | | | |
| Superb Warfare | ✓ | | | | |
| TACZ | ✓ | | | | |
| Tool Belt | ✓ | | | | |

An empty cell means that mod has no build for that version to integrate with, or no support yet.

Any container that exposes a standard item inventory is weighed automatically, even if it is not
listed, and vanilla shulker boxes work everywhere.

Not every integration exists on every loader. Curios, the backpack mods and KubeJS support are Forge
and NeoForge only. On Fabric you get vanilla containers, plus Storage Drawers on 26.x.

## Configuring

Edit `config/wfweight/weight_config_modern.toml`. The server's copy is authoritative: players on a
server see the server's values, and get their own file back when they disconnect.

A taste:

```toml
[limits]
defaultCarryCapacityKg = 120.0
hardLockWeightKg = 220.0

[rules.exact]
"minecraft:iron_block" = 9.0
"minecraft:shield" = 5.0

[rules.tags]
"minecraft:logs" = 2.4
"c:ingots/iron" = 0.9
```

Every option is documented in **[`CONFIGURATION.md`](./CONFIGURATION.md)**.

Modpack authors on NeoForge can also set weights from KubeJS startup scripts. See
[`API.md`](./API.md#kubejs).

## For developers

Other mods can change carry capacity, stamina recovery and group limits, weigh their own items, or
add support for a whole mod with one annotated class.

- **[`API.md`](./API.md)**: the public API, with examples, and how to depend on it.
- **[`COMPATIBILITY.md`](./COMPATIBILITY.md)**: writing compat plugins for containers, worn slots
  and backpacks.

## Building from source

You need Java 25. The Gradle wrapper does the rest.

```bash
./gradlew build                      # every version and loader
./gradlew :1.21.1:neoforge:build     # one target
./gradlew :26.3:fabric:build
```

Targets are `:<minecraft>:<loader>`, for example `:1.20.1:forge`, `:1.21.1:lexforge` or
`:26.2:neoforge`. Jars land in `versions/<minecraft>/<loader>/build/libs/`.

## License

GPLv3. See [`LICENSE`](./LICENSE).
