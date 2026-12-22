package com.wsjtz.android;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Mirrors the shape of a real WSJT-X.ini, confirmed line-for-line against this machine's own live file. */
class WsjtxIniImporterTest {
    private static final String SAMPLE_INI = String.join("\n",
            "[Configuration]",
            "MyCall=AI5II",
            "MyGrid=EM71HF",
            "Rig=M0NKA mcHF QRP",
            "CATSerialRate=9600",
            "Macros=TNX 73 GL",
            "[Common]",
            "SWL=false",
            "darkMode=false",
            "[MultiSettings]",
            "%28tr%29usdx\\Configuration\\MyCall=AI5II",
            "%28tr%29usdx\\Configuration\\MyGrid=EM72II",
            "%28tr%29usdx\\Configuration\\Rig=DL2MAN (tr)uSDX",
            "%28tr%29usdx\\Configuration\\CATSerialRate=115200",
            "%28tr%29usdx\\Common\\SWL=false",
            "%28tr%29usdx\\Common\\darkMode=true",
            "QMX\\Configuration\\MyCall=AI5II",
            "QMX\\Configuration\\Rig=QRPLabs QMX",
            "Default\\Configuration\\Rig=\"FLRig \"",
            "CurrentName=RS-978");

    @Test
    void parsesTheCurrentlyActiveConfigurationUnderItsRealName() {
        List<WsjtxIniImporter.Profile> profiles = WsjtxIniImporter.parse(SAMPLE_INI);
        WsjtxIniImporter.Profile rs978 = findByName(profiles, "RS-978");
        assertEquals("AI5II", rs978.myCall);
        assertEquals("EM71HF", rs978.myGrid);
        assertEquals("M0NKA mcHF QRP", rs978.rawRigName);
        assertEquals(9600, rs978.baudRate);
        assertEquals("TNX 73 GL", rs978.macros);
        assertEquals(StationSettings.RIG_PROTOCOL_YAESU_FT817, rs978.rigProtocol);
        assertEquals(Boolean.FALSE, rs978.swlMode);
        assertEquals(Boolean.FALSE, rs978.darkMode);
    }

    @Test
    void decodesPercentEscapedProfileNames() {
        List<WsjtxIniImporter.Profile> profiles = WsjtxIniImporter.parse(SAMPLE_INI);
        WsjtxIniImporter.Profile trusdx = findByName(profiles, "(tr)usdx");
        assertEquals("EM72II", trusdx.myGrid);
        assertEquals(115200, trusdx.baudRate);
        assertEquals(StationSettings.RIG_PROTOCOL_KENWOOD, trusdx.rigProtocol);
        assertEquals(Boolean.TRUE, trusdx.darkMode);
    }

    @Test
    void qmxRigNameMapsToKenwoodFamily() {
        WsjtxIniImporter.Profile qmx = findByName(WsjtxIniImporter.parse(SAMPLE_INI), "QMX");
        assertEquals(StationSettings.RIG_PROTOCOL_KENWOOD, qmx.rigProtocol);
    }

    @Test
    void unrecognizedRigNameMapsToNoneRatherThanGuessing() {
        WsjtxIniImporter.Profile defaultProfile = findByName(WsjtxIniImporter.parse(SAMPLE_INI), "Default");
        assertEquals(StationSettings.RIG_PROTOCOL_NONE, defaultProfile.rigProtocol);
        assertNull(defaultProfile.myCall); // Default only has a Rig line in this sample
    }

    @Test
    void everyNamedProfileIsFound() {
        List<WsjtxIniImporter.Profile> profiles = WsjtxIniImporter.parse(SAMPLE_INI);
        assertEquals(4, profiles.size()); // RS-978 (current), (tr)usdx, QMX, Default
    }

    private static WsjtxIniImporter.Profile findByName(List<WsjtxIniImporter.Profile> profiles, String name) {
        for (WsjtxIniImporter.Profile profile : profiles) {
            if (profile.name.equals(name)) {
                return profile;
            }
        }
        throw new AssertionError("No profile named \"" + name + "\" in " + profiles.size() + " parsed profiles");
    }
}
