package com.evshare.address;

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
import org.springframework.web.bind.annotation.RestController;

/** The caller's addresses ({@code /addresses}) and the owner-or-admin read view of a user's addresses. */
@RestController
@Tag(name = "Addresses")
@SecurityRequirement(name = "bearer")
class AddressController {

    private final AddressService addresses;

    AddressController(AddressService addresses) {
        this.addresses = addresses;
    }

    @Operation(summary = "My addresses")
    @GetMapping("/api/v1/addresses")
    List<AddressResponse> list(@AuthenticationPrincipal CurrentUser caller) {
        return addresses.list(caller, caller.id());
    }

    @Operation(summary = "Add an address (max 10)")
    @PostMapping("/api/v1/addresses")
    ResponseEntity<AddressResponse> create(@AuthenticationPrincipal CurrentUser caller,
                                           @Valid @RequestBody AddressRequest request) {
        AddressResponse created = addresses.create(caller.id(), request);
        return ResponseEntity.created(URI.create("/api/v1/addresses/" + created.id())).body(created);
    }

    @Operation(summary = "One of my addresses")
    @GetMapping("/api/v1/addresses/{addressId}")
    AddressResponse get(@AuthenticationPrincipal CurrentUser caller, @PathVariable long addressId) {
        return addresses.get(caller.id(), addressId);
    }

    @Operation(summary = "Replace one of my addresses")
    @PutMapping("/api/v1/addresses/{addressId}")
    AddressResponse update(@AuthenticationPrincipal CurrentUser caller, @PathVariable long addressId,
                           @Valid @RequestBody AddressRequest request) {
        return addresses.update(caller.id(), addressId, request);
    }

    @Operation(summary = "Delete one of my addresses")
    @DeleteMapping("/api/v1/addresses/{addressId}")
    ResponseEntity<Void> delete(@AuthenticationPrincipal CurrentUser caller, @PathVariable long addressId) {
        addresses.delete(caller.id(), addressId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Addresses of one account (the owner or an admin)", tags = {"Addresses", "Users"})
    @GetMapping("/api/v1/users/{userId}/addresses")
    List<AddressResponse> listOfUser(@AuthenticationPrincipal CurrentUser caller, @PathVariable long userId) {
        return addresses.list(caller, userId);
    }
}
