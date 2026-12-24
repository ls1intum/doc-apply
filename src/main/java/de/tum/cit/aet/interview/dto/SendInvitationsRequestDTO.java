package de.tum.cit.aet.interview.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record SendInvitationsRequestDTO(Boolean onlyUninvited, @Size(max = 500) List<UUID> intervieweeIds) {}
