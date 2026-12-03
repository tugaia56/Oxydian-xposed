"""Crea un .ogg con musica (mono) + traccia di vibrazione (seno a 130 Hz che segue i colpi), come le suonerie OnePlus."""
import subprocess
import sys

import numpy as np

FF = 'C:/Users/tugai/AppData/Local/Microsoft/WinGet/Links/ffmpeg.exe'
RATE = 48000
HOP = RATE // 200   # blocchi di 5 ms
src, out = sys.argv[1], sys.argv[2]
title = sys.argv[3] if len(sys.argv) > 3 else 'Faded vibra'

raw = subprocess.run([FF, '-v', 'error', '-i', src, '-f', 'f32le', '-ac', '1', '-ar', str(RATE), '-'], capture_output=True, check=True).stdout
music = np.frombuffer(raw, dtype=np.float32)
blocks = len(music) // HOP
music = music[:blocks * HOP]


def band(x, low, high):
    spectrum = np.fft.rfft(x)
    freq = np.fft.rfftfreq(len(x), 1 / RATE)
    spectrum[(freq < low) | (freq > high)] = 0
    return np.fft.irfft(spectrum, len(x))


def loudness(x):
    return np.sqrt((x.reshape(blocks, HOP) ** 2).mean(axis=1))


def local_scale(x, seconds=4):
    """0..1 rispetto ai picchi dei secondi vicini (anche le parti piano si sentono), con un minimo assoluto."""
    w = int(seconds * 200)
    peaks = np.array([x[max(0, i - w):i + w].max() for i in range(0, len(x), 100)])
    ref = np.interp(np.arange(len(x)), np.arange(0, len(x), 100), peaks)
    ref = np.maximum(ref, 0.25 * np.percentile(x, 99))
    return np.clip(x / ref, 0, 1)


def onsets(x):
    """Quanto cresce di colpo: i colpi e le note nuove."""
    smooth = np.convolve(x, np.ones(8) / 8, mode='full')[:len(x)]
    return np.maximum(x - smooth, 0)


bass = loudness(band(music, 30, 160))
all_band = loudness(music)
kick = local_scale(bass) ** 2.5
hits = np.maximum(local_scale(onsets(bass)), 0.8 * local_scale(onsets(all_band))) ** 1.5
env = np.maximum(hits, 0.55 * kick)
env[env < 0.12] = 0

# attacco subito, coda breve (circa 70 ms)
fade = np.exp(-5 / 70)
for i in range(1, blocks):
    env[i] = max(env[i], env[i - 1] * fade)
env[env < 0.08] = 0

envelope = np.interp(np.arange(len(music)), np.arange(blocks) * HOP + HOP / 2, env)
haptic = 0.88 * envelope * np.sin(2 * np.pi * 130 * np.arange(len(music)) / RATE)

stereo = np.stack([music, haptic], axis=1).astype(np.float32)
subprocess.run([FF, '-v', 'error', '-y', '-f', 'f32le', '-ar', str(RATE), '-ac', '2', '-i', '-', '-c:a', 'libvorbis', '-q:a', '5',
                '-metadata:s:a:0', 'ANDROID_HAPTIC=1', '-metadata', 'title=' + title, out], input=stereo.tobytes(), check=True)
data = open(out, 'rb').read()
print('etichetta presente:', b'ANDROID_HAPTIC=1' in data, '| kb', len(data) // 1024,
      '| durata s', round(len(music) / RATE, 1), '| vibrazione attiva', f'{(env > 0).mean() * 100:.0f}% del tempo, rms {np.sqrt((haptic ** 2).mean()):.3f}')
