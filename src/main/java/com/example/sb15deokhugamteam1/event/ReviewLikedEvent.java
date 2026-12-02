package com.example.sb15deokhugamteam1.event;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record ReviewLikedEvent(
        @NotNull UUID reviewId,
        @NotNull UUID reviewAuthorId,
        @NotNull UUID likerId,
        @NotBlank String likerNickname
) {
}
