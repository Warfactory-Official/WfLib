# World system (`world`)

wfworld generator + editor, `wflib:warfactory` preset, rock layers (deeprock), roads, resource allocation, live preview. Port target: `worldgen-workspace` (Go): generator (`internal/world`, `roads`) and preview page (`web/index.html`).

## Dependencies
- `world` on => mods `lithostitched` >= 1.7.13, `mr_lithosphere` >= 1.8.1, else loading error. Optional in `neoforge.mods.toml`: wflib without `world` needs neither.

## Ownership
- wflib: everything but ore distribution. `world.api` = dependent seams.
- Dependent registers at construction: `AllocationSystems` (ore generators), `AllocationExtensions` (extra allocation lists), `ResourceGenerators` (editor Generate tabs, new-world `defaultResources`), `RoadClearing.EXTRA` (post-road decoration).
- Mixins on a dependent's generator read `AllocationIndexManager.get(level)`; absolute ore heights remap via `RockLayers.oreY`.
- Parity test with real systems lives in the dependent (Go fixtures name its systems).

## Rulings (user, 2026-11-29)
- Goal: 100% feature parity with the Go app (settings, terrain sliders, bands, resource layers/veins, zones, chunk paint, anomalies, ore-distribution generator, export/save/load).
- Placement: Create World screen (Preview + Warfactory "Customize") + in-game. Dedicated server: viewer only, server CPU, tiles streamed (op 2).
- Native code permitted, avoided: GL 4.3 compute + JVM.
- Create World default world type = `wflib:warfactory`.
- Create with preset, no `wf_worldgen`/`file/wfworld` selected => starting config at the world seed generated + applied, then create (`MixinCreateWorldScreen`). Failure => toast, vanilla-shaped world.
- Apply (Create World) -> pack in temp datapack dir as `file/wfworld`, `wf_worldgen` deselected; vanilla copies it into the world.

## Generator port (`world/gen/`)
- Registry-free; parity `WfPackParityTest` (dependent) vs Go fixtures (`WFWORLD_JAVAPORT=1 go test ./internal/build -run JavaPort`): every pack file by value, README text, problem texts, road network; 42 cases (presets, WF2 configs, sea 120, circle, lobes 0, injectors, rock modes, relief, anomalies, invalid, 24 layouts).
- Bit parity needs Go's amd64 math: `GoMath` = asm `Hypot`/`Log`, Cephes `Sin`/`Cos`/`Atan2`; `java.lang.Math.hypot` => 22/42 cases 1 ulp off (mutation check).
- Go asm `log`: `cmpnlt` => `f1 <= sqrt2/2`, source says `<`.
- Go constants fold exactly: `4/Pi`, `(0.126+0.177)/2`, `(63-136.16)/144` via BigDecimal; `java` double ops differ.
- `GoRand` = rand/v2 PCG-DXSM (roads), `PyRandom` = CPython MT (layout).

