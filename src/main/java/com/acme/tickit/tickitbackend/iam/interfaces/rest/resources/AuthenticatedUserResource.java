package com.acme.tickit.tickitbackend.iam.interfaces.rest.resources;

import java.util.UUID;
import java.time.LocalDateTime;

public record AuthenticatedUserResource(
        UUID companyId,
        UUID userId,
        String username,
        String email,
        String token,
        LocalDateTime createdAt,
        boolean onboardingCompleted
) {}
