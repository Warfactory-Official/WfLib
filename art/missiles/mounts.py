"""Check the stores against Combined Assault mesh surfaces, optionally render installed views.
Run in background Blender with -- --render a10 ah64d ... to write proofs under build/ordnance.
"""
import json
import sys
import tempfile
from math import pi
from pathlib import Path

import bpy
from mathutils import Matrix, Vector
from mathutils.bvhtree import BVHTree

HERE = Path(__file__).resolve().parent
sys.dont_write_bytecode = True
sys.path.insert(0, str(HERE))
from catalogue import ROOT, CA

sys.path.insert(0, str(CA.parents[4] / 'tools'))
import glb

PACK = CA.parents[1] / 'combinedassault_packs/combinedassault'
ASSETS = PACK / 'assets/combinedassault'
DEFS = PACK / 'combinedassault/combinedassault'
OUT = ROOT / 'build/ordnance'

# Focus point in Blender coordinates, view direction from it, frame width.
CAMERAS = {
    'a10': ((-4.92,4.62,1.76),(-.94,-.72,-.49),5.85),
    'av8b': ((3.82,4.59,1.35),(1,-.44,-.66),4.47),
    'ah64d': ((1.575,1.39,.857),(.48,-1,-.29),2.16),
    'ka52': ((2.18,-.69,1.298),(.44,-1,-.22),2.26),
    'su33': ((1.52,-1.11,1.37),(1,-.64,-.48),7.72),
    'su47': ((0,1.95,1.945),(.006,-.03,-1),3.37),
    'f22a': ((0,4.78,1.44),(.003,-.05,-1),4.32),
    'mq9': ((3.12,-.1,1.02),(1,-.69,-.22),4.38),
    'm142': ((0,3.986,1.99),(.068,1,.047),2.66),
    'mim104': ((0,2.4,3.26),(.014,-1,.022),3.94),
}


def mesh_tree(obj):
    return BVHTree.FromPolygons([obj.matrix_world @ v.co for v in obj.data.vertices],
                                [p.vertices[:] for p in obj.data.polygons])


def read_vehicle(name):
    path = next((ASSETS/'models').rglob(name+'.glb'))
    doc,blob = glb.read(path)
    # GemRender keeps the external atlas in an image extra instead of a glTF URI.
    blob = bytearray(blob)
    for im in doc['images']:
        source = ASSETS/im['extras']['resourceLocation'].split(':')[1]
        png = source.read_bytes()
        blob.extend(bytes(-len(blob)%4))
        im['bufferView'] = len(doc['bufferViews'])
        doc['bufferViews'].append(dict(buffer=0, byteOffset=len(blob), byteLength=len(png)))
        blob.extend(png)
    with tempfile.TemporaryDirectory() as temp:
        copy = Path(temp)/path.name
        glb.write(copy,doc,blob)
        bpy.ops.import_scene.gltf(filepath=str(copy))
    placements = {}
    data = json.loads((DEFS/'vehicles'/(name+'.json')).read_text(encoding='utf8'))
    for part in data['parts']:
        for gun in part.get('weapons',[]):
            if not isinstance(gun,dict) or not gun.get('round_bones'):
                continue
            definition = DEFS/'weapons'/(gun['id'].split(':')[1]+'.json')
            weapon = json.loads(definition.read_text(encoding='utf8'))
            if weapon['type']=='combinedassault:missile':
                for bone in gun['round_bones']:
                    placements[bone]=weapon['reload']['ammo'][0].split(':')[1]
    for node in doc['nodes']:
        if node.get('extras',{}).get('combinedassaultRole')=='station':
            idx=node['extras']['combinedassault']['index']
            placements[node['name']]={
                'mq9':('missile_atgm','missile_fim_92'),
                'm142':('missile_gmlrs','missile_gmlrs_aw'),
                'mim104':('missile_abm_hypersonic','missile_strong','missile_cluster','missilethermo'),
            }[name][idx % (4 if name=='mim104' else 2)]
    return placements


