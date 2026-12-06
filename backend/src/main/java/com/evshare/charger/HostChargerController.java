package com.evshare.charger;

import com.evshare.common.api.PageResponse;
import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.io.IOException;
import java.net.URI;
import java.util.Set;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** The host's own charger listings. Another host's listing is always {@code 404 NOT_FOUND}. */
@RestController
@RequestMapping("/api/v1/host/chargers")
@Tag(name = "Host: charger listings")
@SecurityRequirement(name = "bearer")
@PreAuthorize("hasRole('HOST')")
@Validated
class HostChargerController {

    private final ChargerListingService listings;

    HostChargerController(ChargerListingService listings) {
        this.listings = listings;
    }

    @Operation(summary = "My listings, newest first (default: all except ARCHIVED)")
    @GetMapping
    PageResponse<ChargerListingSummary> list(
            @AuthenticationPrincipal CurrentUser caller,
            @Parameter(description = "One or more statuses") @RequestParam(required = false) Set<ChargerStatus> status,
            @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return listings.list(caller, status, page, size);
    }

    @Operation(summary = "Create a listing as a DRAFT (only the name is required); needs a VERIFIED host")
    @PostMapping
    ResponseEntity<ChargerListingResponse> create(@AuthenticationPrincipal CurrentUser caller,
                                                  @Valid @RequestBody ChargerListingRequest request) {
        ChargerListingResponse created = listings.create(caller, request);
        return ResponseEntity.created(URI.create("/api/v1/host/chargers/" + created.id())).body(created);
    }

    @Operation(summary = "One of my listings with its private address, price and photos")
    @GetMapping("/{chargerId}")
    ChargerListingResponse get(@AuthenticationPrincipal CurrentUser caller, @PathVariable long chargerId) {
        return listings.get(caller, chargerId);
    }

    @Operation(summary = "Replace a listing (save draft; approved listings stay complete, material edits go back to review)")
    @PutMapping("/{chargerId}")
    ChargerListingResponse update(@AuthenticationPrincipal CurrentUser caller, @PathVariable long chargerId,
                                  @Valid @RequestBody ChargerListingRequest request) {
        return listings.update(caller, chargerId, request);
    }

    @Operation(summary = "Submit for approval (DRAFT/REJECTED → SUBMITTED; 422 lists missing details)")
    @PostMapping("/{chargerId}/submit")
    ChargerListingResponse submit(@AuthenticationPrincipal CurrentUser caller, @PathVariable long chargerId) {
        return listings.submit(caller, chargerId);
    }

    @Operation(summary = "Pause a published listing (PUBLISHED → PAUSED)")
    @PostMapping("/{chargerId}/pause")
    ChargerListingResponse pause(@AuthenticationPrincipal CurrentUser caller, @PathVariable long chargerId) {
        return listings.pause(caller, chargerId);
    }

    @Operation(summary = "Publish an approved listing or resume a paused one (APPROVED/PAUSED → PUBLISHED)")
    @PostMapping("/{chargerId}/resume")
    ChargerListingResponse resume(@AuthenticationPrincipal CurrentUser caller, @PathVariable long chargerId) {
        return listings.resume(caller, chargerId);
    }

    @Operation(summary = "Archive a listing (final; 409 while bookings still need it)")
    @PostMapping("/{chargerId}/archive")
    ChargerListingResponse archive(@AuthenticationPrincipal CurrentUser caller, @PathVariable long chargerId) {
        return listings.archive(caller, chargerId);
    }

    @Operation(summary = "Add a photo (JPEG/PNG, max 5 MB; re-encoded without EXIF/GPS; first photo is the cover)")
    @PostMapping(path = "/{chargerId}/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ChargerListingResponse addPhoto(@AuthenticationPrincipal CurrentUser caller, @PathVariable long chargerId,
                                    @RequestPart("file") MultipartFile file) throws IOException {
        return listings.addPhoto(caller, chargerId, file.getBytes());
    }

    @Operation(summary = "One photo of my listing (image/jpeg)")
    @GetMapping("/{chargerId}/photos/{photoId}")
    ResponseEntity<byte[]> photo(@AuthenticationPrincipal CurrentUser caller, @PathVariable long chargerId,
                                 @PathVariable long photoId) {
        return ChargerPhotoResponses.of(listings.photo(caller, chargerId, photoId));
    }

    @Operation(summary = "Make a photo the cover photo")
    @PostMapping("/{chargerId}/photos/{photoId}/cover")
    ChargerListingResponse setCover(@AuthenticationPrincipal CurrentUser caller, @PathVariable long chargerId,
                                    @PathVariable long photoId) {
        return listings.setCoverPhoto(caller, chargerId, photoId);
    }

    @Operation(summary = "Delete a photo (submitted listings keep at least one)")
    @DeleteMapping("/{chargerId}/photos/{photoId}")
    ChargerListingResponse deletePhoto(@AuthenticationPrincipal CurrentUser caller, @PathVariable long chargerId,
                                       @PathVariable long photoId) {
        return listings.deletePhoto(caller, chargerId, photoId);
    }
}
