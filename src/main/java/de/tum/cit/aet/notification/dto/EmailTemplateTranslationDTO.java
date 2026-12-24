package de.tum.cit.aet.notification.dto;

import jakarta.validation.constraints.Size;

public record EmailTemplateTranslationDTO(@Size(max = 255) String subject, @Size(max = 50000) String body) {}
