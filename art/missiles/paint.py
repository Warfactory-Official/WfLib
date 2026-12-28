"""Bevelled plate sheets at a constant texel density. Reads the exported meshes to keep stencils clear of fittings."""
from math import pi
from pathlib import Path
from zlib import crc32

import numpy as np
from PIL import Image

from catalogue import stores

PAINT = dict(ceramic='a9a89c', olive='5f6a4a', khaki='7f7d58', sand='a08e66', grey='9ca2a2', slate='4a545c', worn='63664f',
             fog='b9bfc2', ivory='cfcfc3', pod='55614a', patriot='59624a', steel='858d92', naval='3c4c54', carbon='3c3e40', rail='7a8890',
             apache='4a5038', sage='6a7150', tow='6d6b42', pine='465a48')
BANDS = {'d9a21b': 'he intercept nuclear cluster tandem', 'c8651c': 'frag spray quake', 'a4281d': 'fire jet marv hyper fast', '8fae3a': 'gas', '3f9d78': 'nerve',
         '2f8fb0': 'emp tv sonar', '7f4fa3': 'void', '3d6390': 'deep decoy', '4b7fb0': 'radar sarh', 'b07a30': 'pierce speed ir', '4f8a5c': 'laser', 'd8d8d0': 'cargo boost', '6a757d': 'stealth'}
BAND = {p: h for h, ps in BANDS.items() for p in ps.split()}
RAMP = (.6, .78, .94, 1, 1.07, 1.26)
SMALL = ('optic', 'guided', 'ir', 'javelin', 'gmlrs', 'bomblet')


WIDTH = dict(M=5, W=5, N=5)
BITS = {c: r.split() for c, r in (l.split(' ', 1) for l in """0 7 5 5 5 7
1 2 6 2 2 7
2 7 1 7 4 7
3 7 1 3 1 7
4 5 5 7 1 1
5 7 4 7 1 7
6 7 4 7 5 7
7 7 1 2 2 2
8 7 5 7 5 7
9 7 5 7 1 7
A 2 5 7 5 5
B 6 5 6 5 6
C 7 4 4 4 7
D 6 5 5 5 6
E 7 4 6 4 7
F 7 4 6 4 4
G 7 4 5 5 7
H 5 5 7 5 5
I 7 2 2 2 7
K 5 5 6 5 5
L 4 4 4 4 7
P 7 5 7 4 4
M 17 27 21 17 17
N 17 25 21 19 17
O 7 5 5 5 7
R 6 5 6 5 5
S 7 4 7 1 7
T 7 2 2 2 2
V 5 5 5 5 2
W 17 17 21 27 17
X 5 5 2 5 5
- 0 0 7 0 0""".splitlines())}
ICONS = dict(
    burst='...#... .#.#.#. ..###.. ####### ..###.. .#.#.#. ...#...', atom='.##.##. ###.### .##.##. ...#... ..###.. ..###.. .......',
    drop='...#... ...#... ..###.. ..###.. .#####. .#####. ..###..', flame='..#.... ..##... .###.#. .#####. ##.#### ##..### .#####.',
    bolt='...##.. ..##... .##.... .#####. ...##.. ..##... .##....', dots='.#...#. ###.### .#...#. ...#... ..###.. ...#... .......',
    wedge='...#... ..###.. .#####. ...#... ..###.. .#####. .......', eye='..###.. .#...#. #..#..# #.###.# #..#..# .#...#. ..###..',
    ring='..###.. .#####. ##...## ##...## ##...## .#####. ..###..', wave='....... .#...#. #.#.#.# ...#... .#...#. #.#.#.# ...#...')
ICON = {p: k for k, ps in dict(burst='he frag tandem', atom='nuclear', drop='gas nerve spray', flame='fire', bolt='emp', dots='cluster',
                               wedge='pierce marv hyper speed fast', eye='tv laser radar sarh ir intercept', ring='void quake', wave='sonar deep').items() for p in ps.split()}
BANDED = ('gas', 'nerve', 'spray', 'fire', 'emp', 'decoy')
STRATEGIC = ('silo', 'twin', 'carrier', 'motor', 'heavy', 'atlas', 'pershing')


def rgb(h):
    return np.array([int(h[i:i+2], 16) for i in (0, 2, 4)], float)


def density(s):
    return 16 if s.diameter >= .4 else 32 if s.diameter >= .2 else 64


