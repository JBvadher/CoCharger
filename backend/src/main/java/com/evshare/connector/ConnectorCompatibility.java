package com.evshare.connector;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Which charger connectors a vehicle can use, given the connector types (inlets) the vehicle
 * lists. Used by vehicle responses now and by charger search ("compatible with my vehicle",
 * FR-SRCH-08) and booking validation (BR-BOOK-04) later.
 *
 * <p>Every listed type is compatible with itself. A combined charging system inlet also accepts
 * the AC plug it is built on: a CCS2 inlet takes a Type 2 plug and a CCS1 inlet a Type 1 plug, so
 * such a vehicle can use those AC chargers even if the driver listed only the CCS inlet.
 * {@code DOMESTIC_SOCKET} is never implied: the driver must list it (portable cable, BR-BOOK-04).
 */
public final class ConnectorCompatibility {

    private static final Map<String, Set<String>> ALSO_ACCEPTS = Map.of(
            "CCS2", Set.of("TYPE_2"),
            "CCS1", Set.of("TYPE_1"));

    private ConnectorCompatibility() {
    }

    /** Charger connector types usable by a vehicle with these connector types, sorted by code. */
    public static Set<String> chargerConnectorsFor(Collection<String> vehicleConnectorTypes) {
        Set<String> result = new TreeSet<>();
        for (String type : vehicleConnectorTypes) {
            result.add(type);
            result.addAll(ALSO_ACCEPTS.getOrDefault(type, Set.of()));
        }
        return result;
    }

    /** Whether a vehicle with these connector types can charge at a charger connector of this type. */
    public static boolean isCompatible(Collection<String> vehicleConnectorTypes, String chargerConnectorType) {
        return chargerConnectorsFor(vehicleConnectorTypes).contains(chargerConnectorType);
    }
}
