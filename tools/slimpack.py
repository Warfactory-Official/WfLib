#!/usr/bin/env python3
"""slimpack.py <manifest> <sounds.json> <out sounds.json>: sounds.json without the sounds whose files slim/excluded.txt drops.

An event left empty is dropped too (a missing file is only a load-time warning, an empty event a dead id).
"""
import json
import sys


def main(manifest, src, dst):
    gone = {line.strip() for line in open(manifest) if line.strip()}
    doc = json.load(open(src))
    out = {}
    for key, event in doc.items():
        sounds = event.get('sounds')
        if sounds is None:
            out[key] = event
            continue
        kept = []
        for s in sounds:
            name = s if isinstance(s, str) else s.get('name', '')
            if (isinstance(s, dict) and s.get('type') == 'event') or ('assets/wflib/sounds/' + name.split(':', 1)[-1] + '.ogg') not in gone:
                kept.append(s)
        if kept:
            out[key] = {**event, 'sounds': kept}
    json.dump(out, open(dst, 'w'), indent=2)
    print('slimpack: %d -> %d events' % (len(doc), len(out)))


if __name__ == '__main__':
    main(*sys.argv[1:])
