package com.evshare.connector;

import com.evshare.common.error.ApiException;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read access to the connector type reference list for other modules (vehicles, chargers, search). */
@Service
public class ConnectorTypeService {

    private final ConnectorTypeRepository types;

    ConnectorTypeService(ConnectorTypeRepository types) {
        this.types = types;
    }

    @Transactional(readOnly = true)
    public List<ConnectorTypeResponse> listActive() {
        return types.findByActiveTrueOrderBySortOrderAscCodeAsc().stream().map(ConnectorTypeResponse::of).toList();
    }

    /**
     * Upper-cases and de-duplicates the codes and checks that each is an active connector type;
     * otherwise {@code 400 VALIDATION_FAILED} on {@code field} with code {@code INVALID_CONNECTOR_TYPE}.
     *
     * @return the normalised codes, sorted
     */
    @Transactional(readOnly = true)
    public Set<String> requireActive(Collection<String> codes, String field) {
        Set<String> normalized = new TreeSet<>();
        for (String code : codes) {
            if (code == null || code.isBlank()) {
                throw invalid(field, "blank");
            }
            normalized.add(code.trim().toUpperCase(Locale.ROOT));
        }
        Map<String, ConnectorType> found = byCode(normalized);
        for (String code : normalized) {
            ConnectorType type = found.get(code);
            if (type == null || !type.isActive()) {
                throw invalid(field, code);
            }
        }
        return normalized;
    }

    /** Current type of each known code (unknown codes are left out). */
    @Transactional(readOnly = true)
    public Map<String, ConnectorCurrent> currents(Collection<String> codes) {
        return byCode(codes).values().stream()
                .collect(Collectors.toMap(ConnectorType::getCode, ConnectorType::getCurrentType));
    }

    private Map<String, ConnectorType> byCode(Collection<String> codes) {
        return types.findAllById(codes).stream().collect(Collectors.toMap(ConnectorType::getCode, Function.identity()));
    }

    private static ApiException invalid(String field, String code) {
        return ApiException.invalidField(field, "INVALID_CONNECTOR_TYPE",
                "Unknown or unavailable connector type: " + code + ". See GET /api/v1/public/connector-types.");
    }
}
