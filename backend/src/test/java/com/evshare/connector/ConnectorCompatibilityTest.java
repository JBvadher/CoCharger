package com.evshare.connector;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class ConnectorCompatibilityTest {

    @Test
    void everyConnectorIsCompatibleWithItself() {
        assertThat(ConnectorCompatibility.chargerConnectorsFor(List.of("CHADEMO", "TYPE_1")))
                .containsExactly("CHADEMO", "TYPE_1");
    }

    @Test
    void ccsInletsAlsoAcceptTheirAcPlug() {
        assertThat(ConnectorCompatibility.chargerConnectorsFor(List.of("CCS2"))).containsExactly("CCS2", "TYPE_2");
        assertThat(ConnectorCompatibility.chargerConnectorsFor(List.of("CCS1"))).containsExactly("CCS1", "TYPE_1");
        assertThat(ConnectorCompatibility.isCompatible(List.of("CCS2"), "TYPE_2")).isTrue();
        assertThat(ConnectorCompatibility.isCompatible(List.of("TYPE_2"), "CCS2")).as("AC inlet cannot take DC")
                .isFalse();
    }

    @Test
    void domesticSocketIsNeverImplied() {
        assertThat(ConnectorCompatibility.isCompatible(List.of("CCS2", "TYPE_2"), "DOMESTIC_SOCKET")).isFalse();
        assertThat(ConnectorCompatibility.isCompatible(List.of("DOMESTIC_SOCKET"), "DOMESTIC_SOCKET")).isTrue();
    }

    @Test
    void currentHelpers() {
        assertThat(ConnectorCurrent.AC.supportsDc()).isFalse();
        assertThat(ConnectorCurrent.DC.supportsAc()).isFalse();
        assertThat(ConnectorCurrent.AC_DC.supportsAc() && ConnectorCurrent.AC_DC.supportsDc()).isTrue();
    }
}
