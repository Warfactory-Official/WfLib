# PDA

Item `wflib:pda` (`pda/`, client `pda/client/`). Replaces `wflib:terminal`, `wflib:camera_tablet` (no migration: old stacks => air).

## 97. Item and focus

| state | input |
|---|---|
| carried, not raised | `Pda.carries` (inventory or equipped Curios) gates telemetry/TV; assigned PDA keys can raise without moving it |
| held (main hand), rest | mouse-look; use => focus; sneak + use => item action (monitor => copy channels) |
| focused | mouse -> cursor (`MixinMouseHandler`: PDA before TV), LMB = pointer, wheel -> screen, WASD walks; use / Esc / slot change / any Screen => rest |
| fullscreen (`PdaClient.fullscreen(feedId)`) | feed letterboxed on the HUD, PDA hidden; mouse pans `CameraLink`, wheel zooms; use / Esc => focused; link lost => focused. Drone/mounted feed: `DroneCamHud` overlay; attack = CONNECT the Drones row showing it. `PdaClient.watch(feedId)` = raise + fullscreen (CA: on leaving a remote UAV) |

- No Screen while focused: `setScreen` releases movement keys + mouse grab.
- `startUseItem` repeats while use held => latch until key up.
- Press + release between two frames => `pressLatch` delivers one down frame (synthetic clicks).
- Crosshair layer hidden while focused.
- Off-hand item hidden while the PDA is presented, including virtual carry access (both `RenderHandEvent`s cancelled).

### Carried access and optional Curios (1.21.1)

Controls > WFLib includes **PDA: raise / lower**, **PDA: open Terminal**, and
**PDA: open Pluginless**. All start unbound to avoid stealing existing keys. Assign any
keys you prefer. Direct app keys do nothing if that app is absent or unavailable.
They do not fire while a UI text field owns keyboard input; Esc first blurs that
field, then another Esc lowers the PDA.

A key can raise the PDA from another hotbar slot, main inventory, offhand, or an
active equipped Curios slot. `Pda.carriedStack` chooses main hand, offhand,
inventory order, then equipped Curios; linked channels use that same actual stack
on the server. `Pda.held`/`heldStack` still mean physical hands. No inventory swap,
copy, or server trust in the client view is involved. Only equipped functional
Curios slots count, not cosmetic/inactive slots or a PDA inside another container.

While raised from a non-main-hand slot, `PdaClient.virtualHand()` is true and
`PdaClient.held()` reports the presented two-handed main-hand view. Both physical
hand items are hidden by the existing renderer. Lowering immediately restores
normal rendering of those unchanged items. Attack/pick/use cannot reach them while
focused; drop and swap-hand key clicks are consumed. A hotbar selection change,
loss of the last carried PDA, death, disconnect, or opening another Screen lowers
the view. Wheel input remains app scroll while focused. Raising refuses while an
item is already being used (finish eating, blocking, drawing a bow, etc. first).

Curios is optional: only its isolated helper links its API when the mod is loaded.
Build-time API is `curios-neoforge:9.5.1+1.21.1` compile-only; it is never shaded.
Use `-PwithCurios` only for dev runs that need it. No Curios is required for normal
inventory/keybind operation.

