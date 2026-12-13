# Ultimate Weight API

Everything a mod needs to plug into Ultimate Weight lives in one package, `com.wf.wfweight.api`, in
the `shared` module. It has no Minecraft dependency: players and stacks cross the API as plain
`Object`s, and each loader hands you its own type (a `ServerPlayer` on modern versions, an
`ItemStack` for stacks).

| You want to | Use | Section |
|---|---|---|
| Change how much a player can carry | `ICarryModifier` | [Carry capacity](#carry-capacity) |
| Speed up or slow stamina recovery | `IStaminaModifier` | [Stamina recovery](#stamina-recovery) |
| Raise or lower an inventory group limit | `IGroupLimitModifier` | [Group limits](#group-limits) |
| Weigh an item the config cannot describe (nested contents, ammo) | `IWeightCompatProvider` | [Weight providers](#weight-providers) |
| Add support for a whole mod (worn slots, backpacks) | `@CompatPlugin` | [Compat plugins](#compat-plugins) |
| Read a stack's weight, a player's load or capacity | `WeightQueries` | [Queries](#queries) |
| Set weights from scripts | KubeJS `WeightConfig` | [KubeJS](#kubejs) |
| Fix one stack's weight directly | `uWeight` tag | [Per-stack override](#per-stack-override) |

## Getting the API

Only the 1.21.1 NeoForge build is published to a Maven repository today, as a snapshot.

```kotlin
repositories {
    maven("https://repo.warfactory.co/snapshots")
}

dependencies {
    compileOnly("com.wf.wfweight:wfweight-1.21.1-neoforge:1.0.0-SNAPSHOT")
}
```

Use `compileOnly` and declare the mod as an optional dependency in your own mod metadata. The API
classes are only on the classpath when Ultimate Weight is installed, so guard every call:

```java
if (ModList.get().isLoaded("wfweight")) {
    MyWeightHooks.register();   // the class that touches com.wf.wfweight.api
}
```

Keeping the registration in its own class means your mod still loads when Ultimate Weight is absent.

## Rules that apply to every hook

- **Register once, during setup.** The registries are append-only and have no unregister.
- **The player's own thread.** Modifiers run on the thread that ticks the player: the server thread,
  or that player's region thread under a region-threading mod. Never touch other players or shared
  world state from them. They run often: capacity and group limits on every inventory change,
  stamina every tick. Keep them cheap and allocation-free.
- **Never throw.** Return `0` for players you do not care about.
- **The player is an `Object`.** Cast it to the loader's player type, and check `instanceof` first.
- **Modifiers add up.** Every registered modifier is summed; none overrides another.

## Carry capacity

`ICarryModifier` adds kilograms to a player's carry capacity. Negative values lower it. Capacity
drives load percentage, so it moves the movement thresholds, fall damage, and stamina cost. It does
not move the hard-lock weight.

```java
CarryModifiers.register(player -> {
    if (player instanceof ServerPlayer sp && PowerArmor.isWearing(sp)) {
        return 60.0;   // kg
    }
    return 0.0;
});
```

## Stamina recovery

`IStaminaModifier` returns extra stamina regained **per tick**, as a share of the player's maximum:
`0.004` is 0.4% of the bar per tick. Negative values slow recovery or drain stamina. It applies
whether the player is resting or sprinting.

```java
StaminaModifiers.register(player ->
    player instanceof ServerPlayer sp && sp.hasEffect(MyEffects.ADRENALINE) ? 0.004 : 0.0);
```

## Group limits

Group limits cap how many items from a configured group a player may carry (see
[`CONFIGURATION.md`](./CONFIGURATION.md)). `IGroupLimitModifier` adjusts that cap per player and
per group id, and is asked once for every group being resolved.

```java
GroupLimitModifiers.register((player, groupId) ->
    "explosives".equals(groupId) && Rigs.hasBlastRig(player) ? 8 : 0);
```

## Queries

`WeightQueries` is the read side. Stacks and players are the loader's own types, passed as `Object`.
Calls return `0` before Ultimate Weight has initialised. The class exists only when the mod is
installed, so guard it like every other hook (see [Getting the API](#getting-the-api)).

```java
double kg = WeightQueries.weightOf(stack);            // whole stack, count and contents included
double load = WeightQueries.totalWeightKg(player);    // worn slots and nested contents included
double cap = WeightQueries.carryCapacityKg(player);   // modifiers included
boolean over = WeightQueries.isOverEncumbered(player);
```

## Weight providers

When a stack's weight depends on its contents or data, implement `IWeightCompatProvider`. It is
consulted before the config rules, so it can override them.

```java
public final class MyAmmoBoxProvider implements IWeightCompatProvider {
    @Override
    public OptionalDouble getUnitWeight(Object stack) {
        if (!(stack instanceof ItemStack s) || !(s.getItem() instanceof AmmoBoxItem)) {
            return OptionalDouble.empty();   // not mine: let the next provider try
        }
        return OptionalDouble.of(0.5 + AmmoBoxItem.roundCount(s) * 0.02);
    }

    @Override
    public int getPriority() {
        return 250;   // higher runs first
    }
}
```

- Return `OptionalDouble.empty()` for anything you do not recognise.
- The value is the weight of **one** item. The stack count is applied for you.
- To weigh nested stacks, call the version's `WeightViews<ver>.stackWeight(nested, depth + 1)`
  instead of summing by hand, and bound the recursion by comparing
  `WeightResolutionContext.currentDepth()` with `WeightViews<ver>.maxNestedDepth()`. Contents then
  pick up their own rules and providers.
- Results are cached by stack data, so a provider whose answer changes without the stack's data
  changing (a capability-backed backpack) must also mark the item as a
  [dynamic container](COMPATIBILITY.md#dynamic-containers).

Register with `WeightCompatRegistry.register(provider)`, or let the build do it by annotating the
class with `@CompatPlugin`.

## Compat plugins

For anything bigger than one provider (extra worn slots, backpacks that live outside the inventory,
containers whose contents change invisibly), write a `@CompatPlugin` class. The build indexes it and
the mod loads it only when the target mod is present, so referencing that mod's classes directly is
safe.

```java
@CompatPlugin(requiredMods = "mymod")
public final class MyModPlugin1211 implements IWeightCompatProvider { ... }
```

The full guide, with inventory sources, dynamic containers, and worked examples, is in
[`COMPATIBILITY.md`](./COMPATIBILITY.md).

## Views

Providers and plugins read stacks and players through small interfaces, so the same logic works on
every version.

| Interface | Gives you |
|---|---|
| `WeightStackView` | `item()`, `count()`, `data()`, `unwrap()` (the loader's stack), `resolutionDepth()` |
| `WeightItemView` | `itemId()`, `itemPath()`, `matchKeys()` (tags) |
| `WeightDataView` | `getDouble(key)` for numeric stack data |
| `WeightPlayerView` | `playerId()`, `inventory()`, `equipped()`, `carryCapacityKg()`, `handle()` (the loader's player) |

## Per-stack override

A numeric `uWeight` value in a stack's custom data fixes the weight of one item of that stack.
It beats every rule and provider, and is not configurable. Useful for loot tables and commands:

```
/give @p minecraft:stick[custom_data={uWeight:12.5}]
```

## KubeJS

On NeoForge (Forge on 1.20.1) with KubeJS installed, startup scripts get a global `WeightConfig`. Every call overrides
the matching config value, and anything you do not touch keeps its config value.

```js
// startup_scripts/weight.js
WeightConfig.setItemWeight('minecraft:stone', 2.0)
WeightConfig.setTagWeight('minecraft:planks', 0.6)
WeightConfig.setHardLockWeight(180.0)
WeightConfig.setDefaultCarryCapacity(100.0)
WeightConfig.enableOverweightDamage()
```

Calls chain, and cover item, wildcard and tag weights, carry limits, scan settings, decimals, fall
damage, and overweight damage. Run the setters you need; the `set*` names mirror the config keys in
[`CONFIGURATION.md`](./CONFIGURATION.md).

Availability: KubeJS has a 26.x build for 26.1 only.

## Availability by version

| Minecraft | Modifiers and providers | `@CompatPlugin` | KubeJS | Published to Maven |
|---|---|---|---|---|
| 1.20.1 | yes | yes | Forge | no |
| 1.21.1 | yes | yes | NeoForge | NeoForge snapshot |
| 26.1 | yes | yes | NeoForge | no |
| 26.2, 26.3 | yes | yes | no | no |

Package and class names carry a version suffix (`...1201`, `...1211`). `1211` is shared by 1.21.1
and all 26.x builds, so the 26.x code you write against is the same as 1.21.1.
