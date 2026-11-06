"""Synthesise the Laser and Plasma Turret sounds, write them as mono Ogg Vorbis, and check them.

    python tools/gen_turret_sounds.py            write the .ogg files, check them, write demo mixes to build/turret_sounds/

Everything is made from oscillators and shaped noise, so a sound is changed here, not in an audio editor. Mono matters:
OpenAL only positions and attenuates mono sources, a stereo file plays at full volume wherever it is.

Loops are periodic by construction: every frequency is a whole number of cycles per loop and noise is shaped in the
frequency domain over exactly the loop's length, so the last sample leads into the first with no crossfade. The attack
of the shots is a few milliseconds rather than instant, so overlapping shots don't click against each other.

Needs numpy, Blender (carries a Vorbis encoder) and an ffmpeg to decode the results for checking; see BLENDER and FFMPEG.
"""
import os
import subprocess
import sys
import wave
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "src/main/resources/assets/aeronautics_ik/sounds/block"
WORK = ROOT / "build/turret_sounds"
BLENDER = os.environ.get("BLENDER", r"C:\Program Files\Blender Foundation\Blender 5.0\blender.exe")
FFMPEG = os.environ.get("FFMPEG", str(next(iter(sorted(Path.home().glob("AppData/Local/CapCut/Apps/*/ffmpeg.exe"))), "ffmpeg")))
SR = 44100
TAU = 2 * np.pi


# ── Building blocks ─────────────────────────────────────────────────────────

def times(seconds):
    return np.arange(int(round(seconds * SR))) / SR


def rng(seed):
    return np.random.default_rng(seed)


def shaped_noise(n, lo, hi, r, tilt=0.0):
    """Noise between lo and hi Hz, periodic over n samples. tilt > 0 leans towards the low end."""
    f = np.fft.rfftfreq(n, 1 / SR)
    mag = np.clip((f - lo * 0.7) / (lo * 0.3 + 1), 0, 1) * np.clip((hi * 1.3 - f) / (hi * 0.3), 0, 1)
    mag = mag / np.maximum(f, 1) ** tilt
    spec = mag * np.exp(1j * r.uniform(0, TAU, len(f)))
    spec[0] = 0
    x = np.fft.irfft(spec, n)
    return x / (np.abs(x).max() + 1e-12)


def lowpass(x, hz):
    """A gentle FFT roll-off above hz."""
    s = np.fft.rfft(x)
    f = np.fft.rfftfreq(len(x), 1 / SR)
    return np.fft.irfft(s / np.sqrt(1 + (f / hz) ** 4), len(x))


def sweep(freq):
    """Phase of an oscillator following a per-sample frequency curve."""
    return TAU * np.cumsum(freq) / SR


def harmonics(phase, count, slope=1.1):
    """A band-limited buzzy tone on a phase curve."""
    return sum(np.sin(k * phase) / k ** slope for k in range(1, count + 1))


def glide(t, start, end, tau):
    """start falling (or rising) exponentially to end."""
    return end + (start - end) * np.exp(-t / tau)


def decay(t, tau):
    return np.exp(-t / tau)


def attack(n, ms):
    a = np.ones(n)
    k = int(SR * ms / 1000)
    a[:k] = 0.5 - 0.5 * np.cos(np.pi * np.arange(k) / k)
    return a


def release(n, seconds):
    a = np.ones(n)
    k = int(SR * seconds)
    a[-k:] = 0.5 + 0.5 * np.cos(np.pi * np.arange(k) / k)
    return a


def saturate(x, drive):
    return np.tanh(x * drive) / np.tanh(drive)


def level(x, peak):
    return x * (peak / (np.abs(x).max() + 1e-12))


def lfo(t, cycles_per_loop, length, phase=0.0):
    """A sine that fits the loop a whole number of times."""
    return np.sin(TAU * cycles_per_loop * t / length + phase)


def moving_bank(t, length, base_cycles, count, r, slope=1.0, depth=0.7):
    """Harmonics that each swell at their own loop-locked rate: the tone keeps moving, like a phaser, but stays periodic."""
    x = np.zeros_like(t)
    for k in range(1, count + 1):
        swell = 1 + depth * lfo(t, int(r.integers(1, 7)), length, r.uniform(0, TAU))
        x += swell * np.sin(TAU * k * base_cycles * t / length + r.uniform(0, TAU)) / k ** slope
    return x


