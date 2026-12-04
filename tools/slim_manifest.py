#!/usr/bin/env python3
"""slim_manifest.py: regenerates slim/excluded.txt, the jar paths left out of the `slim` wflib jar (nested into standalone CA/MA).

Run after assets change. Excluded: zone artifact items (models/textures/item models), doors, glyphids, X-Ray sounds not behind an event named outside anomaly/ and door/, and X-Ray
particle groups + effects + textures not reachable from KEEP_GROUPS. KEEP_GROUPS = groups used outside anomaly / artifact items
(explosion EMP); extend when another kept system starts using one.
"""
import glob
import json
import os
import re

RES = 'src/main/resources/assets/wflib'
KEEP_GROUPS = ['anomaly2/electra2_blast', 'anomaly2/electra_entrance_small', 'artefact/af_thermal_show']
DOOR = re.compile(r'(?<![a-z])doors?(?![a-z])')


def rel(path):
    return 'assets/wflib/' + os.path.relpath(path, RES).replace(os.sep, '/')


def files(pattern):
    return [f for f in glob.glob(RES + '/' + pattern, recursive=True) if os.path.isfile(f)]


def effects(group, seen, textures):
    base = RES + '/xray/particles/'
    text = open(base + group + '.pg', errors='ignore').read() if group.endswith('') and os.path.exists(base + group + '.pg') else ''
    names = re.findall(r'(?:effect_name|on_birth_child|on_death_child|on_play_child)\s*=\s*(\S+)', text)
    while names:
        name = names.pop().replace('\\', '/').lower()
        if name in seen or not os.path.exists(base + name + '.pe'):
            continue
        seen.add(name)
        pe = open(base + name + '.pe', errors='ignore').read()
        textures.update(t.replace('\\', '/').lower() for t in re.findall(r'^\s*texture\s*=\s*(\S+)', pe, re.M))
        names += re.findall(r'(?:on_birth_child|on_death_child|on_play_child)\s*=\s*(\S+)', pe)


def kept_sounds():
    """Files of sounds.json events whose name is a literal in Java outside anomaly/ and door/ (ArtifactSounds: detector, bolt)."""
    java = ''.join(open(f).read() for f in glob.glob('src/main/java/com/wf/wflib/**/*.java', recursive=True)
                   if '/anomaly/' not in f and '/door/' not in f)
    keep = set()
    for key, event in json.load(open(RES + '/sounds.json')).items():
        if '"' + key + '"' in java:
            for s in event.get('sounds', []):
                name = s if isinstance(s, str) else s.get('name', '')
                keep.add('assets/wflib/sounds/' + name.split(':', 1)[-1] + '.ogg')
    return keep


def main():
    out = set()
    out.update(rel(f) for f in files('textures/artifact/**') + files('models/artifact/**'))
    art = re.findall(r'new Artifact\("(\w+)"', open('src/main/java/com/wf/wflib/artifact/api/Artifact.java').read())
    if not art:
        art = [os.path.basename(f)[:-5] for f in files('models/artifact/*.glb')]
    for a in {os.path.basename(f)[:-4] for f in files('models/artifact/*.glb')} | set(art):
        out.update(rel(f) for f in files('models/item/' + a + '.json') + files('textures/item/' + a + '.png'))
    for f in files('**/*'):
        low = rel(f).lower()
        if DOOR.search(low) or 'glyphid' in low:
            out.add(rel(f))
    out.update(rel(f) for f in files('sounds/xray/**') if rel(f) not in kept_sounds())
    seen, textures = set(), set()
    for g in KEEP_GROUPS:
        effects(g, seen, textures)
    keep_pg = {RES + '/xray/particles/' + g + '.pg' for g in KEEP_GROUPS}
    keep_pe = {RES + '/xray/particles/' + n + '.pe' for n in seen}
    out.update(rel(f) for f in files('xray/particles/**/*.pg') if f not in keep_pg)
    out.update(rel(f) for f in files('xray/particles/**/*.pe') if f not in keep_pe)
    out.update(rel(f) for f in files('textures/xray/**/*.png') if os.path.relpath(f, RES + '/textures/xray')[:-4] not in textures)
    open('slim/excluded.txt', 'w').write(''.join(p + '\n' for p in sorted(out)))
    print(len(out), 'paths;', 'kept textures', sorted(textures))


if __name__ == '__main__':
    main()