## Live session (`world/live/`, `world/client/editor/`)
`WfConfig` -> `WfPack` (memory) -> `MemoryPack` over base packs (generated packs `wf_worldgen`, `file/wfworld` excluded) -> `RegistryDataLoader` reload of density_function, noise, noise_settings, wflib rock_layers (noise_settings refs it), lithostitched worldgen_modifier -> lithostitched wraps (private registries: no restore) -> `RandomState` -> `PreviewEngine` + `AllocationIndex` (every pack's resource_allocation + this config's).
- C2ME dfc: compiled router functions throw on `codec()` => lower `PreviewSource.router()`, never `randomState().router()`.
- Terrain reused while only resources/anomalies change (Go terrainKey); roads by Go roadKey.
- Overview grid (Go Report): EvalIDs at `(floor x, 64, floor z)`, plain compute via `PreviewEngine.points`; classes, height stats, land/river %.
- Roads routed on the export grid (288 over 1.22 R) => preview == exported network; Go preview routes on its overview grid.
- SP catalog: WarforgeAPI via `server.submit`.
- Editor allocation: `AllocationIndex.build(.., strict=false)` => unknown targets = problems only (Go); server build strict => same pack throws in-game.
- WarForge vein `knows` off the server thread => unchecked (WarforgeAPI server-thread only); editor checks via catalog.
- WarforgeAPI = server thread only => Create World reads `config/warforge/veins.toml` (file WarForge loads); absent => unchecked.
- No `mushroom_fields`: generator (Go + Java) wraps router `continents` with `max(marker, -1.04)` (vanilla mushroom band [-1.2, -1.05]); router only => terrain unchanged. Go Python-parity test exempts the file; `TestMatchesJava` dumps recaptured (`mc-harness` `wf_density_recapture.mjs`).
- Viewer fallback: engine built inside the wrap window, `captureRegistryFields` wires every registry DF before `restore` => field views wrapped; biome injectors applied.
- Biome injectors: `LithostitchedCompat.injectBiomes` = `BiomeInjectorManager` per stem (unwraps a live `InjectorBiomeSource` first). Harness: `injectors` fixture config, preview biomes == created world at 1154 points (21 river).
- Starting config: top generated pack's `wfworld.json`, else `layout.json` config (wfworld build), else defaults: 4 continents, layout + road seeds from the level seed.
- New world (no generated pack): defaults + `DefaultResources` (first supplying generator); preset choice reapplies them. In-game what-if: none.
- Targets absent from the instance catalog (incl. no `veins.toml`) pruned; a system left without target assigns keeps its stock roll.
- Generator throws / invalid => log error, no resource rules; allocation compile fails in Create => same.
- `land_fraction` 0.38: 4 separate landmasses on 11 / 12 seeds; 0.45 merges them.

## Divergences from Go preview
| Go | wflib |
|---|---|
| height = `144*topography+136.16` | map: exact `final_density` column scan; stats/roads/chunk window: Go formula |
| biome classes map | View `classes` (overview grid) + real biomes (`BiomeSource.getNoiseBiome`) |
| +z up | +z down (MC); hillshade light flipped to stay NW |
| page fields float32, JS `toFixed`, MAGMA/VIRIDIS fixed scales | doubles, Java `%.Nf`, auto-range field colours (ruling 2026-11-29: last-digit/cosmetic parity not pursued) |
| fixed n^2 overview maps | tiled slippy map; overview grid only for stats, layer tint, contours |
| eager spline points | lazy: only bracketing points run |
| two maps side by side | one map, View = biomes / classes / terrain (+ layer tint) / density / richness / zone |
| click moves chunk window | shift-click (left-drag pans) |
| catalog file | live registries (`ResourceCommands.catalog`) |
| export = dist dir or zip | zip `<gamedir>/wfworld/<ns>_worldgen.zip`; save/load `<gamedir>/wfworld/*.json` |

## Map reveal (`world/reveal/`; user 2026-12-13)
- Ruling: new world => every player's map fully revealed (JourneyMap default, Xaero too); snapshot of generated terrain, no live updates. 1 sample / 8 blocks. `wflib/world.toml` `revealMap` (SERVER, per world) default on. No pregen: preview VM columns, no chunks.
- Extent = `<ns>:zone_distance` -> `wflib:distance` (half-width = 1/scale); absent => no reveal.
- New world, one pass coarse to fine (`SurfaceGrid`): the 64-block samples = first picture (not saved, not cached), then the ones halfway, down to 8 blocks. Filled in, not worked out, where the corners round a sample agree: one biome, all water or all land 4+ blocks over the shore, heights within 8 blocks. Then filled samples beside a shore or biome border are worked out, on from there until none is left: else narrow rivers break up. Cells do not depend on thread order => stable hash.
- Own threads `wflib-map-reveal-*`: half the cores, lowest priority (Linux ignores priorities by default).
- Rough picture on clients: JM saves fill into its PNGs => `dropRough` clears pixels equal to the rough picture, recomputed from the fine samples.
- Server: `PreviewEngine.surface` -> `<world>/wflib/map_snapshot.bin` (built once, read after; palette sorted => stable hash) -> `Offer(hash)` per login -> chunks 256 KiB, window 4 acked; logout => stream dropped. Build cancel token per server session. Client cache `<gamedir>/wflib/map_snapshots/<hash>.bin`.
- JM zoomed in (>= 128 px a region): draws only listed regions => `LodChainRegistry.getKnownFilenames` RETURN adds the snapshot's (overworld `day|night|biome`; merged set kept, asked every frame); `readRegionImage` RETURN fills alpha-0 pixels. No files written; JM persists composite on its own saves. Install => `flushToDisk(true)` (false skips edits < 10 s => lost on clear) + `InvalidateLodsTask` + `RegionImageCache.clear`.
- JM zoomed out: `JourneyMapUnderlay`, 512 px pages under JM's tiles, painted in the background, kept while the world is open; tiles only for regions JM has pixels of, cut out of the pages (map is translucent). JM's own way = a texture a region, all dropped when its map closes, ten asked for a frame: 38,000 on a planet => over a minute at every opening.
- Xaero: no region images; layer drawn before region textures. World map: `GuiMap.render` at `LeveledRegion.setComparison`, frame `block - flooredCamera`, Y mirrored => cull off. Minimap: `renderChunksToFBO` at `getBetterPVPRenderTypeBuffers`, frame `block - floored`. Overview 32 blocks/px + 2048-block tiles 4 blocks/px (< 8 blocks/screen px), LRU 48.
- Colours: surface by biome tags (snow/sand/red sand/stone/mycelium; forest = foliage x0.55, else grass x0.75), water by depth, slope shade; roads/tracks 3 px.
- Measured (seed 1337, 12-thread host, 6 threads): 5120^2 samples, 31 % worked out, 9.4 MB, 5-7 + 88-126 s; every sample worked out: 7 + 383 s.
- Gap: Xaero tile chunk partly explored => unexplored part shows Xaero's black, not snapshot. JM topo/underground and Xaero cave mode not painted.

