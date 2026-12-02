package dev.devmall.runtime.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

public record OrderSubmission(@NotBlank @Size(max=19) String addressId,
    @NotEmpty @Size(max=30) List<@NotNull @Valid Line> items, boolean removeFromCart) {
    public record Line(@NotBlank @Size(max=19) String skuId, @NotNull @Min(1) @Max(99) Integer quantity,
                       @Pattern(regexp="0|[1-9][0-9]{0,18}") String cartVersion) {}
}
