package gr.aueb.cf.eduapp.service;

import java.time.Instant;

public interface IEmailService {

    void sendTemporaryPassword(String recipientEmail, String username, String temporaryPassword, Instant expiresAt);

    void sendPasswordChangedConfirmation(String recipientEmail, String username);
}