# ── Laser: a powerful continuous energy beam ────────────────────────────────

BEAM_HZ = 82.0
WHINE_HZ = 1320.0


def laser_loop():
    length = 4.0
    t, r = times(length), rng(11)
    n = len(t)
    base = int(BEAM_HZ * length)
    core = moving_bank(t, length, base, 16, r) + 0.7 * moving_bank(t, length, base + 2, 10, r)     # two, beating slowly
    # The beam's edge: a high tone with a slow vibrato and a fast electrical flutter.
    vib = 0.9 * lfo(t, 25, length)
    whine = np.sin(TAU * int(WHINE_HZ * length) * t / length + vib) + 0.6 * np.sin(TAU * int(WHINE_HZ * length + 13) * t / length - vib)
    flutter = 0.62 + 0.38 * np.tanh(3 * lfo(t, 125, length))
    hiss = shaped_noise(n, 2200, 9000, r, 0.4) * (0.75 + 0.25 * lfo(t, 3, length, 1.0))
    growl = shaped_noise(n, 55, 420, r, 0.6) * (0.7 + 0.3 * lfo(t, 7, length, 2.0))
    x = 0.62 * core + 0.11 * whine * flutter + 0.11 * hiss + 0.5 * growl
    return level(saturate(x, 1.8), 0.82), length


def laser_start():
    """The beam is on the moment this plays, so this is a surge, not a wind-up: a hit, then spooling up to the loop."""
    t, r = times(1.25), rng(12)
    n = len(t)
    thud = np.sin(sweep(glide(t, 150, 44, 0.05))) * decay(t, 0.20)
    crack = shaped_noise(n, 900, 8000, r, 0.3) * decay(t, 0.035)
    rise = 1 - np.exp(-t / 0.28)
    beam = harmonics(sweep(36 + (BEAM_HZ - 36) * rise), 12) * np.clip(t / 0.1, 0, 1)
    whine = np.sin(sweep(220 + (WHINE_HZ - 220) * rise ** 1.5)) * np.clip((t - 0.08) / 0.45, 0, 1)
    rush = shaped_noise(n, 500, 6000, r, 0.5) * np.clip(t / 0.5, 0, 1) * 0.5
    x = 1.0 * thud + 0.55 * crack + 0.42 * beam + 0.13 * whine + 0.13 * rush
    return level(saturate(x, 1.7) * release(n, 0.55) * attack(n, 2), 0.88)


def laser_stop():
    t, r = times(1.2), rng(13)
    n = len(t)
    fall = decay(t, 0.26)
    beam = harmonics(sweep(20 + (BEAM_HZ - 20) * fall), 12) * decay(t, 0.34)
    whine = np.sin(sweep(150 + (WHINE_HZ - 150) * decay(t, 0.16))) * decay(t, 0.24)
    relay = shaped_noise(n, 1500, 7000, r, 0.2) * decay(t, 0.012)
    tail = shaped_noise(n, 300, 2600, r, 0.7) * decay(t, 0.3) * 0.5
    ticks = sum(shaped_noise(n, 2500, 8000, r, 0) * decay(np.maximum(t - at, 0), 0.006) * (t >= at) * g
                for at, g in ((0.62, 0.2), (0.8, 0.13), (0.93, 0.08)))
    x = 0.8 * beam + 0.2 * whine + 0.35 * relay + 0.25 * tail + ticks
    return level(saturate(x, 1.5) * release(n, 0.12) * attack(n, 2), 0.85)


def crackle(n, per_second, r, tau_ms):
    """Sparse random pops wrapped round the loop, so the crackle has no seam either."""
    pops = np.zeros(n)
    idx = r.integers(0, n, int(per_second * n / SR))
    pops[idx] = r.pareto(1.6, len(idx)) * r.choice([-1, 1], len(idx))
    pops = np.clip(pops, -8, 8)
    k = np.exp(-np.arange(n) / (SR * tau_ms / 1000))
    return np.fft.irfft(np.fft.rfft(pops) * np.fft.rfft(k), n)


