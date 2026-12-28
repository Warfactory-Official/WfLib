"""Art direction and runtime bindings. Units are blocks. Span includes the tail surfaces."""
from math import cos, pi, sin
from pathlib import Path
from typing import NamedTuple

ROOT = Path(__file__).resolve().parents[2]
WF = ROOT / 'src/main/resources/assets/wflib'
CA = ROOT.parent / 'CombinedAssault/src/main/resources/assets/combinedassault'


# Folded OBJ remains the source of inventory, station and collision bounds.
# Flight rigs use a second OBJ only where the silhouette deploys.
# Right wing pivot in the OBJ's XY plane and signed rotation to the stowed pose.
CRUISE = dict(x=.307, y=3.342, degrees=-85)
STEALTH = dict(x=.439, y=5.13, degrees=-56)
WING_HINGES = {
    'WF-12': CRUISE, 'WF-12B': CRUISE, 'WF-12C': CRUISE, 'WF-12F': CRUISE,
    'WF-12D': dict(x=.303, y=3.259, degrees=-42), 'CS-04': dict(x=.376, y=3.342, degrees=-79),
    'RF-2': STEALTH, 'RF-8': STEALTH,
}
# Outer panels folding about the length: crease radius, {panel angle: signed rotation to the stowed pose}.
WING_FOLDS = {
    'H-12': (.9, {0: 105, pi: -105}),
    'SC-5': (.86, {pi/4+pi/2*i: 112 for i in range(4)}),
}


def hinges(code):
    """Moving parts as the client reads them. OBJ space, degrees from flight to stowed."""
    if code in WING_HINGES:
        h = WING_HINGES[code]
        return [dict(part=part, pivot=[side*h['x'], h['y'], 0], axis=[0, 0, 1], degrees=side*h['degrees'])
                for part, side in (('wing_left', -1), ('wing_right', 1))]
    if code in WING_FOLDS:
        radius, panels = WING_FOLDS[code]
        return [dict(part=f'fold_{i}', pivot=[round(radius*cos(a), 6), 0, round(-radius*sin(a), 6)], axis=[0, 1, 0],
                     degrees=degrees) for i, (a, degrees) in enumerate(panels.items())]
    return []


DEPLOYED_SPAN = {
    'RF-2': 6.45, 'RF-8': 6.45, 'H-12': 3.7, 'SC-5': 3.5,
    'WF-12': 3.14, 'WF-12B': 3.14, 'WF-12C': 3.14, 'WF-12F': 3.14, 'WF-12D': 2.76,
    'M31': .52, 'M30-AW': .52, 'MGM-140': 1.05, '9M114': .34, '9K121': .39,
    'BGM-71': .45, 'FGM-148': .34, 'FIM-92': .20, '9M32M': .25, 'TV-4': .39,
    'GR-2': .31, 'CS-04': 3.06, 'AB-3': 1.74,
}


class Store(NamedTuple):
    name: str
    length: float
    diameter: float
    span: float
    hull: str
    payload: str
    paint: str
    code: str
    mesh: str
    skin: str
    assets: Path


def stores():
    for line in TABLE.splitlines():
        if not line or line.startswith('#'):
            continue
        name, length, diameter, span, hull, effect, paint, code, *paths = line.split()
        ca = name.startswith('@')
        name = name.removeprefix('@')
        key = 'missile_' + name if ca else name
        mesh, skin = paths or (key, key)
        yield Store(key, float(length), float(diameter), float(span), hull, effect, paint,
                    code, mesh, skin, CA if ca else WF)


