"""Paint the cylindrical wrap, hardware swatches and wing panel for each Blender model."""
from pathlib import Path
from math import cos, sin, tau
from zlib import crc32

import numpy as np
from PIL import Image, ImageDraw, ImageFont

from catalogue import stores


# Vehicle paints from the M142 and M983, plus air-superiority grey and graphite.
PAINT = dict(ceramic=(193,192,175), olive=(94, 103, 75), khaki=(126, 126, 92), sand=(164, 148, 112),
             grey=(177, 183, 179), slate=(68, 77, 81), worn=(89, 92, 76),
             apache=(57,62,45), carbon=(54,56,52), fog=(190,198,202),
             ivory=(214,215,204), sage=(99,106,75), tow=(106,105,60),
             pod=(85,93,67), rail=(122,136,143), patriot=(83,89,66),
             steel=(143,149,145), naval=(53,65,67), pine=(63,78,64))
STRIPES = {
    'e3b532': 'he intercept', 'df7529': 'frag spray', 'dea72d': 'cluster',
    'a9bd4b': 'gas', '5bb394': 'nerve', 'c4482c': 'fire jet', 'cf9b44': 'pierce',
    'dbb447': 'nuclear', '57b4cb': 'emp', 'ab82bd': 'void', 'b37948': 'quake',
    'b58245': 'tandem', '6097b5': 'tv radar', 'c58442': 'ir', '75a385': 'laser',
    '4e839a': 'sarh', 'cb5e39': 'hyper fast', 'cea55c': 'speed', '8b999f': 'stealth',
    'b95b3a': 'marv', '5095a3': 'sonar', '527191': 'deep', 'd2d2bb': 'cargo boost',
    '6291c0': 'decoy',
}
ACCENT = {word: tuple(bytes.fromhex(h)) for h, words in STRIPES.items() for word in words.split()}
DARK, INK, PALE = (45, 48, 42), (26, 28, 24), (214, 212, 198)
STEEL, ALLOY = (116, 118, 108), (159, 161, 152)
FONT = 'arialbd.ttf' if Path('C:/Windows/Fonts/arialbd.ttf').exists() else 'DejaVuSans-Bold.ttf'


def tone(c, k):
    return tuple(min(255, round(x*k)) for x in c)


def symbol(d, x, y, effect, color):
    def rays(count, radius, phase=0):
        return [(x+radius*cos(tau*i/count+phase), y+radius*sin(tau*i/count+phase)) for i in range(count)]
    def disc(a, b, r, fill):
        d.ellipse((a-r, b-r, a+r, b+r), fill)
    if effect == 'nuclear':
        for a in range(30, 390, 120):
            d.pieslice((x-10, y-10, x+10, y+10), a, a+60, INK)
        disc(x, y, 4, color)
        disc(x, y, 2, INK)
    elif effect in ('cluster', 'frag'):
        for a, b in rays(6, 7) + [(x, y)]:
            disc(a, b, 2, INK)
    elif effect in ('emp', 'void'):
        d.polygon([(x+1,y-10),(x-7,y+2),(x,y+1),(x-2,y+10),(x+7,y-3),(x+1,y-2)], INK)
    elif effect in ('gas', 'nerve', 'spray'):
        for a, b in rays(3, 5, -tau/4):
            disc(a, b, 5, INK)
            disc(a, b, 2, color)
        disc(x, y, 2, INK)
    elif effect == 'fire':
        d.polygon([(x-7,y+4),(x-6,y-4),(x-3,y),(x,y-11),(x+7,y),(x+6,y+6),(x,y+10)], INK)
        d.polygon([(x-3,y+6),(x,y),(x+3,y+6),(x,y+9)], color)
    elif effect in ('ir', 'tv', 'laser', 'radar', 'sarh', 'sonar', 'deep'):
        for r, c in [(8, INK), (6, color), (3, INK)]:
            disc(x, y, r, c)
        d.line((x-10,y,x+10,y),INK)
        d.line((x,y-10,x,y+10),INK)
    else:
        for i in (-6, 1):
            d.line([(x+i-1,y-7),(x+i+5,y),(x+i-1,y+7)], INK, 3)