## Pipeline (VM)
`randomState.router()` (wired) -> `DfLowering` -> `DfGraph` (hash-consed) -> `VmCompiler` -> `VmProgram` -> `CpuVm` | `vm.comp`.
- Height scan starts 64 blocks over the surface the climate's depth tells (straight line in y, else from the world's top), higher while there is rock: ~53 -> ~10 corner runs a column. Rock afloat above that is not seen.
- Stages: COLUMN (y-independent, once/column, live to end) -> CORNER/BLOCK per y of height scan -> CLIMATE, FIELD. Stages independent except COLUMN values.
- Height = `iterateNoiseColumn` at cell corners: INTERP = `lerp(dy/cellH, lo, hi)` of corner values.
- Climate lowered NoiseChunk mode (flat_cache y=0); FIELD plain mode (== `compute`, F3 debug).
- Unknown DF type -> `JAVA` op (calls `compute`) => CPU only.

## Measured (WF2 pack seed 0, lithosphere 1.8.1, 2026-11-29)
| | |
|---|---|
| CPU VM vs vanilla | heights 512/512 == `getBaseHeight(OCEAN_FLOOR_WG)-1`; 39 fields bitwise == |
| router DAG | 765 nodes, 41 regs, 11 column values, 2 interp, 50 noises |
| CPU column | 97 us (1 thread) vs `getBaseHeight` 19 ms |
| CPU tile 130^2 | 64 ms, 23 threads |
| GPU tile 130^2 (7900 XTX, radeonsi) | 8-10 ms; 7-38x CPU |
| Java pack build | 10-450 ms per config (layout raster dominates) |

## Chunk speed (`RouterPlan`, `MixinNoiseChunkPlan`)
- `NoiseChunk` maps the noise router for each chunk: `mapAll` walks lithosphere's 800-node graph as a tree and hashes every copy => 59 % of the chunk threads. `RouterPlan` walks it once a world; a chunk maps each node once, order and sharing as before.
- Same blocks and climate as vanilla's way: 600 columns + 57,600 climate samples each on flat and planet, and the other dimensions. 432 chunks: 219 -> 76 s CPU flat, 199 -> 56 s planet; `getBaseColumn` 130 -> 8 ms.
- Off with C2ME (its compiled functions are quick to map; about 3x vanilla here).

## Status
| part | state |
|---|---|
| lowering, compiler, CPU VM | done, bit-exact (`/wflib_preview selftest`, harness `wf_preview_selftest.mjs`) |
| GLSL VM `vm.comp` | done; `/wfpreview gpucheck`: biomes ==, heights <= 3/16900 off by 1 (f32) |
| viewer: biomes/terrain/field, hillshade, roads, grid, inspector, profile, teleport | done, `wf_preview_client.mjs` |
| generator port + roads | done, Go parity tests |
| editor (Create World Preview/Customize, `/wfpreview edit` SP what-if) | done, harness `wf_editor_create.mjs`: build, reroll, layer+zone, 6 views, panels, anomalies, generator attempts, export, apply -> create -> in-game reads `file/wfworld` |
| allocation fields + inspector picks | done; Create World via `AllocationIndex.build(seed, ...)` |
| dedicated server `PreviewNet` (op 2) | written, unverified; viewer only |

