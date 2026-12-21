package com.acme.tickit.tickitbackend.shared.infrastructure.cloudinary;

import com.acme.tickit.tickitbackend.shared.application.external.ImageStorageService;
import com.acme.tickit.tickitbackend.shared.domain.exceptions.DomainException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "cloudinary.enabled", havingValue = "false", matchIfMissing = true)
class DisabledImageStorage implements ImageStorageService {
    @Override
    public String upload(byte[] file, String folder) {
        throw new UploadUnavailableException();
    }

    private static class UploadUnavailableException extends DomainException {
        private UploadUnavailableException() {
            super("Image uploads are disabled for this instance.", HttpStatus.SERVICE_UNAVAILABLE);
        }
    }
}
