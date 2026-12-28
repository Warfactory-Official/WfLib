"""Run in a fresh background Blender after paint.py. All distances are in game blocks."""
import json
from math import cos, sin, tau, pi, radians
from pathlib import Path
import sys

import bmesh
import bpy
from mathutils import Vector

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
sys.dont_write_bytecode = True
from catalogue import stores, WF, DEPLOYED_SPAN, WING_FOLDS, WING_HINGES, hinges

# Swatches below the body wrap.
BASE, SHADOW, EDGE, BLACK, SEAL, IRON, ALLOY, BAND, WHITE, GLASS, BLUE, GLINT = range(12)


def patch(i):
    x, y = i % 6 * 52 + 4, 196 + i // 6 * 32
    return [(x,y+24),(x+44,y+24),(x+44,y),(x,y)]


class Hull:
    """Lathed sections and tapered, closed panels. Model +Y in the OBJ is Blender +Z."""
    def __init__(self, s):
        self.s = s
        self.length, self.r = s.length, s.diameter / 2
        self.vertices, self.faces, self.uv = [], [], []
        self.wing_faces = {}
        # Lathed faces of one ring share a tag; panels have none.
        self.rings, self.ring = [], 0

    def vertex(self, xyz):
        self.vertices.append(xyz)
        return len(self.vertices)-1

    def face(self, ids, uv, ring=None):
        self.rings.append(ring)
        coords = patch(uv) if isinstance(uv, int) else uv
        self.faces.append(ids)
        self.uv.extend((x/512, 1-y/256) for x,y in coords[:len(ids)])

    def turn(self, profile, n=16, offset=(0,0), squash=1, phase=0, hollow=False):
        """Profile entries: axial fraction, radius in shell radii, paint leading to next ring."""
        rings = []
        for t,r,_ in profile:
            rings.append([self.vertex((offset[0]+self.r*r*cos(a), offset[1]+self.r*r*sin(a)*squash,
                                       t*self.length)) for a in (phase+tau*i/n for i in range(n))])
        if hollow:
            rings.append(rings[0])
            profile = profile + [profile[0]]
        self.ring += 1
        for end in (() if hollow else (0,-1)):
            center = self.vertex((*offset, profile[end][0]*self.length))
            for i in range(n):
                self.face([center,rings[end][i],rings[end][(i+1)%n]], profile[end][2] or 0, (self.ring,end))
        for k,(a,b) in enumerate(zip(rings,rings[1:])):
            t,_,c = profile[k]
            self.ring += 1
            x, u = 2+t*508, 2+profile[k+1][0]*508
            for i in range(n):
                j = (i+1)%n
                y, v = 1+i*190/n, 1+(i+1)*190/n
                self.face([a[i],a[j],b[j],b[i]], c if c is not None else [(x,y),(x,v),(u,v),(u,y)], self.ring)

    def panel(self, angle, root, tip, a,b,c,d, thick, color=None, shift=0, taper=.55, across=(0,1)):
        """Root covers a..d and tip b..c. Fin sides taper to a thin cap."""
        radial = Vector((cos(angle),sin(angle),0))
        side = Vector((-sin(angle),cos(angle),0))
        rings = []
        for reach,start,end,w in ((root,a,d,thick),(tip,b,c,thick*taper)):
            rings.append([self.vertex(radial*reach+side*(shift+sign*w/2)+Vector((0,0,z*self.length)))
                          for sign,z in [(-1,start),(1,start),(1,end),(-1,end)]])
        p,q = rings
        inner, outer = (253-58*k for k in across)
        self.face(p,SHADOW)
        self.face(q,EDGE if color is None else color)
        self.face([p[0],p[1],q[1],q[0]],SHADOW if color is None else color)
        self.face([p[2],p[3],q[3],q[2]],ALLOY if color is None else color)
        for i,j in ((0,3),(1,2)):
            self.face([p[i],p[j],q[j],q[i]],color if color is not None else
                      [(315,inner),(509,inner),(509,outer),(315,outer)])

    def collar(self, t, r=1.04, c=IRON, w=.015, n=16):
        self.turn([(t-w*.5,r*.925,SHADOW),(t-w*.32,r,c),(t+w*.32,r,EDGE),(t+w*.5,r*.925,SHADOW)],n)

    def bell(self, x=0, y=0, scale=1):
        self.turn([(.046,.26*scale,BLACK),(.003,.605*scale,IRON),(0,.68*scale,ALLOY),
                   (.005,.735*scale,SEAL),(.034,.57*scale,IRON),(.056,.6*scale,BLACK)],12,(x,y))

    def fins(self, count, reach, plan, phase=0, color=None, thick=.115, root=.86, taper=.48):
        for i in range(count):
            self.panel(phase+i*tau/count, root*self.r, reach, *plan, thick*self.r, color, taper=taper)

    def fuselage(self, front, n=16, squash=1, cluster=1):
        """Shared flared motor, case and model-specific forebody."""
        r = self.r
        if cluster == 1:
            self.bell()
        else:
            for i in range(cluster):
                a = i*tau/cluster+pi/4
                self.bell(.52*r*cos(a),.52*r*sin(a),.52)
        self.turn([(.041,.85,SEAL),(.049,.92,IRON),(.058,.93,SHADOW),
                   (.067,1,None),(.23,1,None),(.51,1,None)]+front,n,squash=squash)

    def lens(self, start, width, dark=False):
        t = 1-start
        return [(start,1,None),(start+t*.27,.96,SEAL),(start+t*.51,width+.115,IRON),
                (start+t*.55,width+.12,ALLOY),(start+t*.59,width+.08,BLACK),
                (start+t*.65,width,GLASS),(start+t*.825,width*.87,GLASS if dark else BLUE),
                (start+t*.96,width*.53,GLASS),(1,width*.205,BLUE if dark else GLINT)]

    def rails(self, start=.16, end=.56, height=1.07):
        for a in (0,pi):
            self.panel(a,.93*self.r,height*self.r,start,start+.02,end-.018,end,.18*self.r,SHADOW)
            self.panel(a,(height-.02)*self.r,(height+.018)*self.r,start+.02,start+.027,
                       end-.025,end-.018,.1*self.r,EDGE)

    def folded(self, start, end, count=4):
        # Four low-profile leaves and their exposed hinge pins, within the tube.
        reach = self.s.span*.487
        for i in range(count):
            a = (i+.5)*tau/count
            self.panel(a,self.r*.86,reach,start,start+.006,end-.021,end,.33*self.r,SHADOW,taper=.88)
            self.panel(a,reach*.99,reach*1.012,start+.01,start+.012,end-.03,end-.025,.21*self.r,BASE)
            self.panel(a,reach*.958,reach*1.013,start+.011,start+.011,start+.024,start+.024,.29*self.r,ALLOY)

    def air_to_air(self, reach):
        s,r = self.s,self.r
        code = s.code
        if s.hull=='ir':
            # Different seeker profiles and wing cuts for each infrared family.
            start,lens,tail = {
                'AIM-9':(.873,.49,(.033,.013,.123,.208)),
                'AIM-132':(.904,.64,(.036,.017,.088,.167)),
                'R-550':(.859,.71,(.064,.033,.12,.211)),
                'R-73':(.878,.53,(.045,.014,.102,.216)),
                'PL-8':(.881,.67,(.076,.043,.148,.238)),
            }[code]
            self.fuselage(self.lens(start,lens,True))
            self.fins(4,reach,tail)
            if code=='AIM-9':
                # Two leading-edge sweeps and the four aft rolleron blocks.
                self.fins(4,.68*reach,(.754,.752,.827,.894),thick=.094)
                self.fins(4,.81*reach,(.752,.731,.772,.827),root=.66*reach/r,thick=.055)
                self.fins(4,reach,(.024,.012,.047,.057),root=.82*reach/r,color=IRON,thick=.175)
                self.collar(.87,.997,SEAL,.025)
            elif code=='R-550':
                self.fins(4,.85*reach,(.702,.667,.718,.784))
                self.fins(4,.66*reach,(.798,.77,.809,.862),color=EDGE)
            elif code=='R-73':
                self.fins(4,.91*reach,(.673,.646,.694,.776))
                self.fins(4,.72*reach,(.784,.752,.776,.858),color=EDGE)
                self.fins(4,.64*reach,(.859,.853,.871,.896),phase=pi/4,color=IRON,thick=.065)
                self.rails(.21,.62)
            elif code=='PL-8':
                self.fins(4,.98*reach,(.689,.652,.718,.799))
                self.fins(4,.64*reach,(.795,.746,.78,.863),color=SEAL)
            else:
                self.collar(.899,.99,IRON,.012)
            return
        start = {'AIM-120':.811, 'MICA':.79, 'PL-12':.834, 'R-77':.851, 'FB-10':.76}[code]
        self.fuselage([(start,1,None),(.893,.858,None),(.96,.453,None),(.994,.101,ALLOY),(1,.036,IRON)])
        self.collar(start,1.008,SEAL,.009)
        if code=='R-77':
            # Rectangular open lattice cells. Thin frame edges stay visible from the side.
            for i in range(4):
                a = i*pi/2
                self.panel(a,.85*r,reach*.49,.071,.063,.102,.11,.19*r,IRON)
                for j in range(5):
                    depth=reach*(.455+j*.131)
                    self.panel(a,depth,depth+.021*reach,.063,.063,.093,.093,.67*r,SEAL,taper=1)
                for j in range(4):
                    offset = (j-1.5)*.21*r
                    self.panel(a,.46*reach,reach*.997,.064,.064,.092,.092,.053*r,IRON,
                               shift=offset,taper=1)
            self.fins(4,.68*reach,(.402,.389,.45,.576))
        elif code=='MICA':
            self.fins(4,reach,(.028,.008,.074,.13))
            self.fins(4,1.62*r,(.16,.145,.53,.697),color=BASE,thick=.106)
        elif code=='PL-12':
            self.fins(4,reach,(.02,.053,.082,.178))
            self.fins(4,.89*reach,(.385,.349,.421,.557))
        elif code=='AIM-120':
            self.fins(4,reach,(.022,.011,.089,.16),phase=pi/4)
            self.fins(4,.965*reach,(.399,.376,.463,.593),phase=pi/4)
        else:
            self.fins(4,reach,(.058,.027,.101,.221))
            self.fins(4,.76*reach,(.543,.519,.589,.714))
        self.rails(.193,.355)

    def compact(self, reach, deployed):
        s,r = self.s,self.r
        code=s.code
        if code=='BGM-71':
            self.fuselage([(.771,1,None),(.82,.92,SEAL),(.874,.46,IRON),(.886,.177,SEAL),
                           (.978,.122,ALLOY),(.981,.225,IRON),(.997,.225,SEAL),(1,.18,BLACK)])
        elif code in ('FGM-148','TV-4','FIM-92','9M32M','GR-2'):
            length,width={'FGM-148':(.843,.844),'TV-4':(.831,.794),'FIM-92':(.92,.592),
                          '9M32M':(.917,.76),'GR-2':(.865,.269)}[code]
            self.fuselage(self.lens(length,width,code!='TV-4'))
        elif code=='MGM-140':
            self.fuselage([(.635,1,None),(.73,.916,None),(.852,.618,None),(.981,.138,IRON),(1,.046,SEAL)])
            self.collar(.601,1.027,SEAL,.012)
        else:
            start = .831 if code=='9K121' else .872
            self.fuselage([(start,1,None),(.925,.786,None),(.985,.255,IRON),(1,.092,SEAL)])
        if code=='FGM-148':
            self.collar(.201,1.052,SHADOW,.036)
            self.collar(.7,1.049,IRON,.019)
        if code=='GR-2':
            self.collar(.546,1.064,SEAL,.079)
        if code in ('M31','M30-AW'):
            self.collar(.749,1.045,IRON,.01)
            self.collar(.135,1.064,SEAL,.014)
        if not deployed:
            self.folded(.068,.177 if code!='MGM-140' else .252)
            if code!='MGM-140':
                start={'FGM-148':.316,'TV-4':.439,'BGM-71':.354,'GR-2':.493}.get(code,.756)
                self.folded(start,start+.103,8 if code=='FGM-148' else 4)
            return
        tail={
            'MGM-140':(.045,.021,.118,.221),'9K121':(.099,.049,.093,.251),
            '9M114':(.071,.025,.101,.223),'9M32M':(.04,.021,.096,.16),
            'FIM-92':(.04,.034,.084,.145),'BGM-71':(.066,.024,.104,.178),
            'FGM-148':(.066,.038,.132,.196),'M31':(.046,.016,.069,.143),
            'M30-AW':(.046,.016,.069,.143)
        }.get(code,(.052,.026,.097,.187))
        self.fins(4,reach*(.74 if code in ('FGM-148','BGM-71','TV-4') else 1),tail,thick=.095)
        if code=='FGM-148':
            self.fins(8,reach,(.322,.241,.334,.466),phase=pi/8,thick=.071)
        elif code in ('BGM-71','TV-4'):
            self.fins(4,reach,(.338,.299,.404,.546),phase=pi/4 if code=='TV-4' else 0)
        elif code=='GR-2':
            self.fins(4,reach,(.529,.448,.489,.603),phase=pi/4)
        elif code!='MGM-140':
            start = {'FIM-92':.807,'9M32M':.84,'9K121':.755}.get(code,.791)
            self.fins(2 if code=='9M114' else 4, .685*reach,(start,start-.028,start+.011,start+.068),color=IRON)

    def strike(self,reach):
        s,r=self.s,self.r
        if s.hull=='krypton':
            self.fuselage([(.716,1,None),(.793,.936,None),(.895,.66,None),(.988,.106,IRON),(1,.045,SEAL)])
            # Four intake fairings. Each has its own inset throat, lip and swept wing.
            for i in range(4):
                a = pi*i/2 + pi/4
                offset = (1.058*r*cos(a),1.058*r*sin(a))
                self.turn([(.088,.19,SHADOW),(.126,.326,BASE),(.452,.356,EDGE),
                           (.559,.356,IRON),(.566,.326,ALLOY),(.566,.265,BLACK),(.526,.237,BLACK)],
                          10,offset)
                self.turn([(.535,.17,IRON),(.596,.041,SEAL)],8,offset)
                self.panel(a,1.265*r,reach,.274,.244,.323,.509,.104*r)
                self.panel(a,1.198*r,.968*reach,.088,.042,.088,.186,.116*r,IRON)
        elif s.hull=='maverick':
            self.fuselage(self.lens(.82,.86))
            self.fins(4,reach,(.164,.127,.233,.695),phase=pi/4,thick=.153)
            self.fins(4,.93*reach,(.044,.027,.111,.151),phase=pi/4,thick=.12)
            self.collar(.799,1.023,SHADOW,.018)
            self.rails(.163,.69,1.059)
        else:
            self.fuselage(self.lens(.839,.73 if s.code=='AGM-114' else .594,True))
            self.collar(.707,1.026,SEAL,.014)
            self.rails(.165,.575,1.046)
            self.fins(4,reach,(.047,.026,.092,.171),phase=pi/4)
            self.fins(4,reach*.864,(.401,.347,.417,.532) if s.code=='AGM-114'
                      else (.46,.414,.493,.577),phase=pi/4)

    def shahed136(self, reach):
        # A continuous stepped airfoil joins the short rounded fuselage to two end plates.
        r = self.r
        self.turn([(0,.093,IRON),(.043,.278,BLACK),(.102,.47,IRON),(.145,.69,None),
                   (.255,.881,None),(.463,.952,None),(.815,1,None),(.918,.946,None),
                   (.969,.694,None),(.991,.433,None),(1,.145,EDGE)],16,squash=.94)
        self.collar(.914,.977,SHADOW,.006,16)
        # Exposed dark pusher cowling, with a bright rim around the shaft.
        self.turn([(.026,.273,IRON),(.047,.52,SEAL),(.071,.58,BLACK),
                   (.118,.668,IRON),(.149,.726,SHADOW)],12,squash=.83)
        for sign,a in ((1,0),(-1,pi)):
            last=None
            for x,aft,lead,half in ((.154,.154,.909,.24),(.484,.142,.858,.193),
                                    (1.08,.136,.709,.148),(2.12,.132,.439,.107),
                                    (reach,.126,.217,.057)):
                # Leading edge, broad crown and thin trailing edge.
                ring=[]
                for chord,depth in ((0,0),(.092,.52),(.63,1),(.965,.48),(1,0),
                                    (.965,-.48),(.63,-1),(.092,-.52)):
                    z=(aft+chord*(lead-aft))*self.length
                    ring.append((self.vertex((sign*x,depth*half,z)),(314+193*chord,253-57*x/reach)))
                if last is None:
                    for i in range(1,7):
                        self.face([ring[0][0],ring[i][0],ring[i+1][0]],BASE)
                else:
                    for i in range(8):
                        j=(i+1)%8
                        quad=(last[i],last[j],ring[j],ring[i])
                        self.face([v for v,uv in quad],[uv for v,uv in quad])
                last=ring
            for i in range(1,7):
                self.face([last[0][0],last[i+1][0],last[i][0]],BASE)
            # Pale stabilizers extend above and below the tips. A narrow dark hinge separates the elevons.
            for up in (-1,1):
                self.panel(up*pi/2,0,.685 if up==1 else .572,.114,.108,.146,.239,
                           .067,BASE,shift=-sign*up*(reach-.034),taper=.42)
            self.panel(a,.619,reach-.105,.127,.119,.145,.159,.082,SHADOW)
            self.panel(a,.621,reach-.12,.083,.075,.128,.135,.081,BASE)
            for x in (.786,1.93,2.58):
                self.panel(a,x,x+.053,.109,.109,.161,.161,.108,IRON)
            self.panel(a,.15,.505,.056,.073,.116,.134,.314,BLACK)
            for i in range(5):
                t=.071+.009*i
                self.panel(a,.378,.524,t,t,t+.004,t+.004,.347,IRON)
        self.panel(-pi/2,.375,.467,.576,.582,.654,.664,.29,EDGE)

    def folding(self, angle, root, tip, a,b,c,d, thick, deployed, taper=.55):
        """A panel creased along the length: the outer part folds, the inner stays on the hull."""
        crease, panels = WING_FOLDS[self.s.code]
        index = next(i for i,p in enumerate(panels) if abs(p-angle)<1e-6)
        k = (crease-root)/(tip-root)
        e, f, w = a+(b-a)*k, d+(c-d)*k, 1+(taper-1)*k
        self.panel(angle,root,crease,a,e,f,d,thick,taper=w,across=(0,k))
        start, first = len(self.vertices), len(self.faces)
        self.panel(angle,crease,tip,e,b,c,f,thick*w,taper=taper/w,across=(k,1))
        if deployed:
            self.wing_faces[first] = f'fold_{index}'
            return
        turn = radians(panels[angle])
        px, py = crease*cos(angle), crease*sin(angle)
        for i in range(start,len(self.vertices)):
            u,v,z = self.vertices[i]
            u, v = u-px, v-py
            self.vertices[i] = (px+u*cos(turn)-v*sin(turn),py+u*sin(turn)+v*cos(turn),z)

    def swing(self,deployed):
        hinge=WING_HINGES[self.s.code]
        x,y=hinge['x'],hinge['y']
        cruise=self.s.hull=='cruise'
        span=DEPLOYED_SPAN[self.s.code]/2
        for side,a in ((1,0),(-1,pi)):
            # Fixed shoulder and dark recess stay behind as each wing swivels out.
            self.panel(a,.65*self.r,1.15*self.r,.208,.232,.511,.546,.32*self.r,SHADOW)
            self.panel(a,.77*self.r,1.17*self.r,.236,.248,.481,.496,.147*self.r,BLACK)
            self.panel(a,.68*self.r,1.19*self.r,.447,.457,.491,.518,.411*self.r,BASE)
        for side,a in ((1,0),(-1,pi)):
            start=len(self.vertices)
            first=len(self.faces)
            if cruise:
                self.panel(a,x,span,.446,.422,.477,.508,.116,taper=.44)
            else:
                self.panel(a,x,span,.437,.272,.325,.493,.16*self.r/.55,taper=.45)
            if deployed:
                self.wing_faces[first]='wing_right' if side>0 else 'wing_left'
            else:
                angle=radians(side*hinge['degrees'])
                for i in range(start,len(self.vertices)):
                    u,v,z=self.vertices[i]
                    dx,dz=u-side*x,z-y
                    self.vertices[i]=(side*x+dx*cos(angle)-dz*sin(angle),v,y+dx*sin(angle)+dz*cos(angle))

    def winged(self, reach, deployed):
        s,r=self.s,self.r
        h=s.hull
        if s.code=='L-16':
            self.shahed136(reach)
            return
        if h=='delta':
            self.turn([(0,.085,IRON),(.031,.31,SEAL),(.058,.624,BLACK),
                       (.112,.92,None),(.318,1,None),(.715,.96,None),
                       (.885,.845,None),(.966,.553,None),(1,.175,SHADOW)],12,squash=.9)
            for a,side in ((0,1),(pi,-1)):
                self.panel(a,.52*r,reach,.112,.084,.153,.921,.82*r,taper=.125)
                # Chord break and hinge strip at each elevon.
                self.panel(a,r*1.65,reach*.899,.089,.069,.155,.184,.26*r,SHADOW)
                for up in (1,-1):
                    self.panel(up*pi/2,0,r*(1.54 if up==1 else 1.14),.072,.065,.116,.175,.143*r,
                               shift=-side*up*(reach-.067*r))
                self.panel(a,.52*r,1.27*r,.031,.047,.093,.127,.767*r,IRON)
            self.collar(.107,.95,SEAL,.023,12)
            return
        if h=='shuttle':
            self.fuselage([(.656,1,None),(.788,.921,None),(.881,.814,SEAL),
                            (.953,.56,BLACK),(.988,.329,BLACK),(1,.111,BLACK)],12,.895,3)
            for a in (0,pi):
                self.panel(a,.52*r,reach*.577,.081,.106,.578,.813,.67*r,taper=.52)
                self.panel(a,reach*.556,reach,.107,.103,.178,.59,.352*r,taper=.255)
                self.panel(a,1.64*r,reach*.974,.073,.063,.115,.126,.197*r,SEAL)
                self.panel(a,.66*r,1.27*r,.048,.034,.266,.381,.665*r,BASE)
                self.panel(a,.95*r,1.027*r,.34,.375,.63,.679,.286*r,WHITE)
            self.panel(pi/2,.52*r,2.48*r,.092,.011,.1,.318,.258*r)
            self.panel(pi/2,.62*r,1.213*r,.65,.748,.822,.92,1.485*r,BASE)
            self.panel(pi/2,.838*r,1.238*r,.78,.784,.822,.891,1.489*r,GLASS)
            self.panel(-pi/2,.62*r,.952*r,.099,.13,.714,.894,1.595*r,BLACK,taper=.641)
            return
        if h in ('wing','decoy','wave'):
            wave=h=='wave'
            self.fuselage([(.573,1,None),(.745,.9,None),(.938,.329,None),
                           (.994,.073,IRON),(1,.039,BLACK)],8,.687)
            if wave:
                self.panel(-pi/2,.21*r,1.231*r,.259,.32,.62,.774,1.37*r,SHADOW)
                self.panel(-pi/2,.47*r,1.22*r,.611,.609,.627,.683,1.18*r,BLACK)
                self.panel(pi/2,.46*r,reach,.123,.042,.097,.306,.156*r,IRON)
                for a in (0,pi):
                    self.folding(a,.79*r,reach,.063,.018,.114,.45,.28*r,deployed)
                    self.panel(a,.13*r,r*.953,.54,.578,.735,.974,.136*r,IRON)
                return
            self.panel(pi/2,.401*r,min(.14*s.length,s.span*.615),.091,.029,.075,.246,.167*r)
            for a in (0,pi):
                self.panel(a,.69*r,1.17*r,.142,.173,.663,.791,.58*r,BASE,taper=.25)
            self.panel(-pi/2,.43*r,.896*r,.106,.138,.31,.378,1.05*r,SHADOW)
            self.swing(deployed)
            if h=='decoy':
                self.fins(2,s.span*.34,(.052,.023,.097,.191),phase=pi/6,color=SHADOW)
            return

        # Tomahawk-like dispenser and cruise bodies have a separate ventral intake.
        self.fuselage([(.799,1,None),(.879,.979,None),(.949,.808,None),
                       (.985,.51,None),(1,.155,SEAL)])
        self.fins(4,min(s.span/2,.116*s.length),(.043,.014,.078,.163),phase=pi/4)
        self.panel(-pi/2,.814*r,1.375*r,.119,.198,.305,.354,.975*r,BASE)
        self.panel(-pi/2,1.002*r,1.338*r,.313,.301,.311,.345,.77*r,BLACK)
        for a in (0,pi):
            self.panel(a,.941*r,1.071*r,.538,.551,.71,.725,.193*r,IRON)
        self.collar(.767,1.028,SHADOW,.014)
        self.swing(deployed)

    def strategic(self):
        s,r=self.s,self.r
        h=s.hull
        if h=='motor':
            self.turn([(0,1.121,BLACK),(.018,1.13,IRON),(.074,1.005,None),
                       (.851,1,None),(.881,.96,None),(.995,.105,BLACK),(1,.079,BLACK)])
            for t in (.178,.342,.51,.677,.844):
                self.collar(t,1.036,SEAL,.01)
            self.rails(.086,.837)
        elif h in ('carrier','twin'):
            self.fuselage([(.613,1,SHADOW),(.632,.915,None),(.692,.915,SHADOW),
                           (.723,1.145,None),(.903,1.145,None),(.95,.977,None),
                           (.991,.374,None),(1,.108,SEAL)],cluster=4 if h=='twin' else 1)
            self.collar(.738,1.174,IRON,.013)
            if h=='twin':
                for a in (0,pi):
                    x=(s.span*.5-.487*r)*cos(a)
                    self.turn([(.007,.327,SEAL),(.032,.333,IRON),(.051,.468,BASE),
                               (.295,.468,EDGE),(.313,.468,BASE),(.568,.468,SEAL),
                               (.59,.468,BASE),(.624,.415,BASE),(.699,.041,ALLOY)],12,(x,0))
                    for t in (.079,.471,.574):
                        self.panel(a,r*.894,abs(x),t,t,t+.035,t+.035,.422*r,SEAL)
                    self.panel(a,abs(x)+.44*r,abs(x)+.486*r,.114,.136,.513,.538,.2*r,EDGE)
        elif h=='atlas':
            self.fuselage([(.682,1,None),(.762,.695,None),(.816,.68,SEAL),(.832,.661,None),
                           (.955,.392,None),(1,.081,BLACK)],cluster=3)
            self.turn([(.037,1.244,SEAL),(.064,1.35,IRON),(.126,1.247,ALLOY),(.219,.98,SHADOW)])
            self.rails(.211,.668)
        elif h=='pershing':
            self.fuselage([(.542,1,IRON),(.566,.855,None),(.677,.855,SEAL),(.703,.82,None),
                           (.836,.603,None),(.981,.114,BLACK),(1,.046,IRON)])
            self.fins(4,s.span*.5,(.039,.016,.081,.158),phase=pi/4)
            self.fins(4,r*1.465,(.676,.659,.692,.764),root=.757,color=IRON)
            self.collar(.663,.889,BAND,.012)
        else:
            self.fuselage([(.578,1,SHADOW),(.61,.895,None),(.777,.895,SEAL),(.792,.91,None),
                           (.845,.888,None),(.976,.227,IRON),(1,.073,SEAL)],cluster=4)
            self.collar(.293,1.037,IRON,.017)
            self.collar(.575,1.036,SEAL,.012)
            self.collar(.753,.915,IRON,.012)
            self.rails(.112,.562)
            if h=='heavy':
                self.fins(4,r*1.22,(.075,.075,.213,.266),color=SHADOW,thick=.21)
        if s.payload=='quake':
            self.collar(.836,1.179,BAND,.018)

    def naval(self, reach):
        r=self.r
        fast=self.s.payload=='fast'
        if fast:
            self.fuselage([(.789,1,None),(.853,.904,None),(.956,.28,IRON),
                           (.963,.169,IRON),(.989,.158,SEAL),(.99,.437,IRON),(1,.43,ALLOY)])
            self.fins(4,reach,(.067,.052,.11,.183),color=IRON)
            self.collar(.779,1.033,IRON,.022)
        else:
            self.turn([(0,.109,IRON),(.023,.246,SEAL),(.08,.412,IRON),(.176,.864,None),
                       (.254,1,None),(.873,1,SEAL),(.885,1,BLACK),(.935,.955,BLACK),
                       (.976,.723,BLACK),(.995,.372,BLACK),(1,.191,SEAL)])
            self.turn([(.014,.629,IRON),(.014,.784,SEAL),(.079,.793,IRON),(.079,.652,SEAL)],16,hollow=True)
            self.fins(7,.668*r,(.021,.017,.039,.052),root=.176,color=IRON,thick=.131)
            self.fins(4,reach,(.081,.057,.122,.207),root=.393,color=SHADOW)
            self.collar(.331,1.021,IRON,.008)
            if self.s.payload=='deep':
                self.collar(.828,1.018,BAND,.025)
                self.collar(.792,1.022,SEAL,.017)

    def build(self, deployed=False):
        s,r=self.s,self.r
        h=s.hull
        reach=(DEPLOYED_SPAN[s.code] if deployed else s.span)/2
        if h in ('cruise','wing','delta','shuttle','decoy','wave'):
            self.winged(reach,deployed)
        elif s.code in DEPLOYED_SPAN and h not in ('interceptor','brahmos'):
            self.compact(reach,deployed)
        elif h in ('ir','radar','mica','grid'):
            self.air_to_air(reach)
        elif h in ('optic','maverick','krypton'):
            self.strike(1.33*reach)
        elif h in ('twin','heavy','carrier','motor','atlas','silo','pershing'):
            self.strategic()
        elif h=='sub':
            self.naval(reach)
        elif h=='brahmos':
            self.fuselage([(.81,1,None),(.893,.936,IRON),(.899,.92,ALLOY),
                           (.899,.736,BLACK),(.858,.686,BLACK)])
            self.turn([(.853,.552,SEAL),(.886,.61,EDGE),(.947,.411,EDGE),(1,.049,IRON)])
            for a in WING_FOLDS[s.code][1]:
                self.folding(a,.86*r,s.span/2,.248,.203,.293,.471,.115*r,deployed,taper=.48)
            self.fins(4,s.span*.39,(.069,.022,.085,.157),phase=pi/4)
            self.collar(.688,1.038,SHADOW,.012)
            self.rails(.109,.664)
        elif h=='interceptor':
            self.fuselage([(.696,1,None),(.814,.919,None),(.904,.684,None),
                           (.996,.087,IRON),(1,.05,IRON)])
            if s.code=='AB-1':
                self.fins(4,reach,(.065,.035,.106,.182))
                self.fins(4,.76*reach,(.188,.153,.211,.27),color=BASE)
                self.rails(.288,.668)
            elif s.code=='AB-2':
                self.turn([(.034,1.178,SEAL),(.064,1.203,None),(.251,1.203,IRON),(.294,.97,SEAL)])
                self.fins(4,reach,(.071,.04,.103,.223),root=1.13)
                self.fins(4,reach*.681,(.367,.334,.596,.692))
            else:
                self.collar(.689,1.042,ALLOY,.03)
                self.collar(.638,1.059,SEAL,.02)
                self.fins(4,reach*(.841 if deployed else .656),(.054,.043,.103,.169),color=IRON)
        elif h=='bomblet':
            self.turn([(0,.181,IRON),(.201,.258,SEAL),(.337,1.294,SHADOW),
                       (.373,1.421,None),(.848,1.421,None),(.968,.974,IRON),(1,.476,BLACK)],12)
            self.fins(6,r*2.277,(.115,.012,.144,.492),root=.188,color=BASE)
            self.collar(.55,1.455,SEAL,.038,12)
        elif h=='micro':
            self.fuselage([(.671,1,None),(.736,.895,None),(.923,.515,None),(.985,.195,IRON),(1,.144,SEAL)])
            self.fins(4,reach,(.069,.026,.118,.231),color=SHADOW)
            self.collar(.662,1.03,IRON,.016)
            if s.payload in ('emp','void'):
                for t in (.572,.612):
                    self.collar(t,1.061,BAND,.019)
        else:
            assert h in ('ballistic','tank')
            start=.682 if h=='ballistic' else .733
            self.fuselage([(start,1,None),(.782,.918,None),(.911,.52,None),(.986,.118,IRON),(1,.052,BLACK)])
            self.fins(4,reach,(.056,.018,.083,.197) if h=='tank' else (.066,.04,.093,.174))
            self.rails(.195,start-.047)
            self.collar(start,1.027,IRON,.012)
            if s.payload in ('emp','gas','nerve','spray'):
                self.collar(.602,1.024,SEAL,.019)

    def propeller(self):
        if self.s.code=='L-16':
            self.turn([(0,.099,SEAL),(.004,.199,IRON),(.017,.225,BLACK),(.022,.125,ALLOY)],12)
            for a in (0,pi):
                self.panel(a,.041,.816,.002,.007,.014,.019,.156,BLACK,taper=.32)
                self.panel(a,.742,.783,.006,.006,.015,.015,.065,WHITE)
            return
        self.turn([(0,.105,IRON),(.005,.213,SEAL),(.019,.213,ALLOY),(.021,.13,BLACK)],12)
        for i in range(2 if self.s.payload=='frag' else 4):
            a = pi*i if self.s.payload=='frag' else pi*i/2
            self.panel(a,.145*self.r,.69,.004,.001,.011,.018,.31*self.r,SEAL)
            self.panel(a,.62,.694,.001,.001,.011,.011,.182*self.r,BAND)

    def mesh(self, name):
        mesh = bpy.data.meshes.new(name)
        mesh.from_pydata(self.vertices,[],self.faces)
        mesh.update()
        assert not mesh.validate(), name
        layer = mesh.uv_layers.new()
        layer.data.foreach_set('uv', [v for uv in self.uv for v in uv])
        bm = bmesh.new()
        bm.from_mesh(mesh)
        bmesh.ops.recalc_face_normals(bm, faces=list(bm.faces))
        assert all(e.is_manifold for e in bm.edges), name
        bm.to_mesh(mesh)
        bm.free()
        mesh.update()
        mesh.normals_split_custom_set(self.smooth(mesh))
        return mesh

    def smooth(self, mesh, crease=40):
        """Corner normals: round within a ring, across rings below the crease angle, panels flat."""
        around = {}
        for p in mesh.polygons:
            for v in p.vertices:
                around.setdefault(v,[]).append(p)
        corners, limit = [], cos(radians(crease))
        for p in mesh.polygons:
            tag = self.rings[p.index]
            for v in p.vertices:
                total = Vector()
                for q in around[v]:
                    other = self.rings[q.index]
                    if q==p or tag is not None and other is not None and (tag==other or p.normal.dot(q.normal)>limit):
                        total += q.normal*q.area
                corners.append(total.normalized())
        return corners


