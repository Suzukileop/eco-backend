package com.plateforme.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record OAuthCompleteRegistrationRequest(
        @NotBlank String code,
        @NotBlank
        @Pattern(regexp = "CLIENT|CREATOR", message = "Role must be CLIENT or CREATOR")
        String role
) {
}
