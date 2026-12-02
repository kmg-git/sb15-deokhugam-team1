package com.example.sb15deokhugamteam1.event;

import com.example.sb15deokhugamteam1.entity.Period;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record PopularReviewRankedEvent(
        @NotNull UUID reviewId,
        @NotNull UUID reviewAuthorId,
        @NotNull Period period,
        long rank
) {
}