def asset(s, mesh, deployed, wing_faces):
    folder = s.assets/'raw_models/missiles'
    folder.mkdir(parents=True,exist_ok=True)
    mtl = folder/(s.mesh+'.mtl')
    if not mtl.exists() or 'small_airframes.py' in mtl.read_text():
        mtl.write_text('newmtl missile_texture\nKa 1 1 1\nKd 1 1 1\nKs 0 0 0\nd 1\nillum 1\nmap_Kd #missile_texture\n')
    material = next(line.split()[1] for line in mtl.read_text().splitlines() if line.startswith('newmtl '))
    assert 'map_Kd #missile_texture' in mtl.read_text()
    # Write only the local mesh, not the placement from the Blender review scene.
    def xyz(v):
        return f'{v.x:.6f} {v.z:.6f} {-v.y:.6f}'
    # GemRender keeps only the last block of a repeated name: one block per part.
    lines = ['mtllib '+mtl.name]
    lines.extend('v '+xyz(v.co) for v in mesh.vertices)
    uv = mesh.uv_layers.active.data
    tex, normals, parts = {}, {}, {s.mesh:[]}
    for p in mesh.polygons:
        part = next((wing_faces[p.index-i] for i in range(6) if p.index-i in wing_faces),s.mesh)
        assert 3 <= len(p.vertices) <= 4 and p.area>1e-10, (s,p.index)
        corners = []
        for i in p.loop_indices:
            a,b = uv[i].uv
            index = tex.setdefault(f'{a:.6f} {b:.6f}',len(tex)+1)
            normal = normals.setdefault(xyz(mesh.corner_normals[i].vector),len(normals)+1)
            corners.append(f'{mesh.loops[i].vertex_index+1}/{index}/{normal}')
        parts.setdefault(part,[]).append('f '+' '.join(corners))
    lines.extend('vt '+t for t in tex)
    lines.extend('vn '+v for v in normals)
    lines.append('usemtl '+material)
    obj = folder/(s.mesh+('_flight' if deployed else '')+'.obj')
    obj.write_text('\n'.join(lines+[l for part,faces in parts.items() for l in ('o '+part,*faces)])+'\n',newline='\n')
    if deployed:
        return
    path = s.assets/'models/entity/missiles'/(s.name+'.json')
    path.parent.mkdir(parents=True,exist_ok=True)
    skin = f'{s.assets.name}:models/missiles/{s.skin}'
    data = dict(loader='neoforge:obj',emissive_ambient=False,
                model=f'{s.assets.name}:raw_models/missiles/{s.mesh}.obj',
                flip_v=True, automatic_culling=False, textures=dict(missile_texture=skin,particle=skin))
    if s.code in DEPLOYED_SPAN:
        data['flight_model']=f'{s.assets.name}:raw_models/missiles/{s.mesh}_flight.obj'
    if hinges(s.code):
        data['hinges']=hinges(s.code)
    if not path.exists() or json.loads(path.read_text()) != data:
        path.write_text(json.dumps(data,indent=2)+'\n',newline='\n')


