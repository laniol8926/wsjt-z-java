"""Python stand-ins for the custom C++ widget classes the real
widgets/mainwindow.ui references.

PyQt5's uic.loadUi() can only construct a <widget class="X" .../> if X
is a standard Qt class or a Python class it's told about via the
customWidgets= argument -- it cannot see the real app's C++ headers.
CUSTOM_WIDGETS below is meant to be passed straight through:

    from .custom_widgets import CUSTOM_WIDGETS
    uic.loadUi(ui_path, customWidgets=CUSTOM_WIDGETS)

Each class here is a deliberately minimal but real (non-silent-no-op)
port of the corresponding real widget's core behavior, inventoried
against ~/Downloads/wsjt-z-ai5ii/widgets/*.{h,cpp}. Cosmetic-only
behavior (per-callsign highlighting, exact hint-stepping, base-26
letter display) is intentionally left for a later phase -- noted
inline on each class -- since this phase's bar is "the real window
loads and the decode panes work," not full behavioral parity.
"""

import sys
import types

from PyQt5 import QtCore, QtGui, QtWidgets

MAX_DISPLAYTEXT_BLOCKS = 5000


class DisplayText(QtWidgets.QTextEdit):
    """Stand-in for widgets/displaytext.h's DisplayText (QTextEdit subclass).

    Real widget adds: read-only no-wrap monospace rendering, a capped/
    scrolling document, a custom right-click menu, and per-line
    highlighting by category (CQ/worked-before/DXCC/etc). This port
    keeps the read-only/no-wrap/monospace/document-cap behavior (what
    Phase 18's live decode display actually needs) and leaves the
    highlighting/custom-menu polish for later.
    """

    def __init__(self, parent=None):
        super().__init__(parent)
        self.setReadOnly(True)
        self.setLineWrapMode(QtWidgets.QTextEdit.NoWrap)
        self.setFont(QtGui.QFont("Courier", 10))

    def append_line(self, text: str) -> None:
        self.append(text)
        doc = self.document()
        if doc.blockCount() > MAX_DISPLAYTEXT_BLOCKS:
            cursor = QtGui.QTextCursor(doc.findBlockByNumber(0))
            cursor.select(QtGui.QTextCursor.BlockUnderCursor)
            cursor.removeSelectedText()
            cursor.deleteChar()  # drop the now-empty leading newline


class DoubleClickablePushButton(QtWidgets.QPushButton):
    """Stand-in for widgets/DoubleClickablePushButton.hpp: adds doubleClicked()."""

    doubleClicked = QtCore.pyqtSignal()

    def mouseDoubleClickEvent(self, event):
        super().mouseDoubleClickEvent(event)
        self.doubleClicked.emit()


class DoubleClickableRadioButton(QtWidgets.QRadioButton):
    """Stand-in for widgets/DoubleClickableRadioButton.hpp: adds doubleClicked()."""

    doubleClicked = QtCore.pyqtSignal()

    def mouseDoubleClickEvent(self, event):
        super().mouseDoubleClickEvent(event)
        self.doubleClicked.emit()


class HintedSpinBox(QtWidgets.QSpinBox):
    """Stand-in for widgets/HintedSpinBox.hpp.

    Real widget steps through an arbitrary sorted sequence of "hint"
    values instead of a fixed step. This port behaves as a plain
    QSpinBox (default single-step behavior) -- exact hint-list stepping
    is cosmetic polish deferred to a later phase; it doesn't block the
    main window from loading or the decode panes from working.
    """

    pass


class RestrictedSpinBox(HintedSpinBox):
    """Stand-in for widgets/RestrictedSpinBox.hpp (snap-to-hint validation).

    Same deferral as HintedSpinBox: behaves as a plain spinbox for now.
    """

    pass


class LettersSpinBox(QtWidgets.QSpinBox):
    """Stand-in for widgets/LettersSpinBox.hpp (base-26 letter display).

    Real widget shows A/B/C/... instead of numbers. Deferred for now --
    behaves as a plain QSpinBox so the widget exists and the window
    loads; display text will show numbers until this is revisited.
    """

    pass


class SignalMeter(QtWidgets.QFrame):
    """Stand-in for widgets/signalmeter.h (dB bargraph + scale + labels).

    Real widget composes a MeterWidget bargraph, a tick-mark Scale, and
    numeric labels. This port draws a single simple progress-bar-style
    meter -- enough to occupy the real layout slot and respond to
    setValue(); the fancier composed-widget rendering is deferred until
    there's a live audio level source to actually drive it.
    """

    def __init__(self, parent=None):
        super().__init__(parent)
        self._value = 0.0
        self._max = 1.0
        self.setMinimumWidth(20)

    def setValue(self, value: float, value_max: float = 1.0) -> None:
        self._value = value
        self._max = value_max if value_max > 0 else 1.0
        self.update()

    def paintEvent(self, event):
        painter = QtGui.QPainter(self)
        rect = self.rect()
        painter.fillRect(rect, self.palette().window())
        frac = max(0.0, min(1.0, self._value / self._max))
        filled_height = int(rect.height() * frac)
        filled_rect = QtCore.QRect(
            rect.x(), rect.y() + rect.height() - filled_height, rect.width(), filled_height
        )
        painter.fillRect(filled_rect, QtGui.QColor("green"))


# PyQt5's uic has no "pass me your Python classes" API. Instead it
# resolves each <customwidget> by taking its <header> (e.g.
# "widgets/displaytext.h"), converting slashes to dots and (only if the
# path ends in exactly ".h") stripping that extension -- see
# PyQt5/uic/uiparser.py's header2module -- then doing the equivalent of
# `from <that dotted module> import <ClassName>`. Note ".hpp" headers
# do NOT get their extension stripped by that function, so e.g.
# "widgets/HintedSpinBox.hpp" becomes the module
# "widgets.HintedSpinBox.hpp", not "widgets.HintedSpinBox" -- these
# dotted names below are copied exactly as that logic would produce
# them from the real mainwindow.ui's <customwidgets> section, not
# guessed.
_FAKE_MODULES_BY_CLASS = {
    "DisplayText": ("widgets.displaytext", DisplayText),
    "LettersSpinBox": ("widgets.LettersSpinBox.hpp", LettersSpinBox),
    "SignalMeter": ("widgets.signalmeter", SignalMeter),
    "HintedSpinBox": ("widgets.HintedSpinBox.hpp", HintedSpinBox),
    "RestrictedSpinBox": ("widgets.RestrictedSpinBox.hpp", RestrictedSpinBox),
    "DoubleClickableRadioButton": (
        "widgets.DoubleClickableRadioButton.hpp",
        DoubleClickableRadioButton,
    ),
    "DoubleClickablePushButton": (
        "widgets.DoubleClickablePushButton.hpp",
        DoubleClickablePushButton,
    ),
}


def register_with_uic() -> None:
    """Makes every custom widget class above resolvable by
    uic.loadUi() against the real mainwindow.ui, by pre-seeding
    sys.modules with fake modules at the exact dotted names uic's own
    header-to-module conversion will look up. Python's import system
    checks sys.modules for the full dotted name before doing any real
    file-system/package resolution, so no actual `widgets` package
    needs to exist on disk. Idempotent -- safe to call more than once
    (e.g. once per test)."""
    for classname, (module_name, cls) in _FAKE_MODULES_BY_CLASS.items():
        module = sys.modules.get(module_name)
        if module is None:
            module = types.ModuleType(module_name)
            sys.modules[module_name] = module
        setattr(module, classname, cls)


register_with_uic()
