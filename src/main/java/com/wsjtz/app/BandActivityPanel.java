package com.wsjtz.app;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

/**
 * A Swing recreation of the real WSJT-Z main window's "Band Activity"
 * pane (`widgets/mainwindow.ui`'s {@code decodes_splitter}/{@code frame}
 * -> {@code lh_decodes_title_label} + {@code lh_decodes_headings_label}
 * + {@code decodedTextBrowser}, a read-only {@code DisplayText}
 * (QTextEdit subclass)) -- same title text, same fixed-width column
 * heading string, same default monospace "Courier, 10" content font
 * (confirmed from {@code Configuration.cpp}:
 * {@code settings_->value("DecodedTextFont", "Courier, 10")}), same
 * gray heading-row background (RGB 170,170,170, from the .ui file's
 * palette for {@code lh_decodes_headings_label}).
 *
 * <p>Deliberately scoped to just this one pane, not the rest of the real
 * window (QSO controls, logging, frequency dial, menus, the "Rx
 * Frequency" twin pane tied to an active QSO) -- none of that exists in
 * this port yet. This is a live decode feed, not a QSO client.
 */
public final class BandActivityPanel extends JPanel {
    private static final String HEADINGS = "UTC           dB            DT           Freq          Dr ";

    private final JTextArea textArea;

    public BandActivityPanel() {
        super(new BorderLayout());

        JLabel title = new JLabel("Band Activity", SwingConstants.CENTER);
        title.setFont(title.getFont().deriveFont(Font.PLAIN, 10f));

        JLabel headings = new JLabel(HEADINGS);
        headings.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 10));
        headings.setOpaque(true);
        headings.setBackground(new Color(170, 170, 170));
        headings.setBorder(BorderFactory.createEmptyBorder(0, 5, 0, 0));

        JPanel top = new JPanel(new BorderLayout());
        top.add(title, BorderLayout.NORTH);
        top.add(headings, BorderLayout.SOUTH);

        textArea = new JTextArea();
        textArea.setEditable(false);
        textArea.setLineWrap(false);
        textArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 10));

        add(top, BorderLayout.NORTH);
        add(new JScrollPane(textArea), BorderLayout.CENTER);
    }

    /** Appends one formatted decode line, matching jt9/the real decoder's own column order (time, SNR, DT, freq, message). */
    public void append(SlotDecode d) {
        String dt = Double.isNaN(d.dtSeconds) ? "    " : String.format("%4.1f", d.dtSeconds);
        String line = String.format(
                "%6s %4.0f %5s %5.0f ~  %s", d.hhmmss, d.snrDb, dt, d.freqHz, d.message);
        SwingUtilities.invokeLater(() -> {
            textArea.append(line + "\n");
            textArea.setCaretPosition(textArea.getDocument().getLength());
        });
    }
}