def object_for(s, collection, prop=False, deployed=False):
    hull = Hull(s)
    if prop:
        hull.propeller()
    else:
        hull.build(deployed)
    suffix = ' - carried' if s.code in DEPLOYED_SPAN and not deployed else ''
    mesh = hull.mesh(s.mesh+suffix)
    wing_faces=hull.wing_faces
    asset(s,mesh,deployed,wing_faces)
    obj = bpy.data.objects.new(s.name+suffix,mesh)
    collection.objects.link(obj)
    mat = bpy.data.materials.new(s.skin)
    if mat.node_tree is None:
        mat.use_nodes = True
    nodes = mat.node_tree.nodes
    bsdf = next(n for n in nodes if n.type=='BSDF_PRINCIPLED')
    tex = nodes.new('ShaderNodeTexImage')
    tex.location = (-490,280)
    tex.interpolation = 'Closest'
    tex.image = bpy.data.images.load(str(s.assets/'textures/models/missiles'/(s.skin+'.png')),check_existing=True)
    tex.image.pack()
    mat.node_tree.links.new(tex.outputs[0],bsdf.inputs['Base Color'])
    bsdf.inputs['Roughness'].default_value=.69
    mesh.materials.append(mat)
    obj['payload'] = s.payload
    obj['designation'] = s.code
    obj['runtime'] = f'{s.assets.name}:entity/missiles/{s.name}'
    if wing_faces:
        # Keep the exact rigid hinges editable and animated in the packed source scene.
        moving={h['part']:h for h in hinges(s.code)}
        for start,label in wing_faces.items():
            hinge=moving[label]
            px,py,pz=hinge['pivot']
            pivot=Vector((px,-pz,py))
            swing=hinge['axis'][2]==1
            piece=mesh.copy()
            bm=bmesh.new()
            bm.from_mesh(piece)
            bmesh.ops.delete(bm,geom=[f for f in bm.faces if not start<=f.index<start+6],context='FACES')
            for v in bm.verts:
                v.co-=pivot
            bm.to_mesh(piece)
            bm.free()
            child=bpy.data.objects.new(s.name+' '+label,piece)
            collection.objects.link(child)
            child.parent=obj
            child.location=pivot
            for frame in range(2,11):
                t=(10-frame)/8
                angle=radians(hinge['degrees'])*t*t*(3-2*t)
                axis=1 if swing else 2
                child.rotation_euler[axis]=-angle if swing else angle
                child.keyframe_insert(data_path='rotation_euler',index=axis,frame=frame)
        bm=bmesh.new()
        bm.from_mesh(mesh)
        bmesh.ops.delete(bm,geom=[f for f in bm.faces if any(n<=f.index<n+6 for n in wing_faces)],context='FACES')
        bm.to_mesh(mesh)
        bm.free()
        mesh.update()
    return obj


