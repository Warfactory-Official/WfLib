#!/usr/bin/env python3
"""texpack.py <resources dir> <out dir>: PNG -> lossless WebP bytes under the same .png path. Needs Pillow with libimagequant + webp.

GemRender's NativeImage.read hook decodes them (>= 0.1.25). Writes only files that pass the gates to <out>/<rel>; the rest ship unchanged.
Palette gate: 256-colour quantization kept iff alpha-premultiplied PSNR >= MIN_PSNR (and the PNG was not already a smaller palette).
WebP gate: size < MAX_RATIO of the original PNG, original >= MIN_BYTES.
"""
import io
import os
import shutil
import sys
from concurrent.futures import ThreadPoolExecutor

import numpy as np
from PIL import Image, features

MIN_PSNR = 40.0
MAX_RATIO = 0.9
MIN_BYTES = 4096
SKIP = {'pack.png', 'wflib_logo.png'}  # launchers read the logo without GemRender


def premultiplied(rgba):
    a = rgba.astype(np.float64)
    return np.concatenate([a[..., :3] * (a[..., 3:] / 255.0), a[..., 3:]], -1)


def webp(image):
    buf = io.BytesIO()
    image.save(buf, 'WEBP', lossless=True, quality=100, method=6, exact=True)
    return buf.getvalue()


def convert(path):
    raw = open(path, 'rb').read()
    if len(raw) < MIN_BYTES:
        return None
    image = Image.open(io.BytesIO(raw)).convert('RGBA')
    quant = image.quantize(256, method=Image.Quantize.LIBIMAGEQUANT, dither=Image.Dither.NONE)
    mse = ((premultiplied(np.asarray(image)) - premultiplied(np.asarray(quant.convert('RGBA')))) ** 2).mean()
    psnr = 99.0 if mse == 0 else 10 * np.log10(255.0 ** 2 / mse)
    out = webp(quant.convert('RGBA') if psnr >= MIN_PSNR else image)
    return out if len(out) < len(raw) * MAX_RATIO else None


def main(src, out):
    if not (features.check('libimagequant') and features.check('webp')):
        sys.exit('Pillow lacks libimagequant or webp')
    shutil.rmtree(out, ignore_errors=True)
    paths = sorted(os.path.join(r, n) for r, _, ns in os.walk(src) for n in ns if n.endswith('.png') and n not in SKIP)
    with ThreadPoolExecutor(os.cpu_count()) as pool:
        results = list(pool.map(convert, paths))
    before = after = converted = 0
    for path, data in zip(paths, results):
        size = os.path.getsize(path)
        before += size
        if data is None:
            after += size
            continue
        dest = os.path.join(out, os.path.relpath(path, src))
        os.makedirs(os.path.dirname(dest), exist_ok=True)
        open(dest, 'wb').write(data)
        after += len(data)
        converted += 1
    print('texpack: %d/%d converted, %.1f -> %.1f MB' % (converted, len(paths), before / 1e6, after / 1e6))


if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
