# Corpses

System `corpse`, requires `ragdoll`. API `corpse.api.Corpses`. Replaces Corpse (henkelmax 1.1.13); both installed => both cancel drops, drop `corpse` from the pack. Config `wflib/corpse.toml`.

## Divergences from Corpse
- Body = death ragdoll: player's running sim handed off, else started from the rig at death (killing hit still throws it). Persisted `Body` = 11 x (pos, quat).
- Stacks remember their slot: `CorpseSlot` kinds `inventory` (index), `backpack`, `carry`, `curios` (`id/index`). Transfer: slot free => back in it, else inventory, else stays. No swap: viewer's own items never enter the corpse.
- One menu: worn row, 36 main, scrolling "Other" (curios + loose drops); no additional-items page.
- Explosion throws, AHF rounds shove (`Ragdolls.hit`); never damaged. `/kill` drops the contents.
- `attackable()` false: mobs without a player filter took the body as living prey and never let go.
- Carriable ([ragdoll.md](ragdoll.md#carry)); carried => not pickable, menu closed.
- Skeleton only when eaten by glyphids (`CorpseEntity.bitten`), never by age; no death history, `lie_on_face`, `lava_damage`, Jade tooltip.

## Capture
- `LivingDeathEvent` LOWEST uncancelled => snapshot. `LivingDropsEvent` LOWEST => every drop -> entry, `ItemStack.matches` first unclaimed snapshot stack; drops cancelled. Mods drop copies => identity match FORBIDDEN.
- keepInventory => corpse holds only what mods still drop.
- Open Persistence body killed => `Corpses.take(save, profile, body)`: every kind `take`n from the loaded save; spawn task run only after OP's save write (failed write + spawned corpse => items twice).

## Own sight (`DeathView`, API `corpse.api.client.OwnSight`)
- Passing out, lying, dying, waking = one state (grey, close, blur, deafness): user ruling, no jump between downed and dead. WFMedical only reports depth. Second fade owner FORBIDDEN: its layer vanishes with the HUD at death => picture flashes bright.
- Vanilla hurt tilt off while limp: bleeding out = many small health drops, each a kick.
- `RenderGuiEvent.Pre` LOWEST, cancelled included: other mods' effects draw first, then the darkness.
- Death: player track ends before the corpse's arrives => client holds the last head pose <= 0.5 s.
- Check: `wf_death_clips` (films with sound), `wf_death_view`.

## Own death
- Vanilla death tilt, zoom, hand, HUD replaced until the death screen: user ruling.
- Death screen swapped for a blank screen, not cancelled: cancelled => open inventory stays, tick reopens it without the cause of death.
- Client drops the dead player at tick 20: camera entity stays the player, pose from the corpse (`RagdollView.follow`).
- Dead player stays on the server 100 ticks, not 20: removal untracks every entity for them, own corpse included => camera back at standing height.

## Traps
- `CorpseSlot.take` MUST NOT sync: OP passes a connectionless `ServerPlayer`.
- Dead players not drawn (`RenderPlayerEvent.Pre`): corpse is the body from the death tick.
- Below min build height => body frozen, no void fall.
- `BackpackLayer` draws inside AHF `ArmorRenderer.begin/end`: outside, GemRender copies part rotations only => pack at standing height on a ragdoll.
- Claim: Curios load moves stacks failing `isItemValid` to its invalid list; save never ticks => `handleInvalidStacks` before reading (-> inventory entries), else lost on write-back.

## Verified
- Harness `wf_corpse` / `wf_carry` / `ma_corpse_backpack` / `wf_op_corpse` (dedicated, OP claim): death, transfer, despawn, curios / kit / MA backpack capture, reload, carry.

## Gaps
- Box fixed 1.8 x 0.5 at the torso, not the body.