def laser_impact_loop():
    """Burning where the beam lands."""
    length = 3.0
    t, r = times(length), rng(14)
    n = len(t)
    sizzle = shaped_noise(n, 2800, 11000, r, 0.2) * (0.6 + 0.4 * shaped_noise(n, 2, 13, r))
    burn = shaped_noise(n, 70, 340, r, 0.5) * (0.75 + 0.25 * lfo(t, 11, length))
    pops = crackle(n, 42, r, 2.2)
    pops = np.fft.irfft(np.fft.rfft(pops) * (np.fft.rfftfreq(n, 1 / SR) > 500), n)
    x = 0.32 * sizzle + 0.6 * burn + 0.9 * level(pops, 1)
    return level(saturate(x, 1.5), 0.72), length


def laser_impact(seed):
    """The moment the beam touches something."""
    t, r = times(0.55), rng(seed)
    n = len(t)
    snap = shaped_noise(n, 1200, 10000, r, 0.2) * decay(t, 0.03)
    body = np.sin(sweep(glide(t, 300 + 40 * (seed % 3), 70, 0.03))) * decay(t, 0.08)
    fizz = shaped_noise(n, 3000, 11000, r, 0.2) * decay(t, 0.16) * 0.4
    return level(saturate(0.9 * snap + 0.9 * body + fizz, 1.6) * attack(n, 1) * release(n, 0.08), 0.84)


# ── Plasma: a heavy automatic cannon ────────────────────────────────────────

def plasma_fire(seed):
    """One shot. Most of its weight is low and over quickly, with a soft tail, so at five a second shots run together."""
    t, r = times(0.62), rng(seed)
    n = len(t)
    v = 1 + r.uniform(-0.07, 0.07)
    thump = np.sin(sweep(glide(t, 165 * v, 44 * v, 0.032))) * decay(t, 0.15)
    body = harmonics(sweep(glide(t, 460 * v, 90 * v, 0.045)), 8, 1.3) * decay(t, 0.085)
    burst = shaped_noise(n, 1300, 5600, r, 0.5) * decay(t, 0.024)
    gas = shaped_noise(n, 160, 1500, r, 0.8) * decay(t, 0.13)
    # The cannon recharging: a soft rising note behind the shot, the heavy "charge" in its character.
    back = (t - 0.07) / 0.3
    hump = np.where((back > 0) & (back < 1), np.sin(np.pi * np.clip(back, 0, 1)) ** 2, 0)
    recharge = (np.sin(sweep(520 * v + 760 * np.clip(back, 0, 1))) + 0.4 * np.sin(2 * sweep(520 * v + 760 * np.clip(back, 0, 1)))) * hump
    x = 1.0 * thump + 0.5 * body + 0.2 * burst + 0.5 * gas + 0.045 * recharge
    return level(lowpass(saturate(x, 2.0), 6500) * attack(n, 3) * release(n, 0.1), 0.86)


def plasma_loop():
    """The reactor running under the shots: this is what the shots blend into, so the barrage sounds like one machine."""
    length = 3.0
    t, r = times(length), rng(21)
    n = len(t)
    base = 124                                     # 41.3 Hz
    core = moving_bank(t, length, base, 9, r, 0.9) + 0.6 * moving_bank(t, length, base + 1, 6, r, 1.2)
    churn = shaped_noise(n, 90, 800, r, 0.7) * (0.65 + 0.35 * lfo(t, 15, length))
    whine = np.sin(TAU * 1980 * t / length + 0.8 * lfo(t, 13, length))
    return level(lowpass(saturate(0.8 * core + 0.55 * churn + 0.035 * whine, 1.6), 3000), 0.72), length


def plasma_charge():
    """Rises as the cannon opens up."""
    t, r = times(0.6), rng(22)
    n = len(t)
    rise = (t / t[-1]) ** 1.6
    hum = harmonics(sweep(36 + 62 * rise), 8) * rise
    whine = np.sin(sweep(260 + 1000 * rise)) * rise ** 2
    rush = shaped_noise(n, 300, 2600, r, 0.7) * rise
    x = 0.8 * hum + 0.14 * whine + 0.28 * rush
    return level(saturate(x, 1.6) * release(n, 0.1) * attack(n, 8), 0.72)


