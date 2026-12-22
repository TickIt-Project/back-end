package com.acme.tickit.tickitbackend.troubleshooting.infrastructure.persistence.jpa.repositories;

import com.acme.tickit.tickitbackend.shared.domain.model.valueobjects.CompanyID;
import com.acme.tickit.tickitbackend.shared.domain.model.valueobjects.Language;
import com.acme.tickit.tickitbackend.troubleshooting.domain.model.aggregates.IssueReport;
import com.acme.tickit.tickitbackend.troubleshooting.domain.model.valueobjects.Severity;
import com.acme.tickit.tickitbackend.troubleshooting.domain.model.valueobjects.Status;
import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface IssueReportRepository extends JpaRepository<IssueReport, UUID>, JpaSpecificationExecutor<IssueReport> {
    Optional<IssueReport> findById(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select report from IssueReport report where report.id = :id")
    Optional<IssueReport> findByIdForUpdate(UUID id);

    List<IssueReport> findAllByCompanyId(CompanyID companyId);
    boolean existsById(UUID id);

    default List<IssueReport> findByFilters(
            UUID companyId,
            String title,
            UUID assigneeId,
            UUID reporterId,
            Severity severity,
            Status status,
            UUID screenLocationId
    ) {
        return findAll((root, query, criteria) -> {
            List<Predicate> filters = new ArrayList<>();
            filters.add(criteria.equal(root.get("companyId").get("companyId"), companyId));
            if (title != null) {
                filters.add(criteria.like(criteria.lower(root.get("title")), "%" + title.toLowerCase(Locale.ROOT) + "%"));
            }
            if (assigneeId != null) {
                filters.add(criteria.equal(root.get("assigneeId").get("userId"), assigneeId));
            }
            if (reporterId != null) {
                filters.add(criteria.equal(root.get("reporterId").get("userId"), reporterId));
            }
            if (severity != null) {
                filters.add(criteria.equal(root.get("severity"), severity));
            }
            if (status != null) {
                filters.add(criteria.equal(root.get("status"), status));
            }
            if (screenLocationId != null) {
                filters.add(criteria.equal(root.get("screenLocation").get("id"), screenLocationId));
            }
            return criteria.and(filters.toArray(Predicate[]::new));
        });
    }

    List<IssueReport> findByCoincidenceAvailableTrueAndCompanyId_CompanyIdAndIdNot(
            UUID companyId,
            UUID excludeId
    );

    /**
     * Issue reports eligible for coincidence: same company, same language (EN/ES), coincidence available, excluding the given id.
     */
    List<IssueReport> findByCoincidenceAvailableTrueAndCompanyId_CompanyIdAndLanguageAndIdNot(
            UUID companyId,
            Language language,
            UUID excludeId
    );

    /**
     * Issue reports assigned to the given user, in the given company, modified between start and end.
     * Used for ItMemberStatistics: user must be assignee and updatedAt within the week.
     */
    @Query("""
    SELECT i FROM IssueReport i
    WHERE i.companyId.companyId = :companyId
      AND i.assigneeId.userId = :assigneeId
      AND i.updatedAt >= :updatedAtFrom
      AND i.updatedAt <= :updatedAtTo
""")
    List<IssueReport> findByCompanyIdAndAssigneeIdAndUpdatedAtBetween(
            UUID companyId,
            UUID assigneeId,
            LocalDateTime updatedAtFrom,
            LocalDateTime updatedAtTo
    );

}