def obstacles(s):
    """Length fractions where rings, intakes or fins cover the two stencil lines (model +Z and -Z)."""
    out, radius = [], s.diameter/2
    depth = radius*(.7 if s.hull in ('wing', 'decoy', 'wave') else .93)
    for path in (s.assets/'raw_models/missiles').glob(s.mesh+'*.obj'):
        if path.stem not in (s.mesh, s.mesh+'_flight'):
            continue
        verts, group = [], {}

        def find(i):
            while group.setdefault(i, i) != i:
                i = group[i]
            return i
        for line in path.read_text().splitlines():
            p = line.split()
            if p[0] == 'v':
                verts.append(tuple(round(float(q), 4) for q in p[1:]))
            elif p[0] == 'f':
                first, *rest = (verts[int(q.split('/')[0])-1] for q in p[1:])
                for k in rest:
                    group[find(k)] = find(first)
        shells = {}
        for k in list(group):
            shells.setdefault(find(k), []).append(k)
        for q in map(np.array, shells.values()):
            lo, hi = q.min(0), q.max(0)
            if hi[1]-lo[1] > s.length*.6 or lo[0] > radius*.3 or hi[0] < -radius*.3:
                continue
            if max(hi[2], -lo[2]) > depth:
                out.append((lo[1]/s.length, hi[1]/s.length))
    return out


