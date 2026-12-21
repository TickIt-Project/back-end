package com.acme.tickit.tickitbackend.troubleshooting.interfaces.rest.controllers;

import com.acme.tickit.tickitbackend.iam.infrastructure.authorization.sfs.model.UserDetailsImpl;
import com.acme.tickit.tickitbackend.troubleshooting.application.internal.commandservices.IssueDuplicateSuggestionService;
import com.acme.tickit.tickitbackend.troubleshooting.domain.exceptions.DuplicateSuggestionException;
import com.acme.tickit.tickitbackend.troubleshooting.domain.model.entities.IssueDuplicateSuggestion;
import com.acme.tickit.tickitbackend.troubleshooting.domain.model.entities.IssueDuplicateSuggestion.Status;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@ConditionalOnProperty(name = "tickit.duplicates.enabled", havingValue = "true")
@RequestMapping("/api/v1/issue-reports/{issueReportId}/duplicate-suggestions")
@SecurityRequirement(name = "bearerAuth")
public class IssueDuplicateSuggestionController {
    private final IssueDuplicateSuggestionService service;

    public IssueDuplicateSuggestionController(IssueDuplicateSuggestionService service) {
        this.service = service;
    }

    @PostMapping("/scan")
    @Operation(summary = "Compare a ticket with recent tickets in the same company")
    public List<SuggestionResource> scan(@PathVariable UUID issueReportId,
            @AuthenticationPrincipal UserDetailsImpl user) {
        return service.scan(actorId(user), issueReportId).stream()
                .map(suggestion -> SuggestionResource.from(suggestion, issueReportId)).toList();
    }

    @GetMapping
    @Operation(summary = "List stored duplicate suggestions for a ticket")
    public List<SuggestionResource> list(@PathVariable UUID issueReportId,
            @AuthenticationPrincipal UserDetailsImpl user) {
        return service.list(actorId(user), issueReportId).stream()
                .map(suggestion -> SuggestionResource.from(suggestion, issueReportId)).toList();
    }

    @PatchMapping("/{suggestionId}")
    @Operation(summary = "Confirm or reject a duplicate suggestion")
    public SuggestionResource review(@PathVariable UUID issueReportId, @PathVariable UUID suggestionId,
            @AuthenticationPrincipal UserDetailsImpl user, @RequestBody ReviewRequest request) {
        var suggestion = service.review(actorId(user), issueReportId, suggestionId,
                request == null ? null : request.decision());
        return SuggestionResource.from(suggestion, issueReportId);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<Void> invalidInput() {
        return ResponseEntity.badRequest().build();
    }

    private UUID actorId(UserDetailsImpl user) {
        if (user == null || user.getUserId() == null) {
            throw new DuplicateSuggestionException("This operation requires IT support access.",
                    HttpStatus.FORBIDDEN);
        }
        return user.getUserId();
    }

    public record ReviewRequest(Status decision) {}

    public record SuggestionResource(UUID id, UUID issueReportId, UUID candidateIssueReportId, Status status,
                                     String reason, String model, Instant createdAt, Instant reviewedAt, UUID reviewedBy) {
        static SuggestionResource from(IssueDuplicateSuggestion suggestion, UUID ticketId) {
            return new SuggestionResource(suggestion.getId(), ticketId, suggestion.otherIssueReportId(ticketId),
                    suggestion.getStatus(), suggestion.getReason(), suggestion.getModel(),
                    suggestion.getCreatedAt(), suggestion.getReviewedAt(), suggestion.getReviewedBy());
        }
    }
}
