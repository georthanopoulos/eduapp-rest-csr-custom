package gr.aueb.cf.eduapp.service;

import gr.aueb.cf.eduapp.core.events.PasswordChangedEvent;
import gr.aueb.cf.eduapp.core.events.TemporaryPasswordIssuedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class EmailNotificationListener {

    private final IEmailService emailService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onTemporaryPasswordIssued(TemporaryPasswordIssuedEvent event) {

        emailService.sendTemporaryPassword(
                event.recipientEmail(),
                event.username(),
                event.temporaryPassword(),
                event.expiresAt()
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPasswordChanged(PasswordChangedEvent event) {

        emailService.sendPasswordChangedConfirmation(
                event.recipientEmail(),
                event.username()
        );
    }
}