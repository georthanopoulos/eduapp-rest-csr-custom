package gr.aueb.cf.eduapp.core.events;

import java.time.Instant;

public record TemporaryPasswordIssuedEvent(

        String recipientEmail,        // Sensitive data 1
        String username,
        String temporaryPassword,     // Sensitive data 2
        Instant expiresAt
) {


    @Override
    public String toString() {
        return "TemporaryPasswordIssuedEvent{" +
                "recipientEmail='" + "*****" + '\'' +
                ", username='" + username + '\'' +
                ", temporaryPassword='" + "*****" + '\'' +
                ", expiresAt=" + expiresAt +
                '}';
    }
}