package com.evshare.charger;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public reference list of amenities for listing forms and search filters. */
@RestController
@RequestMapping("/api/v1/public/amenities")
@Tag(name = "Reference data")
class AmenityController {

    private final AmenityRepository amenities;

    AmenityController(AmenityRepository amenities) {
        this.amenities = amenities;
    }

    @Operation(summary = "Active amenities in display order")
    @GetMapping
    @Transactional(readOnly = true)
    List<AmenityResponse> list() {
        return amenities.findByActiveTrueOrderBySortOrderAscCodeAsc().stream().map(AmenityResponse::of).toList();
    }
}