def main():
    assert bpy.app.background, 'Use a separate background Blender process'
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    collections = {}
    carried = bpy.data.collections.new('Carried variants')
    scene.collection.children.link(carried)
    x = 0
    for s in stores():
        family = s.assets.name+' / '+s.hull
        if family not in collections:
            collections[family] = bpy.data.collections.new(family)
            scene.collection.children.link(collections[family])
        collection = collections[family]
        obj = object_for(s,collection,deployed=s.code in DEPLOYED_SPAN)
        width = DEPLOYED_SPAN[s.code] if hinges(s.code) else float(obj.dimensions.x)
        x += width*.5+.19
        obj.location.x = x
        if s.code in DEPLOYED_SPAN:
            stored=object_for(s,carried)
            stored.location=(x,0,-s.length-1)
            stored['pose']='Carried'
            obj['pose']='Deployed'
        x += width*.5+.19
        if s.hull=='delta':
            name = s.name.replace('_body','_prop')
            prop = object_for(s._replace(name=name,mesh=name),collection,True)
            prop.parent = obj
    # Legacy standalone model entry should also use the current airframe.
    legacy = WF/'models/entity/missile_model.json'
    data = json.loads((legacy.parent/'missiles/missile_stealth.json').read_text())
    data['textures']['all'] = data['textures']['particle']
    legacy.write_text(json.dumps(data,indent=2)+'\n',newline='\n')
    scene.name = 'Flight models'
    scene.render.fps=20
    scene.frame_start=1
    scene.frame_end=25
    scene.frame_set(10)
    for area in bpy.context.screen.areas:
        if area.type=='VIEW_3D':
            space = area.spaces.active
            space.shading.color_type='TEXTURE'
            space.overlay.show_floor=False
            space.overlay.show_axis_x=False
            space.overlay.show_axis_y=False
            space.region_3d.view_location=(8,0,3.6)
            space.region_3d.view_distance=14
            space.region_3d.view_rotation=Vector((.42,1,-.15)).to_track_quat('-Z','Y')
            space.region_3d.view_perspective='ORTHO'
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(HERE/'missiles.blend'),compress=True)


if __name__ == '__main__':
    main()
