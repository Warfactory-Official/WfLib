# Fire

| `FireType` | K |
| --- | --- |
| `normal` | 1300 |
| `phosphorus` | 1700 |
| `thermite` | 2800 |

## Melting

- Per block: work += (flame K - melting K) x ticks; melts at 160 000 x shape volume (>= 0.1) x `meltTimeScale`. Unheated 200 ticks => cold.
- Melting K: `#wflib:melt_proof` never > data map `wflib:melting` (`{"point": K}`) > GTCEu material (blast temperature, else fluid temperature > 400, else 1811) > `#wflib:metallic` 1811.
- GTCEu mixed blocks: largest material share decides; not an ingot metal => never.
- Lingering fire has no owner => any claim protects; thermite charge acts as its thrower.
- Molten metal: 1-8 layers, conserved; sets as slag in ~10 s, at once beside water. Slag drops iron nuggets whatever melted.
- Config `wflib/fire.toml`: `meltBlocks`, `meltTimeScale`.

## Foam

- Fluid `wflib:fire_foam`, sprayed by `wflib:fire_extinguisher`; any sprayer carrying it works alike.
- Every `FireType` incl. thermite, fire blocks, campfires, burning entities.
- Settles as `wflib:fire_foam`, up to 4 layers, gone in ~1 min.

## Events (server, `NeoForge.EVENT_BUS`)

| event | when |
| --- | --- |
| `FireContactEvent` | flame touches a non-living entity |
| `FireDouseEvent` | dousing spray wets one; `smothers` = foam, stops thermite |
