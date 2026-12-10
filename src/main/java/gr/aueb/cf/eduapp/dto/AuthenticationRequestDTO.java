package gr.aueb.cf.eduapp.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AuthenticationRequestDTO(@NotNull @Size(max = 20) String username, @NotNull @Size(max = 72) String password) {

    @Override
    public String toString() {
        return "AuthenticationRequestDTO[username=" + username + ", password=*****]";
    }
}
