package gr.aueb.cf.eduapp.service;

import gr.aueb.cf.eduapp.core.events.TemporaryPasswordIssuedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class TemporaryPasswordEmailListener {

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
}