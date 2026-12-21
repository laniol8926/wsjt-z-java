"""Standalone WSJT-Z-replacement app entry point.

Run with: python3 -m wsjtzui   (from the python/ directory)

Phase 18 scope: loads the real main window, captures live audio, and
decodes/displays FT8 and FT4 via the existing Java engine. Everything
else in the real window is present but inert -- see the Phase 18 plan
for what's deferred to later phases.
"""

import sys
from pathlib import Path

from PyQt5 import QtCore, QtWidgets

from .live_capture import LiveCaptureEngine
from .main_window import load_main_window

PACKAGE_DIR = Path(__file__).resolve().parent
RESOURCES_DIR = PACKAGE_DIR.parent / "resources"
UI_PATH = RESOURCES_DIR / "mainwindow.ui"

REPO_ROOT = PACKAGE_DIR.parent.parent
FT8DECODE_BIN = REPO_ROOT / "build" / "install" / "ft8decode" / "bin" / "ft8decode"
FT4DECODE_BIN = REPO_ROOT / "build" / "install" / "ft8decode" / "bin" / "ft4decode"


class _DecodeRelay(QtCore.QObject):
    """LiveCaptureEngine calls its listener from a background decode
    thread, but Qt widgets may only be touched from the GUI thread.
    Emitting a signal from another thread and connecting it with a
    (default, auto-becomes-queued) connection marshals the call onto
    the receiver's thread -- here, the main/GUI thread this object is
    created in -- without any manual invokeMethod plumbing."""

    decode_ready = QtCore.pyqtSignal(object)


def main() -> int:
    app = QtWidgets.QApplication(sys.argv)

    main_window = load_main_window(UI_PATH)
    relay = _DecodeRelay()
    relay.decode_ready.connect(main_window.append_decode)

    engine = LiveCaptureEngine(
        listener=lambda decode: relay.decode_ready.emit(decode),
        ft8decode_bin=FT8DECODE_BIN,
        ft4decode_bin=FT4DECODE_BIN,
        mode="FT8",
    )
    main_window.on_mode_change(engine.set_mode)

    main_window.show()
    engine.start()
    try:
        return app.exec_()
    finally:
        engine.stop()


if __name__ == "__main__":
    sys.exit(main())
