package gr.aueb.cf.eduapp;

import dev.samstevens.totp.code.CodeGenerator;
import dev.samstevens.totp.code.DefaultCodeGenerator;
import dev.samstevens.totp.secret.DefaultSecretGenerator;
import dev.samstevens.totp.time.SystemTimeProvider;
import dev.samstevens.totp.time.TimeProvider;
import gr.aueb.cf.eduapp.authentication.JwtService;
import gr.aueb.cf.eduapp.authentication.TotpSecretCipher;
import gr.aueb.cf.eduapp.model.Role;
import gr.aueb.cf.eduapp.model.User;
import gr.aueb.cf.eduapp.repository.RoleRepository;
import gr.aueb.cf.eduapp.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end tests for: forced password change, account lockout, MFA (TOTP) enrollment and two-step login.
 * Real PostgreSQL (Testcontainers), real Flyway migrations, real Spring Security chain. Emails are mocked.
 * All values below are fake test values.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class AuthSecurityIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18-alpine");

    @MockitoBean
    JavaMailSender mailSender;                       // no real SMTP in tests

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired RoleRepository roleRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired TotpSecretCipher totpSecretCipher;
    @Autowired JwtService jwtService;

    private static final String PASSWORD = "Test!Pass123";      // fake
    private static final AtomicInteger COUNTER = new AtomicInteger();

    private final CodeGenerator codeGenerator = new DefaultCodeGenerator();
    private final TimeProvider timeProvider = new SystemTimeProvider();

    // ---------------------------------------------------------------- helpers

    private User createUser(String roleName, boolean mustChangePassword) {
        String username = "u" + COUNTER.incrementAndGet() + UUID.randomUUID().toString().substring(0, 6);
        Role role = roleRepository.findByName(roleName).orElseThrow();
        User user = new User();
        user.setUsername(username);
        user.setPassword(passwordEncoder.encode(PASSWORD));
        user.setEmail(username + "@eduapp.test");
        user.setRole(role);
        user.setMustChangePassword(mustChangePassword);
        return userRepository.save(user);
    }

    private User enableMfa(User user, String plainSecret) {
        user.setTotpSecret(totpSecretCipher.encrypt(plainSecret));
        user.setMfaEnabled(true);
        return userRepository.save(user);
    }

    private User reload(User user) {
        return userRepository.findByUsername(user.getUsername()).orElseThrow();
    }

    private String json(Object... kv) throws Exception {
        var node = objectMapper.createObjectNode();
        for (int i = 0; i < kv.length; i += 2) {
            node.put((String) kv[i], String.valueOf(kv[i + 1]));
        }
        return objectMapper.writeValueAsString(node);
    }

    private MvcResult login(String username, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/authenticate")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("username", username, "password", password))).andReturn();
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private String loginToken(User user) throws Exception {
        MvcResult r = login(user.getUsername(), PASSWORD);
        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        return body(r).get("token").asString();
    }

    private String validCode(String secret) throws Exception {
        long bucket = Math.floorDiv(timeProvider.getTime(), 30);
        return codeGenerator.generate(secret, bucket);
    }

    private String wrongCode(String secret) throws Exception {
        // the verifier accepts the previous, current and next 30s window, so pick a code that is none of them
        long bucket = Math.floorDiv(timeProvider.getTime(), 30);
        for (String candidate : new String[]{"000000", "111111", "222222"}) {
            boolean clash = false;
            for (long b = bucket - 1; b <= bucket + 1; b++) {
                if (candidate.equals(codeGenerator.generate(secret, b))) clash = true;
            }
            if (!clash) return candidate;
        }
        throw new IllegalStateException("no safe wrong code found");
    }

    private MvcResult verify(String mfaToken, String code) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/mfa/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("mfaToken", mfaToken, "code", code))).andReturn();
    }

    private String errorCode(MvcResult r) throws Exception {
        return body(r).get("code").asString();
    }

    // ---------------------------------------------------------------- 1. password rules

    @Test
    @DisplayName("1. must-change-password user: login works, other endpoints -> 403 PASSWORD_CHANGE_REQUIRED")
    void mustChangePasswordBlocksEverythingExceptChange() throws Exception {
        User user = createUser("ADMIN", true);
        MvcResult r = login(user.getUsername(), PASSWORD);

        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        assertThat(body(r).get("mustChangePassword").asBoolean()).isTrue();
        String token = body(r).get("token").asString();

        MvcResult blocked = mockMvc.perform(get("/api/v1/users/" + user.getUuid())
                .header("Authorization", "Bearer " + token)).andReturn();
        assertThat(blocked.getResponse().getStatus()).isEqualTo(403);
        assertThat(errorCode(blocked)).isEqualTo("PASSWORD_CHANGE_REQUIRED");
    }

    @Test
    @DisplayName("2. change password: same password -> 400, weak -> 400, good -> 204 and old one stops working")
    void changePasswordRules() throws Exception {
        User user = createUser("ADMIN", true);
        String token = loginToken(user);
        String url = "/api/v1/users/" + user.getUuid() + "/password";

        assertThat(mockMvc.perform(put(url).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("oldPassword", PASSWORD, "newPassword", PASSWORD)))
                .andReturn().getResponse().getStatus()).isEqualTo(400);

        assertThat(mockMvc.perform(put(url).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("oldPassword", PASSWORD, "newPassword", "weak")))
                .andReturn().getResponse().getStatus()).isEqualTo(400);

        assertThat(mockMvc.perform(put(url).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("oldPassword", PASSWORD, "newPassword", "New!Pass456")))
                .andReturn().getResponse().getStatus()).isEqualTo(204);

        assertThat(login(user.getUsername(), PASSWORD).getResponse().getStatus()).isEqualTo(401);
        assertThat(login(user.getUsername(), "New!Pass456").getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("3. a user cannot change ANOTHER user's password (IDOR)")
    void cannotChangeAnotherUsersPassword() throws Exception {
        User attacker = createUser("EMPLOYEE", false);
        User victim = createUser("EMPLOYEE", false);
        String token = loginToken(attacker);

        MvcResult r = mockMvc.perform(put("/api/v1/users/" + victim.getUuid() + "/password")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("oldPassword", PASSWORD, "newPassword", "New!Pass456"))).andReturn();

        assertThat(r.getResponse().getStatus()).isIn(403, 404);
        assertThat(login(victim.getUsername(), PASSWORD).getResponse().getStatus()).isEqualTo(200);   // unchanged
    }

    // ---------------------------------------------------------------- 2. authorization

    @Test
    @DisplayName("4. no token -> 401, garbage token -> 401, EMPLOYEE cannot create users or reset passwords -> 403")
    void authorizationBasics() throws Exception {
        assertThat(mockMvc.perform(get("/api/v1/teachers")).andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(mockMvc.perform(get("/api/v1/teachers").header("Authorization", "Bearer garbage"))
                .andReturn().getResponse().getStatus()).isEqualTo(401);

        User employee = createUser("EMPLOYEE", false);
        String token = loginToken(employee);
        User other = createUser("EMPLOYEE", false);

        assertThat(mockMvc.perform(post("/api/v1/users/" + other.getUuid() + "/reset-password")
                .header("Authorization", "Bearer " + token)).andReturn().getResponse().getStatus()).isEqualTo(403);
    }

    // ---------------------------------------------------------------- 3. lockout

    @Test
    @DisplayName("5. 5 wrong passwords lock the account: even the CORRECT password is then refused with ACCOUNT_LOCKED")
    void lockoutAfterFiveFailures() throws Exception {
        User user = createUser("EMPLOYEE", false);

        for (int i = 0; i < 5; i++) {
            MvcResult r = login(user.getUsername(), "Wrong!Pass999");
            assertThat(r.getResponse().getStatus()).isEqualTo(401);
            assertThat(errorCode(r)).isEqualTo("INVALID_CREDENTIALS");
        }

        MvcResult locked = login(user.getUsername(), PASSWORD);
        assertThat(locked.getResponse().getStatus()).isEqualTo(401);
        assertThat(errorCode(locked)).isEqualTo("ACCOUNT_LOCKED");
        assertThat(reload(user).getLockedUntil()).isAfter(Instant.now());
    }

    @Test
    @DisplayName("6. a successful login resets the failure counter (4 failures + success + 4 failures is NOT a lock)")
    void successResetsCounter() throws Exception {
        User user = createUser("EMPLOYEE", false);

        for (int i = 0; i < 4; i++) login(user.getUsername(), "Wrong!Pass999");
        assertThat(login(user.getUsername(), PASSWORD).getResponse().getStatus()).isEqualTo(200);
        for (int i = 0; i < 4; i++) login(user.getUsername(), "Wrong!Pass999");

        assertThat(login(user.getUsername(), PASSWORD).getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("7. lock expires: when lockedUntil is in the past the user can log in again")
    void lockExpires() throws Exception {
        User user = createUser("EMPLOYEE", false);
        user.setFailedLoginAttempts(5);
        user.setLockedUntil(Instant.now().minusSeconds(60));
        userRepository.save(user);

        assertThat(login(user.getUsername(), PASSWORD).getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("8. unknown username and wrong password give the SAME error (no user enumeration)")
    void noUserEnumeration() throws Exception {
        User user = createUser("EMPLOYEE", false);

        MvcResult unknown = login("ghost" + UUID.randomUUID().toString().substring(0, 8), PASSWORD);
        MvcResult wrongPass = login(user.getUsername(), "Wrong!Pass999");

        assertThat(unknown.getResponse().getStatus()).isEqualTo(wrongPass.getResponse().getStatus());
        assertThat(errorCode(unknown)).isEqualTo(errorCode(wrongPass));
        assertThat(body(unknown).get("description").asString()).isEqualTo(body(wrongPass).get("description").asString());
    }

    // ---------------------------------------------------------------- 4. MFA enrollment

    @Test
    @DisplayName("9. MFA enrollment: setup -> secret stored ENCRYPTED, still disabled; wrong code -> 400; right code -> 204; second setup -> 409")
    void mfaEnrollment() throws Exception {
        User user = createUser("EMPLOYEE", false);
        String token = loginToken(user);

        MvcResult setup = mockMvc.perform(post("/api/v1/mfa/setup").header("Authorization", "Bearer " + token)).andReturn();
        assertThat(setup.getResponse().getStatus()).isEqualTo(200);
        String secret = body(setup).get("secret").asString();
        assertThat(body(setup).get("qrCodeDataUri").asString()).startsWith("data:image/png;base64,");

        User afterSetup = reload(user);
        assertThat(afterSetup.isMfaEnabled()).isFalse();
        assertThat(afterSetup.getTotpSecret()).isNotNull().isNotEqualTo(secret).doesNotContain(secret);
        assertThat(totpSecretCipher.decrypt(afterSetup.getTotpSecret())).isEqualTo(secret);

        assertThat(mockMvc.perform(post("/api/v1/mfa/confirm").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json("code", wrongCode(secret))))
                .andReturn().getResponse().getStatus()).isEqualTo(400);
        assertThat(reload(user).isMfaEnabled()).isFalse();

        assertThat(mockMvc.perform(post("/api/v1/mfa/confirm").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json("code", "12ab56")))
                .andReturn().getResponse().getStatus()).isEqualTo(400);                 // not 6 digits

        assertThat(mockMvc.perform(post("/api/v1/mfa/confirm").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json("code", validCode(secret))))
                .andReturn().getResponse().getStatus()).isEqualTo(204);
        assertThat(reload(user).isMfaEnabled()).isTrue();

        assertThat(mockMvc.perform(post("/api/v1/mfa/setup").header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getStatus()).isEqualTo(409);                  // cannot replace the secret
        assertThat(totpSecretCipher.decrypt(reload(user).getTotpSecret())).isEqualTo(secret);
    }

    @Test
    @DisplayName("10. confirm without setup -> 400; MFA endpoints without token -> 401")
    void mfaEdgeCases() throws Exception {
        User user = createUser("EMPLOYEE", false);
        String token = loginToken(user);

        assertThat(mockMvc.perform(post("/api/v1/mfa/confirm").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json("code", "123456")))
                .andReturn().getResponse().getStatus()).isEqualTo(400);

        assertThat(mockMvc.perform(post("/api/v1/mfa/setup")).andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    // ---------------------------------------------------------------- 5. MFA login

    @Test
    @DisplayName("11. MFA login: step 1 gives NO access token; step 2 with a valid code gives a working JWT")
    void mfaLoginHappyPath() throws Exception {
        String secret = new DefaultSecretGenerator().generate();
        User user = enableMfa(createUser("EMPLOYEE", false), secret);

        MvcResult step1 = login(user.getUsername(), PASSWORD);
        assertThat(step1.getResponse().getStatus()).isEqualTo(200);
        assertThat(body(step1).get("mfaRequired").asBoolean()).isTrue();
        assertThat(body(step1).hasNonNull("token")).isFalse();      // null or absent: no access token yet
        String mfaToken = body(step1).get("mfaToken").asString();

        MvcResult step2 = verify(mfaToken, validCode(secret));
        assertThat(step2.getResponse().getStatus()).isEqualTo(200);
        assertThat(body(step2).get("mfaRequired").asBoolean()).isFalse();
        String accessToken = body(step2).get("token").asString();

        assertThat(mockMvc.perform(get("/api/v1/teachers").header("Authorization", "Bearer " + accessToken))
                .andReturn().getResponse().getStatus()).isNotEqualTo(401);
    }

    @Test
    @DisplayName("12. the temporary MFA token is useless as a normal Bearer token (all endpoints -> 401)")
    void mfaTokenCannotBeUsedAsAccessToken() throws Exception {
        String secret = new DefaultSecretGenerator().generate();
        User user = enableMfa(createUser("ADMIN", false), secret);
        String mfaToken = body(login(user.getUsername(), PASSWORD)).get("mfaToken").asString();

        assertThat(mockMvc.perform(get("/api/v1/users/" + user.getUuid()).header("Authorization", "Bearer " + mfaToken))
                .andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(mockMvc.perform(post("/api/v1/mfa/setup").header("Authorization", "Bearer " + mfaToken))
                .andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("13. a normal access token is NOT accepted by /auth/mfa/verify (token type is checked)")
    void accessTokenCannotBeUsedAsMfaToken() throws Exception {
        String secret = new DefaultSecretGenerator().generate();
        User user = createUser("EMPLOYEE", false);
        String accessToken = loginToken(user);
        enableMfa(user, secret);

        MvcResult r = verify(accessToken, validCode(secret));
        assertThat(r.getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("14. garbage / empty / missing fields on /auth/mfa/verify -> 401 or 400, never 500")
    void verifyRejectsGarbage() throws Exception {
        assertThat(verify("not.a.jwt", "123456").getResponse().getStatus()).isEqualTo(401);
        assertThat(verify("", "123456").getResponse().getStatus()).isEqualTo(400);
        assertThat(verify("x", "12345").getResponse().getStatus()).isEqualTo(400);           // 5 digits
        assertThat(verify("x", "abcdef").getResponse().getStatus()).isEqualTo(400);

        assertThat(mockMvc.perform(post("/api/v1/auth/mfa/verify").contentType(MediaType.APPLICATION_JSON)
                .content("{ this is not json")).andReturn().getResponse().getStatus()).isEqualTo(400);
        assertThat(mockMvc.perform(post("/api/v1/auth/mfa/verify").contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andReturn().getResponse().getStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName("15. wrong MFA codes count toward the SAME lockout; after 5 total even the right code is refused")
    void wrongMfaCodesLockTheAccount() throws Exception {
        String secret = new DefaultSecretGenerator().generate();
        User user = enableMfa(createUser("EMPLOYEE", false), secret);

        String mfaToken = body(login(user.getUsername(), PASSWORD)).get("mfaToken").asString();
        assertThat(reload(user).getFailedLoginAttempts()).isZero();       // step 1 alone must NOT reset/increase

        for (int i = 0; i < 5; i++) {
            MvcResult r = verify(mfaToken, wrongCode(secret));
            assertThat(r.getResponse().getStatus()).isEqualTo(401);
        }

        MvcResult afterLock = verify(mfaToken, validCode(secret));
        assertThat(afterLock.getResponse().getStatus()).isEqualTo(401);
        assertThat(errorCode(afterLock)).isEqualTo("ACCOUNT_LOCKED");

        MvcResult passwordLogin = login(user.getUsername(), PASSWORD);
        assertThat(errorCode(passwordLogin)).isEqualTo("ACCOUNT_LOCKED");
    }

    @Test
    @DisplayName("16. password step 1 does not reset the counter: 4 wrong MFA codes + new password login + 1 wrong code = LOCK")
    void passwordStepDoesNotResetCounterWhenMfaIsOn() throws Exception {
        String secret = new DefaultSecretGenerator().generate();
        User user = enableMfa(createUser("EMPLOYEE", false), secret);

        String mfaToken = body(login(user.getUsername(), PASSWORD)).get("mfaToken").asString();
        for (int i = 0; i < 4; i++) verify(mfaToken, wrongCode(secret));

        String freshMfaToken = body(login(user.getUsername(), PASSWORD)).get("mfaToken").asString();   // would reset if buggy
        verify(freshMfaToken, wrongCode(secret));                                                       // 5th failure

        MvcResult r = verify(freshMfaToken, validCode(secret));
        assertThat(errorCode(r)).isEqualTo("ACCOUNT_LOCKED");
    }

    @Test
    @DisplayName("17. a correct MFA login resets the counter")
    void correctMfaResetsCounter() throws Exception {
        String secret = new DefaultSecretGenerator().generate();
        User user = enableMfa(createUser("EMPLOYEE", false), secret);

        String mfaToken = body(login(user.getUsername(), PASSWORD)).get("mfaToken").asString();
        for (int i = 0; i < 3; i++) verify(mfaToken, wrongCode(secret));
        assertThat(reload(user).getFailedLoginAttempts()).isEqualTo(3);

        assertThat(verify(mfaToken, validCode(secret)).getResponse().getStatus()).isEqualTo(200);
        assertThat(reload(user).getFailedLoginAttempts()).isZero();
    }

    @Test
    @DisplayName("18. an MFA token of user A with the TOTP code of user B is refused (no cross-user mix-up)")
    void mfaTokenAndCodeMustBelongToSameUser() throws Exception {
        String secretA = new DefaultSecretGenerator().generate();
        String secretB = new DefaultSecretGenerator().generate();
        User a = enableMfa(createUser("EMPLOYEE", false), secretA);
        enableMfa(createUser("EMPLOYEE", false), secretB);

        String tokenOfA = body(login(a.getUsername(), PASSWORD)).get("mfaToken").asString();

        assertThat(verify(tokenOfA, validCode(secretB)).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("19. an MFA token for a user whose MFA was never enabled is refused")
    void mfaTokenForUserWithoutMfa() throws Exception {
        User user = createUser("EMPLOYEE", false);
        String forged = jwtService.generateMfaToken(user.getUsername());

        assertThat(verify(forged, "123456").getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("20. MFA user with mustChangePassword: step 2 token is still blocked everywhere except password change")
    void mfaPlusMustChangePassword() throws Exception {
        String secret = new DefaultSecretGenerator().generate();
        User user = createUser("ADMIN", true);
        enableMfa(user, secret);

        String mfaToken = body(login(user.getUsername(), PASSWORD)).get("mfaToken").asString();
        MvcResult step2 = verify(mfaToken, validCode(secret));
        assertThat(step2.getResponse().getStatus()).isEqualTo(200);
        assertThat(body(step2).get("mustChangePassword").asBoolean()).isTrue();

        MvcResult blocked = mockMvc.perform(get("/api/v1/users/" + user.getUuid())
                .header("Authorization", "Bearer " + body(step2).get("token").asString())).andReturn();
        assertThat(blocked.getResponse().getStatus()).isEqualTo(403);
        assertThat(errorCode(blocked)).isEqualTo("PASSWORD_CHANGE_REQUIRED");
    }
}
