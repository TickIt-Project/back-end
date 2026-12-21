package com.acme.tickit.tickitbackend.troubleshooting.domain.exceptions;

import com.acme.tickit.tickitbackend.shared.domain.exceptions.DomainException;
import org.springframework.http.HttpStatus;

public class DuplicateSuggestionException extends DomainException {
    public DuplicateSuggestionException(String message, HttpStatus status) {
        super(message, status);
    }
}
