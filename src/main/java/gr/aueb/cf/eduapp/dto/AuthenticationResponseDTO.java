package gr.aueb.cf.eduapp.dto;

public record AuthenticationResponseDTO(String token, boolean mustChangePassword, String userUuid) {
}
