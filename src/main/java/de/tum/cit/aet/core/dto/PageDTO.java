package de.tum.cit.aet.core.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.validation.annotation.Validated;

@Validated
public record PageDTO(@Min(1) @Max(PageDTO.MAX_PAGE_SIZE) int pageSize, @Min(0) int pageNumber) {
    private static final int MAX_PAGE_SIZE = 1000;
}
