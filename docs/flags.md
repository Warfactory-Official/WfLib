# Flags

`com.wf.wflib.flag`, system `flag`. Items `wflib:cloth_flag` (pole or banner), `wflib:painted_flag`.

- Pictures: every `assets/<ns>/textures/flag/**.png`, resource packs included; id `<ns>:<path>`, name `flag.<ns>.<path, / -> .>`. Side <= 2x the other. Unresolved => `wflib:white`.
- `wflib:country/<name>` (252, copied by hand from WarForge's `warforge_flags`): WarForge's `custom:<name>` shown instead where the client has it.
- Banner: picture wider than high => hung by its hoist (left edge on top, seen from behind); a faction's flag stays upright.
- On blocks = `FlagEntity`, motion from the game time. Claims: counts as a white banner.
- Entities with a surface of their own: `FlagCarrier.register`.
- WarForge claim + FOB poles: cloth replaced through `PoleFlagRenderer.renderFlag`, pole stays WarForge's; off: `wflib/flag-client.toml` `warforgeCloth`.
