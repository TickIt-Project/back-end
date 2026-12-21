package com.acme.tickit.tickitbackend.troubleshooting.application.internal.commandservices;

import com.acme.tickit.tickitbackend.troubleshooting.application.internal.outboundservices.DuplicateSuggestionModel;
import com.acme.tickit.tickitbackend.troubleshooting.application.internal.outboundservices.DuplicateSuggestionModel.Ticket;
import com.acme.tickit.tickitbackend.troubleshooting.application.internal.outboundservices.acl.ExternalUserService;
import com.acme.tickit.tickitbackend.troubleshooting.domain.exceptions.DuplicateSuggestionException;
import com.acme.tickit.tickitbackend.troubleshooting.domain.model.entities.IssueDuplicateSuggestion;
import com.acme.tickit.tickitbackend.troubleshooting.domain.model.entities.IssueDuplicateSuggestion.Status;
import com.acme.tickit.tickitbackend.troubleshooting.infrastructure.persistence.jpa.repositories.IssueDuplicateSuggestionRepository;
import com.acme.tickit.tickitbackend.troubleshooting.infrastructure.persistence.jpa.repositories.IssueReportRepository;
import com.acme.tickit.tickitbackend.troubleshooting.infrastructure.persistence.jpa.repositories.IssueReportRepository.TicketText;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.stream.Collectors;

@Service
@ConditionalOnProperty(name = "tickit.duplicates.enabled", havingValue = "true")
public class IssueDuplicateSuggestionService {
    private static final int MAX_CANDIDATES = 8;
    private final IssueReportRepository reports;
    private final IssueDuplicateSuggestionRepository suggestions;
    private final ExternalUserService users;
    private final DuplicateSuggestionModel model;
    private final TransactionTemplate transactions;
    private final Semaphore comparisonSlot = new Semaphore(1);

    public IssueDuplicateSuggestionService(IssueReportRepository reports,
            IssueDuplicateSuggestionRepository suggestions, ExternalUserService users,
            DuplicateSuggestionModel model, TransactionTemplate transactions) {
        this.reports = reports;
        this.suggestions = suggestions;
        this.users = users;
        this.model = model;
        this.transactions = transactions;
    }

    public List<IssueDuplicateSuggestion> list(UUID actorId, UUID issueReportId) {
        var companyId = supportCompany(actorId);
        requireTicket(companyId, issueReportId);
        return suggestions.findForTicket(companyId, issueReportId);
    }

    public List<IssueDuplicateSuggestion> scan(UUID actorId, UUID issueReportId) {
        var companyId = supportCompany(actorId);
        var source = requireTicket(companyId, issueReportId);
        var existing = suggestions.findForTicket(companyId, issueReportId);
        var known = existing.stream().map(suggestion -> suggestion.otherIssueReportId(issueReportId))
                .collect(Collectors.toSet());
        var candidates = reports.findByCompanyId_CompanyIdAndIdNotOrderByCreatedAtDescIdDesc(
                        companyId, issueReportId, PageRequest.of(0, MAX_CANDIDATES))
                .stream().filter(ticket -> !known.contains(ticket.id())).toList();
        if (candidates.isEmpty()) {
            return existing;
        }
        if (!comparisonSlot.tryAcquire()) {
            throw new DuplicateSuggestionException("A duplicate scan is already running. Try again shortly.",
                    HttpStatus.TOO_MANY_REQUESTS);
        }
        try {
            var matches = model.compare(toModelTicket(source), candidates.stream().map(this::toModelTicket).toList());
            var matchesById = new TreeMap<UUID, String>();
            for (var match : matches) {
                var candidateId = candidates.get(match.candidateNumber() - 1).id();
                matchesById.putIfAbsent(candidateId, shorten(match.reason(), 280));
            }
            transactions.executeWithoutResult(transaction -> matchesById.forEach((candidateId, reason) -> {
                var first = issueReportId.compareTo(candidateId) < 0 ? issueReportId : candidateId;
                var second = first.equals(issueReportId) ? candidateId : issueReportId;
                suggestions.insertPending(UUID.randomUUID(), companyId, first, second, reason, model.name());
            }));
            return suggestions.findForTicket(companyId, issueReportId);
        } finally {
            comparisonSlot.release();
        }
    }

    @Transactional
    public IssueDuplicateSuggestion review(UUID actorId, UUID issueReportId, UUID suggestionId, Status decision) {
        var companyId = supportCompany(actorId);
        requireTicket(companyId, issueReportId);
        if (decision == null || decision == Status.PENDING) {
            throw new DuplicateSuggestionException("Choose CONFIRMED or REJECTED.", HttpStatus.BAD_REQUEST);
        }
        var suggestion = suggestions.findForReview(companyId, issueReportId, suggestionId)
                .orElseThrow(() -> new DuplicateSuggestionException("Suggestion not found.", HttpStatus.NOT_FOUND));
        if (suggestion.getStatus() == decision) {
            return suggestion;
        }
        if (suggestion.getStatus() != Status.PENDING) {
            throw new DuplicateSuggestionException("This suggestion has already been reviewed.", HttpStatus.CONFLICT);
        }
        suggestion.review(decision, actorId);
        return suggestion;
    }

    private UUID supportCompany(UUID actorId) {
        return users.getSupportCompanyId(actorId)
                .orElseThrow(() -> new DuplicateSuggestionException("This operation requires IT support access.",
                        HttpStatus.FORBIDDEN));
    }

    private TicketText requireTicket(UUID companyId, UUID ticketId) {
        return reports.findByIdAndCompanyId_CompanyId(ticketId, companyId)
                .orElseThrow(() -> new DuplicateSuggestionException("Ticket not found.", HttpStatus.NOT_FOUND));
    }

    private Ticket toModelTicket(TicketText ticket) {
        return new Ticket(shorten(ticket.title(), 100), shorten(ticket.description(), 600));
    }

    private String shorten(String text, int maxCodePoints) {
        if (text == null) {
            return "";
        }
        var trimmed = text.replace("\u0000", "").strip();
        int length = Math.min(trimmed.codePointCount(0, trimmed.length()), maxCodePoints);
        return trimmed.substring(0, trimmed.offsetByCodePoints(0, length));
    }
}
