"""Encode WAV files to mono Ogg Vorbis with Blender's audio library. Run through Blender, not plain Python:

    blender -b --factory-startup --python tools/encode_ogg_blender.py -- <wav dir> <ogg dir> [bitrate]

gen_turret_sounds.py calls this for you. Blender is used only because it carries a Vorbis encoder.
"""
import sys
from pathlib import Path

import aud

args = sys.argv[sys.argv.index("--") + 1:]
src, dst = Path(args[0]), Path(args[1])
bitrate = int(args[2]) if len(args) > 2 else 128000
for wav in sorted(src.rglob("*.wav")):
    out = dst / wav.relative_to(src).with_suffix(".ogg")
    out.parent.mkdir(parents=True, exist_ok=True)
    aud.Sound(str(wav)).write(str(out), rate=44100, channels=aud.CHANNELS_MONO, format=aud.FORMAT_FLOAT32,
                              container=aud.CONTAINER_OGG, codec=aud.CODEC_VORBIS, bitrate=bitrate)
    print("[ogg]", out)