## Spawn areas (user, 2026-12-22)
- Config `spawns` [{x, z, radius}] -> `data/<ns>/wflib/spawn_areas/main.json`; Go app rejects the key (unknown field).
- Fixed home area per player (UUID + world seed); random dry spot in it on first join and every bedless respawn. World spawn = area 0.
- Existing world: edit that file in its `datapacks/wfworld`, restart; players already joined move on next bedless respawn.
- Colony safe radius/tier = distance to nearest area edge; Black Site origin = random area.
- Spots found ahead (2/area): column search + chunk generation otherwise stall the tick.

## Resource sites (`world/site/`; user 2026-12-28)
- Ruling: known sites on every player's map from join; unknown = finder's advantage; world creator picks; more known than unknown.
- Schema: assign rule `known` 0..1 = chance per site; paint `known` bool. Absent => no sites. Generators write 0.7 (`alloc_params.json` `known`).
- Site: cells of one rule + target within 8 chunks (>= 1 cell). Roll = hash(seed, system, target, first cell).
- Scan: overworld, `zone_distance` square, once per world, background thread (half the cores). Saved `data/wflib_sites.dat`. `wf2_auto.json` 2420² chunks, 24 threads host: 1.3–1.6 s, 233–275 sites (deposit + fluid rules, seeds 1–3).
- Trap: saved sites do not follow later allocation edits => delete `wflib_sites.dat` (drops overrides) to rescan.
- Unknown sites: never in a non-op packet (level < 2).
- `/wflib_resources sites list [known|unknown]`, `sites set <id>|nearest known|unknown|auto`.
- Names: lang `wflib.resource.<ns>.<path>`, else title-cased path minus `_deposit`.
- Not covered: `deposit_nodes` / `deposit_regions`, weight rules, stock rolls.
- Site = allocation, not placed blocks: generator refusals unreflected.

## Exact counts (user 2026-12-28)
- Ruling: uranium 4, lithium 3 per world, 6000 blocks apart; random draw gave 9 / 1 / 4 uranium on seeds 1–3.
- Assign rule, exclusive system: `count`, `spacing` (blocks). Candidates = cells in the `zone_distance` square, density > 0, unpainted. Paint > count > probability.
- Cells spread evenly over continents (user 2026-12-29): each rule alone, counts differ by <= 1; barren continent => share passes on. Allocation key `continents`, written by the generators; absent => anywhere.
- Too few places, or no `zone_distance` => level load fails.
- Own site per cell; `round(known * count)` known.
- Darts salted by system + targets: other rules do not move them.

