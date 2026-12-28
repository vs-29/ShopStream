package com.shopstream.order.ordering.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** What the customer sends to place an order. unitPrice is the price they saw, in paise. */
public record NewOrder(
        @NotBlank @Size(max = 300) String deliveryAddress,
        @NotEmpty @Size(max = 20) List<@NotNull @Valid Line> lines) {

    public record Line(
            @NotNull UUID productId,
            @NotBlank @Size(max = 200) String name,
            @Min(1) @Max(5) int quantity,
            @Positive @Max(100_000_000) long unitPrice) {
    }
}
