#!/usr/bin/env python3
"""oggpack.py <root> <out> [--packs <dir>]: ogg re-encode (libvorbis q5, > 48 kHz -> 48 kHz) + cross-pack dedupe. Needs ffmpeg.

<out> receives only changed files at their <root>-relative paths, plus `removed.txt` (root-relative paths the jar must drop).
Re-encode kept iff < MAX_RATIO of the original; channels untouched (mono = positional in Minecraft).
--packs <dir>: <root>/<dir>/<pack id>/ are MA packs. Byte-identical oggs there (any pack, incl. within one) move to pack
`ma_sounds_common` (namespace `ma_common`, path `shared/<sha1[:16]>`); sounds.json names are rewritten and `mineassault.requires`
of every pack that used one gains `ma_sounds_common`.
"""
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from collections import defaultdict
from concurrent.futures import ThreadPoolExecutor

QUALITY = 5
MAX_RATIO = 0.97
COMMON_PACK = 'ma_sounds_common'
COMMON_NS = 'ma_common'


def encode(raw):
    with tempfile.TemporaryDirectory() as tmp:
        src = os.path.join(tmp, 'in.ogg')
        dst = os.path.join(tmp, 'out.ogg')
        open(src, 'wb').write(raw)
        rate = int(subprocess.run(['ffprobe', '-v', 'error', '-select_streams', 'a:0', '-show_entries', 'stream=sample_rate',
                                   '-of', 'csv=p=0', src], capture_output=True, text=True, check=True).stdout.strip())
        cmd = ['ffmpeg', '-v', 'error', '-y', '-i', src, '-vn', '-map_metadata', '-1', '-fflags', '+bitexact',
               '-flags:a', '+bitexact']
        if rate > 48000:
            cmd += ['-af', 'aresample=48000']
        subprocess.run(cmd + ['-c:a', 'libvorbis', '-q:a', str(QUALITY), dst], check=True)
        out = open(dst, 'rb').read()
    return out if len(out) < len(raw) * MAX_RATIO else raw


def write(out, rel, data):
    dest = os.path.join(out, rel)
    os.makedirs(os.path.dirname(dest), exist_ok=True)
    open(dest, 'wb').write(data)


def main(root, out, packs):
    if shutil.which('ffmpeg') is None:
        sys.exit('ffmpeg not found')
    shutil.rmtree(out, ignore_errors=True)
    os.makedirs(out)
    oggs = sorted(os.path.relpath(os.path.join(r, n), root) for r, _, ns in os.walk(root) for n in ns if n.endswith('.ogg'))
    raws = {rel: open(os.path.join(root, rel), 'rb').read() for rel in oggs}
    groups = defaultdict(list)
    for rel, raw in raws.items():
        groups[hashlib.sha1(raw).hexdigest()].append(rel)
    with ThreadPoolExecutor(os.cpu_count()) as pool:
        digests = sorted(groups)
        encoded = dict(zip(digests, pool.map(lambda d: encode(raws[groups[d][0]]), digests)))
    removed = []
    before = sum(len(r) for r in raws.values())
    after = 0
    renames = defaultdict(dict)
    prefix = packs.rstrip('/') + '/' if packs else None
    for digest, rels in groups.items():
        data = encoded[digest]
        in_packs = [r for r in rels if prefix and r.startswith(prefix)]
        if len(rels) > 1 and len(in_packs) == len(rels):
            name = 'shared/' + digest[:16]
            write(out, f'{prefix}{COMMON_PACK}/assets/{COMMON_NS}/sounds/{name}.ogg', data)
            after += len(data)
            for rel in rels:
                removed.append(rel)
                pack, ns, path = re.match(re.escape(prefix) + r'([^/]+)/assets/([^/]+)/sounds/(.+)\.ogg$', rel).groups()
                renames[(pack, ns)][path] = f'{COMMON_NS}:{name}'
        else:
            for rel in rels:
                after += len(data)
                if data is not raws[rel]:
                    write(out, rel, data)
    if renames:
        users = set()
        for (pack, ns), table in sorted(renames.items()):
            sj = os.path.join(root, prefix, pack, 'assets', ns, 'sounds.json')
            doc = json.load(open(sj))
            hit = False

            def fix(name):
                nonlocal hit
                local = name.split(':', 1)[1] if ':' in name else name
                target = table.get(local) if (name.split(':')[0] if ':' in name else 'minecraft') == ns else None
                if target:
                    hit = True
                    return target
                return name

            for event in doc.values():
                event['sounds'] = [fix(s) if isinstance(s, str) else {**s, 'name': fix(s['name'])} if 'name' in s and s.get('type') != 'event' else s
                                   for s in event.get('sounds', [])]
            if hit:
                write(out, f'{prefix}{pack}/assets/{ns}/sounds.json', (json.dumps(doc, indent=1) + '\n').encode())
                users.add(pack)
        for pack in sorted(users):
            mcmeta = os.path.join(out, prefix, pack, 'pack.mcmeta')
            doc = json.load(open(os.path.join(root, prefix, pack, 'pack.mcmeta')))
            req = doc.setdefault('mineassault', {}).setdefault('requires', [])
            if COMMON_PACK not in req:
                req.append(COMMON_PACK)
            write(out, f'{prefix}{pack}/pack.mcmeta', (json.dumps(doc, indent=2) + '\n').encode())
        write(out, f'{prefix}{COMMON_PACK}/pack.mcmeta', (json.dumps({
            'pack': {'pack_format': 34, 'description': 'Shared ogg files deduplicated at build time'},
            'mineassault': {'id': COMMON_PACK}}, indent=2) + '\n').encode())
    open(os.path.join(out, 'removed.txt'), 'w').write(''.join(r + '\n' for r in sorted(removed)))
    print('oggpack: %d files, %d unique, %d moved to %s; %.1f -> %.1f MB' % (
        len(oggs), len(groups), len(removed), COMMON_PACK, before / 1e6, after / 1e6))


if __name__ == '__main__':
    args = sys.argv[1:]
    packs = None
    if '--packs' in args:
        i = args.index('--packs')
        packs = args[i + 1]
        del args[i:i + 2]
    main(args[0], args[1], packs)
