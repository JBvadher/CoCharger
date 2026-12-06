package com.evshare.connector;

/** {@code connector_types.current_type}: which current a connector carries. */
public enum ConnectorCurrent {
    AC,
    DC,
    AC_DC;

    public boolean supportsAc() {
        return this != DC;
    }

    public boolean supportsDc() {
        return this != AC;
    }
}
