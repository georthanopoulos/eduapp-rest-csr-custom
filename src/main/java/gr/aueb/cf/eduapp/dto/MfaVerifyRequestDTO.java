package gr.aueb.cf.eduapp.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record MfaVerifyRequestDTO(

        @NotBlank
        @Size(max = 1000)
        String mfaToken,

        @NotNull
        @Pattern(regexp = "^[0-9]{6}$", message = "Code must be exactly 6 digits")
        String code) {

    @Override
    public String toString() {
        return "MfaVerifyRequestDTO{mfaToken=*****, code=*****}";
    }
}
