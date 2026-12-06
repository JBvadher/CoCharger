package com.evshare.vehicle;

import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The caller's own vehicles. Another user's vehicle is always {@code 404 NOT_FOUND}. */
@RestController
@RequestMapping("/api/v1/vehicles")
@Tag(name = "Vehicles")
@SecurityRequirement(name = "bearer")
class VehicleController {

    private final VehicleService vehicles;

    VehicleController(VehicleService vehicles) {
        this.vehicles = vehicles;
    }

    @Operation(summary = "My vehicles (default first)")
    @GetMapping
    List<VehicleResponse> list(@AuthenticationPrincipal CurrentUser caller) {
        return vehicles.list(caller.id());
    }

    @Operation(summary = "Add a vehicle (max 10); the first one becomes the default")
    @PostMapping
    ResponseEntity<VehicleResponse> create(@AuthenticationPrincipal CurrentUser caller,
                                           @Valid @RequestBody VehicleRequest request) {
        VehicleResponse created = vehicles.create(caller.id(), request);
        return ResponseEntity.created(URI.create("/api/v1/vehicles/" + created.id())).body(created);
    }

    @Operation(summary = "One of my vehicles")
    @GetMapping("/{vehicleId}")
    VehicleResponse get(@AuthenticationPrincipal CurrentUser caller, @PathVariable long vehicleId) {
        return vehicles.get(caller.id(), vehicleId);
    }

    @Operation(summary = "Replace one of my vehicles (omitted optional fields are cleared)")
    @PutMapping("/{vehicleId}")
    VehicleResponse update(@AuthenticationPrincipal CurrentUser caller, @PathVariable long vehicleId,
                           @Valid @RequestBody VehicleRequest request) {
        return vehicles.update(caller.id(), vehicleId, request);
    }

    @Operation(summary = "Make one of my vehicles the default")
    @PostMapping("/{vehicleId}/set-default")
    VehicleResponse setDefault(@AuthenticationPrincipal CurrentUser caller, @PathVariable long vehicleId) {
        return vehicles.setDefault(caller.id(), vehicleId);
    }

    @Operation(summary = "Delete one of my vehicles (409 VEHICLE_IN_USE while an active booking uses it)")
    @DeleteMapping("/{vehicleId}")
    ResponseEntity<Void> delete(@AuthenticationPrincipal CurrentUser caller, @PathVariable long vehicleId) {
        vehicles.delete(caller.id(), vehicleId);
        return ResponseEntity.noContent().build();
    }
}
