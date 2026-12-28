# Missile art

[Inspect the missiles on ten vehicles](mounted.html) or
[compare the Blender models with real-world references](references.html).
Keep `catalogue.png` beside the guide. The sketches show identifying features
at a common display size. Each entry links to its sources and identifies
which details are speculative.

[Open the packed Blender scene](missiles.blend) or [view all 71 variants](catalogue.png).
The first six rows of the sheet are WfLib, the final two are Combined Assault.
The sheet scales the models for comparison. The Blender scene uses one unit per block.
Collections group the airframes by construction. Each object has a designation,
payload and runtime resource ID in its custom properties.

The 22 airframes with two poses have a second object below the flight lineup
in **Carried variants**. The ordinary OBJ is used for inventory, rack and
gameplay dimensions. The flight rig reads the optional `flight_model` path
from that same JSON. Both poses share the texture. On the WF-12 family, CS-04, RF-2 and
RF-8 the two wing groups swing from the carried shape into the flight shape; on H-12 and SC-5 the outer
panels unfold about a crease along the length. Other
two-pose models change at launch. Bounds still come from the carried mesh.

## Wing deployment

[See the three airframes](wingproof.png) · [Watch the wing test](deployment.mp4) · [View the L-16 in Minecraft](shahed-in-game.png)

The clip uses Minecraft 1.21.1 NeoForge client captures at quarter speed.
The test slowed translation to keep both models in view during the sweep.
RF-2 is above WF-12. In normal play deployment takes 0.4 seconds at 20 TPS.

The Blender scene opens at frame 10 with the wings extended. Scrub frames
1–10 at 20 fps on `missile_v2` or `missile_stealth`. Frame 2 is the last
folded frame. Both sides ease out to their final sweep at frame 10. The
L-16 (`shahed_body`) has a fixed delta wing and a separate two-blade propeller
driven by WfLib in flight. The L-16 omits the rocket exhaust effect.

Swinging wings are in `WING_HINGES` and creased panels in `WING_FOLDS`, both in
`catalogue.py`. The exporter bakes the stowed pose into the normal OBJ, writes
each moving part as its own group into the flight OBJ, and lists pivot, axis and
angle under `hinges` in the model JSON. The client poses those groups from that list. Server and client should run
matching builds because the missile spawn packet includes the age when
tracking starts. A newly tracked projectile past tick 10 stays open.
`validate.py` tests 41 angles per model against the carried geometry and
checks that the wings stay on their respective sides.

## Rebuild

Keep the WfLib and CombinedAssault checkouts side by side. Run these commands in
WfLib with Blender 5.2, Python, Pillow and NumPy available. The build overwrites
the generated scene and runtime assets in both checkouts.

```sh
blender -b --factory-startup --python-exit-code 1 -P art/missiles/build.py
python -B art/missiles/paint.py
blender -b --factory-startup --python-exit-code 1 -P art/missiles/build.py
python -B art/missiles/validate.py
blender -b --factory-startup --python-exit-code 1 -P art/missiles/mounts.py
blender -b --factory-startup art/missiles/missiles.blend -P art/missiles/preview.py
blender -b --factory-startup art/missiles/missiles.blend -P art/missiles/preview.py -- --all
```

Edit dimensions, airframe families, paint and payload combinations in
`catalogue.py`. The wrap, hardware and fin panels share one sheet per
variant, laid out on a 512 x 256 grid and painted at 16 pixels per block (32 or 64
on thin rounds). `paint.py` reads the exported meshes to keep stencils clear of
fittings, so run it after `build.py`; the second build packs the new sheets. The OBJ writer exports Blender mesh coordinates without the
display translation, with the tail at zero and the nose along game +Y.
The two drone propellers remain separate parts for WfLib's rotor system.

## Mount checks

`mounts.py` imports the vehicle GLBs and external atlases in background
Blender. The default pass covers the ten vehicles in the original inspection
gallery. Append `-- a10 av8b ah64d ka52 f22a su33 su47 mq9 m142 mim104 f16c f35a mi24 rafale tornado`
for all 15 vehicles. The gallery predates the latest aircraft mesh changes.
The surface test checks neighboring stores, closed doors and covers. It
reports contact with the body, wing and mounting hardware for inspection.

Append `-- --render` to the mount command for all ten inspection renders,
or `-- --render ah64d su33` for a subset. Copy the resulting PNGs from
`build/ordnance` to `art/missiles/fit` to refresh the installed views.
The renders hide doors and covers for inspection. The Patriot view also
hides the generator and rails in front of the canisters.


`validate.py` reads the exported geometry, Java bindings, item tags, vehicle
definitions and GLB bounds. The current pack has 44 full aircraft stores
and 16 tube covers. The Ka-52 and Mi-24 keep their authored covers. The
renderer fits the other rounds to their individual stock mesh bounds,
including 388 tagged alternate combinations. These are bounding box checks.
The Blender surface tests cover the displayed loads only.

| Mount | Measured constraint in blocks |
| --- | --- |
| M142 | Six 4.28 stations, 0.26 cell colliders. The single ATACMS uses the 4.0 pod length and the common outer frame. |
| MIM-104 | Four 3.5 stations with 0.8 Ã— 0.8 canister colliders. The holder scales long rounds down. |
| MQ-9 | Six 1.9 stations with 0.36 Ã— 0.36 pylon colliders. |
| TOW | Ammo can measures 0.168 Ã— 0.172 across and 1.558 along the mount. |

The MQ-9 uses the vehicle script's Stinger adapters. Station renderers leave 0.1% clearance at each end of
a full-length round. The M142 vehicle script uses all six covers for a single ATACMS. Its GLB always
contains the six internal tubes, so the single round is checked against the
shared housing. The Kilo and Osa use internal slots without visible round sockets.
Flight bounds, the fallback caliber and default turn rate can depend on the OBJ
dimensions. Keep these in mind when changing the art.
