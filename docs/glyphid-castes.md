# Glyphid castes

One entity type `wflib:glyphid`; everything per caste is pack data, synced to clients as raw JSON (`GlyphidPackSyncPacket`,
join + `/reload`; integrated server keeps its own table).

| dir | format owner | shipped |
|---|---|---|
| `data/<ns>/wflib/glyphid_castes/` | `GlyphidCaste` | grunt, scout, bombardier, blaster, brawler, digger, behemoth, nuclear, brenda |
| `data/<ns>/wflib/glyphid_body_plans/` | `GlyphidBodyPlan` | `wflib:standard` |
| `data/<ns>/wflib/glyphid_doctrines/` | `GlyphidDoctrine` | machines, breach, player (server only) |

## Capabilities
- `GlyphidCapability<P, S>` singleton per id (`GlyphidCapabilities.register`, addons too). `P` per caste, `S` per bug. Built-ins: `glyphid/capability`.
- Autonomous (`serverStep` on the bug's own target) vs commanded (`readiness` -> `GlyphidOrder` -> `perform`). Autonomous attacks stand down while ordered.
- Flags from capabilities: `solitary` (no squad, ignores `communicate`), `ownsDeath` (no ragdoll, runs `tickDeath`) => not simmable.
- `validate` = registry checks, in game only: unit tests have no registries (`Bootstrap.bootStrap` fails under NeoForge).

## Coordination
- Squads: every `REFORM_INTERVAL` per home cell; doctrine tags filled first (readiest free member at the squad's objective), rest by power. Host too small to split => one squad on its primary objective, members keep marching.
- `GlyphidTactics` every 20 ticks per squad; orders replace the bug's task (`TASK_ORDER`), restored after. Ordered bugs not retasked by a reform.
- Warbands: roster planned at first materialisation from the `machines` doctrine, rest rolled; saved on the warband.

## Rules
- `wflib:grunt` required (fallback: no / unknown caste, nothing unlocked); any bad file => whole load refused, previous kept.
- Unknown caste on an entity (pack removed) => fallback, warned once. `/reload`: live bugs re-resolve next tick; capability state kept while the capability list is unchanged.
- Skin = client resource pack texture; missing => base skin, logged. Sim tier wire: caste `index` byte => <= 256 castes.
- Divergence: nuclear arming no longer tells nearby scouts to retreat (upstream quirk).
- Gaps: superseded skin sheets cached until a resource reload; tactics cover sabotage / siege / breach only; leap, slam, breath, bombard (unordered) stay autonomous.
- Feeding: bodies hauled `<=` 60 s, all carriers together, then eaten where they lie => a dead player's gear may end up at the nest. Feeding bugs notice players at `senses.range`, not the extended range: the respawned victim would end every meal.