def load(name, render):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    placements=read_vehicle(name)
    scene.view_layers[0].update()
    # Short bones on the Ka-52 and Mi-24 are the visible caps on loaded tubes.
    for bone in list(placements):
        obj=scene.objects[bone]
        if obj.type=='MESH' and obj.dimensions.y<.5:
            del placements[bone]
    visible={}
    stock={}
    for obj in list(scene.objects):
        if obj.type!='MESH':
            continue
        if obj.name.startswith('fim92_adapter_'):
            index = obj.name.rsplit('_',1)[-1]
            if placements['socket_station_pylons_'+index]!='missile_fim_92':
                obj.hide_render=True
                continue
        if obj.name in placements:
            stock[obj.name]=mesh_tree(obj)
            obj.hide_render=True
        elif obj.name.startswith(('COVER_','bay_door_')):
            visible[obj.name]=mesh_tree(obj)
            obj.hide_render=True
        elif obj.get('gemrenderHidden') or obj.name.startswith(('collider_','hit_')):
            obj.hide_render=True
        else:
            visible[obj.name]=mesh_tree(obj)
    with bpy.data.libraries.load(str(HERE/'missiles.blend')) as (lib, target):
        keys = [k+' - carried' if k+' - carried' in lib.objects else k for k in sorted(set(placements.values()))]
        target.objects=keys
    models=dict(zip(sorted(set(placements.values())),target.objects))
    placed={}
    print('MOUNT',name,len(placements),flush=True)
    for bone,k in placements.items():
        socket=scene.objects[bone]
        m=models[k].copy()
        scene.collection.objects.link(m)
        loc,rot,scale=socket.matrix_world.decompose()
        low,high = (Vector([op(v.co[i] for v in m.data.vertices) for i in range(3)]) for op in (min,max))
        center=(low+high)*.5
        length=high.z-low.z
        if bone.startswith('socket_'):
            fit=min(1,scale.y*.998/length)
        else:
            size=high-low
            fit=min(1,socket.dimensions.x/size.x,socket.dimensions.y/size.z,socket.dimensions.z/size.y)
        m.matrix_world=(Matrix.Translation(loc) @ rot.to_matrix().to_4x4() @
                        Matrix.Rotation(pi/2,4,'X') @ Matrix.Scale(fit,4) @ Matrix.Translation(-center))
        tree=mesh_tree(m)
        for sibling,other in placed.items():
            assert not tree.overlap(other),(name,bone,sibling)
        placed[bone]=tree
        for node,vehicle in visible.items():
            hits=len(tree.overlap(vehicle))
            if hits:
                assert not node.startswith('store_'), (name,bone,node)
                before=len(stock[bone].overlap(vehicle)) if bone in stock else 0
                # Wing pylons and bay rails are part of these vehicle meshes.
                mounting = node in ('body','wing_left','wing_right') or node.startswith(
                    ('Empty modular mounting rail','fim92_adapter_'))
                assert before or mounting, (name,bone,node)
                print('CONTACT',name,bone,node,hits,'stock',before,flush=True)
    if render:
        if name=='mim104':
            # Clear the view and allow light through the lower two openings.
            scene.objects['GENERATOR'].hide_render=True
            scene.objects['RAILS'].hide_render=True
        draw(name,scene)


def draw(name,scene):
    scene.world=bpy.data.worlds.new('Overcast')
    sky = next(n for n in scene.world.node_tree.nodes if n.type=='BACKGROUND')
    sky.inputs['Color'].default_value=(.71,.76,.81,1)
    sky.inputs['Strength'].default_value=.86
    scene.render.engine='CYCLES'
    scene.cycles.samples=5
    scene.cycles.max_bounces=3
    scene.cycles.use_denoising=True
    scene.view_settings.view_transform='AgX'
    scene.view_settings.look='AgX - Medium High Contrast'
    def add(data):
        obj=bpy.data.objects.new(data.name,data)
        scene.collection.objects.link(obj)
        return obj
    for direction,power in [((-.3,-.39,1),2.7),((.79,.38,.44),1.65),((.2,-.7,-.5),.69)]:
        light=bpy.data.lights.new('Sky','SUN')
        light.energy=power
        light.angle=.47
        add(light).rotation_euler=Vector(direction).to_track_quat('Z','Y').to_euler()
    center,direction,size=CAMERAS[name]
    fill=bpy.data.lights.new('On axis','SUN')
    fill.angle=.1 if name=='mim104' else .52
    fill.energy=2.3 if name in ('ah64d','su47','ka52','m142','mim104') else .85
    add(fill).rotation_euler=Vector(direction).to_track_quat('Z','Y').to_euler()
    camera=bpy.data.cameras.new('Inspection')
    camera.type='ORTHO'
    camera.ortho_scale=size
    scene.camera=add(camera)
    scene.camera.location=Vector(center)+Vector(direction).normalized()*(.21 if name=='mim104' else 12)
    scene.camera.rotation_euler=Vector(direction).to_track_quat('Z','Y').to_euler()
    if name=='mim104':
        camera.clip_start=.01
    if name in ('f22a','su47'):
        scene.camera.rotation_euler.rotate_axis('Z',pi/2)
    scene.render.resolution_percentage=100
    scene.render.resolution_x=1056
    scene.render.resolution_y=624
    scene.render.image_settings.file_format='PNG'
    scene.render.filepath=str(OUT/(name+'.png'))
    bpy.ops.render.render(write_still=True)


if __name__=='__main__':
    assert bpy.app.background
    OUT.mkdir(parents=True,exist_ok=True)
    args=sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else []
    for name in [a for a in args if a!='--render'] or CAMERAS:
        load(name,'--render' in args)