Default mod data only tags the PDA as `curios:charm`; it does not add slots or
change slot counts. The world/modpack must already enable a charm slot (Curios
alone need not supply one). A higher-priority datapack can replace the charm tag
or assign the PDA to another slot. `docs/datapacks/pda-slot` is an opt-in example
for a dedicated `pda` slot, not automatically enabled. Its README explains keeping both choices or
replacing the charm tag while preserving other mods' entries. See the [Curios 1.21.x datapack
format](https://docs.illusivesoulworks.com/curios/slots/datapack-example).

## 98. Rendering

- `PdaRenderer` (HAND pass): glTF `wflib:models/pda/pda.glb` (placeholder: MineAssault `tools/ma.py pda-placeholder`), nodes `grip_left` / `grip_right` = wrist goals for `client.view.PlayerArms` + `ArmViewPose` (shared with MineAssault).
- Material `extras.textureSlot: "screen"` <- `UiSurfaces` texture of `PdaShell` (384x240 units, v0 = top; px/unit = integer nearest raised screen's window px, `SCREEN_WIDTH` must match model); `TextureSlots.emissive` => unlit.
- Placeholder 0.232 x 0.148 m, screen 0.224 x 0.14. `VIEW_SCALE` 1.9 over the metric model: raised screen ~half the view wide; arms solve to the scaled grips.
- Pull-out (`PdaDraw`): GAMMA `pda_draw` fist path + wrist roll, authored lean + settle (clip has no overshoot). Every way in; no holster. Regen: `tools/pda/bake_pda.py`.
- Power-on (`PdaPower`): full once per join, else fast. Input during it finishes the screen and still counts; movement keys and the raising right click do not cut it.
- Other host (title screen): own `PdaPower`; `overlay` last in its layout, `seconds` per frame, `push` into `PdaDraw.pose`.
- Power click = `pda.click` at pitch 0.6; high-pitched sounds rejected by ear.
- Arms have no fingers => press = device give, no thumb.
- No player entity (title screen): `PlayerArms.submit(base, light, argb, PlayerSkin)` = bare arms, sleeves on; wfcore `client/title` draws model + arms under its own perspective, `DirectRenderer.flush(HAND)` by hand.
- Elsewhere (`GemRenderItemRenderer`): `screen` slot = `textures/pda/screen_off.png`; 3P carried by top edge, screen out.
- Surface redraw 20 fps at rest, every frame focused or powering on. Cursor / hit table 1 frame stale.

## 99. Apps

- `PdaApps.register(PdaApp)` at client setup; sealed at first draw (`build()` once, one `UiInstance`); later => throws.
- App area `PdaShell.APP_WIDTH` x `APP_HEIGHT`, palette `PdaShell.*` (expressions). Subject / signal names global => prefix `pda_`.
- `visible(player)` per tick; open app turning invisible => home.

| app | data |
|---|---|
| Telemetry | event log: `TelemetryLog` (reporter `recordEvent` while `datalink()` non-null; DAMAGED / OFFLOAD / ONLOAD silent; ring 256, not saved) -> carriers per `TelemetryLink.receives`, pushed per server tick; history `TelemetryLogRequestPacket(after seq)` on open. Rows = ALL + reporters (live `TelemetryClient` fix or last event); classified drones => no datalink |
| Cameras | carried PDA `CHANNELS` -> `CameraPanelPacket` (`PdaCamerasRequestPacket` on open, `CameraControlPacket` refresh); owns `CameraLink` while open unless a TV round holds it; FULL => fullscreen |
| Drones | carried PDA `CHANNELS` drone targets, every mod's bodies -> `DroneStatusRequestPacket` per 10 ticks while open -> `DroneStatusPacket` (status, task, fuel, link, `RemoteBody` cells/ammo/refusal, offered kinds; unloaded => `DroneRecall` + `HostWakeup` record). `DroneActionPacket`: SELECT (unloaded => wake, feed subscribed), CONNECT (`RemoteBody.connect` after wake; PDA lowers), REMOVE. Feed via `CameraLink`, FULL. DISPATCH: selected body with offered kinds => `DroneTasking.assign`, else nearest dispatcher; kind + target (own position / side marker) -> `DroneDispatchPacket`; pad launches -> carried PDA `CHANNELS`. Classified => NO LINK: no feed (`CameraNet.entitled` refuses), no connect, no orders |
| Radio | Drones status rows with `radio`: station `<` / `>` (catalogue order, off between last and first), OFF -> `RadioTunePacket` |
| Map | host's fullscreen map (`WFMaps.openFullscreen()`: JourneyMap `UIManager` internal, Xaero `GuiMap`) inside the app area via `EmbeddedScreen`; LMB / drag / wheel / RMB menu forwarded; map closes itself => home; hidden without a host |
| Markers (`MarkerClient` map tool) | map menu add (name prompt) / remove; `MarkerData` SavedData per side (faction, else player), cap 64, pushed to online side members; layer `wflib:markers`, current dimension |
| Radar | `PdaRadarSubscribePacket(range)` while open -> `PdaRadarPacket` per 20 ticks: own net `TrackPicture` as a `ScopeFrame` about the player (not `ScopeCache`: frames keyed by net, hub frames would overwrite). Sonar = tracks with the SONAR band bit (rings) |
| Satellites | `SatStatusPacket` per 40 ticks to every carrier: own net's birds, empty without uplink; next pass = `OrbitalNet.nextPass` sampled 40 ticks to 20 min. Console: typed `[callsign\|#n\|n] verb args` -> `SatCommandPacket` (own net + carried PDA + uplink) -> `OrbitalNet.commandBy`, issuer = player; replies `SatReplyPacket` + changed `reply()` lines. Local: help, sats, select, clear. IMAGERY tab = `SurveyCache` tiles around the player. Other mods add satellites and console words through `orbital.api.PdaSatSource` (negative ids, same uplink gate, no imaging) |
| Alerts | `PdaAlerts` history (32), badge = unread |
| Terminal | line -> `TerminalCommandPacket` -> `PdaTerminal.run` (carried PDA): `drones` (held `CHANNELS`, loaded), `nodes` / `sats` (own net + uplink), `rename drone\|node\|sat <#n\|name> <new\|->` (name 1-16 `[A-Za-z0-9_-]`, `-` = default). Drone -> `DroneEntity` callsign (datalink label); node -> `NamedNode` block entity (hub, probe, orbital node), label applied at its next registration; sat -> `callsign` command-bus verb |
| Wiki | in-game tutorials, see 104 |
| other mods | bodies: `RemoteBody.register(entity -> body)` at common setup (status, cells, ammo, `connectRefusal`, `connect`). Apps: `PdaApps.register` at client setup; panels `PdaShell.panel`; feed rights for non-`CHANNELS` links: `CameraNet.entitle` |

## 100. Uplink (`pda/uplink/Uplink`)

- Own net (`ReconOwners.netOf`) only; no operator override. GROUND = online `GridNode` of that net within its `linkRange` and `recon.toml` `pdaRange` (3D, node eye); RELAY = `OrbitalNet.overhead` relay (`SatPayloads.RELAY`) `inContact`. Cached 10 ticks.
- Gates: PDA radar frames, `SurveyRequestPacket` (else `mayChooseAnyNet` for the debug survey screen). In-world hub / scope / surveillance frames stay chunk-tracker broadcast (display physically present).
- Gap: relay path unverified (no orbital gametest).

## 101. Embedded screen (`client/screen/EmbeddedScreen`)

- Hosted `Screen` drawn to an FBO of the host's px size; while it runs: `Window` size / GUI scale / scaled size (`MixinWindowEmbedded`), main target, `MouseHandler.xpos/ypos`, `minecraft.screen` = its own.
- GUI scale = largest <= window's leaving >= 320x180 GUI px (vanilla 320x240 => scale 1 on a 16:9 app area).
- `setScreen` inside => captured as next screen; `null` => ends; `Standalone` (`TextPromptScreen`) => real `setScreen` after the run, window-sized; PDA stays raised over it.
- Direct `minecraft.screen` writes (JourneyMap `LayeredScreen` popup display / `popLayer`) => swap.
- `MouseHandler.setIgnoreFirstMove` cancelled while running (JourneyMap drag start => lost PDA cursor delta).
- Gap: Xaero embedding unverified.

## 102. Alerts (`pda/alerts/PdaAlert`, client `PdaAlerts`)

- Carried PDA only: HUD toast top-left (3 newest, 5 s; top-right = minimaps) (silent) + history.
- Server: `PdaAlert.send(player, text, tier)`; recon alerts (track -> ALARM / WEAPONS_RELEASE) of own net within 4096 while uplinked, forwarded once per published picture; first sight of a net skipped (stale).
- Client posts: sat overhead / hunter inbound (status transitions), TV link lost. CombinedAssault: UAV low fuel / charge (< 15 %, re-arm > 25 %), fire request received.

## 103. Dispatch (`drone/dispatch/DroneDispatcher`)

- Register while loaded: `DroneDispatchers.add` / `remove`. Permitted: `side()` null, same side, or WarForge allies; no range limit, no uplink gate.
- `DronePadBlockEntity`: idle non-`DroneEntity` body within 8 blocks flying the kind takes it first (`DroneTasking.assign`, home = pad); else offers LOITER; DELIVER with pad cargo (rides leader); STRIKE / MINELAY when the configured mission slings a warhead / mines. Run = configured mission copy, DIRECT, program = one step, home = pad, operator = dispatching player (hears the datalink without a side).

## 104. Wiki (`wiki/`, client `wiki/client/`)

- Article = client resource `assets/<ns>/wiki/<path>.md` -> id `<ns>:<path>`; `WikiLoader` reload listener replaces all (`Wiki.replace`); packs add / override.
- Markdown: commonmark-java 0.24.0 (jarJar) + tables, strikethrough, task lists, front matter. `TaskListItemMarker` = ListItem child BEFORE the `Paragraph`.
- Front matter, all optional: `title` (= first heading), `summary` (= first paragraph), `icon` (item id | `.png` texture id; = first bound item), `items` (`ns:id` | `#tag`), `keywords`, `priority` (higher first), `hidden` (links + bindings only).
- Links: `http(s)`/`mailto` external; `#a` same article; `ns:path`; `/path` ns root; else relative to folder, `../` ok, `.md` optional; unknown => red. Images: `item:<id>` inline icon; else `Wiki.resolveAsset` (relative to article folder under `wiki/`), scaled down to page width.
- `ArticleLayout`: markdown -> boxes / pics / spans / hit table; unit-testable via `Metrics`; relaid on width change. `WikiApp`: list + search (`Wiki.search`: title prefix > word > substring > keyword > summary > body), article view, history (back, INDEX), scroll kept per history entry.
- Binding: `Wiki.forStack` (highest priority match, cached per `Item`, cleared on `TagsUpdatedEvent` / reload). `ItemTooltipEvent` line `wflib.wiki.tooltip` on bound items.
- F1 (`wflib.wiki` key + `MixinKeyboardHandler.keyPress` HEAD: vanilla F1 hide-GUI is not a key mapping; also `ScreenEvent.KeyPressed.Pre` in containers): `WikiAccess` -> bound stack (hovered slot, else main hand, offhand, hotbar) -> held PDA, else carried PDA moved to hand => `PdaClient.raiseWhenHeld` -> Wiki app on article. No PDA => nothing.
- Writing guide: `assets/wflib/wiki/guides/writing-articles.md`.
- `![alt](tutorial:<ns>:<path>)` -> `ArticleLayout.Embed`, centred; unknown id => alt text in brackets.
- Gap: texture image embed, offhand / container F1 paths unverified in game.

### Tutorials (`tutorial/`, `platform/stage/`)

- Format: writing guide, "Tutorials". Client resource only: no sync, no datapack.
- Camera, captions, outlines, actors = f(tick); only block placements replay on backward seek.
- Clock runs only while a player draws the session; scrolled out of view => held.
- `StageLevel` = registries / recipes of the joined world, full light, no chunks. BE / entity renderer that throws => dropped, logged once.
- Render targets created and drawn in `Frames.before` HIGH only; `setPanoramicMode(true)` during the pass, else Fabulous routes translucent layers to the main view's targets.
- Stage runs its own Flywheel engine. Flywheel reads the level's manager and the main target globally => `StagePass` answers both during the pass. Shader pack (backend off) => vanilla renderers only.
- Stage near / far = world's: Flywheel's cull uniforms hardcode them.
- Paused stage jitters partialTick: renderers caching poses by (tick, partial) keep a not-yet-loaded model missing otherwise.
- Sounds: unpositioned, master volume; seek, pause or out of sight => silent. Stage level's own sounds only while playing.
- Picture in picture: HUD top left; hidden while the raised PDA or full screen shows the same tutorial.
- `minecraft:player` actor belongs to the joined world, not the stage.
- Gap: particles. Entity animation fed by synced data stays still under `move` unless the entity reads its drawn motion.

## 105. Text fields (`ui/input/TextBox`, `ui/widget/TextBoxField`, `pda/client/PdaTextBox`)

- Typing inside the PDA, no `Screen`: `PdaTextBox.field(box, "PLACEHOLDER", width)` (14 units high). Click it to focus (caret goes where you click, drag selects); `UiKeyboard` then sends every key and character to the box and none to key mappings (`MixinKeyboardHandler`), so WASD / hotkeys / Esc-to-pause are inert while typing, and held movement keys are released on focus.
- Leave it with Esc or a click anywhere else (`UiInput.dispatch` blurs on any press that is not a text field's own); lowering the PDA, opening another app, fullscreen or any `Screen` blurs too. Esc blurs first: the PDA stays raised.
- Model `TextBox`: `text(maxLength)`, `integer(maxLength, min, max)`, `decimal(maxLength, decimals, min, max)` (',' types '.', '-' only if `min < 0`). Keys: letters / digits, Backspace / Delete (Ctrl+Backspace = word), Left / Right / Home / End (+ Shift = select), Ctrl+A / C / X / V, key repeat. Enter => `onSubmit(text)` (numbers clamped, text kept); blur clamps too. `onChange`, `accepting(predicate)` (whole-text filter, e.g. a name pattern).
- Reading: `box.text()`, `box.number()` (NaN if empty / partial), `box.integer(fallback)`, `box.error()` (partial or out-of-range number => red edge until clamped), `box.set(String)`.
- Drawing: placeholder while empty and unfocused; long input scrolls to keep the caret in view and is cut at the box edge by measured width (never overflows).

```java
private static final TextBox COUNT = TextBox.integer(5, 1, 1000).onSubmit(s -> buy(Long.parseLong(s)));
... at("12", "24", PdaTextBox.field(COUNT, "COUNT", 100))
```

- `TextLine` + `TextField` remain for command lines (history, Enter clears: Terminal, Wiki search).
- Demo: `PdaFieldsDemo` (count 1..100, price 2 decimals, name), registered only with `-Dwflib.pda.fieldsDemo=true`; test: `Pluginless/tools/pda/run.py --apps wflib:fields_demo` with a script that clicks a field and types (`pointer` / `click` / `text` / `key`).
- Gap: IME composition, Ctrl+Z, double-click word select unimplemented; paste only through `KeyboardHandler.getClipboard` (system clipboard); scroll of a very long box checked by reading, not screenshot.

PDA UI audio consists only of bundled `wflib:pda.click` (hit) and `wflib:pda.hover` (beep). Tab/page changes use click. Raising/lowering and alerts are silent. The Sounds setting gates both UI sounds.

## 106. Music (`pda/music/`, client `pda/music/client/`)

- Sources: SERVER `<world>/pda_music/**`, LOCAL `<gameDir>/pda_music/**`; `.ogg|.oga|.opus`, depth <= 4, no symlinks, <= 64 MiB, <= 512 server / 2000 local entries.
- Playback client-local only: head-locked `MusicSound` (`wflib:pda_music`, source MASTER, `canStartSilent`), nothing broadcast. Stops when PDA leaves inventory / logout.
- `OggAudio.probe` = gate for EVERY byte path (server scan, server serve, local scan, playback); nothing native sees unprobed bytes:
  - single logical stream, per-page CRC, contiguous sequence, monotonic granule, BOS first / EOS last, no trailing data
  - Vorbis: id/comment/setup headers, mono|stereo, 8-192 kHz; Opus: OpusHead family 0, mono|stereo
  - corrupt/truncated/random => `IOException`; tags tolerant (partial kept)
  - Vorbis additionally trial-decoded by STB before play (`PcmSource.Vorbis`)
- Names: `OggAudio.validName` + `resolve().normalize().startsWith(root)` + `NOFOLLOW_LINKS`.
- Server download: `MusicFetchPacket(transfer, name)` -> `MusicChunkPacket` x 60000 B, 4 chunks/tick/player, one transfer per player; `total == 0` = refused. Client holds the file in memory (2 server tracks cached), re-probes.
- Metadata: Vorbis comment / OpusTags `TITLE ARTIST(ALBUMARTIST) ALBUM`; cover = `METADATA_BLOCK_PICTURE` (front cover preferred) or `COVERART`, PNG|JPEG magic, <= 8 MiB, <= 2048 px (STB), letterboxed square, texture `wflib:pda_music/cover`.
- Opus = Concentus via `OggOpus` (shared with radio); Vorbis = LWJGL `STBVorbis` (`NativeBytes` refcount: source + readers).
- Playlists + volume / shuffle / repeat: `resources/wflib/pda_music.json`, entries `(src, file)`; missing files shown + skipped.
- Seek: bar drag debounced 6 ticks then decoder restart. Position = samples read - 4 engine buffers (~0.3 s lead).
- Gaps: mono|stereo only; no upload; no gapless; PDA grid 12 tiles (Music = 6th); server list refresh on tab / `R`.
- Tests: `OggAudioTest` (fixtures `src/test/resources/pda_music`). Harness-verified: local + server tabs, Opus + Vorbis audio (wave backend: 330 / 440 Hz), cover, pause / resume / seek, playlist create + add + persist. Unverified: dedicated server serve (SP integrated only), shuffle ordering, JPEG cover.

## 107. Theme (`client/PdaTheme`, `SettingsApp`, `music/BackgroundImage`)
- Settings app: accent / text / panel hex (`#RGB` | `#RRGGBB`, live), panel opacity (0.05-1), background. `resources/wflib/pda.json`, saved 0.7 s after last change.
- `PdaShell.BACK|BAR_BACK|PANEL|HOVER|PRESS|EDGE|TEXT|DIM|ACCENT` = `pda.th_*` signals, not literals => every app themed. `PANEL` = opaque button fill; `panel()` = opacity-scaled fill. hover / press / edge / dim / back / bar = mixes of the three colours. `ALERT` fixed.
- Merged with the gamma themes (`client/theme`): typing a colour selects the CUSTOM theme (built from accent / text / panel), any theme reads `pda_theme.*`; `pda.th_*` and `PdaTheme.accent()|text()|dim()` follow the active theme; opacity scales `pda.th_panel` / `pda.th_bar` in every theme; Reset = CLASSIC.
- Canvas-drawn apps: `PdaTheme.accent()|text()|dim()`. Gap: `TextField` ints + already-logged terminal lines keep build-time colours.
- Background: SERVER `<world>/pda_backgrounds/*.{png,jpg,jpeg}` (flat, <= 64, <= 4 MiB, <= 2048 px). `BackgroundImage.check` = signature + IHDR / SOF dims + IEND / EOI tail. Same fetch/chunk path as music (`MusicFetchPacket.background`, one transfer per (player, kind)); client re-decodes with STB, centre-crop to 384x240, box-shrink to <= 768 px. Saved name re-requested once per world join; missing => status text.
- Tests: `BackgroundImageTest`. Harness-verified: list, fake.png rejected, PNG background, hex accent, opacity, persistence. Unverified: JPEG background, dedicated server.
