package com.wsjtz.android;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** {@link MultiSettings#uniqueCloneName} is pure logic (no Android/SharedPreferences dependency), so it's covered directly here, mirroring the real app's clone_configuration naming. */
class MultiSettingsNamingTest {

    @Test
    void firstCloneHasNoNumberSuffix() {
        assertEquals("QMX - Copy", MultiSettings.uniqueCloneName("QMX", Collections.emptyList()));
    }

    @Test
    void secondCloneIsNumberedOne() {
        List<String> existing = Collections.singletonList("QMX - Copy");
        assertEquals("QMX - Copy(1)", MultiSettings.uniqueCloneName("QMX", existing));
    }

    @Test
    void skipsOverEveryTakenNumber() {
        List<String> existing = Arrays.asList("QMX - Copy", "QMX - Copy(1)", "QMX - Copy(2)");
        assertEquals("QMX - Copy(3)", MultiSettings.uniqueCloneName("QMX", existing));
    }

    @Test
    void aGapInTheNumberingIsStillSkippedUpTo() {
        // Matches the real app's own WSJT-X.ini having "RS-978 - Copy" and "RS-978 - Copy(2)"
        // with no "(1)" (e.g. after a rename/delete) -- the search must still walk past (1).
        List<String> existing = Arrays.asList("RS-978 - Copy", "RS-978 - Copy(2)");
        assertEquals("RS-978 - Copy(1)", MultiSettings.uniqueCloneName("RS-978", existing));
    }
}