def plasma_impact(seed):
    t, r = times(0.8), rng(seed)
    n = len(t)
    v = 1 + r.uniform(-0.1, 0.1)
    thud = np.sin(sweep(glide(t, 120 * v, 36 * v, 0.04))) * decay(t, 0.15)
    splash = shaped_noise(n, 240, 3200, r, 0.6) * decay(t, 0.09)
    fizz = shaped_noise(n, 2200, 8000, r, 0.3) * decay(t, 0.22) * (0.65 + 0.35 * shaped_noise(n, 8, 45, r))
    x = 1.0 * thud + 0.75 * splash + 0.16 * fizz + 0.5 * level(crackle(n, 26, r, 1.6), 1) * decay(t, 0.2)
    return level(saturate(x, 1.7) * attack(n, 2) * release(n, 0.15), 0.84)


def plasma_flyby(seed):
    """A bolt tearing past the listener."""
    t, r = times(0.55), rng(seed)
    n = len(t)
    peak = 0.2 + 0.03 * (seed % 3)
    swell = np.exp(-((t - peak) / 0.09) ** 2)
    late = np.exp(-((t - peak - 0.1) / 0.12) ** 2)
    tone = np.sin(sweep(760 - 400 / (1 + np.exp(-(t - peak) / 0.03))))
    x = shaped_noise(n, 1000, 4500, r, 0.5) * swell + shaped_noise(n, 240, 1300, r, 0.7) * late + 0.16 * tone * swell
    return level(saturate(x, 1.4) * attack(n, 8) * release(n, 0.1), 0.75)


def all_sounds():
    """path -> (samples, loop length or None)."""
    s = {}
    s["laser_turret/loop"] = laser_loop()
    s["laser_turret/impact_loop"] = laser_impact_loop()
    s["plasma_turret/loop"] = plasma_loop()
    s["laser_turret/start"] = (laser_start(), None)
    s["laser_turret/stop"] = (laser_stop(), None)
    for i in range(3):
        s[f"laser_turret/impact{i + 1}"] = (laser_impact(30 + i), None)
        s[f"plasma_turret/impact{i + 1}"] = (plasma_impact(50 + i), None)
    for i in range(4):
        s[f"plasma_turret/fire{i + 1}"] = (plasma_fire(40 + i), None)
    for i in range(2):
        s[f"plasma_turret/flyby{i + 1}"] = (plasma_flyby(60 + i), None)
    s["plasma_turret/charge"] = (plasma_charge(), None)
    return s


# ── Writing and checking ────────────────────────────────────────────────────

def write_wav(path, x):
    path.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(path), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes((np.clip(x, -1, 1) * 32767).astype("<i2").tobytes())


def decode(path):
    r = subprocess.run([FFMPEG, "-hide_banner", "-loglevel", "error", "-i", str(path), "-f", "f32le", "-ac", "1", "-ar", str(SR), "-"], capture_output=True)
    return np.frombuffer(r.stdout, "<f4")


def header(path):
    d = path.read_bytes()
    i = d.find(b"\x01vorbis")
    return d[i + 11], int.from_bytes(d[i + 12:i + 16], "little"), len(d)


def check(sounds):
    """Each file as the game will read it: mono, right length, in range; loops with no step at the seam."""
    ok = True
    print(f"{'sound':30} {'ch':>2} {'rate':>6} {'kB':>5} {'sec':>6} {'peak':>5} {'rms dB':>7}  loop seam")
    for name, (x, loop) in sounds.items():
        path = OUT / f"{name}.ogg"
        ch, rate, size = header(path)
        y = decode(path)
        rms = 20 * np.log10(np.sqrt((y ** 2).mean()) + 1e-9)
        line = f"{name:30} {ch:2} {rate:6} {size / 1000:5.0f} {len(y) / SR:6.2f} {np.abs(y).max():5.2f} {rms:7.1f}"
        # The encoder may pad a one-shot by a few ms, which is harmless; a loop must keep its exact length.
        bad = ch != 1 or rate != SR or np.abs(y).max() > 1.0 or (len(y) != len(x) if loop else abs(len(y) - len(x)) > SR * 0.05)
        if loop:
            typical = np.percentile(np.abs(np.diff(y)), 99.9)
            seam = abs(float(y[0]) - float(y[-1]))
            line += f"  step {seam:.4f} vs {typical:.4f} inside"
            bad = bad or seam > typical
        print(line + ("   <-- PROBLEM" if bad else ""))
        ok = ok and not bad
    return ok


