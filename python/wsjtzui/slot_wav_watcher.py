"""Python port of com.wsjtz.app.SlotWavWatcher.

Polls a directory for zbitxd's per-slot WAV dumps
(zbitxd_jt9_slot_<toggle>_<HHMMSS>_<FT4|FT8>.wav, confirmed directly from
`strings /usr/local/bin/zbitxd`: the format string is
/tmp/zbitxd_jt9_slot_%d_%02d%02d%02d_%s.wav) and decodes each one as it
appears.

Unlike the Java original, this does not call the decode engine
in-process -- there is no Python port of the FT8/FT4 DSP itself, and
reimplementing 16 phases of that would be its own project. Instead this
shells out to the already-built Java CLI tools (ft8decode/ft4decode
under build/install/ft8decode/bin/), the same "spawn a decoder
subprocess per slot" shape jt9_bridge.py already uses for the real
Fortran jt9 binary. Measured directly on this hardware, one full-band
FT8 decode takes ~25s real time, so new files are decoded on a small
bounded thread pool rather than serially -- a slow decode must not
stall discovery of later slots on a busy band.

Never deletes or renames the WAV itself: zbitxd's existing
jt9_bridge.py (or zbitxd itself) owns that file and is expected to
still be reading/deleting it independently -- this watcher is purely
an additional reader.
"""

import re
import threading
import time
from pathlib import Path
from typing import Callable, Optional

from . import decode_backend
from .slot_decode import SlotDecode

FILENAME_PATTERN = re.compile(
    r"zbitxd_jt9_slot_(\d+)_(\d{2})(\d{2})(\d{2})_(FT4|FT8)\.wav"
)

# Dedup memory bound, not a processing queue -- mirrors jt9_bridge.py's
# own MAX_PENDING_FILES backlog cap, just sized for "don't grow forever"
# rather than "don't fall behind".
MAX_SEEN = 2000

DecodeListener = Callable[[SlotDecode], None]


class SlotWavWatcher:
    def __init__(
        self,
        watch_dir: Path,
        listener: DecodeListener,
        ft8decode_bin: Path,
        ft4decode_bin: Path,
        max_concurrent_decodes: Optional[int] = None,
    ):
        self.watch_dir = Path(watch_dir)
        self.listener = listener
        self.ft8decode_bin = Path(ft8decode_bin)
        self.ft4decode_bin = Path(ft4decode_bin)

        import os
        from concurrent.futures import ThreadPoolExecutor

        if max_concurrent_decodes is None:
            max_concurrent_decodes = max(1, (os.cpu_count() or 2) - 1)
        self._pool = ThreadPoolExecutor(max_workers=max_concurrent_decodes)

        self._seen: "dict[str, None]" = {}  # insertion-ordered set (dict preserves order)
        self._seen_lock = threading.Lock()
        self._active = 0
        self._active_lock = threading.Lock()
        self._active_cv = threading.Condition(self._active_lock)

    def run(self, poll_seconds: float) -> None:
        """Polls forever, sleeping poll_seconds between passes."""
        while True:
            self.poll_once()
            time.sleep(poll_seconds)

    def poll_once(self) -> None:
        """One poll pass: finds new slot WAVs and submits them for decoding; does not block on decode completion."""
        try:
            candidates = list(self.watch_dir.glob("zbitxd_jt9_slot_*.wav"))
        except OSError:
            return  # directory missing/unreadable this tick -- try again next tick

        for path in candidates:
            name = path.name
            with self._seen_lock:
                if name in self._seen:
                    continue
                self._mark_seen(name)

            m = FILENAME_PATTERN.match(name)
            if not m:
                continue
            self._submit(path, m)

    def _mark_seen(self, name: str) -> None:
        # Caller holds self._seen_lock.
        self._seen[name] = None
        if len(self._seen) > MAX_SEEN:
            self._seen.pop(next(iter(self._seen)))

    def _submit(self, path: Path, m: "re.Match[str]") -> None:
        with self._active_cv:
            self._active += 1
        self._pool.submit(self._process_file_safely, path, m)

    def _process_file_safely(self, path: Path, m: "re.Match[str]") -> None:
        try:
            self._process_file(path, m)
        finally:
            with self._active_cv:
                self._active -= 1
                self._active_cv.notify_all()

    def await_quiescence(self, timeout_seconds: float) -> None:
        """Test-only: blocks until every decode submitted so far has completed, up to timeout_seconds."""
        deadline = time.monotonic() + timeout_seconds
        with self._active_cv:
            while self._active > 0:
                remaining = deadline - time.monotonic()
                if remaining <= 0:
                    return
                self._active_cv.wait(timeout=remaining)

    def shutdown(self) -> None:
        self._pool.shutdown(wait=False, cancel_futures=True)

    def _process_file(self, path: Path, m: "re.Match[str]") -> None:
        hhmmss = m.group(2) + m.group(3) + m.group(4)
        mode = m.group(5)

        # If the real consumer (jt9_bridge.py/zbitxd) already deleted the
        # file between the directory listing and now, decode_wav's own
        # subprocess call simply fails to run and returns no decodes --
        # not fatal, this slot is just skipped.
        for decode in decode_backend.decode_wav(
            path, mode, hhmmss, self.ft8decode_bin, self.ft4decode_bin
        ):
            self.listener(decode)
