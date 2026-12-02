package gr.aueb.cf.eduapp.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

@Service
@RequiredArgsConstructor
@Slf4j
@Async
public class EmailServiceImpl implements IEmailService {

    private static final DateTimeFormatter EXPIRY_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    private final JavaMailSender mailSender;

    @Value("${app.mail.from}")
    private String fromAddress;

    @Override
    public void sendTemporaryPassword(String recipientEmail, String username, String temporaryPassword, Instant expiresAt) {

        String expiresAtText = EXPIRY_FORMAT.format(expiresAt);

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(recipientEmail);
        message.setSubject("Temporary login password");

        message.setText("""
        Hello %s,

        Your account has been created. Use the details below to sign in:

        Username: %s
        Temporary password: %s

        This temporary password expires at %s.
        You will be asked to change it the first time you sign in.

        If you did not expect this email, please contact the administrator.
        """.formatted(username, username, temporaryPassword, expiresAtText));

        try {
            mailSender.send(message);
        } catch (MailException e) {
            log.error("Failed to send temporary password email: {}", e.getClass().getSimpleName());    // error category without leaking clients sensitive data (GDPR). INFO level recommended in production
            log.debug("Mail failure details", e);          // full details, may contain the recipient address, keep debug off in production. SOS!
        }
    }

    @Override
    public void sendPasswordChangedConfirmation(String recipientEmail, String username) {

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(recipientEmail);
        message.setSubject("Confirmation of password change");

        message.setText("""
        Hello %s,

        Your password was changed successfully.

        If you did not make this change, please contact the administrator immediately.
        """.formatted(username));

        try {
            mailSender.send(message);
        } catch (MailException e) {
            log.error("Failed to send password changed confirmation email: {}", e.getClass().getSimpleName());    // error category without leaking clients sensitive data (GDPR). INFO level recommended in production!
            log.debug("Mail failure details", e);          // full details, may contain the recipient address, keep debug off in production. SOS!
        }

    }
}
