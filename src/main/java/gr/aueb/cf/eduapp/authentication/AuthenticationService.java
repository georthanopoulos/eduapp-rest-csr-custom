package gr.aueb.cf.eduapp.authentication;

import dev.samstevens.totp.code.CodeVerifier;
import gr.aueb.cf.eduapp.dto.AuthenticationRequestDTO;
import gr.aueb.cf.eduapp.dto.AuthenticationResponseDTO;
import gr.aueb.cf.eduapp.dto.MfaVerifyRequestDTO;
import gr.aueb.cf.eduapp.model.User;
import gr.aueb.cf.eduapp.repository.UserRepository;
import gr.aueb.cf.eduapp.service.IUserService;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthenticationService {

    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final IUserService userService;
    private final UserRepository userRepository;
    private final TotpSecretCipher totpSecretCipher;
    private final CodeVerifier codeVerifier;

    public AuthenticationResponseDTO authenticate(AuthenticationRequestDTO dto) {

        Authentication authentication;

        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(dto.username(), dto.password()));
        } catch (BadCredentialsException e) {
            userService.recordFailedLogin(dto.username());
            throw e;
        }

        User user = (User) authentication.getPrincipal();

        if (user.isMfaEnabled()) {
            String mfaToken = jwtService.generateMfaToken(authentication.getName());

            log.info("MFA required for user with uuid={}", user.getUuid());

            return new AuthenticationResponseDTO(
                    null, user.isMustChangePassword(), user.getUuid().toString(), true, mfaToken);
        }

        userService.resetFailedLogins(dto.username());

        String token = jwtService.generateToken(authentication.getName(), user.getRole().getName());

        log.info("The login for the user with uuid={} was successful", user.getUuid());
        return new AuthenticationResponseDTO(token, user.isMustChangePassword(), user.getUuid().toString(), false, null);
    }

    public AuthenticationResponseDTO verifyMfa(MfaVerifyRequestDTO dto) {

        String username;

        try {
            if (!jwtService.isMfaToken(dto.mfaToken())) {
                throw new BadCredentialsException("Invalid MFA token");
            }
            username = jwtService.extractSubject(dto.mfaToken());
        } catch (JwtException | IllegalArgumentException e) {
            throw new BadCredentialsException("Invalid or expired MFA token", e);
        }

        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new BadCredentialsException("Invalid MFA token"));

        if (!user.isAccountNonLocked()) {
            throw new LockedException("User account is locked");
        }

        if (!user.isMfaEnabled() || user.getTotpSecret() == null) {
            throw new BadCredentialsException("Invalid MFA token");
        }

        String secret = totpSecretCipher.decrypt(user.getTotpSecret());

        if (!codeVerifier.isValidCode(secret, dto.code())) {
            userService.recordFailedLogin(username);
            throw new BadCredentialsException("Invalid MFA code");
        }

        userService.resetFailedLogins(username);

        String token = jwtService.generateToken(username, user.getRole().getName());

        log.info("The MFA login for the user with uuid={} was successful", user.getUuid());
        return new AuthenticationResponseDTO(token, user.isMustChangePassword(), user.getUuid().toString(), false, null);
    }
}