def paint(s):
    rng = np.random.default_rng(crc32(s.skin.encode()))
    body, band = PAINT[s.paint], ACCENT[s.payload]
    text = INK if sum(body)>345 else PALE
    aircraft = s.hull in ('ir','grid','radar','mica','krypton','optic','maverick')
    service = aircraft or s.hull in ('gmlrs','atacms','tow','tube','interceptor','javelin')
    if service:
        band = tuple(round(.78*c+.22*b) for c,b in zip(band,body))
    shade, light = tone(body,.63), tone(body,1.22)
    image = Image.new('RGB', (512,256), body)
    d = ImageDraw.Draw(image)
    nose = PALE if s.payload in ('radar','sarh','intercept','marv') else DARK
    if s.payload in ('gas','spray','nerve','fire','cluster','frag','cargo'):
        nose = tone(body, .8)
    if s.hull in ('twin','carrier','motor','shuttle','heavy','silo','cruise','tank','gmlrs','ballistic'):
        nose=tone(body,1.035)
    if s.hull=='krypton':
        nose=(113,122,118)
    if s.hull=='gmlrs':
        nose=(61,68,54)
    def ring(x, w, c):
        d.rectangle((x,0,x+w-1,191), c)
    def seam(x, studs=False):
        ring(x-2,4,shade)
        ring(x,1,INK)
        ring(x+2,1,light)
        if studs:
            for y in range(5,192,12):
                d.rectangle((x-6,y,x-5,y+2), DARK)
                d.point((x-6,y), PALE)
    def hatch(x,y,w,h,c):
        d.rounded_rectangle((x,y,x+w,y+h),3,c,outline=shade)
        d.line((x+3,y+1,x+w-3,y+1),light)
        for a in (x+3,x+w-3):
            for b in (y+3,y+h-3):
                d.point((a,b),INK)
    # Soot and rolled seams at the motor, joint tape and contrasting fuze.
    for i in range(47):
        ring(i,1,tone(body,.47+.53*i/47))
    ring(44,9,DARK)
    ring(54,2,ALLOY)
    if s.hull=='maverick':
        ring(48,92,(132,143,143))
    if s.hull in ('silo','heavy','carrier','motor','atlas','pershing','twin'):
        for u in (95,146,294):
            ring(u,8,shade)
            ring(u+2,3,STEEL)
        for y in range(0,192,48):
            d.rectangle((71,y,109,y+13),DARK)
            d.rectangle((247,y+13,262,y+38),shade)
            d.rectangle((318,y+14,337,y+34),DARK)
    if s.hull=='shuttle':
        d.rectangle((55,117,476,171),INK)
    if s.hull=='sub':
        ring(73,33,tone(body,1.45))
    ring(115,6 if service else 9,(121,83,59))
    ring(315,81,tone(body,.9))
    ring(406,8 if service else 16,band)
    ring(421 if service else 428,3,band)
    if aircraft:
        ring(306,6,(207,170,63))
    if s.code=='M30-AW':
        ring(382,6,PALE)
        ring(393,5,PALE)
    ring(443,69,nose)
    if s.payload in ('tandem','pierce','hyper','marv','radar'):
        ring(391,7,band)
    if s.payload in ('nuclear','quake','void'):
        ring(380,19,INK)
        for i in range(-24,192,16):
            d.polygon([(380,i),(398,i+12),(398,i+19),(380,i+7)],band)
    if s.payload in ('gas','nerve','spray','fire','emp','decoy'):
        ring(320,16,band)
        for i in range(343,394,9):
            ring(i,3,shade)
    if s.payload in ('cluster','frag') and s.hull not in ('gmlrs','delta','atlas'):
        for x in range(325,389,16):
            for y in range(0,192,12):
                hatch(x,y,14,10,tone(body,1.05))
    # Longitudinal welds and recessed inspection doors on the lower quarters.
    for y in (11,83,107,179):
        d.line((62,y,395,y),tone(body,.76))
        d.line((62,y+1,395,y+1),tone(body,1.14))
        for x in range(75,392,16):
            d.point((x,y-2),DARK)
    for y in (48,144):
        hatch(329,y-9,42,18,tone(body,.946))
        for x in (335,341,347,353):
            d.line((x,y-4,x-2,y+4),shade,2)
        d.rectangle((359,y-3,365,y+3),DARK)
        d.line((360,y-2,364,y-2),ALLOY)
    for x in (60,137,306,401,442):
        seam(x,x in (137,306,442))
    lot = rng.integers(1000,9999)
    for y in (48,144):
        for dy in (-36, 22):
            hatch(149,y+dy,74,15,tone(body,.94))
            for x in range(159,189,4):
                d.line((x,y+dy+4,x-2,y+dy+10), DARK,2)
            d.rectangle((202,y+dy+5,215,y+dy+10), STEEL)
            hatch(251,y+dy,43,15,body)
            d.rectangle((262,y+dy+6,284,y+dy+9), shade)
        for x in ((83,) if service else (77,89)):
            d.line([(x,y-8),(x+7,y),(x,y+8)],band,4)
        d.text((151,y-15), s.code, text, font=ImageFont.truetype(FONT, min(20, 168//len(s.code))), stroke_width=0)
        d.text((153,y+7), 'LOT  06  /  %04d' % lot, text, font=ImageFont.truetype(FONT,8))
        d.rounded_rectangle((269,y-13,295,y+13),2,band,outline=INK)
        symbol(d,282,y,s.payload,band)
        for x in (68,232,354):
            a = y-43
            d.rectangle((x,a,x+22,a+9),INK)
            for i in range(3):
                d.line((x+3,a+2+i*2,x+int(rng.integers(11,21)),a+2+i*2), PALE)
        for offset in (0,48):
            a = y+offset-5
            d.polygon([(412,a),(418,a+5),(412,a+10)],INK)
    if service:
        # A taller stencil on narrow tubes and clear space along the fin roots.
        for y in (48,144):
            d.rectangle((143,y-19,258,y+19),body)
            d.text((148,y-18),s.code,text,font=ImageFont.truetype(FONT,min(25,185//len(s.code))))
            d.text((150,y+9),'LOT  06  /  %04d' % lot,text,font=ImageFont.truetype(FONT,8))
    if aircraft:
        # Keep the serial clear of cruciform fin roots on long-chord stores.
        for y in (48,144):
            d.rectangle((144,y-19,297,y+19),body)
            d.text((151,y-15),s.code,text,font=ImageFont.truetype(FONT,min(21,151//len(s.code))))
            d.text((153,y+6),'LOT  %04d' % lot,text,font=ImageFont.truetype(FONT,8))
            d.rounded_rectangle((267,y-11,290,y+12),2,band,outline=shade)
            symbol(d,278,y,s.payload,band)
    if s.hull=='javelin':
        # The fan of eight vanes covers the lot panel in flight.
        for y in (48,144):
            d.rectangle((140,y-20,336,y+20),body)
            d.text((243,y-12),s.code,text,font=ImageFont.truetype(FONT,20))
            d.rounded_rectangle((116,y-12,140,y+12),2,band,outline=shade)
            symbol(d,128,y,s.payload,band)
    # Twelve UV patches for metal, seals, glazing, rails and fin edges.
    for i,c in enumerate([body,shade,light,INK,DARK,STEEL,ALLOY,band,PALE,
                          (17,32,35),(49,94,98),(154,190,173)]):
        x, y = i%6*52, 192+i//6*32
        d.rectangle((x,y,x+51,y+31), c)
        for j in range(29):
            d.line((x+1,y+j+1,x+50,y+j+1),tone(c,.85+.22*sin(j*.11)))
    d.rectangle((312,192,511,255),tone(body,.91))
    d.rectangle((312,194,511,200),light if service else band)
    d.line((312,201,511,201),DARK)
    d.rectangle((312,202,336,255),shade)
    d.line((338,202,338,255),light)
    d.line((487,202,487,255),shade,3)
    hatch(355,226,46,18,body)
    for x in range(324,504,12):
        d.rectangle((x,208,x+1,209),shade)
        d.point((x,208),light)
    if s.hull in ('delta','wing','wave','shuttle','decoy','cruise'):
        d.line((349,202,441,253),shade,2)
        d.line((353,202,445,253),light)
        d.line((422,202,470,253),shade)
        d.line((371,204,482,204),light)
        for y in range(212,248,5):
            d.line((466,y,478,y),shade,2)
        d.rectangle((353,211,379,218),text)
        d.rectangle((357,213,374,216),body)
    # Bare metal scuffs on the fin root and an inset flap hinge.
    for u in range(345,490,8):
        d.point((u,244),shade)
        d.point((u+1,245),light)
    d.line((338,241,486,241),tone(body,.68))
    d.line((339,242,486,242),light)
    if service:
        d.rectangle((333,194,358,199),band)
    if s.code=='L-16':
        # Composite shell, bolted access panels and a small dark airframe number.
        d.rectangle((0,0,511,191),body)
        for x in (84,115,261,382,462):
            ring(x,2,tone(body,.68))
            ring(x+2,1,light)
        for y in (48,144):
            hatch(279,y-17,73,34,tone(body,.95))
            d.text((162,y-14),'L-16',INK,font=ImageFont.truetype(FONT,25))
            d.text((163,y+12),'136   /   04',shade,font=ImageFont.truetype(FONT,9))
            for x in range(125,460,11):
                d.point((x,y-29),shade)
                d.point((x,y+29),shade)
            for x in range(126,151,5):
                d.line((x,y-9,x-3,y+9),shade,2)
        d.rectangle((312,192,511,255),body)
        for x in (325,466,498):
            d.line((x,192,x,255),tone(body,.75))
            d.line((x+1,192,x+1,255),light)
        for y in (202,220,243):
            d.line((313,y,508,y),tone(body,.85))
            for x in range(320,503,9):
                d.point((x,y-1),shade)
        hatch(364,228,52,11,body)
        d.rectangle((336,205,346,210),INK)
        d.rectangle((348,205,351,210),INK)
    # Mottled CARC, dirt streaks and isolated chips. Keep noise below stencil contrast.
    pixels = np.array(image, np.float32)
    for w,h,strength in [(19,12,4),(95,68,2.6),(512,256,3.2)]:
        field = Image.fromarray(rng.normal(0,strength,(h,w)).astype('f')).resize(image.size,Image.Resampling.BICUBIC)
        pixels += np.asarray(field)[:,:,None]
    for _ in range(1500 if s.paint=='worn' else 220):
        x,y = rng.integers(0,[510,190])
        length = int(rng.integers(1,12 if s.paint=='worn' else 5))
        pixels[y,x:x+length] = pixels[y,x:x+length]*.45 + np.array((94,76,54) if s.paint=='worn' else ALLOY)*.55
        pixels[y+1,x:x+length] *= .77
    folder = s.assets/'textures/models/missiles'
    folder.mkdir(parents=True,exist_ok=True)
    Image.fromarray(pixels.clip(0,255).astype('uint8')).save(folder/(s.skin+'.png'))


if __name__ == '__main__':
    for store in stores():
        paint(store)
