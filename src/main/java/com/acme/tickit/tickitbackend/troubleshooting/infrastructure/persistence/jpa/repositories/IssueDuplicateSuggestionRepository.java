package com.acme.tickit.tickitbackend.troubleshooting.infrastructure.persistence.jpa.repositories;

import com.acme.tickit.tickitbackend.troubleshooting.domain.model.entities.IssueDuplicateSuggestion;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IssueDuplicateSuggestionRepository extends JpaRepository<IssueDuplicateSuggestion, UUID> {
    @Query("""
            select s from IssueDuplicateSuggestion s
            where s.companyId = :companyId
                and (s.firstIssueReportId = :issueReportId or s.secondIssueReportId = :issueReportId)
            order by s.createdAt desc, s.id
            """)
    List<IssueDuplicateSuggestion> findForTicket(UUID companyId, UUID issueReportId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select s from IssueDuplicateSuggestion s
            where s.id = :suggestionId and s.companyId = :companyId
                and (s.firstIssueReportId = :issueReportId or s.secondIssueReportId = :issueReportId)
            """)
    Optional<IssueDuplicateSuggestion> findForReview(UUID companyId, UUID issueReportId, UUID suggestionId);

    @Modifying
    @Transactional
    @Query(value = """
            insert into issue_duplicate_suggestions
                (id, company_id, first_issue_report_id, second_issue_report_id, status, reason, model, created_at)
            values (:id, :companyId, :firstId, :secondId, 'PENDING', :reason, :model, current_timestamp)
            on conflict (company_id, first_issue_report_id, second_issue_report_id) do nothing
            """, nativeQuery = true)
    void insertPending(UUID id, UUID companyId, UUID firstId, UUID secondId, String reason, String model);
}
