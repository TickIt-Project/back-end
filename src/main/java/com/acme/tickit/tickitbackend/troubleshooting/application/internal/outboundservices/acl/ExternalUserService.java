package com.acme.tickit.tickitbackend.troubleshooting.application.internal.outboundservices.acl;

import com.acme.tickit.tickitbackend.shared.domain.model.valueobjects.Language;
import com.acme.tickit.tickitbackend.iam.domain.model.valueobjects.Roles;
import com.acme.tickit.tickitbackend.iam.interfaces.acl.UserContextFacade;
import com.acme.tickit.tickitbackend.troubleshooting.domain.model.entities.CompanyRole;
import com.acme.tickit.tickitbackend.troubleshooting.domain.model.queries.GetCompanyRoleByIdQuery;
import com.acme.tickit.tickitbackend.troubleshooting.domain.services.CompanyRoleQueryService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service("troubleshootingExternalUserService")
public class ExternalUserService {
    private final UserContextFacade userContextFacade;
    private final CompanyRoleQueryService companyRoleQueryService;

    public ExternalUserService(UserContextFacade userContextFacade, CompanyRoleQueryService companyRoleQueryService) {
        this.userContextFacade = userContextFacade;
        this.companyRoleQueryService = companyRoleQueryService;
    }

    public Boolean ExistsUserById(UUID userId) {
        return this.userContextFacade.ExistsUserById(userId);
    }

    public Optional<CompanyRole> GetCompanyRoleByUserId(UUID userId) {
        var user = this.userContextFacade.GetUserById(userId);
        if (user.isEmpty()) return Optional.empty();
        var companyRoleId = user.get().getCompanyRoleId().companyRoleId();
        if (companyRoleId == null) return Optional.empty();
        return companyRoleQueryService.handle(new GetCompanyRoleByIdQuery(companyRoleId));
    }

    public Optional<Language> getLanguageByUserId(UUID userId) {
        return this.userContextFacade.GetUserById(userId)
                .map(user -> user.getLanguage());
    }

    @Transactional(readOnly = true)
    public Optional<UUID> getSupportCompanyId(UUID userId) {
        return userContextFacade.GetUserById(userId)
                .filter(user -> user.getRole().getName() == Roles.IT_HEAD || user.getRole().getName() == Roles.IT_MEMBER)
                .map(user -> user.getCompany().getId());
    }
}
