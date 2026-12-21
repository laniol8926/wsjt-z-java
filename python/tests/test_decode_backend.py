import pytest

from helpers import FT4DECODE_BIN, FT8DECODE_BIN, read_float_signal, write_wav
from wsjtzui import decode_backend

pytestmark = pytest.mark.skipif(
    not FT8DECODE_BIN.exists(), reason="ft8decode CLI not built (run ./gradlew installDist)"
)


def test_decode_wav_finds_the_planted_ft8_message(tmp_path):
    samples = read_float_signal("sync8_signal.bin")
    wav_path = tmp_path / "signal.wav"
    write_wav(wav_path, samples)

    decodes = decode_backend.decode_wav(wav_path, "FT8", "123456", FT8DECODE_BIN, FT4DECODE_BIN)

    messages = [d.message for d in decodes]
    assert "K1ABC W9XYZ EN37" in messages
    found = next(d for d in decodes if d.message == "K1ABC W9XYZ EN37")
    assert found.hhmmss == "123456"
    assert found.mode == "FT8"
    assert found.dt_seconds is not None


def test_decode_wav_returns_empty_list_for_a_missing_file(tmp_path):
    missing = tmp_path / "does_not_exist.wav"
    decodes = decode_backend.decode_wav(missing, "FT8", "000000", FT8DECODE_BIN, FT4DECODE_BIN)
    assert decodes == []
