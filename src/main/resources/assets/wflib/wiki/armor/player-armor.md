---
title: Player armour
summary: DT, DR, plates, wear, backface and hazards. How worn armour decides what hurts.
icon: wflib:plate_carrier
items: [wflib:plate_carrier, wflib:combat_helmet, wflib:hazmat_suit]
keywords: [armor, vest, plate, kevlar, ceramic, steel, dt, dr, backface, helmet, hazmat]
priority: 80
---
# Player armour

Every piece you wear is one or more **layers**. Each layer has a row of numbers **per damage type**. All layers on the body hit are added up, then the hit is reduced.

## Damage types

| type | what it is |
|---|---|
| kinetic | bullets |
| sharp | knives, bayonets, spikes, claws |
| impact | blunt force, crush, backface behind a plate |
| blast | overpressure and fragments |
| thermal | fire, lasers |
| chemical | gas, corrosives |
| radiation | shielding mass |
| electric | discrete zaps |

## How a hit resolves

1. **DT** (threshold): a flat amount of damage removed first.
2. **DR** (resistance): a share of what is left removed, never above 95%.
3. Whatever remains goes to the body.

Round **armour-piercing** values lower DT and DR for that hit.

| outcome | meaning |
|---|---|
| stopped | nothing got through |
| reduced | armour ate at least 15% of the hit |
| through | armour barely mattered |

A stopped hit still counts as a hit for wear. A burst against a plate wears it hit by hit.

## Wear

- Every layer has a **condition**. It falls when the layer absorbs damage.
- **Hardness**: a hit below it only scuffs (5% wear). Above it, the excess wears the layer in full. Steel plates have a high hardness, so buckshot marks them but does not grind them.
- **Worn floor**: the share of rating a layer keeps at zero condition. Steel keeps 40%. Ceramic keeps none: spent ceramic is nothing.
- Wear is attributed to the layer that ate the hit, so a vest and its plates wear separately.

## Plates and carriers

A plate carrier has **insert slots**. Each plate keeps its **own** condition. A carrier alone is soft armour; its plates give it rifle protection. Plates come from content packs (the default set is `ma_plates`).

### Penetration rating

Plates are rated in **mm of steel (RHA) they can stop**, against the round's penetration at the moment it hits. Under the rating the plate holds. Over it, the plate fades to nothing at 15% above. Distance matters: a round slows, so its penetration falls.

### Cores

A round's penetrating core scales the rating. Each plate lists a multiplier per core: `tip`, `hard`, `tungsten` (`soft` is always 1).

| core | rounds | steel | ceramic | UHMWPE | aramid |
|---|---|---|---|---|---|
| soft | lead ball, pistol | 1 | 1 | 1 | 1 |
| tip | M855, M855A1, 7.62x39 PS | 1 | 1 | 1 | 0.9 |
| hard | AP (M61, 7N24, B32) | 0.75 | 1 | 0.6 | 0.5 |
| tungsten | M995, SLAP | 0.6 | 0.9 | 0.5 | 0.4 |

Hollow points do extra damage to flesh. Armour meets the hit without that extra, and the extra shrinks with the share the armour absorbs.

Soft armour stops lead; hard steel cores punch through polyethylene and aramid, so those need more rating to hold AP.

### Tiers

| tier | reference rounds (NIJ 0101.07 / 0123.00) | notes |
|---|---|---|
| HG1 | 9mm FMJ, .357 Mag | soft panels |
| HG2 | 9mm, .44 Mag | soft panels, thin steel |
| RF1 | 7.62x51 M80, 5.56 M193 | steel or UHMWPE; M855 and 7.62x39 can beat the lighter ones |
| RF2 | RF1 plus 5.56 M855, 7.62x39 mild steel | UHMWPE or ceramic hybrid, heavy steel |
| RF3 | .30-06 M2 AP | ceramic only |

Each tier has three plates: **barely** clears the tier, a **standard** one, and one with **margin** (heavier steel or better ceramic). Weight, durability and backface differ:

- Steel: many hits, heavy, low backface.
- UHMWPE: light, several hits.
- Ceramic: lightest for its tier, **few hits**, fails fast once cracked.
- Soft panels (aramid, UHMWPE): HG tiers only, highest backface, sharp protection too.

## Backface (blunt)

Absorbing a bullet is not free. A layer can convert part of what it **absorbed** from a kinetic or sharp hit into **impact** damage on the wearer:

- The converted share is set by the layer's `blunt` value (0 to 0.35).
- It is then reduced by the **impact** rows of the same armour. Padding behind a plate lowers it.
- A hit can be fully stopped and still bruise.

Soft weave converts a lot (large dent behind the vest). Hard plates convert less.

## Hazards

Fire, gas and radiation work differently: they are a **rate**, not a hit.

- A hazard has a **tier**: condition points per interval (default every 5 ticks).
- Armour has its own tier for that type. The hazard's tier is **reduced** by the armour's, not gated.
- First contact with a splash costs a share of maximum condition (default 4%), cut by DR.
- A sealed suit is tier, not DT: a hazmat suit shrugs off gas but stops no bullets.

## Suits and slots

Some pieces are **suits**: they occupy other slots while worn. Those slots refuse items, and hits there resolve against the suit.

Some pieces cannot be put on or taken off alone. Another player has to help, or you use an armour stand (config: `selfDress`, `assistTicks`, `standTicks`).

## Vanilla armour

Vanilla armour with no authored profile gets one derived from its own defence and toughness. Its vanilla attributes are stripped so it is not counted twice. Mobs use the same system, and their natural hide counts as a layer that never wears.

## For pack authors

Rows are written in a pack's armour definition:

```
"protection": {
  "kinetic": {"dt": 20, "dr": 0.5, "hardness": 15, "blunt": 0.2, "rating": 8.2, "cores": {"hard": 0.75, "tungsten": 0.6}},
  "impact":  {"dr": 0.4}
}
```

See `PACK_FORMAT.md` (Armor) in MineAssault, and datapack profiles at `data/<ns>/wflib/armor_profiles/<item>.json` for any item.
