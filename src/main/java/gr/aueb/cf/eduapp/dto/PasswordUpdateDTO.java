package gr.aueb.cf.eduapp.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record PasswordUpdateDTO(

        @NotNull
        @Size(max = 72)
        String oldPassword,

        @NotNull
        @Size(min = 8, max = 72)
        @Pattern(regexp = "(?=.*[0-9])(?=.*[a-z])(?=.*[A-Z])(?=.*[!@#$%^&+=])^[\\x21-\\x7E]{8,72}$")
        String newPassword
) {
    @Override
    public String toString() {
        return "PasswordUpdateDTO[oldPassword=*****, newPassword=*****]";
    }
}