package com.evshare.payment;

import com.evshare.common.api.PageResponse;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.host.ReasonRequest;
import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Checks of the money records against the provider and the ledger. */
@RestController
@RequestMapping("/api/v1/admin/reconciliation")
@Tag(name = "Admin: reconciliation")
@SecurityRequirement(name = "bearer")
@PreAuthorize("hasRole('ADMIN')")
@Validated
class AdminReconciliationController {

    private final PaymentReconciliation reconciliation;
    private final ReconciliationIssues issues;

    AdminReconciliationController(PaymentReconciliation reconciliation, ReconciliationIssues issues) {
        this.reconciliation = reconciliation;
        this.issues = issues;
    }

    @Operation(summary = "Run the checks now (they also run every 15 minutes)")
    @PostMapping("/runs")
    ReconciliationIssues.Run run(@AuthenticationPrincipal CurrentUser admin) {
        return issues.run(reconciliation.run(admin.id()));
    }

    @Operation(summary = "Past runs, latest first")
    @GetMapping("/runs")
    PageResponse<ReconciliationIssues.Run> runs(@RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
                                                @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return issues.runs(page, size);
    }

    @Operation(summary = "Differences that need a person (default: open ones), latest first")
    @GetMapping("/issues")
    PageResponse<ReconciliationIssues.Issue> issues(@RequestParam(defaultValue = "false") boolean resolved,
                                                    @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
                                                    @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return issues.list(resolved, page, size);
    }

    @Operation(summary = "Close an issue with a note (audited); a ledger difference opens again until it is corrected")
    @PostMapping("/issues/{issueId}/resolve")
    ReconciliationIssues.Issue resolve(@AuthenticationPrincipal CurrentUser admin, @PathVariable long issueId,
                                       @Valid @RequestBody ReasonRequest request, HttpServletRequest http) {
        return issues.resolve(issueId, admin.id(), request.reason().trim(), http.getRemoteAddr())
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "No open issue with this id."));
    }
}
