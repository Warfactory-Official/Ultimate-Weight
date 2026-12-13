# Ultimate Weight

Inventory weight, carry limits and stamina for Minecraft players, across Minecraft versions and loaders.

## Language

### Weight

**Carry capacity**:
Kilograms a player carries before **Load** reaches 1.0; config default plus **Equipment bonus** and carry modifiers.
_Avoid_: max weight, limit

**Load**:
Total inventory weight / **Carry capacity**.
_Avoid_: load percent (when meaning the ratio), fullness

**Threshold**:
A **Load** band with fixed speed and jump multipliers; the highest band reached applies.
_Avoid_: tier, stage

**Hard lock**:
Absolute weight (not relative to **Carry capacity**) at or above which pickups and transfers are refused.
_Avoid_: overweight (that is **Overweight damage**'s band), max load

**Group limit**:
Maximum count of items of one configured group a player may hold, raised by **Equipment bonus**.
_Avoid_: category cap

**Equipment bonus**:
Carry capacity, stamina or **Group limit** granted by a worn or carried item.

**Dynamic container**:
An item whose contents (and so weight) change without the item stack itself changing, e.g. a backpack.
_Avoid_: nested item (that is any item weighed with its contents)

### Effects

**Stamina**:
A per-player pool drained by sprinting and jumping, scaled by **Load**, refilled at rest.

**Exhaustion**:
**Stamina** state that blocks sprinting until stamina recovers past the recovery share.
_Avoid_: tired, out of stamina (that is stamina at zero)

**Overweight damage**:
Periodic damage while **Load** exceeds its start band; each new crossing waits a full interval.

**Effect-immune**:
Creative or spectator player: weighed and shown, never slowed, drained or damaged.

### Runtime

**Weight session**:
One server player's live weight effects and **Stamina** between join and leave.
_Avoid_: runtime, player state

**Config dialect**:
How a config file spells rules: modern (item tags, ids without metadata) or 1.12.2 (ore dictionary, `id@meta`).
