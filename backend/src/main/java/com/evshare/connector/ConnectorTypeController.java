package com.evshare.connector;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public reference list of connector types (vehicle forms, charger listings, search filters). */
@RestController
@Tag(name = "Reference data")
class ConnectorTypeController {

    private final ConnectorTypeService connectorTypes;

    ConnectorTypeController(ConnectorTypeService connectorTypes) {
        this.connectorTypes = connectorTypes;
    }

    @Operation(summary = "Active connector types, in display order")
    @GetMapping("/api/v1/public/connector-types")
    List<ConnectorTypeResponse> list() {
        return connectorTypes.listActive();
    }
}
