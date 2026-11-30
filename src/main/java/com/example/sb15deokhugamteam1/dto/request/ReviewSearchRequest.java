
package com.example.sb15deokhugamteam1.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
public class ReviewSearchRequest {

    private UUID userId;

    private UUID bookId;

    @Size(max = 100)
    private String keyword;

    private String orderBy;

    private String direction;

    private String cursor;

    private Instant after;

    @Min(1)
    @Max(100)
    private Integer limit;
}
