"""Textura de cuero repetible (granulado de piel), en gris alrededor de 128 para mezclarla con «luz suave».

Ruido celular de dos tamaños (granos irregulares), pliegues suaves entre granos y un moteado amplio que rompe la
regularidad, como la piel de verdad. La pieza se repite sin costuras.
"""
import numpy as np
from PIL import Image, ImageFilter
import sys

rng = np.random.default_rng(11)
S = 512


def worley(G, jitter=0.95):
    cell = S / G
    pts = (np.stack(np.meshgrid(np.arange(G), np.arange(G), indexing='ij'), -1) + 0.5 +
           rng.uniform(-jitter / 2, jitter / 2, (G, G, 2))) * cell
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    gi = (yy // cell).astype(int); gj = (xx // cell).astype(int)
    f1 = np.full((S, S), 1e9, np.float32); f2 = np.full((S, S), 1e9, np.float32)
    for di in (-2, -1, 0, 1, 2):
        for dj in (-2, -1, 0, 1, 2):
            ni = (gi + di) % G; nj = (gj + dj) % G
            p = pts[ni, nj]
            py = p[..., 0] + (gi + di - ni) * cell
            px = p[..., 1] + (gj + dj - nj) * cell
            d = np.hypot(yy - py, xx - px).astype(np.float32)
            f2 = np.where(d < f1, f1, np.minimum(f2, d))
            f1 = np.minimum(f1, d)
    return f1 / cell, f2 / cell


def blur_wrap(a, r):
    """Desenfoque gaussiano periódico (por FFT): la pieza sigue repitiéndose sin costuras."""
    fy = np.fft.fftfreq(S)[:, None]; fx = np.fft.fftfreq(S)[None, :]
    g = np.exp(-2 * (np.pi * r) ** 2 * (fx ** 2 + fy ** 2))
    return np.real(np.fft.ifft2(np.fft.fft2(a) * g)).astype(np.float32)


f1, f2 = worley(30)            # granos (~17 px)
g1, g2 = worley(12)            # agrupaciones más grandes
crease = np.clip(1 - (f2 - f1) / 0.30, 0, 1) ** 2.2
crease_big = np.clip(1 - (g2 - g1) / 0.18, 0, 1) ** 2.0
dome = np.clip(1 - f1 / 0.8, 0, 1) ** 1.3
mottle = blur_wrap(rng.normal(0, 1, (S, S)), 22)
mottle /= np.abs(mottle).max()
fine = blur_wrap(rng.normal(0, 1, (S, S)), 0.8)
fine /= np.abs(fine).max()

v = 128 + 26 * dome - 40 * crease - 20 * crease_big + 16 * mottle + 7 * fine
v = blur_wrap(v, 1.1)
img = Image.fromarray(np.uint8(np.clip(v, 0, 255)), 'L')
img.save(sys.argv[1], optimize=True)
print('ok', img.size, round(float(np.asarray(img).mean()), 1))
