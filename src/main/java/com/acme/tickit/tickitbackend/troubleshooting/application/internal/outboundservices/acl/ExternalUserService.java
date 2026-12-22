package com.acme.tickit.tickitbackend.troubleshooting.application.internal.outboundservices.acl;

import com.acme.tickit.tickitbackend.shared.domain.model.valueobjects.Language;
import com.acme.tickit.tickitbackend.iam.domain.model.valueobjects.Roles;
import com.acme.tickit.tickitbackend.iam.interfaces.acl.UserContextFacade;
import com.acme.tickit.tickitbackend.troubleshooting.domain.model.entities.CompanyRole;
import com.acme.tickit.tickitbackend.troubleshooting.domain.model.queries.GetCompanyRoleByIdQuery;
import com.acme.tickit.tickitbackend.troubleshooting.domain.services.CompanyRoleQueryService;
import org.springframework.stereotype.Service;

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

    public boolean isCompanyItUser(UUID userId, UUID companyId, String email) {
        return userContextFacade.GetUserById(userId)
                .filter(user -> user.getPersonalData().email().equals(email))
                .filter(user -> user.getCompany().getId().equals(companyId))
                .map(user -> user.getRole().getName())
                .filter(role -> role == Roles.IT_MEMBER || role == Roles.IT_HEAD)
                .isPresent();
    }

    public Optional<CompanyRole> GetCompanyRoleByUserId(UUID userId) {
        return userContextFacade.GetUserById(userId)
                .map(user -> user.getCompanyRoleId())
                .map(role -> role.companyRoleId())
                .flatMap(roleId -> companyRoleQueryService.handle(new GetCompanyRoleByIdQuery(roleId)));
    }

    public Optional<Language> getLanguageByUserId(UUID userId) {
        return this.userContextFacade.GetUserById(userId)
                .map(user -> user.getLanguage());
    }
}
