# Glyphid castes

One entity type `wflib:glyphid`; everything per caste is pack data, synced to clients as raw JSON (`GlyphidPackSyncPacket`,
join + `/reload`; integrated server keeps its own table).

| dir | format owner | shipped |
|---|---|---|
| `data/<ns>/wflib/glyphid_castes/` | `GlyphidCaste` | grunt, scout, bombardier, blaster, brawler, digger, behemoth, nuclear, brenda |
| `data/<ns>/wflib/glyphid_body_plans/` | `GlyphidBodyPlan` | `wflib:standard` |
| `data/<ns>/wflib/glyphid_doctrines/` | `GlyphidDoctrine` | machines, breach, player (server only) |
| `data/<ns>/wflib/glyphid_spawns/` | `SpawnProfile` | swarm, brawlers, acid, skirmishers, diggers, siege, colossus, brood (server only) |

## Capabilities
- `GlyphidCapability<P, S>` singleton per id (`GlyphidCapabilities.register`, addons too). `P` per caste, `S` per bug. Built-ins: `glyphid/capability`.
- Autonomous (`serverStep` on the bug's own target) vs commanded (`readiness` -> `GlyphidOrder` -> `perform`). Autonomous attacks stand down while ordered.
- Flags from capabilities: `solitary` (no squad, ignores `communicate`), `ownsDeath` (no ragdoll, runs `tickDeath`) => not simmable.
- `validate` = registry checks, in game only: unit tests have no registries (`Bootstrap.bootStrap` fails under NeoForge).

## Coordination
- Squads: every `REFORM_INTERVAL` per home cell; doctrine tags filled first (readiest free member at the squad's objective), rest by power. Host too small to split => one squad on its primary objective, members keep marching.
- `GlyphidTactics` every 20 ticks per squad; orders replace the bug's task (`TASK_ORDER`), restored after. Ordered bugs not retasked by a reform.
- Warbands: roster planned at first materialisation, doctrine wants first among the profile's castes; saved on the warband.

## Spawn profiles
- Profiles own the mix: castes carry no unlock or weight. A caste no profile names never hatches.
- `min`: garrison only. `max`: standing garrison / one roster.
- Replace = same path in a higher pack or KubeJS data; off = `{"enabled": false}`.
- Daughter / bud: parent's profile if its `weight > 0` and `when` fits the site, else own draw.
- `Colonies.found` bypasses safe radius, frontier, spacing and colony cap.
- Nest builder: `Colony.profile` is set before the first build.
- `ColonyNestEvent`: only rooms new since the last growth; spots chosen against the full-stage plan => never dug away later.
- `nest` key: absent => `spiral`. Rock too shallow for the plan => `tower`, whatever the profile says.
- Plan not saved: rebuilt from colony id. Changing `NestDig` constants misaligns nests already standing.
- Routes are 3x3x2 clear: a caste wider than 3 or taller than 2 cannot use a nest.
- Gaps: two chambers hatching the same tick on region workers may pass a `max` by one; `expectedMix` approximates caps and minimums.

## Eggs
- Clutch caste: profile weights only, `min` / `max` ignored. One royal egg per colony, in the deepest of its first rooms, never laid again.
- Clocks are absolute game time => `chill` / `warm` belong to whoever stores eggs cold; a cold egg in a plain container stays cold.
- Ghost slots with `mayPickup` true would hatch: any menu showing eggs as filters needs `mayPickup` false.
- Gaps: eggs in a container nobody opens stay eggs; a stack on the cursor is not checked.

## Surface walking
- Prey overhead with no path => straight at the wall. Overhangs stop nothing; only distance, height damage and undiggable enclosures do.
- `GlyphidStance` unsynced: both sides derive it from blocks => client-only blocks tilt only the picture.
- Gap: marching bugs (no target) start a climb only when their path runs into the wall.

## Rules
- `wflib:grunt` required (fallback: no / unknown caste, empty mix); any bad file => whole load refused, previous tables kept.
- Unknown caste on an entity (pack removed) => fallback, warned once. `/reload`: live bugs re-resolve next tick; capability state kept while the capability list is unchanged.
- Skin = client resource pack texture; missing => base skin, logged. Sim tier wire: caste `index` byte => <= 256 castes.
- Divergence: nuclear arming no longer tells nearby scouts to retreat (upstream quirk).
- Gaps: superseded skin sheets cached until a resource reload; tactics cover sabotage / siege / breach only; leap, slam, breath, bombard (unordered) stay autonomous.
- Feeding: bodies hauled `<=` 60 s, all carriers together, then eaten where they lie => a dead player's gear may end up at the nest. Feeding bugs notice players at `senses.range`, not the extended range: the respawned victim would end every meal.
