# Backpacks and carriers (worn gear)

`backpack.api.WornGear` = `BACKPACK` | `CARRIER`. Item: subclass `BackpackItem` (`gear()` = `BACKPACK`) or `CarrierItem` (`CARRIER`): `spec()` (`BackpackSpec`), `model()` (armour-frame glTF; null => not drawn). `Backpacks` = `BACKPACK` shorthands + shared holders.

## State
- Worn = player attachment `wflib:worn_<gear>` (ItemStack, copyOnDeath); no equipment / curio slot.
- Contents on the stack: component `wflib:backpack_contents` (`ItemContainerContents`); `wflib:backpack_locked`. Both gears.
- Capability `WornGear.handler` (`wflib:<gear>`, `IItemHandler`, players): null unworn; same rules as slots.
- Death without keepInventory => worn gear dropped with contents; corpse slots `wflib:backpack` / `wflib:carrier`.
- Sync: owner full stack; trackers contents stripped (`Worn(entity, gear, stack)` S2C).

## Rules (`BackpackContainer.canPlace` / `room`)
- No `BackpackItem` inside worn gear.
- `Pouch(count, accepts, armor, name)`: leading slots in order, `accepts` gates; slots past the pouches take anything.
- `Limit(matches, max, name)`: <= `max` matching stacks.
- `maxLoadKg > 0`: per-slot stack size capped so contents (wfweight kg, before `contentWeight`) <= cap.

## Carrier armour (`ArmorStacks.carrier`)
- Layers = carrier stack's `ArmorProfiles` spec, then `armor` pouch items with a spec. Ahead of the chest `WornArmor`.
- `resolveSlot(CHEST)`: limb null or `torso` only. `resolveWhole`: coverage 0.25. `acute`: included.
- Wear: pouch copies -> `container.setItem`, then `WornGear.CARRIER.sync` (`WornArmor.writeBack`).
- Gap: `ArmorExposure` sustained wear skips it (TODO there).

## UI
- Keys `key.wflib.backpack` (B), `key.wflib.carrier` (N): held -> worn; worn -> inventory (full => refused).
- Panels: backpack left of `InventoryScreen`, carrier right (both hidden under recipe book) / creative inventory tab. Slots = one `MenuSlots` group per gear (64 each), moved by scroll (Slot x/y AT), inactive while hidden. 0 slots => no panel, no probe open.
- Pouch wells tinted per pouch; empty pouch slot tooltip = pouch name.
- Shift-click: gear -> inventory; inventory -> backpack, then carrier, unless armour.
- Lock button => `Action(TOGGLE_LOCK, gear)`.
- Others: probe node on the drawn gear (backpack: back, carrier: chest front; last render layer pose, <= 2 ticks old) -> `WornGear.open` -> `BackpackMenu`; locked or > `VIEW_RANGE` (4) => refused / closed.
- Op: `/wflib backpack|carrier wear|lock <players>`.

## wfweight (`compat/wfweight/BackpackWeight`, priority 300 > nested 100 / MineAssault 200)
- Unit = `emptyKg + contentWeight * sum(contents)`, nested depth via `WeightViews1211.stackWeight`.
- Worn gear = inventory sources.

## Inventory menu slot groups
- `core.api.MenuSlots.register(id, priority, capacity, enabled, factory, quickMove)` at startup; one mixin (`MixinInventoryMenuSlots`) appends all enabled groups.
- Index = `slots.size()` at append time per menu; resolve with `MenuSlots.range(player, id)` / `groupAt`. Hard-coded offsets FORBIDDEN.
- Order = priority desc, id. `enabled`/`capacity` MUST match client + server. Registration closes at first menu construction.
- Non-contiguous `Slot.index` => `IllegalStateException`. Creative slot packets + tracking padding cover every group.
- Group slot -> inventory 9..45; inventory -> first group whose `QuickMove.intake` > 0.