## Planet (`wflib:warfactory_planet`, Space Core; user 2026-12-29)
- Rulings: whole sphere, only the start overworld; own world type beside the flat one; 40,000 blocks per cube face; this editor is the main one, "Star system..." opens Space Core's; land frozen once the world exists.
- Preset loads only with `spacecore` (`compat/spacecore/`); `world.api.PlanetShape` = all that world code knows of it. Without the mod every world is flat, code paths unchanged.
- Generator `wflib:planet` = `CubePlanetChunkGenerator` subclass, no Space Core recipe: a recipe presses terrain over y200 (`HeightFit`), and its designer could edit it. `LandLock` keeps size / recipe / start out of the system editor.
- Settings go on the sphere lazily, renewed at `createLevels` HEAD: lithostitched rewrites functions after the generator is read. `wrap_noise_router` runs later still (`ChunkMap`) and would stay flat => planet packs bake those into `noise_router`.
- Config `planet_face` (omitted when flat; `size`, `zone_shape`, `edge_margin` unused). World type decides flat / planet: a pack of the other kind is ignored and regenerated.
- `wflib:planet_skeleton`: caps, centre = level column, 3D warp (2D tears at cube edges). `wflib:planet_latitude`. No `zone_distance`: extent = `PlanetShape.bounds`.
- Functions read outside the router: `PlanetShapes.onSphere(randomState, f)`; RandomState bound in `createState` / by the preview.
- Resources: noise, cells, circle, warp zones and count spacing on the ball; `rect` = one face's coordinates. Counts = whole planet. Cells centred off a face hold nothing.
- Roads (`PlanetRoads`): lattice of six faces; routes cut at edges, `seam` pieces (240 blocks, square to the edge) laid on both faces from one profile (`RoadTopology.Piece.copyOf`), ranked before all roads. None within 3 cells of a cube corner. `route_length` = whole road, for `road_type` lengths.
- Road terrain on planets = preview engine at the nearest cell corner (0.1 ms a column; generator 95 ms => a chunk waited 15-38 s for the whole road through it). Flat worlds still probe by the generator (67 ms a column).
- Map reveal: 16-block samples (<= 45M), gaps unpainted; 12-thread host: 64-block picture 39 s, full 255 s (every sample worked out: 60 + 580 s).
- `/wflib_preview planet`: land share, heights, steps over edges vs mid-face, road surface over edges, `wflib/planet.png`. Seed 1337: 52.8 % land (flat 48.7 %), top y392 (y367), edge steps mean 0.31 vs 0.39 mid-face; 64 chunks 11.5 s vs flat 10 s.
- Editor preview (ruling, user): Space Core's globe. `world.api.client.PlanetGlobe` (seam) <- `SpaceCoreGlobe` <- `LandClient.ground()`; samples `WarfactoryPlanetGenerator.preview`, not preview tiles. View `real` = block colours; density / richness / zone lit up as marks. Screen place -> direction -> `PlanetShape.column`, so placing, inspector, shift-click work as on the flat map. "Globe" off = six faces laid flat, for chunk paint and profiles. Tracks hidden above 60 blocks a pixel.
- A changed setting: land first (`WfSession.Land` -> globe, ~3 s), then figures and roads (`Snapshot`, 15-60 s, 12 threads); a newer change drops what is left of the older. `river_width` shows in "classes" only, unless `river_injectors`.
- Dev runs have Space Core (`-PnoSpaceCore` = without; never in `-Plabs`).
- Space Core <= the snapshot of 2026-12-29 crashes here (`TerrainText`) and can hang at cube edges with Lithium; needs the build with `LandLock` and `LandClient.ground`.
- Gaps: preview GPU path unused (sphere noise = `JAVA` ops => CPU).

### Over face edges (`core.api.Ground`)
- New distance, bearing, aim or box search: through `Ground`, or it breaks only within reach of an edge.
- Stored approach direction = target's coordinates. Client copies of rounds: receiver's coordinates.
- Near a cube corner (270 deg of ground) the shortest way to a point behind the aim need not pass the aim => `SimMissile.overshoot`.
- Checked: arithmetic + quarter turns on flat worlds. TODO: in game on a planet once Space Core with `LandLock` is out.
- TODO, needs Space Core: hook to leave players, mobs, items on a moving deck alone at an edge; until then they cross by themselves.
- TODO: collisions and hits between bodies on two sides of an edge; hulls and trains over ~64 blocks (apron 32); rails over edges; coupling over an edge; landing on a ship in other coordinates.
- Blast, fragments, flash: `Ground.within`, one pass per face from where the blast is seen there. Not over an edge: craters past 32 blocks (apron), EMP on machines, thermite, gas + sight through smoke, glyphid colonies, CA depth charges.
- Untested: Tessellate.

## Dedicated server, new world
- `level-type=wflib\:warfactory` or `wflib\:warfactory_planet` in `server.properties`, no generated pack selected => default pack generated at `level-seed` on first start.
- Generation failure stops the start: a server must not come up on stock terrain.

## Gaps
- README still names GT vein remap (Go parity text) even without an ore dependent.
- FastNoise configs unbound.
- Sample spacing >= cellWidth; corners only => exact.
- Aquifers/lava lakes not drawn: water = top solid < seaLevel-1.
- GPU: `JAVA` ops (unknown DF types, end islands) => whole program CPU.
- GPU coords float: |x| > 2^24 inexact.
- Overview/roads/chunk-window fields CPU only (`PreviewEngine.points`).
