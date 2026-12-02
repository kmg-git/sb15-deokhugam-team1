package com.example.sb15deokhugamteam1.event;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record CommentCreatedEvent(
        @NotNull UUID reviewId,
        @NotNull UUID reviewAuthorId,
        @NotNull UUID commenterId,
        @NotBlank String commenterNickname
) {
}
