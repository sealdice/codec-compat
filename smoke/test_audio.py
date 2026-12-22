"""Generate audio fixtures and check the Android executable against desktop FFmpeg and LagrangeCodec."""
import argparse
from array import array
import ctypes
import hashlib
from pathlib import Path
import struct
import subprocess
import sys
import tempfile
import zipfile


def ffmpeg(*args):
    return subprocess.check_output(["ffmpeg", "-nostdin", "-loglevel", "error", *args], timeout=45)


def samples(data):
    values = array("h", data)
    if sys.byteorder != "little":
        values.byteswap()
    return values


def desktop_codec(jar, work):
    # Compare to the very same binary used by org.ntqqrev:acidify-codec:0.1.0 on Linux x64.
    with zipfile.ZipFile(jar) as z:
        code = z.read("acidify-codec/linux-x64/libLagrangeCodec.so")
    if hashlib.sha256(code).hexdigest() != "2cc72a93271d54d8e42a5d1ff0adade5d319c94a9361412bac72d14fd246a627":
        raise ValueError("Expected the acidify-codec-jvm 0.1.0 Linux x64 reference library")
    path = work / "libLagrangeCodec.so"
    path.write_bytes(code)
    library = ctypes.CDLL(str(path))
    callback = ctypes.CFUNCTYPE(None, ctypes.c_void_p, ctypes.c_void_p, ctypes.c_int)

    def run(name, data):
        output = bytearray()
        sink = callback(lambda _, p, n: output.extend(ctypes.string_at(p, n)))
        operation = getattr(library, name)
        operation.argtypes = [ctypes.c_void_p, ctypes.c_int, callback, ctypes.c_void_p]
        operation.restype = ctypes.c_int
        # Keep two bytes of readable padding for the reference decoder's EOF lookahead.
        buffer = ctypes.create_string_buffer(data, len(data) + 2)
        if operation(buffer, len(data), sink, None):
            raise RuntimeError(name)
        return bytes(output)
    return run


def check_case(source, cmd, desktop, work):
    raw, silk_file = work / "result.pcm", work / "result.silk"
    subprocess.run([*cmd, source, raw, silk_file], check=True, timeout=60)
    pcm, silk = raw.read_bytes(), silk_file.read_bytes()
    reference = ffmpeg("-i", source, "-ar", "24000", "-ac", "1", "-f", "s16le", "-")
    assert len(pcm) == len(reference) > 0, (source.name, len(pcm), len(reference))
    # Compare waveform, not just duration. Allow rounding differences in SIMD paths.
    error = sum((x - y) ** 2 for x, y in zip(samples(pcm), samples(reference)))
    power = sum(x ** 2 for x in samples(reference))
    assert error < power * 0.0001, (source.name, error, power)
    assert silk.startswith(b"\x02#!SILK_V3")
    offset = 10
    packets = (len(pcm) + 959) // 960
    for _ in range(packets):
        length, = struct.unpack_from("<H", silk, offset)
        assert 0 < length <= 1250
        offset += 2 + length
    assert offset == len(silk)
    if desktop:
        assert silk == desktop("silk_encode", pcm), source.name
        decoded = desktop("silk_decode", silk)
        assert len(decoded) == packets * 960 and max(samples(decoded)) > 100, source.name
    print(f"{source.name}: {len(pcm) // 2} samples, {packets} SILK packets OK", flush=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("binary", type=Path)
    parser.add_argument("--runner", help="Wrapper for running Android ARM64 programs")
    parser.add_argument("--desktop-jar", type=Path, help="acidify-codec-jvm-0.1.0.jar on Linux x64")
    args = parser.parse_args()
    cmd = ([args.runner] if args.runner else []) + [args.binary.resolve()]
    subprocess.run(cmd, check=True, timeout=45)
    with tempfile.TemporaryDirectory() as temp:
        work = Path(temp)
        desktop = desktop_codec(args.desktop_jar, work) if args.desktop_jar else None
        stereo = work / "stereo.wav"
        # Use different tones on the two channels, a non-integral rate change and a partial last packet.
        ffmpeg("-f", "lavfi", "-i", "aevalsrc=0.45*sin(2*PI*t*437)|0.28*sin(2*PI*t*763):s=44100:d=1.127",
               "-c:a", "pcm_s16le", stereo)
        check_case(stereo, cmd, desktop, work)
        for filename, encoder, extra in [
            ("8k.wav", "pcm_mulaw", ["-ar", "8000", "-ac", "1"]),
            ("float.wav", "pcm_f32le", ["-ar", "48000"]),
            ("audio.aiff", "pcm_s24be", []),
            ("stereo.mp3", "libmp3lame", ["-q:a", "4"]),
            ("aac.m4a", "aac", []),
            ("alac.m4a", "alac", []),
            ("stream.aac", "aac", []),
            ("audio.flac", "flac", []),
            ("audio.ogg", "libvorbis", []),
            ("audio.opus", "libopus", []),
            ("audio.webm", "libopus", []),
        ]:
            source = work / filename
            ffmpeg("-i", stereo, "-c:a", encoder, *extra, source)
            check_case(source, cmd, desktop, work)
        if desktop:
            print("All Android SILK bytes matched desktop encoding and decoded at 24 kHz")


if __name__ == "__main__":
    main()
