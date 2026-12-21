"""Loads the real WSJT-Z widgets/mainwindow.ui via PyQt5 and wires up
the live decode display.

Everything in the real window other than the Band Activity pane and
the FT8/FT4 mode actions is loaded as-is but left inert for this
phase -- see the Phase 18 plan for what's explicitly deferred.
"""

from pathlib import Path
from typing import Callable, Optional

from PyQt5 import QtWidgets, uic

from . import custom_widgets  # noqa: F401 -- import alone registers the fake modules uic needs
from .slot_decode import SlotDecode

# Column layout proven in Phase 17's BandActivityPanel.java -- ported
# verbatim rather than re-derived.
BAND_ACTIVITY_HEADINGS = "UTC           dB            DT           Freq          Dr "


def format_decode_line(decode: SlotDecode) -> str:
    dt = "    " if decode.dt_seconds is None else f"{decode.dt_seconds:4.1f}"
    return f"{decode.hhmmss:>6s} {decode.snr_db:4.0f} {dt:>5s} {decode.freq_hz:5.0f} ~  {decode.message}"


class MainWindow:
    """Thin wrapper around the loaded QMainWindow plus the widgets we
    actively drive this phase. Not a QMainWindow subclass itself --
    the real window comes entirely from the .ui file; we just hold
    references into it."""

    def __init__(self, ui_path: Path):
        self.window: QtWidgets.QMainWindow = uic.loadUi(str(ui_path))
        self.band_activity = self.window.findChild(QtWidgets.QTextEdit, "decodedTextBrowser")

        self._mode_change_listener: Optional[Callable[[str], None]] = None
        action_ft8 = self.window.findChild(QtWidgets.QAction, "actionFT8")
        action_ft4 = self.window.findChild(QtWidgets.QAction, "actionFT4")
        if action_ft8 is not None:
            action_ft8.triggered.connect(lambda checked: self._on_mode_action("FT8"))
        if action_ft4 is not None:
            action_ft4.triggered.connect(lambda checked: self._on_mode_action("FT4"))

    def on_mode_change(self, listener: Callable[[str], None]) -> None:
        self._mode_change_listener = listener

    def _on_mode_action(self, mode: str) -> None:
        if self._mode_change_listener is not None:
            self._mode_change_listener(mode)

    def append_decode(self, decode: SlotDecode) -> None:
        if self.band_activity is None:
            return
        line = format_decode_line(decode)
        if hasattr(self.band_activity, "append_line"):
            self.band_activity.append_line(line)
        else:
            self.band_activity.append(line)

    def show(self) -> None:
        self.window.show()


def load_main_window(ui_path: Path) -> MainWindow:
    return MainWindow(Path(ui_path))