TABLE = """
# Nose-up airframes. Keep the original public model and texture paths where possible.
missile_v2              7 .76 1.94 cruise he olive WF-12 missile_v2 v2_rocket
missile_v2_bu           7 .76 1.94 cruise pierce sand WF-12B
missile_v2_cl           7 .76 1.94 cruise cluster olive WF-12C
missile_v2_decoy        7 .76 1.94 decoy decoy grey WF-12D
missile_v2_inc          7 .76 1.94 cruise fire olive WF-12F incendiary_missile incendiary_missile
missile_strong          6 .86 1.34 ballistic he pod B-06
missile_strong_bu       6 .86 1.54 ballistic pierce olive B-06B
missile_strong_cl       6 .86 1.54 ballistic cluster sand B-06C
missile_strong_emp      6 .86 1.54 ballistic emp slate B-06E
missile_strong_inc      6 .86 1.54 ballistic fire khaki B-06F
missile_huge            11.75 1.04 1.28 silo nuclear fog N-90 icbm icbm
missile_huge_bu         13.5 1.62 2.94 heavy pierce sand N-91B missile_huge missile_huge_bu
missile_huge_cl         13.5 1.62 2.94 heavy cluster olive N-91C
missile_huge_inc        13.5 1.62 2.94 heavy fire khaki N-91F
missile_atlas           11.75 1.04 1.45 atlas frag steel A-32 missile_frag missile_frag
missile_atlas_doomsday  14.44 1.9 3.75 twin nuclear slate AX-01 missile_atlas missile_atlas_doomsday
missile_atlas_doomsday_weathered 14.44 1.9 3.75 twin nuclear worn AX-01 missile_atlas missile_atlas_doomsday_weathered
missile_atlas_tectonic  14.44 1.9 3.75 twin quake sand AX-09
missile_atlas_thermo    16.905 1.48 3.85 pershing marv sand AX-40
missile_cluster         7 .93 1.54 cruise cluster pod CS-04
missile_cluster_part    .70 .118 .172 bomblet cluster olive CS-1
missiletaint            4 .51 1.06 tank gas olive CX-1 chemical_missile chemical_rocket
missile_nerve           4 .51 1.06 tank nerve olive CX-2
missile_agent_orange    4 .51 1.06 tank spray olive CX-3
missilethermo           6.9 .72 1.54 ballistic speed pod S-6
missileneon             16.905 1.28 3.7 wave hyper steel H-12 hypersonic_missile hypersonic_missile
missile_supersonic_cruise  16.905 1.25 3.5 brahmos speed pod SC-5 missileneon missileneon
missile_stealth         11.02 1.1 6.45 wing stealth slate RF-2
missile_emp             11.02 1.1 6.45 wing emp slate RF-8
missile_abm             8.5 .62 1.42 interceptor intercept patriot AB-1 missile_abm abm_missile
missile_abm_supersonic  8.5 .67 1.48 interceptor speed patriot AB-2
missile_abm_hypersonic  8.5 .74 1.52 interceptor hyper patriot AB-3
missile_micro           5 .66 1.05 micro he olive M-01
missile_micro_bhole     5 .66 1.05 micro void slate M-04
missile_micro_emp       5 .66 1.05 micro emp grey M-05
missile_micro_schrab    5 .66 1.05 micro nuclear sand M-07
missile_micro_taint     5 .66 1.05 micro gas khaki M-09
missile_torpedo         5 .52 .78 sub sonar naval T-01
missile_torpedo_bottom  5 .55 .79 sub deep naval T-02
missile_torpedo_fast    5 .45 .67 sub fast naval T-03
missilecarrier          15.75 1.9 2.25 carrier cargo ivory LV-3
missilebooster          9 .88 1.01 motor boost ivory SR-9
missile_shuttle         12.687 2.3 6.46 shuttle cargo ivory OV-4
shahed_body             7.897 .88 5.978 delta frag ceramic L-16 shahed_body shahedtxt
shahedjarty_body        7.897 .88 5.978 delta jet carbon L-20 shahedjarty_body shahedtxtjarty
# Measured pod / shoulder / pylon envelopes
missile_atgm            1.63 .168 .239 optic tv rail TV-4
missile_guided_rocket   1.87 .115 .19 guided laser grey GR-2
missile_fim_92          1.52 .076 .144 ir ir olive FIM-92
missile_9m32m           1.46 .075 .143 ir ir khaki 9M32M
missile_fgm_148         1.16 .127 .20 javelin tandem olive FGM-148
missile_gmlrs           4.28 .213 .248 gmlrs he pod M31
missile_gmlrs_aw        4.28 .213 .248 gmlrs frag pod M30-AW
missile_atacms          4 .53 .65 atacms he pod MGM-140
# Combined Assault. Length and maximum cross-section are taken from the store nodes.
@agm_114 1.57 .167 .249 optic tandem apache AGM-114
@agm_65  2.39 .302 .587 maverick tv sage AGM-65
@akd_10  1.79 .164 .25 optic laser khaki AKD-10
@kh_31   5.19 .365 .62 krypton laser fog KH-31
@shturm  1.625 .119 .151 tube tandem carbon 9M114
@vikhr   2.125 .116 .132 tube laser carbon 9K121
@tow     1.50 .143 .163 tow tandem tow BGM-71
@fb_10   1.9 .12 .23 radar sarh khaki FB-10
@aim_9   2.825 .125 .315 ir ir fog AIM-9
@aim_132 2.88 .142 .31 ir ir grey AIM-132
@magic   2.73 .15 .31 ir ir ivory R-550
@r_73    2.31 .145 .246 ir ir ivory R-73
@pl_8    2.64 .151 .307 ir ir ivory PL-8
@aim_120 3.51 .178 .45 radar radar fog AIM-120
@mica    3.08 .16 .418 mica radar grey MICA
@r_77    3.405 .20 .57 grid radar ivory R-77
@pl_12   3.36 .19 .535 radar radar fog PL-12
@df_41   11.75 1.10 1.38 silo he pine DF-41
"""
