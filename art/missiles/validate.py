"""Check the exported Wavefront files, registry links and physical mount envelopes."""
import json
import re
import sys

import numpy as np
from PIL import Image

from catalogue import WF, CA, ROOT, stores, DEPLOYED_SPAN, hinges

sys.path.insert(0, str(CA.parents[4]/'tools'))
import glb

PACK = CA.parents[1]/'combinedassault_packs/combinedassault'
DEFS = PACK/'combinedassault/combinedassault'
MODELS = PACK/'assets/combinedassault/models'
JAVA = ROOT/'src/main/java/com/wf/wflib/missile'


def read(path):
    return json.loads(path.read_text(encoding='utf8'))


def geometry(s,deployed=False):
    entry = read(s.assets/'models/entity/missiles'/(s.name+'.json'))
    assert entry['flip_v'] and not entry['automatic_culling']
    assert ('flight_model' in entry) == (s.code in DEPLOYED_SPAN)
    field = 'flight_model' if deployed else 'model'
    stem = s.mesh + ('_flight' if deployed else '')
    assert entry[field] == f'{s.assets.name}:raw_models/missiles/{stem}.obj'
    assert set(entry['textures'].values()) == {f'{s.assets.name}:models/missiles/{s.skin}'}
    with Image.open(s.assets/'textures/models/missiles'/(s.skin+'.png')) as tex:
        assert tex.size[1] % 8 == 0
        tex.verify()
    path = s.assets/entry[field].split(':')[1]
    vertices, uv, normals = [], [], []
    count = 0
    groups = {}
    group = None
    for line in path.read_text().splitlines():
        op,*args = line.split()
        if op=='mtllib':
            material = (path.parent/args[0]).read_text()
            assert 'map_Kd #missile_texture' in material
        elif op=='usemtl':
            assert 'newmtl '+args[0] in material
        elif op=='o':
            group = args[0]
            assert group not in groups, (s.name,group)
            groups[group] = set()
        elif op=='v':
            vertices.append(list(map(float,args)))
        elif op=='vt':
            uv.append(list(map(float,args)))
        elif op=='vn':
            normals.append(list(map(float,args)))
        elif op=='f':
            assert len(args) in (3,4)
            count += len(args)-2
            for corner in args:
                v,t,n = map(int,corner.split('/'))
                groups[group].add(v-1)
                assert 0<v<=len(vertices) and 0<t<=len(uv) and 0<n<=len(normals)
    xyz = np.asarray(vertices)
    assert count and np.isfinite(xyz).all() and np.min(uv)>0 and np.max(uv)<1
    assert np.allclose(np.linalg.norm(normals,axis=1),1,atol=.00001)
    if not s.name.endswith('_prop'):
        assert abs(xyz[:,1].min()) < 1e-6 and abs(xyz[:,1].max()-s.length)<1e-5, s.name
    assert entry.get('hinges',[]) == hinges(s.code)
    if deployed and hinges(s.code):
        assert set(groups)=={s.mesh}|{h['part'] for h in entry['hinges']}
        folded = xyz.copy()
        for h in entry['hinges']:
            indices = sorted(groups[h['part']])
            assert len(indices)==8
            pivot, axis = np.array(h['pivot'],float), np.array(h['axis'],float)
            rel, spans = xyz[indices]-pivot, []
            for u in np.linspace(0,1,41):
                angle = np.deg2rad(h['degrees']*(1-u*u*(3-2*u)))
                points = pivot + rel*np.cos(angle) + np.cross(axis,rel)*np.sin(angle) + np.outer(rel@axis,axis)*(1-np.cos(angle))
                if axis[2]:
                    side = np.sign(pivot[0])
                    assert np.all(side*points[:,0]>0), (s.name,h['part'],u)
                    spans.append(max(np.max(np.abs(xyz[sorted(groups[s.mesh]),0])),max(side*points[:,0])))
                else:
                    assert np.linalg.norm(points[:,[0,2]],axis=1).min()>s.diameter/2, (s.name,h['part'],u)
                if u==0:
                    folded[indices] = points
            assert np.all(np.diff(spans)>-1e-6), s.name
        assert np.allclose(folded,geometry(s)[0],atol=2e-5),s.name
        print(s.code,'hinges checked at 41 poses')
    return xyz,count


def measure(doc,node):
    mesh = doc['meshes'][node['mesh']]
    bounds = [doc['accessors'][p['attributes']['POSITION']] for p in mesh['primitives']]
    return np.max([b['max'] for b in bounds],axis=0) - np.min([b['min'] for b in bounds],axis=0)


