"""Headless smoke test: proves the real mainwindow.ui loads end-to-end
once every custom widget class has a registered Python stand-in.

Run with QT_QPA_PLATFORM=offscreen (set in this file) so it works
without a real display.
"""

import os

os.environ.setdefault("QT_QPA_PLATFORM", "offscreen")

import pytest

from helpers import MAINWINDOW_UI

pytestmark = pytest.mark.skipif(
    not MAINWINDOW_UI.exists(), reason="mainwindow.ui resource not present"
)


def test_real_main_window_loads_without_exception():
    from PyQt5 import QtWidgets

    from wsjtzui.main_window import load_main_window
    from wsjtzui.slot_decode import SlotDecode

    app = QtWidgets.QApplication.instance() or QtWidgets.QApplication([])

    main_window = load_main_window(MAINWINDOW_UI)

    assert main_window.band_activity is not None
    assert main_window.band_activity.objectName() == "decodedTextBrowser"

    # And the live-decode display path actually works end to end.
    main_window.append_decode(SlotDecode("123456", "FT8", 5.0, 0.2, 1500.0, "CQ K1ABC EN37"))
    assert "K1ABC" in main_window.band_activity.toPlainText()


def test_mode_actions_notify_the_registered_listener():
    from PyQt5 import QtWidgets

    from wsjtzui.main_window import load_main_window

    app = QtWidgets.QApplication.instance() or QtWidgets.QApplication([])

    main_window = load_main_window(MAINWINDOW_UI)
    seen = []
    main_window.on_mode_change(seen.append)

    action_ft4 = main_window.window.findChild(QtWidgets.QAction, "actionFT4")
    assert action_ft4 is not None
    action_ft4.trigger()

    assert seen == ["FT4"]
