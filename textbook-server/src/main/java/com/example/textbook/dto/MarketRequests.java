package com.example.textbook.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public final class MarketRequests {
    private MarketRequests() {}

    public record Copy(@NotBlank @Size(max=20) String isbn, @Size(max=150) String title,
                       @Size(max=20) String edition, @Size(max=100) String publisher,
                       @Size(max=150) String course) {}

    public record Listing(@NotNull @Positive Long copyId,
                          @NotNull @Positive @Digits(integer=6, fraction=2) BigDecimal price,
                          @NotBlank @Pattern(regexp="近全新|九成新|八成新|七成及以下") String quality,
                          @NotBlank @Size(max=160) String notes,
                          @NotBlank @Size(max=30) String campus,
                          @NotBlank @Pattern(regexp="图书馆|教学楼|食堂|体育馆|校门") String area,
                          @NotBlank @Pattern(regexp="上午|中午|下午|晚上") String slot,
                          @NotBlank @Size(max=120) String meeting,
                          @Size(max=400000) String photo) {}

    public record Report(@NotBlank @Size(max=200) String reason) {}
    public record Resolution(@NotNull @Pattern(regexp="RESUME|REMOVE") String decision,
                             @NotBlank @Size(max=200) String result) {}
}
