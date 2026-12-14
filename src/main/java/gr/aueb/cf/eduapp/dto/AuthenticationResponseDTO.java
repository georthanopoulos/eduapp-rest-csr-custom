package gr.aueb.cf.eduapp.dto;

public record AuthenticationResponseDTO(
        String token,
        boolean mustChangePassword,
        String userUuid,
        boolean mfaRequired,
        String mfaToken) {

    @Override
    public String toString() {
        return "AuthenticationResponseDTO{token=*****, mustChangePassword=" + mustChangePassword +
                ", userUuid=" + userUuid +
                ", mfaRequired=" + mfaRequired +
                ", mfaToken=*****}";
    }
}
