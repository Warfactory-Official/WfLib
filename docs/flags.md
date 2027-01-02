# Flags

`com.wf.wflib.flag`, system `flag`. Items `wflib:cloth_flag` (pole or banner), `wflib:painted_flag`.

- Pickable = the server's list: every `assets/<ns>/textures/flag/**.png` of its mods + its own files. Resource packs repaint listed flags, add none. Id `<ns>:<path>`, name `flag.<ns>.<path, / -> .>`. Side <= 2x the other. Unresolved => `wflib:white`.
- Own files: `<game dir>/resources/wflib/flags/<name>.png` (jpg, gif, bmp too), sides 8..512, <= 2 MB => `wflib:custom/<name>`, sent to clients on join; `/reload` rereads and resends.
- `wflib/compat.toml` `factionFlagsOnly` (default off, needs WarForge): own faction's flag or a taken one (`wflib:taken_flag`, set only while on); no faction => none, taken ones included.
- `wflib:country/<name>` (252, copied by hand from WarForge's `warforge_flags`): WarForge's `custom:<name>` shown instead where the client has it.
- Banner: picture wider than high => hung by its hoist (left edge on top, seen from behind); a faction's flag stays upright.
- On blocks = `FlagEntity`, motion from the game time. Claims: counts as a white banner.
- Entities with a surface of their own: `FlagCarrier.register`.
- WarForge claim + FOB poles: cloth replaced through `PoleFlagRenderer.renderFlag`, pole stays WarForge's; off: `wflib/flag-client.toml` `warforgeCloth`.
