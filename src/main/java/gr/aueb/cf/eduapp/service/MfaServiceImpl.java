package gr.aueb.cf.eduapp.service;

import dev.samstevens.totp.code.CodeVerifier;
import dev.samstevens.totp.code.HashingAlgorithm;
import dev.samstevens.totp.exceptions.QrGenerationException;
import dev.samstevens.totp.qr.QrData;
import dev.samstevens.totp.qr.QrGenerator;
import dev.samstevens.totp.secret.SecretGenerator;
import dev.samstevens.totp.util.Utils;
import gr.aueb.cf.eduapp.authentication.TotpSecretCipher;
import gr.aueb.cf.eduapp.core.exceptions.EntityAlreadyExistsException;
import gr.aueb.cf.eduapp.core.exceptions.EntityInvalidArgumentException;
import gr.aueb.cf.eduapp.core.exceptions.EntityNotFoundException;
import gr.aueb.cf.eduapp.dto.MfaSetupResponseDTO;
import gr.aueb.cf.eduapp.model.User;
import gr.aueb.cf.eduapp.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class MfaServiceImpl implements IMfaService {

    private final UserRepository userRepository;
    private final TotpSecretCipher totpSecretCipher;
    private final SecretGenerator secretGenerator;
    private final QrGenerator qrGenerator;
    private final CodeVerifier codeVerifier;


    @Override
    @Transactional
    public MfaSetupResponseDTO setup(String username)
            throws EntityNotFoundException, EntityAlreadyExistsException {

        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new EntityNotFoundException("User", "User not found"));

        if (user.isMfaEnabled()) {
            throw new EntityAlreadyExistsException("Mfa", "Mfa is already enabled");
        }

        String secret = secretGenerator.generate();
        user.setTotpSecret(totpSecretCipher.encrypt(secret));

        userRepository.save(user);

        QrData qrData = new QrData.Builder()
                .label(user.getUsername())
                .secret(secret)
                .issuer("EduApp")
                .algorithm(HashingAlgorithm.SHA1)
                .digits(6)
                .period(30)
                .build();

        String qrCodeDataUri;

        try {
            byte[] imageData = qrGenerator.generate(qrData);
            qrCodeDataUri = Utils.getDataUriForImage(imageData, qrGenerator.getImageMimeType());
        } catch (QrGenerationException e) {
            throw new IllegalStateException("Failed to generate MFA QR code", e);
        }

        return new MfaSetupResponseDTO(secret, qrCodeDataUri);
    }

    @Override
    @Transactional
    public void confirm(String username, String code)
            throws EntityNotFoundException, EntityAlreadyExistsException, EntityInvalidArgumentException {

        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new EntityNotFoundException("User", "User not found"));

        if (user.isMfaEnabled()) {
            throw new EntityAlreadyExistsException("Mfa", "Mfa is already enabled");
        }

        if (user.getTotpSecret() == null) {
            throw new EntityInvalidArgumentException("Mfa", "MFA setup has not been started");
        }

        String secretDecrypted = totpSecretCipher.decrypt(user.getTotpSecret());

        if (!codeVerifier.isValidCode(secretDecrypted,code)) {
            throw new EntityInvalidArgumentException("Code", "Invalid code");
        }
        user.setMfaEnabled(true);

        userRepository.save(user);

        log.info("MFA enabled for user with uuid={}", user.getUuid());

    }
}
