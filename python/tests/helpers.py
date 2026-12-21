import struct
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent.parent
JAVA_TEST_RESOURCES = REPO_ROOT / "src" / "test" / "resources"
FT8DECODE_BIN = REPO_ROOT / "build" / "install" / "ft8decode" / "bin" / "ft8decode"
FT4DECODE_BIN = REPO_ROOT / "build" / "install" / "ft8decode" / "bin" / "ft4decode"
MAINWINDOW_UI = REPO_ROOT / "python" / "resources" / "mainwindow.ui"


def read_float_signal(resource_name: str):
    """Reads the project's shared little-endian float32 test fixtures
    (e.g. sync8_signal.bin, the real "K1ABC W9XYZ EN37" FT8 signal
    already reused across this project's Java tests)."""
    data = (JAVA_TEST_RESOURCES / resource_name).read_bytes()
    n = len(data) // 4
    return struct.unpack(f"<{n}f", data[: n * 4])


def write_wav(path: Path, samples, sample_rate: int = 12000) -> None:
    """Writes a minimal 16-bit mono PCM WAV from float samples, matching
    what zbitxd/this project's other fixtures use (values assumed
    already scaled to int16 range)."""
    import wave

    with wave.open(str(path), "wb") as wav_file:
        wav_file.setnchannels(1)
        wav_file.setsampwidth(2)
        wav_file.setframerate(sample_rate)
        frames = b"".join(
            struct.pack("<h", max(-32768, min(32767, round(s)))) for s in samples
        )
        wav_file.writeframes(frames)
