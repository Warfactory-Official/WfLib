# Knockdown

System `knockdown`, requires `ragdoll`. Input seam: `damage.api.BodyImpulses` (physical units, posted whatever the damage).

## Rulings (user)
- 80 kg body. Rifle fire stopped by plates never disables; .50 BMG stopped by a plate floors, also far out; heavy / slow rounds stagger or floor; fast rounds pass through.
- Landing from > `fallBlocks` (`wflib/knockdown.toml`, default 10): floors, on impact, not in the air.
- First person view takes part of the head's tilt, never all.
- Down = no control, first person kept, tumbling injures. Conscious => gets up by itself, onto the feet; into PRONE only with keys out of it (`Knockdowns.endProne`), else stuck there.
- Stagger threshold 0.6 kept; no control while recovering, however long that takes (~0.5-1 s).

## Stagger
- Kajita 2003 preview control (`CartTable`) takes footsteps as given; footholds here = capture point (`Steps`).
- `Balance` alone judges hits; the run only decides whether the feet catch the body. Falls from it: ledge, block up to the hips, a further shove.
- Server never moves a real player's stagger: owner's client does, server runs a copy from the owner's `Begun` on, compares ways, puts a cheat where the copy ended. View tilt alone removed: undetectable.

## Traps
- State update without the jerk terms (`T^3/6`, `T^2/2`) => tracking error 0.3 m instead of 3 mm; pressure clamp on the acceleration instead of the jerk => body stops by itself.
- Swing not a whole number of ticks => both feet move in one tick.
- Lock off BEFORE `AhfStance.request`: refused under DOWNED.
- DOWNED lock on AFTER the sim began: else the body starts from the lying pose.
- `ImpactMeter`: gravity credit over the window FORBIDDEN (floor already carries the body: 10 blocks -> 14.6); `|v - then|` FORBIDDEN (rebound: 5 -> 7.6); height lost FORBIDDEN (slow roll downhill = one long fall).
- Brace with stiff legs FORBIDDEN: body topples as a plank, head stop > limp.
- Ram judged by speed gained, never N s: 80 kg at 1 m/s = 80 N s, plate-stopped .50 = 17.
- Hull that holds the torso when they meet (bed, deck, cabin) stays non-solid until out of reach; tested swept back, a fast hull is already over its victim.
- Shots in tests: wait ~40 ticks after a get-up, a rising body holds the plate elsewhere. FakePlayer: add to the level or rounds miss; never pushes hulls itself.
- Tune reflexes on averages over a speed sweep (`RagdollTest`); single falls are chaotic.

- Get-up = server poses over the pose stream, DOWNED lifted `STANCE_LEAD` before its end, else the released body kneels and rises again. AHF accepts it only where the box fits => entity on `risenSpot` by then.
- AHF tilts any rig pose of weight < 1 again => blend into PRONE hands the pose over untilted, else legs swing overhead.
- FakePlayer never ticks its stance: prone arms / head read off it are not the drawn ones.

## Measured
- Stagger, flat floor: 0.75 us/tick per `glide` (block checks included), 0.4 us per `tick`.
- Load 0.6-0.98: 14-23 ticks, 2-4 steps, 0.3-0.95 m, lean 10-17 deg. Caught by steps up to load 1.12 sideways, 1.64 forward.
- Get-up 1.3-2.3 s; first person camera <= 0.15 blocks/tick.
- Head stop, 170 falls: reflexes ~0.7 x limp; worse only sideways from 3 m (2.7 vs 2.2, 3.6 vs 1.6 m/s).
- Live rounds, topple ratio: bare 5.56 0.03, bare slug 0.18 (exits with most of its momentum); steel plate: 7.62x51 muzzle 0.51, .50 at 250 / 400 / 600 m/s 0.67 / 1.06 / 1.60, 880 partly pierces 1.57.
- Humvee at 11 m/s: over the hood, thrown ahead, 15 damage.
- Transient floor sink on hard landings: limp 0.15 m, reflexes up to 0.20 m.
- Landing charged ~0.8 x height (5 -> 4.2, 10 -> 8.0): legs fold.

## Gaps
- AHF footing hook: 1.21.1 only.
- Hull collision: boxes, not convex shapes; a turning hull adds no surface speed; pressing down is ignored (no crushing). Decks still not solid.
- `ExplosionNukeGeneric` does not post.
- Get-up: limbs clip walls (head + trunk held out), hands sink into steps; no headroom / floor => plain 14 tick blend; end pose = unarmed, a held gun's arms blend in after.
- Mid-air flail and hand-to-wound not seen in game.
- 0.4% of bodies on a flat floor never sleep (3000 falls, 2000 ticks); 1% need > 500.
