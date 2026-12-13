# Backpacks, carriers, masks (worn gear)

`backpack.api.WornGear` = `BACKPACK` | `CARRIER` | `MASK`. Item: subclass `BackpackItem` (`gear()` = `BACKPACK`), `CarrierItem` (`CARRIER`) or `MaskItem` (`MASK`): `spec()` (`BackpackSpec`), `model()` (armour-frame glTF; null => not drawn). `Backpacks` = `BACKPACK` shorthands + shared holders.
- `maxSlots`: backpack / carrier 64, mask 4; source spec above => `IllegalStateException`.
- Mask: drawn as a HEAD piece (`head` bone), probe anchor `BackpackLayer.FACE`. 0 slots => no tooltip load line. Gap: mask protection.
- Filters (`respiration.api`): `RespiratorFilter` items in `MASK.source` slots. `Respiration.pass` = mean(spent ? 1 : 1 - rating); `inhale` (once / threat / tick) wears by concentration x rating split over filters; durability = ticks at full concentration; mask sync <= 1 / s or on exhaustion. Threat ids `AirThreats` (`particle`, `gas`, `battle_gas`, `nerve`, `radiation`), others free.
- Callers: tear gas `gas`; phosgene, mustard (`SKIN_SHARE` 0.5 of damage unfiltered) `battle_gas`; sarin `nerve`; NTM `HazardClass.threat` via `HazardProtection.hasProtection` (pass <= 0.5) / `damageGasMaskFilter`; radiation `inhaledShare`. Players only.
- View overlay (`armor.api.ViewOverlay`, item `ViewOverlay.Source`): `MASK.source` overlay, else HEAD item's; one drawn, first person, above `CAMERA_OVERLAYS`. Stage by `ViewOverlay.condition` (armour condition, else durability left).

## Gear hosts (`GearHost`, equipped armour + worn gear items)
- `builtIn(gear)`: slots on the host stack (`WornGear.source` = worn item, else first host with it). Not removable, not drawn; panel / probe / armour pouches as worn gear.
- `blocks(gear)` (built-in implies): `WornGear.clash` refuses wearing that gear; `refusedBy` -> `ArmorStacks.blocked` refuses / ejects the armour while that gear is worn or built in elsewhere.

## State
- Worn = attachment `wflib:worn_<gear>` (ItemStack, copyOnDeath) on any `LivingEntity`; no equipment / curio slot.
- Contents on the stack: component `wflib:<gear>_contents` (`ItemContainerContents`; per gear => one host can build in both); `wflib:backpack_locked`.
- Capability `WornGear.handler` (`wflib:<gear>`, `IItemHandler`, players): null unworn; same rules as slots.
- Death without keepInventory / stand broken => worn gear dropped with contents; corpse slots `wflib:backpack` / `wflib:carrier` / `wflib:mask` (all drawn on the corpse).
- Armour stand: right-click with gear => on (clash refused); empty main hand => mask, carrier, backpack, back to hand, before vanilla's slots.
- Sync: owner full stack; trackers contents stripped (`Worn(entity, gear, stack)` S2C); start tracking => sent for every attached gear.

## Rules (`BackpackContainer.canPlace` / `room`)
- No `BackpackItem` inside worn gear.
- `Pouch(count, accepts, armor, name)`: leading slots in order, `accepts` gates; slots past the pouches take anything.
- `Limit(matches, max, name)`: <= `max` matching stacks.
- `maxLoadKg > 0`: per-slot stack size capped so contents (wfweight kg, before `contentWeight`) <= cap.

## Carrier armour (`ArmorStacks.carrier`)
- Any living wearer. Layers = worn carrier's `ArmorProfiles` spec, then `armor` pouch items with a spec; built-in rig = pouch items only. Ahead of the chest `WornArmor`.
- `resolveSlot(CHEST)`: limb null or `torso` only. `resolveWhole`: coverage 0.25. `acute`: included.
- Wear: pouch copies -> `container.setItem`, then `WornGear.CARRIER.sync` (`WornArmor.writeBack`).
- Gap: `ArmorExposure` sustained wear skips it (TODO there).

## UI
- Key `key.wflib.backpack` (B): tap (< 6 ticks, or press + release inside a tick) = held gear -> its slot; hold = `GearWheel` of worn (not built-in) gear, key release / click over one -> inventory (full => refused). Wheel opening releases all key mappings => no tap.
- Panels left of `InventoryScreen` (hidden under recipe book) / creative inventory tab, top down mask, carrier, backpack; > 1 shown => 4 visible rows each. Slots = one `MenuSlots` group per gear (64 each), moved by scroll (Slot x/y AT), inactive while hidden. 0 slots => no panel, no probe open.
- Pouch wells tinted per pouch; empty pouch slot tooltip = pouch name.
- Shift-click: gear -> inventory; inventory -> backpack, carrier, mask, unless armour.
- Lock button => `Action(TOGGLE_LOCK, gear)`.
- Others: probe node on the drawn gear (backpack: back, carrier: chest front, mask: face; last render layer pose, <= 2 ticks old) -> `WornGear.open` -> `BackpackMenu`; locked or > `VIEW_RANGE` (4) => refused / closed.
- Op: `/wflib backpack|carrier|mask wear|lock <players>`.

## wfweight (`compat/wfweight/BackpackWeight`, priority 300 > nested 100 / MineAssault 200)
- Unit = `emptyKg + contentWeight * sum(contents)`, nested depth via `WeightViews1211.stackWeight`; host with built-in contents = other providers' weight of the stack stripped of contents + each gear's share.
- Worn gear = inventory sources.

## Inventory menu slot groups
- `core.api.MenuSlots.register(id, priority, capacity, enabled, factory, quickMove)` at startup; one mixin (`MixinInventoryMenuSlots`) appends all enabled groups.
- Index = `slots.size()` at append time per menu; resolve with `MenuSlots.range(player, id)` / `groupAt`. Hard-coded offsets FORBIDDEN.
- Order = priority desc, id. `enabled`/`capacity` MUST match client + server. Registration closes at first menu construction.
- Non-contiguous `Slot.index` => `IllegalStateException`. Creative slot packets + tracking padding cover every group.
- Group slot -> inventory 9..45; inventory -> first group whose `QuickMove.intake` > 0.
