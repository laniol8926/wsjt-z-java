"""Live audio capture + UTC-aligned slot scheduler for the standalone app.

WSJT-Z's real capture/timing (Audio/soundin.cpp, Detector.cpp,
mainwindow.cpp) is sample-count-driven: it captures at 48kHz, decimates
4:1 to 12kHz with a Fortran FIR, and triggers the final decode on a
half-symbol counter that fires slightly before the nominal slot
boundary. Replicating that exactly is unnecessary complexity for this
phase: this module captures directly at 12kHz mono 16-bit (PyAudio/
PortAudio handles the device-side rate conversion) and uses a simple
UTC-wall-clock-aligned scheduler -- compute the next multiple of the
mode's period (15s FT8, 7.5s FT4), snapshot that period's samples,
decode. A deliberate, acceptable simplification for this phase.
"""

import math
import tempfile
import threading
import time
import wave
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from typing import Callable, Optional

from . import decode_backend
from .slot_decode import SlotDecode

SAMPLE_RATE_HZ = 12000
SAMPLE_WIDTH_BYTES = 2  # 16-bit PCM

MODE_PERIODS_SECONDS = {"FT8": 15.0, "FT4": 7.5}


def period_seconds_for_mode(mode: str) -> float:
    try:
        return MODE_PERIODS_SECONDS[mode]
    except KeyError:
        raise ValueError(f"unknown mode: {mode!r}")


def next_slot_boundary(now: float, period: float) -> float:
    """The smallest multiple of period that is >= now."""
    return math.ceil(now / period) * period


def samples_for_period(period: float, sample_rate: int = SAMPLE_RATE_HZ) -> int:
    return round(period * sample_rate)


class _RingBuffer:
    """Thread-safe byte buffer bounded to max_bytes, newest data at the end."""

    def __init__(self, max_bytes: int):
        self._buf = bytearray()
        self._lock = threading.Lock()
        self._max_bytes = max_bytes

    def append(self, data: bytes) -> None:
        with self._lock:
            self._buf.extend(data)
            overflow = len(self._buf) - self._max_bytes
            if overflow > 0:
                del self._buf[:overflow]

    def snapshot_last(self, n_bytes: int) -> bytes:
        """The most recent n_bytes, silence-padded at the front if not enough data yet."""
        with self._lock:
            have = len(self._buf)
            if have >= n_bytes:
                return bytes(self._buf[have - n_bytes :])
            return bytes(n_bytes - have) + bytes(self._buf)


DecodeListener = Callable[[SlotDecode], None]


class LiveCaptureEngine:
    def __init__(
        self,
        listener: DecodeListener,
        ft8decode_bin: Path,
        ft4decode_bin: Path,
        mode: str = "FT8",
        max_concurrent_decodes: Optional[int] = None,
        input_device_index: Optional[int] = None,
    ):
        self.listener = listener
        self.ft8decode_bin = Path(ft8decode_bin)
        self.ft4decode_bin = Path(ft4decode_bin)
        self._input_device_index = input_device_index

        period_seconds_for_mode(mode)  # validates
        self._mode_lock = threading.Lock()
        self._mode = mode

        max_period = max(MODE_PERIODS_SECONDS.values())
        # Headroom beyond one full period so a slightly-late snapshot
        # still finds everything it needs.
        max_bytes = samples_for_period(max_period) * SAMPLE_WIDTH_BYTES * 2
        self._ring = _RingBuffer(max_bytes)

        import os

        if max_concurrent_decodes is None:
            max_concurrent_decodes = max(1, (os.cpu_count() or 2) - 1)
        self._pool = ThreadPoolExecutor(max_workers=max_concurrent_decodes)

        self._pyaudio = None
        self._stream = None
        self._scheduler_thread: Optional[threading.Thread] = None
        self._stop_event = threading.Event()

    def set_mode(self, mode: str) -> None:
        period_seconds_for_mode(mode)  # validates before switching
        with self._mode_lock:
            self._mode = mode

    def _current_mode(self) -> str:
        with self._mode_lock:
            return self._mode

    def inject_audio(self, pcm: bytes) -> None:
        """Test/manual-smoke-test seam: feeds raw 12kHz mono 16-bit PCM
        into the ring buffer as if it had just come from the mic."""
        self._ring.append(pcm)

    def start(self) -> None:
        import pyaudio

        self._pyaudio = pyaudio.PyAudio()

        def _callback(in_data, frame_count, time_info, status):
            self._ring.append(in_data)
            return (None, pyaudio.paContinue)

        self._stream = self._pyaudio.open(
            format=pyaudio.paInt16,
            channels=1,
            rate=SAMPLE_RATE_HZ,
            input=True,
            input_device_index=self._input_device_index,
            frames_per_buffer=1024,
            stream_callback=_callback,
        )
        self._stream.start_stream()

        self._stop_event.clear()
        self._scheduler_thread = threading.Thread(target=self._run_scheduler, daemon=True)
        self._scheduler_thread.start()

    def stop(self) -> None:
        self._stop_event.set()
        if self._scheduler_thread is not None:
            self._scheduler_thread.join(timeout=5)
        if self._stream is not None:
            self._stream.stop_stream()
            self._stream.close()
        if self._pyaudio is not None:
            self._pyaudio.terminate()
        self._pool.shutdown(wait=False, cancel_futures=True)

    def _run_scheduler(self) -> None:
        while not self._stop_event.is_set():
            period = period_seconds_for_mode(self._current_mode())
            boundary = next_slot_boundary(time.time(), period)
            self._sleep_until(boundary)
            if self._stop_event.is_set():
                return

            mode = self._current_mode()
            period = period_seconds_for_mode(mode)
            n_bytes = samples_for_period(period) * SAMPLE_WIDTH_BYTES
            pcm = self._ring.snapshot_last(n_bytes)
            hhmmss = time.strftime("%H%M%S", time.gmtime(boundary))
            self._pool.submit(self._decode_and_dispatch, pcm, mode, hhmmss)

    def _sleep_until(self, target_time: float) -> None:
        while not self._stop_event.is_set():
            remaining = target_time - time.time()
            if remaining <= 0:
                return
            self._stop_event.wait(timeout=min(remaining, 0.5))

    def _decode_and_dispatch(self, pcm: bytes, mode: str, hhmmss: str) -> None:
        tmp_path = self._write_temp_wav(pcm)
        try:
            for decode in decode_backend.decode_wav(
                tmp_path, mode, hhmmss, self.ft8decode_bin, self.ft4decode_bin
            ):
                self.listener(decode)
        finally:
            try:
                tmp_path.unlink()
            except OSError:
                pass

    @staticmethod
    def _write_temp_wav(pcm: bytes) -> Path:
        import os

        fd, path_str = tempfile.mkstemp(prefix="wsjtzui_slot_", suffix=".wav")
        os.close(fd)
        path = Path(path_str)
        with wave.open(str(path), "wb") as wav_file:
            wav_file.setnchannels(1)
            wav_file.setsampwidth(SAMPLE_WIDTH_BYTES)
            wav_file.setframerate(SAMPLE_RATE_HZ)
            wav_file.writeframes(pcm)
        return path
