# Emotes

`com.wf.wflib.emote`, system `emote`. Key `key.wflib.emote` (`,`): hold + release on the wheel, or tap + click. Server: `Emotes`, `/wflib emote <player> play <id>|stop`.

- Packs = the server's only, no client copy, outside the pack handshake: jar `wflib_emotes/<pack>/`, `<game dir>/resources/wflib/emotes/<pack dir or zip>`. Sent on join; `/reload` rereads, stops running emotes, resends. One broken emote => none of the new ones load, the previous set stays (log names it).
- `pack.mcmeta`: `{"pack": {"pack_format": 48, "description": ".."}, "emotes": {"id": "<pack id>"}}`.
- `emotes/<ns>/emote/<name>.json` + `<name>.glb` beside it => id `<ns>:<name>`.

| field | |
|---|---|
| `name` | translation key or plain text |
| `icon` | item id, default `minecraft:jukebox` |
| `fade_in`, `fade_out` | ticks 1..100, default 8 |
| `lock_rotation` | default false. true: player keeps facing one way; mouse orbits the third person camera, does nothing in first person |

- GLB: one AHF `PoseClip` animation, <= 512 KiB. `head` left out => keeps looking where the player looks. Turning on the spot: `body` rotation, keys just before + after each +-90 degrees of yaw.
- Ends on: moving, jumping, sneaking, attack / use key, damage, leaving the ground, > 0.6 blocks from the start, riding, ragdoll, any posture but standing.
- First person => third person for the emote, back after the blend.
- `torso` / leg translation may carry the model away from the player: drawn only, hitbox stays, no wall check.
- While an emote plays, the gun grip's arm IK is off: untested with a MineAssault gun in hand.
