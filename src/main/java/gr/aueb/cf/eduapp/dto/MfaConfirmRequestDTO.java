package gr.aueb.cf.eduapp.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record MfaConfirmRequestDTO(

        @NotNull
        @Pattern(regexp = "^[0-9]{6}$", message = "Code must be exactly 6 digits")
        String code

) {}
