package com.evshare.connector;

/** One connector type of the reference list, e.g. {@code CCS2 / "CCS Combo 2" / DC}. */
public record ConnectorTypeResponse(String code, String name, ConnectorCurrent currentType) {

    static ConnectorTypeResponse of(ConnectorType type) {
        return new ConnectorTypeResponse(type.getCode(), type.getName(), type.getCurrentType());
    }
}
