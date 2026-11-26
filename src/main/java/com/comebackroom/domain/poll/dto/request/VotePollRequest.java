package com.comebackroom.domain.poll.dto.request;

import jakarta.validation.constraints.NotNull;

public record VotePollRequest(
        @NotNull
        Long pollOptionId
) {
}