def marks(s, a, n, hull, mark, dark, xs, shoulder):
    """Stencils: designation both sides, payload square, family rings or roll pattern."""
    pale, ink = rgb('d6d4c6'), rgb('202224')
    text = ink if hull[3].sum() > 390 else pale
    small = density(s) > 16
    k = 2 if s.diameter >= 1.4 and not small else 1

    def write(x, y, word):
        for c in word:
            for r, bits in enumerate(BITS[c]):
                for b in range(WIDTH.get(c, 3)):
                    if int(bits) >> (WIDTH.get(c, 3)-1-b) & 1:
                        z = a[y+r*k:y+r*k+k, x+b*k:x+b*k+k]
                        z[:] = z*.14+text*.86
            x += (WIDTH.get(c, 3)+1)*k

    if s.hull in STRATEGIC:
        # Roll pattern: alternate quarters of two courses.
        for j, (p, q) in enumerate(((xs[1], xs[2]), (xs[-3], xs[-2]))):
            for i in range(4):
                if (i+j) % 2:
                    z = a[i*n//4:(i+1)*n//4, p:q]
                    z[:] = z/hull[3]*(rgb('2a2c2f') if hull[3].sum() > 300 else pale*.92)
    elif s.hull not in ('delta', 'shuttle'):
        x = ring = xs[0]+max(3, round((shoulder-xs[0])*.05))
        a[:n, x:x+1] = pale if s.hull in ('sub', 'interceptor', 'cruise', 'wing', 'decoy') else rgb('8a5a34')
        if s.hull in ('interceptor', 'sub', 'ir', 'guided', 'javelin', 'optic'):
            a[:n, x+2:x+3] = mark[3]

    icon = None if s.payload not in ICON else ICONS[ICON[s.payload]].split()
    busy = [(round(p*a.shape[1]), round(q*a.shape[1])) for p, q in obstacles(s)]
    if s.hull in ('twin', 'carrier'):
        busy.append((round(.6*a.shape[1]), round(.75*a.shape[1])))
    if s.hull not in STRATEGIC and s.hull not in ('delta', 'shuttle'):
        busy.append((ring, ring+3))
    if s.hull in STRATEGIC:
        busy += [(xs[1], xs[2]), (xs[-3], xs[-2])]
    band = [x for x in range(a.shape[1]) if s.payload in BANDED and (a[1, x] == mark[3]).all() and xs[0] < x < shoulder]
    if band:
        busy.append((band[0], band[-1]+3))

    def place(width, near):
        free = [x for x in range(xs[0]+3, shoulder-width-1) if all(x+width+1 <= p or x-1 >= q for p, q in busy)]
        return min(free, key=lambda x: abs(x+width/2-near)) if free else None

    def layout(code):
        """Stencil start and payload square start; the first spot near the middle that holds both."""
        wide, side, best = sum((WIDTH.get(c, 3)+1)*k for c in code)-k, 9*k, None
        for at in (.52, .44, .6, .36, .68, .28, .76):
            x = place(wide+4, xs[0]+(shoulder-xs[0])*at)
            if x is None:
                return None
            busy.append((x, x+wide+4))
            px = place(side+2, x+wide+side) if icon and n >= 32 else None
            busy.pop()
            best = best or (code, wide, side, x, px)
            if px is not None or not icon:
                return code, wide, side, x, px
        return best

    spot = layout(s.code) or layout(s.code.split('-')[-1])
    if spot is None:
        return
    code, wide, side, x, px = spot
    for c in (n//4, 3*n//4):
        a[c-(5*k)//2-2:c-(5*k)//2+5*k+2, x:x+wide+4] = hull[3]
        write(x+2, c-(5*k)//2, code)
        if px is None:
            continue
        py, qx = c-side//2, px+1
        a[py:py+side, qx:qx+side] = mark[3]
        a[py, qx:qx+side] = mark[5]
        a[py+side-1, qx:qx+side] = mark[1]
        for row, line in enumerate(icon):
            for col, on in enumerate(line):
                if on == '#':
                    a[py+k+row*k:py+k+row*k+k, qx+k+col*k:qx+k+col*k+k] = ink


def paint(s):
    ppb = density(s)
    # Block atlas: a side that is no multiple of 16 costs every block its mipmaps.
    w, h = max(48, 16*round(s.length*ppb/16)), max(32, 16*round(pi*s.diameter*ppb/.75/16))
    n, a, rng = h*3//4, np.zeros((h, w, 3)), np.random.default_rng(crc32(s.skin.encode()))
    X, Y = (lambda u: round(u*w/512)), (lambda v: round(v*h/256))
    body, band = rgb(PAINT[s.paint]), rgb(BAND[s.payload])
    ramp = lambda c: [c*k for k in RAMP]
    hull, dark, mark, steel = ramp(body), ramp(rgb('3a3c40')), ramp(band), ramp(rgb('7a7e82'))

    grain = 1+np.repeat(rng.normal(0, .012, (h, 1)), w, 1)

    def shell(x0, x1, r, y0=0, y1=n, rivets=False):
        """One rolled section: plain skin, a joint at the aft end, rivets only beside the joint."""
        if x1 <= x0 or y1 <= y0:
            return
        a[y0:y1, x0:x1] = r[3]*grain[y0:y1, x0:x1, None]
        if x1-x0 > 3:
            a[y0:y1, x0], a[y0:y1, x1-1] = r[1], r[4]
        if rivets and x1-x0 > 12:
            a[y0+1:y1:4, x0+2] = r[1]

    drone = s.hull == 'delta'
    tail, shoulder, nose = 0 if drone else X(56), X(401), X(442)
    shell(0, tail, dark)
    if tail:
        a[:n, max(1, tail//2)] = steel[1]
    count = 6 if s.hull in STRATEGIC else max(2, min(5, round((shoulder-tail)/40)))
    xs = [tail+round(i*(shoulder-tail)/count) for i in range(count+1)]
    for i, (x0, x1) in enumerate(zip(xs, xs[1:])):
        shell(x0, x1, hull if i != count-2 else ramp(body*.93), rivets=h >= 48 and w >= 128)
    if s.payload in ('cluster', 'frag') and not drone and w >= 96:
        for i in range(8):
            a[i*n//8, xs[-2]+2:shoulder-2] = hull[1]
    if s.payload in BANDED:
        x = xs[-2]+max(3, (shoulder-xs[-2])//3)
        a[:n, x:x+max(2, ppb//5)] = band
        a[:n, x+max(2, ppb//5)] = band*.6
    if s.payload in ('nuclear', 'quake', 'void', 'marv', 'hyper'):
        shell(shoulder-max(4, w//40), shoulder, dark)
    shell(shoulder, nose, mark if not drone else hull)
    tip = hull if s.hull in ('cruise', 'heavy', 'twin', 'tank', 'shuttle', 'carrier', 'motor', 'micro', 'delta') else \
        ramp(rgb('cfcfc3')) if s.payload in ('intercept', 'marv') else dark
    shell(nose, w, tip)
    if s.hull == 'shuttle':
        shell(X(55), X(476), dark, Y(117), Y(171))
    if s.paint == 'worn':
        for _ in range(w*n//160):
            x, y, k = rng.integers(tail, w-9), rng.integers(0, n), rng.integers(3, 9)
            a[y, x:x+k] = a[y, x:x+k]*.6+rgb('7a4a2c')*.4

    marks(s, a, n, hull, mark, dark, xs, shoulder)

    cells = [body, body*.66, body*1.2, rgb('1c1e20'), dark[3], steel[3], steel[5], band, rgb('cfcfc3'), rgb('14242a'), rgb('356a72'), rgb('98beb4')]
    a[Y(192):] = body
    for i, c in enumerate(cells):
        a[Y(192+i//6*32):Y(224+i//6*32), X(i % 6*52):X(i % 6*52+52)] = c
    x0, y0, y1 = X(312), Y(192), h
    edge = max(1, Y(201)-y0)
    shell(x0, w, hull, y0+edge, y1)
    a[y0:y0+edge, x0:] = mark[3] if s.payload != 'stealth' else hull[1]
    return Image.fromarray(a.clip(0, 255).astype('uint8'))


if __name__ == '__main__':
    for store in stores():
        folder = store.assets/'textures/models/missiles'
        folder.mkdir(parents=True, exist_ok=True)
        paint(store).save(folder/(store.skin+'.png'))
