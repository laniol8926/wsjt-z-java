"""Shared "decode one WAV via the Java CLI engine" logic.

Shells out to the already-built ft8decode/ft4decode CLI tools
(build/install/ft8decode/bin/) rather than reimplementing the FT8/FT4
DSP in Python, and parses their stdout (format established by
com.wsjtz.cli.Ft8Decode/Ft4Decode):

    FT8: "%4.0f %4.1f %4.0f ~  %s"  -> snr, dt, freq ~ message
    FT4: "%4d %4.0f ~  %s"          -> nsnr, freq ~ message

Used by both slot_wav_watcher.py (the zbitxd bridge, reading
externally-produced WAV files) and live_capture.py (the standalone
app's own live-audio slot recorder) -- kept in one place so both stay
in sync with the CLI tools' output format.
"""

import re
import subprocess
from pathlib import Path
from typing import List, Optional

from .slot_decode import SlotDecode

_FT8_LINE = re.compile(r"^\s*(-?\d+)\s+(-?\d+\.\d)\s+(-?\d+)\s*~\s*(.*)$")
_FT4_LINE = re.compile(r"^\s*(-?\d+)\s+(-?\d+)\s*~\s*(.*)$")

DECODE_SUBPROCESS_TIMEOUT_SECONDS = 120


def decode_wav(
    path: Path,
    mode: str,
    hhmmss: str,
    ft8decode_bin: Path,
    ft4decode_bin: Path,
) -> List[SlotDecode]:
    """Runs the appropriate CLI decoder on path and parses its decodes.

    Returns an empty list (never raises) if the subprocess can't be
    run, times out, or produces no parseable decode lines -- the
    caller's slot/file is simply treated as "no decodes this period".
    """
    decoder_bin = ft8decode_bin if mode == "FT8" else ft4decode_bin
    try:
        result = subprocess.run(
            [str(decoder_bin), str(path)],
            capture_output=True,
            text=True,
            timeout=DECODE_SUBPROCESS_TIMEOUT_SECONDS,
        )
    except (OSError, subprocess.TimeoutExpired):
        return []

    decodes = []
    for line in result.stdout.splitlines():
        if line.startswith("#") or line.startswith("<DecodeFinished>"):
            continue
        decode = _parse_line(mode, hhmmss, line)
        if decode is not None:
            decodes.append(decode)
    return decodes


def _parse_line(mode: str, hhmmss: str, line: str) -> Optional[SlotDecode]:
    if mode == "FT8":
        m = _FT8_LINE.match(line)
        if not m:
            return None
        snr, dt, freq, message = m.groups()
        return SlotDecode(hhmmss, mode, float(snr), float(dt), float(freq), message)
    else:
        m = _FT4_LINE.match(line)
        if not m:
            return None
        snr, freq, message = m.groups()
        return SlotDecode(hhmmss, mode, float(snr), None, float(freq), message)
