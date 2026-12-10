package gr.aueb.cf.eduapp.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Locale;

public record TeacherUserInsertDTO(

    @NotNull
    @Size(min = 3, max = 20)
    String username,

    @NotNull
    @Size(min = 8, max = 72)
    @Pattern(regexp = "(?=.*[0-9])(?=.*[a-z])(?=.*[A-Z])(?=.*[!@#$%^&+=])^[\\x21-\\x7E]{8,72}$")
    String password,

    @NotBlank
    @Email
    @Size(max = 255)
    String email

) {
    public TeacherUserInsertDTO {
        if (email != null) {
            email = email.trim().toLowerCase(Locale.ROOT);
        }
    }

    @Override
    public String toString() {
        return "TeacherUserInsertDTO[username=" + username + ", password=*****, email=*****]";
    }
}
