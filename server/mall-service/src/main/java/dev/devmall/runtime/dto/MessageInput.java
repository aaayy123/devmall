package dev.devmall.runtime.dto;

import jakarta.validation.constraints.*;

public record MessageInput(@NotBlank @Size(max=500) String text, @Size(max=19) String productId,
                           @NotBlank @Pattern(regexp="[A-Za-z0-9_-]{16,64}") String requestId) {}
