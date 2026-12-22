package com.acme.tickit.tickitbackend.iam.domain.exceptions;

import com.acme.tickit.tickitbackend.shared.domain.exceptions.DomainException;
import org.springframework.http.HttpStatus;

public class OnboardingAccessDeniedException extends DomainException {
    public OnboardingAccessDeniedException() {
        super("You can only complete onboarding for your own account", HttpStatus.FORBIDDEN);
    }
}
