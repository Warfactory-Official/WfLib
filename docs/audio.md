# Audio (`audio/`)

Every weapon, blast and round sound of WFLib, MineAssault, CombinedAssault goes through here; vanilla `playSound` for one => no travel time, no layers, no caps.

| piece | side | |
|---|---|---|
| `SoundSpec` | both | one layer; JSON id string or object; `gain(d)`; `Curve`, `EngineSound` (engine def) |
| `Blasts` | both | built-in layer sets: `small`, `large(range)`, `pop`, `sonicBoom`; `thump` / `smallTail` for sets of one's own |
| `Report` | both | muzzle report class by calibre; layers under every gun's own recording |
| `WfAudio.at` | server | `SoundAtPacket` to players within the widest layer; `trackers(entity)` = skip set for sounds the entity's own copy plays |
| `Emitter` / `Cue` | client | world sound (MASTER, attenuation NONE, gain set per tick) / head-locked |
| `Sounds.at`, `SoundScheduler` | client | one-shots + travel time (`C` = 343 m/s), frame-precise; queue cap 512 |
| `EnginePlayer`, `AlertChannel` | client | engine loops from an `EngineSound`; highest-priority alert loop |
| `AudioMixer.addCabin` | client | enclosure muffle provider (max over providers) |
| `Reports` | client | plays `Report` layers per weapon: voice caps, retrigger floors; `shot` = body + report |
| `WfAudio.shot` | server | one mounted-weapon shot (`ShotPacket`) past the entity's trackers |
| `RoundCracks` | client | sonic crack of every WFLib round; `OVERRIDE` hook (MineAssault: pack `crack`) |
| `Voices` | client | per-owner one-shot cap; displaced oldest `Emitter.fadeOut(2)` |

- Gain: 1 to `ref = max(0.15 range, from)`, `(e^-3n - e^-3)/(1 - e^-3)` to `range`. Vanilla reach = `max(volume, 1) x attenuation` => never used for wflib sounds.
- Air absorption (Emitter): `t = clamp((d/range - 0.2)/0.8)`, LF `1 - 0.25t`, HF `1 - 0.99t`.
- Cabin: `m` slewed 0.25/tick x config `cabinMuffle`; LF `1 - 0.65 m s`, HF `1 - 0.85 m s`; share `s`: category (`EXPLOSIONS` 0.4, `ALERTS` 0, others 1), vanilla world sounds 1, relative 0.
- Doppler: OpenAL, `alSpeedOfSound(17.15)` (blocks/tick), source velocity = Emitter displacement/tick - camera displacement/tick, listener 0. Step > 20 blocks => 0 that tick.
- Filter: one EFX low-pass object; params copied at `AL_DIRECT_FILTER` attach => reuse safe. `AL_DIRECT_FILTER` holds one filter: a second writer erases the first. Applied at channel start (`PlaySoundSourceEvent`, sound thread) and after `SoundEngine.tickNonPaused`; unity => `AL_FILTER_NULL`.
- Variant (`SoundDeck`, every `Emitter`): shuffled deck per event (entries x weight), reshuffle never leads with the last dealt; total weight > 64 => vanilla draw.
- Volume: per-category config + Sound options sliders (`MixinSoundOptionsScreen`); vanilla category sliders do not reach wflib sounds.

## Layers

- Shot = own recording (dry) + `Report`: thump (near), far report, tail. Blast = near + far + thump + tail.
- Tail (`SoundSpec.tail`) = recorded echo per surroundings, not reverb: open ground returns nothing to a ray tracer => SPR adds ~0 outdoors (rifle t40, field / street / wood: 0.87 / 0.85 / 1.00 s with SPR on).
- Tail gain x `(1 - enclosed)`; aux sends cut on tail sources => never both echo and room reverb.
- `Surroundings`: listener's place, not the source's.
- Report far layer reach decides how far gunfire carries; suppressed => no report.
- Automatic fire: tails retrigger at most every 0.15 s, 2 voices => one held bed, last one rings out.

## Sound Physics Remastered

| | loaded + enabled | absent / disabled |
|---|---|---|
| room reverb | SPR | `RoomReverb`, wflib world sounds only |
| occlusion | SPR's direct filter, multiplied into ours | none |

- SPR writes the direct filter at `Channel.play` HEAD, `AudioMixer` right after => erased unless `MixinSoundPhysics` records it per source.
- SPR ids per AL context: voice chat has its own => map is thread-local.
- `updateMovingSounds` off (pack default) => reverb and occlusion frozen at sound start.

## Recordings

- `tools/audio/weapon_synth.py <dir of CC0 sources>`; sources: `assets/wflib/sounds/report/SOURCES.md`.
- Mono: stereo buffers are not positioned by OpenAL.
- Decoded peak < 0 dBFS: Vorbis decode clips to 16 bit; `write` checks the decoded file.
- High-passed at 28 Hz: inaudible, eats the headroom.
- Tuned by measurement, not by ear.

## Gaps

- NTM and vanilla (`Level.explode`) blasts: own sounds.
- No occlusion without SPR.
