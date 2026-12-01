package gr.aueb.cf.eduapp.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailServiceImpl implements IEmailService {

    private final JavaMailSender mailSender;

    @Value("${app.mail.from}")
    private String fromAddress;

    @Override
    public void sendTemporaryPassword(String recipientEmail, String username, String temporaryPassword, Instant expiresAt) {

    }

    @Override
    public void sendPasswordChangedConfirmation(String recipientEmail, String username) {

    }
}
