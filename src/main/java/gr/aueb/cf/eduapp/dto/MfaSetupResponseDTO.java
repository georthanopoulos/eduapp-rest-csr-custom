package gr.aueb.cf.eduapp.dto;

public record MfaSetupResponseDTO(
        String secret,
        String qrCodeDataUri

) {
    @Override
    public String toString() {
        return "MfaSetupResponseDTO{secret=*****, qrCodeDataUri=*****}";
    }
}