def aircraft(dims,models):
    alternates = 0
    caps = 0
    checked = 0
    for path in sorted((DEFS/'vehicles').glob('*.json')):
        if 'round_bones' not in path.read_text(encoding='utf8'):
            continue
        vehicle = read(path)
        doc,_ = glb.read(MODELS.parent/vehicle['model'].split(':')[1])
        nodes = {n.get('name'):n for n in doc['nodes']}
        for part in vehicle['parts']:
            for gun in part.get('weapons',[]):
                if not gun.get('round_bones'):
                    continue
                weapon = read(DEFS/'weapons'/(gun['id'].split(':')[1]+'.json'))
                if weapon['type']!='combinedassault:missile':
                    continue
                model = weapon['reload']['ammo'][0].split(':')[1]
                for bone in gun['round_bones']:
                    envelope = measure(doc,nodes[bone])[[0,2,1]]
                    if envelope[1] < .5:
                        # These round bones toggle tube covers at the muzzle.
                        assert np.all(dims[model][[0,2]]<=envelope[[0,2]]+.00001)
                        caps += 1
                        continue
                    scale = min(1,np.min(envelope/dims[model]))
                    assert scale>0 and np.all(dims[model]*scale<=envelope+.00001), (path.name,bone,model)
                    # Fit each candidate independently against the stock store.
                    for ammo in weapon['reload']['ammo'][1:]:
                        if not ammo.startswith('#wflib:missile/'):
                            continue
                        tag = WF.parents[1]/'data/wflib/tags/item'/(ammo.split(':')[1]+'.json')
                        for item in read(tag)['values']:
                            candidate = dims[models[item['id'].split(':missile_')[1]]]
                            scale = min(1,np.min(envelope/candidate))
                            assert np.all(candidate*scale<=envelope+.00001), (bone,item)
                            alternates += 1
                    checked += 1
    print('Aircraft store bones checked:',checked, 'tube caps:',caps)
    print('Alternate load envelopes checked:',alternates)
    assert checked and alternates


def stations(verts,dims,models):
    for vehicle,tag in [('m142','pod'),('mq9','small'),('mim104','large')]:
        doc,_ = glb.read(next(MODELS.rglob(vehicle+'.glb')))
        stations = [n for n in doc['nodes'] if n.get('extras',{}).get('combinedassaultRole')=='station']
        colliders = [n for n in doc['nodes'] if n.get('name','').startswith(
            {'mq9':'collider_pylons_', 'm142':'collider_pod_', 'mim104':'collider_canisters_'}[vehicle])]
        width = min(min(measure(doc,n)[:2]) for n in colliders)
        lengths = [np.linalg.norm(n['matrix'][8:11]) if 'matrix' in n else n['scale'][2] for n in stations]
        length = min(lengths)
        for item in read(WF.parents[1]/'data/wflib/tags/item/missile'/(tag+'.json'))['values']:
            name = models[item['id'].split(':missile_')[1]]
            scale = min(1,.998*length/max(dims[name]))
            span = max(dims[name][[0,2]])*scale
            if tag=='pod':
                span = 2*np.max(np.linalg.norm(verts[name][:,[0,2]],axis=1))
                assert abs(dims[name][1]-length)<1e-4
            assert span <= width+.0001, (name,span,width)
            print(f'{vehicle:7} {name:29} span {span:.4f} / {width:.4f}   length {dims[name][1]*scale:.3f} / {length:.3f}')
    assert np.all(dims['missile_atacms'] <= [1.05,4,.83])
    tow,_ = glb.read(next(MODELS.rglob('tow.glb')))
    can = next(n for n in tow['nodes'] if n.get('name')=='ammo_can')
    assert np.all(dims['missile_tow']<=measure(tow,can)[[0,2,1]])


def main():
    items = list(stores())
    registry = dict(re.findall(r'MissileModels.register\("([^"]+)", "([^"]+)"', (JAVA/'MissileSystem.java').read_text()))
    presets = re.findall(r'rl\("([^"]+)"\), MissileModels.rl\("([^"]+)"', (JAVA/'MissileCatalogue.java').read_text())
    assert set(registry.values())=={s.name for s in items if s.assets==WF}
    assert {s.name for s in items if s.assets==CA}=={p.stem for p in (CA/'models/item').glob('missile_*.json')}
    models = {k:registry[v] for k,v in presets}
    assert len(set(models.values()))==len(presets)
    print(len(registry),'WfLib models,',len(models),'distinct presets,',len(items)-len(registry),'Combined Assault models')
    for s in list(items):
        if s.hull=='delta':
            name = s.name.replace('_body','_prop')
            items.append(s._replace(name=name,mesh=name))
    exports = {s.name:geometry(s) for s in items}
    flight = {s.name:geometry(s,True) for s in items if s.code in DEPLOYED_SPAN}
    assert len(flight)==len(DEPLOYED_SPAN)
    for name,(xyz,_) in flight.items():
        radius = lambda v: np.linalg.norm(v[:,[0,2]],axis=1).max()
        assert radius(xyz)>radius(exports[name][0]),name
    print('Deployed meshes checked:',len(flight))
    print('Triangle range:',min(n for _,n in exports.values()),max(n for _,n in exports.values()))
    verts = {k:v for k,(v,n) in exports.items()}
    dims = {k:np.ptp(v,axis=0) for k,v in verts.items()}
    aircraft(dims,models)
    stations(verts,dims,models)


if __name__=='__main__':
    main()