def place(mix, x, at, gain=1.0, rate=1.0):
    """Adds a sound to a mix at a time in seconds, pitched as the game pitches (resampling)."""
    if rate != 1.0:
        x = np.interp(np.arange(0, len(x) - 1, rate), np.arange(len(x)), x)
    i = int(at * SR)
    k = min(len(x), len(mix) - i)
    if k > 0:
        mix[i:i + k] += gain * x[:k]


def demo_laser(s):
    """What one firing run sounds like, using the same fades and gains as the mod (TurretAudio)."""
    n = int(SR * 7)
    mix = np.zeros(n)
    place(mix, s["laser_turret/start"][0], 0, 0.35)
    t = np.arange(n) / SR
    loop = np.resize(s["laser_turret/loop"][0], n)
    env = np.clip((t - 0.2) / 0.6, 0, 1) * np.clip((5.2 - t) / 0.2, 0, 1)
    mix += 0.25 * env * loop
    hit = np.resize(s["laser_turret/impact_loop"][0], n)
    mix += 0.18 * np.clip((t - 1.5) / 0.25, 0, 1) * np.clip((5.2 - t) / 0.2, 0, 1) * hit
    place(mix, s["laser_turret/impact1"][0], 1.5, 0.275)
    place(mix, s["laser_turret/stop"][0], 5.1, 0.3)
    return mix


def demo_plasma(s, turrets, budget=2):
    """Six seconds of fire from several turrets, with the mod's shot budget and ducking."""
    r = rng(99)
    n = int(SR * 6)
    mix = np.zeros(n)
    t = np.arange(n) / SR
    place(mix, s["plasma_turret/charge"][0], 0, 0.25)
    beds = min(turrets, 3)
    bed = np.resize(s["plasma_turret/loop"][0], n) * np.clip(t / 0.35, 0, 1)
    mix += bed * 0.12      # several beds at 1/sqrt(n) each sum to about one
    offsets = r.uniform(0, 0.2, turrets)
    shots = sorted(o + k * 0.2 for o in offsets for k in range(29))
    played, recent = [], []
    for at in shots:
        tick = int(at * 20)
        if sum(1 for p in played if int(p * 20) == tick) >= budget:
            continue
        recent = [p for p in played if at - p < 0.4]
        duck = 1 / np.sqrt(max(1.0, len(recent) / 2))
        played.append(at)
        place(mix, s[f"plasma_turret/fire{r.integers(1, 5)}"][0], at, 0.5 * duck * r.uniform(0.9, 1.0), r.uniform(0.94, 1.06))
    return mix, len(played)


def report(name, x):
    body = x[int(SR):int(SR * 4.5)]
    rms = np.sqrt((body ** 2).mean())
    print(f"{name:24} peak {np.abs(x).max():5.2f}  rms {20 * np.log10(rms):6.1f} dB  crest {20 * np.log10(np.abs(body).max() / rms):5.1f} dB")


def main():
    sounds = all_sounds()
    wav = WORK / "wav"
    for name, (x, _) in sounds.items():
        write_wav(wav / f"{name}.wav", x)
    r = subprocess.run([BLENDER, "-b", "--factory-startup", "--python", str(ROOT / "tools/encode_ogg_blender.py"), "--", str(wav), str(OUT), "96000"],
                       capture_output=True, text=True)
    if r.returncode != 0 or "Error" in r.stderr:
        sys.exit("Blender failed:\n" + r.stderr)
    ok = check(sounds)

    decoded = {k: (decode(OUT / f"{k}.ogg"), v[1]) for k, v in sounds.items()}
    print("\nDemo mixes (listen to these in build/turret_sounds/):")
    laser = demo_laser(decoded)
    report("laser run", laser)
    write_wav(WORK / "demo_laser.wav", laser)
    for turrets in (1, 4, 10):
        mix, played = demo_plasma(decoded, turrets)
        report(f"plasma, {turrets} turret(s)", mix)
        print(f"    {played} of {turrets * 29} shots played")
        write_wav(WORK / f"demo_plasma_{turrets}.wav", mix)
    if not ok:
        sys.exit("some sounds failed their checks")


if __name__ == "__main__":
    main()
