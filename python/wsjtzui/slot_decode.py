"""Plain value type for one decoded message from a zbitxd slot WAV.

Python port of com.wsjtz.app.SlotDecode -- same fields, same meaning.
dt_seconds is None for FT4 (ft4decode's output doesn't carry a DT column,
same gap noted in the Java original).
"""

from dataclasses import dataclass
from typing import Optional


@dataclass(frozen=True)
class SlotDecode:
    hhmmss: str
    mode: str
    snr_db: float
    dt_seconds: Optional[float]
    freq_hz: float
    message: str
