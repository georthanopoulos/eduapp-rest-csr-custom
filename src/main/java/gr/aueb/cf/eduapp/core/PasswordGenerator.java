package gr.aueb.cf.eduapp.core;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.Base64;

@Component
public class PasswordGenerator {

    private static final SecureRandom RANDOM = new SecureRandom();               // secureRandom -> safer than plain random

    public String generateSecurePassword() {

        byte[] bytes = new byte[18];                     // 18 bytes of random data converted into a Base64 string (letters/numbers) safe to de included in a URL/JSON. Resulting in a 24 character-password.
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
