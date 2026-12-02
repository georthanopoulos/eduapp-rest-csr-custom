package gr.aueb.cf.eduapp.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Locale;

public record UserInsertDTO(

        @NotNull
        @Size(min = 3, max = 20)
        String username,

        @NotNull
        Long roleId,

        @NotBlank
        @Email
        @Size(max = 255)
        String email
) {
    public UserInsertDTO {
        if (email != null) {
            email = email.trim().toLowerCase(Locale.ROOT);
        }
    }

    @Override
    public String toString() {
        return "UserInsertDTO[username=" + username + ", roleId=" + roleId + ", email=***** ]";
    }
}
