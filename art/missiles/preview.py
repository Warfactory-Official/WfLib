"""Render the flight models at a common display length, with individual identifiers."""
import bpy
from math import radians
from mathutils import Euler, Vector
from pathlib import Path
import sys

HERE = Path(__file__).resolve().parent
sys.dont_write_bytecode=True
sys.path.insert(0,str(HERE))
from catalogue import stores, DEPLOYED_SPAN, WING_HINGES

scene = bpy.context.scene
scene.render.engine='CYCLES'
scene.cycles.samples=6
scene.cycles.max_bounces=2
scene.cycles.use_denoising=True
scene.view_settings.view_transform='AgX'
scene.view_settings.look='AgX - Medium High Contrast'
scene.world=bpy.data.worlds.new('Sky')
scene.world.color=(.76,.79,.83)
scene.render.resolution_percentage=100
scene.render.image_settings.file_format='PNG'


def add(data,location):
    obj=bpy.data.objects.new(data.name,data)
    scene.collection.objects.link(obj)
    obj.location=location
    return obj


def mat(name,color):
    m=bpy.data.materials.new(name)
    m.diffuse_color=(*color,1)
    shader=next(n for n in m.node_tree.nodes if n.type=='BSDF_PRINCIPLED')
    shader.inputs['Base Color'].default_value=(*color,1)
    return m


def label(x,z,value,height,material):
    text=bpy.data.curves.new(value,'FONT')
    text.body=value
    text.size=height
    text.align_x='CENTER'
    text.align_y='CENTER'
    text.space_character=1.12
    text.materials.append(material)
    obj=add(text,(x,1.54,z))
    obj.rotation_euler.x=radians(90)


def sun(x,y,z,power):
    lamp=bpy.data.lights.new('Softbox','SUN')
    lamp.energy=power
    lamp.angle=.59
    add(lamp,(x,y,z)).rotation_euler=Vector((-x,-y,-z)).to_track_quat('-Z','Y').to_euler()


def render(groups,name,pixels):
    for obj in list(scene.objects):
        obj.hide_render=True
    cam=bpy.data.cameras.new('Lineup')
    scene.camera=add(cam,(0,-30,0))
    cam.type='ORTHO'
    cam.ortho_scale=max(18,len(groups)*5.6+.6)
    scene.camera.rotation_euler.x=radians(90)
    sun(-3,-6,4,2.8)
    sun(3,1,4,1.2)
    ink=mat('Graphite',(.026,.036,.04))
    background=mat('Paper',(.54,.56,.53))
    bpy.ops.mesh.primitive_plane_add(size=100,location=(0,1.55,0),rotation=(radians(90),0,0))
    bpy.context.object.data.materials.append(background)
    scene.render.resolution_x=pixels
    height=len(groups)*5.6+.6
    scene.render.resolution_y=int(pixels*height/18)
    rows={s.code+(('-W' if s.paint=='worn' else '')):s for s in stores()}
    for i,group in enumerate(groups):
        names=group.split()
        z=height/2-5.04-i*5.6
        spacing=17.5/len(names)
        for j,code in enumerate(names):
            s=rows[code]
            obj=bpy.data.objects[s.name]
            obj.hide_render=False
            obj.visible_shadow=False
            for child in obj.children:
                child.hide_render=False
                child.visible_shadow=False
            x=spacing*(j-(len(names)-1)/2)
            width=DEPLOYED_SPAN[s.code] if s.code in WING_HINGES else max(obj.dimensions.x,obj.dimensions.y)
            length=min(4.32,(spacing-.19)*s.length/width)
            obj.scale=(length/s.length,)*3
            # The oblique grid-fin view needs extra depth in front of the backdrop.
            obj.location=(x,-1 if s.code=='R-77' else 0,z+(4.32-length)*.5)
            obj.rotation_euler=Euler((radians(-29 if s.code=='R-77' else -9),radians(4),0)).to_matrix().to_quaternion().to_euler()
            roll = {'shuttle':168,'cruise':168,'decoy':168,'wing':168,'delta':-12,'krypton':-9}.get(s.hull,-28)
            obj.rotation_euler.rotate_axis('Z',radians(roll))
            label(x+.12,z-.37,code,.228,ink)
    scene.render.filepath=str(HERE/(name+'.png'))
    bpy.ops.render.render(write_still=True)


if '--all' in sys.argv:
    render(['WF-12 WF-12B WF-12C WF-12D WF-12F B-06 B-06B B-06C B-06E B-06F',
            'N-90 N-91B N-91C N-91F A-32 AX-01 AX-01-W AX-09 AX-40',
            'CS-04 CS-1 CX-1 CX-2 CX-3 S-6 H-12 SC-5',
            'RF-2 RF-8 AB-1 AB-2 AB-3 LV-3 SR-9 OV-4',
            'M-01 M-04 M-05 M-07 M-09 T-01 T-02 T-03 L-16 L-20',
            'TV-4 GR-2 FIM-92 9M32M FGM-148 M31 M30-AW MGM-140',
            'AGM-114 AGM-65 AKD-10 KH-31 9M114 9K121 BGM-71 FB-10 DF-41',
            'AIM-9 AIM-132 R-550 R-73 PL-8 AIM-120 MICA R-77 PL-12'],'catalogue',1536)
else:
    render(['WF-12 M30-AW B-06E CX-3 N-90 L-16 T-03 RF-2 SC-5',
            'AGM-114 AIM-9 AGM-65 R-77 KH-31 MICA AX-01-W OV-4 FGM-148'],'preview',2160)
