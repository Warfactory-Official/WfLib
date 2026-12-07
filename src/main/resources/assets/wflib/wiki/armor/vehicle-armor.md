---
title: Vehicle armour
summary: Plates, slope, penetration, ricochet, spall, ERA and slat. How a vehicle stops a round.
icon: minecraft:iron_block
keywords: [armor, armour, tank, plate, rha, slope, ricochet, spall, era, slat, hull, overmatch, heat]
priority: 70
---
# Vehicle armour

Vehicle armour is measured in **millimetres of rolled homogeneous steel** (RHA equivalent), against a round's **penetration**. Angle counts: a sloped plate is thicker along the shot.

## The model

Hits resolve against **plates**. A plate has a facing, a slope and a stack of **layers** (steel, air gaps, composites, ERA). The round walks through the layers as one budget:

- each solid layer costs `thickness x material factor / cos(slope)`
- the round is **defeated** if its budget is not larger than the cost
- shaped charges (HEAT) read the **CE** factor, kinetic rounds the **KE** factor
- a gap in front of a shaped charge weakens its jet; tandem warheads ignore this

## Where a shot lands

| priority | source |
|---|---|
| 1 | a **bound plate** (mesh face tied to a plate) |
| 2 | the first matching **zone** (a box on the model) |
| 3 | the **part**'s faces (a turret turns with its plates) |
| 4 | the **hull** faces (front, side, rear, top, bottom) |

Zones, parts and hull faces are coarse. Bound plates carry the real figures. A vehicle with every hull face at zero is **not armoured** and uses the stock damage model.

## Ricochet

The **round** owns ricochet. If it strikes too shallow, it skates off.

| round | skates beyond |
|---|---|
| AP | 70 degrees |
| APDS | 75 degrees |
| APFSDS | 82 degrees |
| HESH | 85 degrees |

A big enough calibre for the plate (overmatch) does not skate. A skating bullet flies on deflected.

## What happens inside

- **Stopped**: absorbed or partial. A partial hit damages the hull but nothing behind.
- **Through**: the round exits the plate with less speed and keeps going.
- **Hull damage** scales with how much of the plate was beaten. Soft skin (doors, glass, fenders, hatches) passes only 15% to the hull pool, structural shell passes 100%.
- **Crew and modules** are hurt only if the round gets past the plate.
- **Spall**: when a plate is defeated, fragments spray behind it and hit occupants and modules. Stopped or ricocheted rounds make none.
- **Armour stack rule**: a plate stopping the round within 1.5 m behind another counts the whole stack, so a thin skirt over a thick hull does not make the tank weaker.

## Materials

| material | notes |
|---|---|
| rha | reference |
| hha | harder, better against kinetic |
| cast | slightly worse than rolled |
| aluminium | light, weak, more spall |
| nera | strong against shaped charges, weak against kinetic |
| spall liner | no stopping power, cuts spall |
| glass | brittle, very weak, large spall |
| laminated | brittle, weak, moderate spall |

**Brittle plates** (glass, laminated) wear **per plate** and chip. A chipped pane gets thinner and will not heal. Every brittle plate on the shot line chips, including the exit pane. Ricochets do not chip.

## Blasts and shaped charges

- **Explosions** cast rays at the hull and test them against the struck plate. Closer and bigger blasts penetrate more.
- **Fragments** carry their own penetration and fall off with distance.
- **Jets and EFPs** walk along their axis from the detonation point.
- **HESH** crushes against the plate and throws spall behind it without penetrating.
- **Open hatches** let blast and heat reach the seat. A closed hatch shields it.

## Explosive reactive armour and slat

Players can **fit, refill, strip and weld** ERA bricks and slat bars on the hull. They are traced like plates but never collide. ERA reacts to shaped charges; slat sets a standoff gap.

## Reading it in game

- **F3** shows the plate under the crosshair: face, part, zone, KE and CE.
- **F3+B** colours bound faces by plate and unbound faces by line-of-sight thickness (blue thin, red thick, grey none).
- **Hit panel**, while boarded, shows the plate, angle, efficiency and path of your last hits.
- `/combinedassault ballistics probe` prints the same plate line.

## Wear

Plates wear with hits. A fully worn region keeps a fraction of its plate (default 60%).

## For pack authors

See CombinedAssault `docs/vehicle-pack-format.md`, section 3.7 (armour) and section 16 (ERA and slat).
