package com.acme.tickit.tickitbackend.troubleshooting.domain.model.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;

import java.time.Instant;
import java.util.UUID;

@Getter
@Entity
@Table(name = "issue_duplicate_suggestions",
        uniqueConstraints = @UniqueConstraint(name = "uq_duplicate_suggestion_pair",
                columnNames = {"company_id", "first_issue_report_id", "second_issue_report_id"}),
        indexes = @Index(name = "ix_duplicate_suggestion_second_issue",
                columnList = "company_id, second_issue_report_id"))
public class IssueDuplicateSuggestion {
    public enum Status { PENDING, CONFIRMED, REJECTED }

    @Id
    private UUID id;
    @Column(name = "company_id", nullable = false)
    private UUID companyId;
    @Column(name = "first_issue_report_id", nullable = false)
    private UUID firstIssueReportId;
    @Column(name = "second_issue_report_id", nullable = false)
    private UUID secondIssueReportId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Status status;
    @Column(nullable = false, length = 280)
    private String reason;
    @Column(nullable = false, length = 120)
    private String model;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    private Instant reviewedAt;
    private UUID reviewedBy;

    protected IssueDuplicateSuggestion() {}

    public UUID otherIssueReportId(UUID issueReportId) {
        return firstIssueReportId.equals(issueReportId) ? secondIssueReportId : firstIssueReportId;
    }

    public void review(Status decision, UUID reviewerId) {
        status = decision;
        reviewedAt = Instant.now();
        reviewedBy = reviewerId;
    }
}
