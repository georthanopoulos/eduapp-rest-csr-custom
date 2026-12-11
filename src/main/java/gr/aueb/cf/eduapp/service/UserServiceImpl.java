package gr.aueb.cf.eduapp.service;

import gr.aueb.cf.eduapp.core.PasswordGenerator;
import gr.aueb.cf.eduapp.core.enums.AuditAction;
import gr.aueb.cf.eduapp.core.events.PasswordChangedEvent;
import gr.aueb.cf.eduapp.core.events.TemporaryPasswordIssuedEvent;
import gr.aueb.cf.eduapp.core.exceptions.EntityAlreadyExistsException;
import gr.aueb.cf.eduapp.core.exceptions.EntityInvalidArgumentException;
import gr.aueb.cf.eduapp.core.exceptions.EntityNotFoundException;
import gr.aueb.cf.eduapp.dto.PasswordUpdateDTO;
import gr.aueb.cf.eduapp.dto.UserInsertDTO;
import gr.aueb.cf.eduapp.dto.UserReadOnlyDTO;
import gr.aueb.cf.eduapp.mapper.Mapper;
import gr.aueb.cf.eduapp.model.AuditLog;
import gr.aueb.cf.eduapp.model.Role;
import gr.aueb.cf.eduapp.model.User;
import gr.aueb.cf.eduapp.repository.AuditLogRepository;
import gr.aueb.cf.eduapp.repository.RoleRepository;
import gr.aueb.cf.eduapp.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class UserServiceImpl implements IUserService {

    private final UserRepository userRepository;
    private final Mapper mapper;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordGenerator passwordGenerator;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditLogRepository auditLogRepository;

    @Value("${app.security.temporary-password-validity-hours}")
    private long temporaryPasswordValidityHours;

    @Value("${app.security.max-unsuccessful-attempts}")
    private int maxUnsuccessfulAttempts;

    @Value("${app.security.lock-duration-in-mins}")
    private int lockDurationInMins;

    @Override
    @Transactional(rollbackFor = {EntityAlreadyExistsException.class, EntityInvalidArgumentException.class})
    public UserReadOnlyDTO saveUser(UserInsertDTO userInsertDTO)
            throws EntityAlreadyExistsException, EntityInvalidArgumentException {

        if (userRepository.existsByUsername(userInsertDTO.username())) {
            throw new EntityAlreadyExistsException("User", "User with this username already exists");
        }

        if (userRepository.existsByEmail(userInsertDTO.email())) {
            throw new EntityAlreadyExistsException("User", "User with this email already exists");
        }

        User user = mapper.mapToUserEntity(userInsertDTO);

        Role role = roleRepository.findById(userInsertDTO.roleId())
                .orElseThrow(() -> new EntityInvalidArgumentException("Role", "Role with id=" + userInsertDTO.roleId() + " does not exist"));
        role.addUser(user);

        issueTemporaryPassword(user);

        userRepository.save(user);
        log.info("User with uuid={} saved successfully.", user.getUuid());

        return mapper.mapToUserReadOnlyDTO(user);
    }

    @Override
    @PreAuthorize("hasAuthority('VIEW_USER')")
    @Transactional(readOnly = true)
    public UserReadOnlyDTO getUserByUUID(UUID uuid) throws EntityNotFoundException {

        User user = userRepository.findByUuid(uuid)
                .orElseThrow(() -> new EntityNotFoundException("User", "User with uuid=" + uuid + " not found"));

        log.debug("User with uuid={} found successfully", uuid);
        return mapper.mapToUserReadOnlyDTO(user);
    }

    @Override
    @PreAuthorize("hasAuthority('VIEW_USER')")
    @Transactional(readOnly = true)
    public UserReadOnlyDTO getUserByUUIDDeletedFalse(UUID uuid) throws EntityNotFoundException {

        User user = userRepository.findByUuidAndDeletedFalse(uuid)
                .orElseThrow(() -> new EntityNotFoundException("User", "User with uuid=" + uuid + " not found"));

        log.debug("Active user with uuid={} found successfully", uuid);
        return mapper.mapToUserReadOnlyDTO(user);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByUsername(String username) {
        return userRepository.existsByUsername(username);
    }

    @Override
    @PreAuthorize("@securityService.isOwnUserProfile(#uuid, authentication)")
    @Transactional(rollbackFor = EntityInvalidArgumentException.class)
    public void changePassword(UUID uuid, PasswordUpdateDTO dto)
            throws EntityNotFoundException, EntityInvalidArgumentException {

        User ownUser = getAuthenticatedUser();

        User user = userRepository.findByUuid(uuid)
                .orElseThrow(() -> new EntityNotFoundException("User", "User with uuid=" + uuid + " not found"));

        if (!passwordEncoder.matches(dto.oldPassword(), user.getPassword())) {                 // Always "matches" -> NEVER "equals" as the password is BCrypted (one-way hashed) and there is no way to be decoded!!! SOS!
            throw new EntityInvalidArgumentException("Password", "Old password is incorrect");   // the command -> passwordEncoder.matches(plainText, hashedText) gets the dto.oldpassword() re-hashes it using the same algorithm and compares it with the already hashed user.getPassword(). If they match, the initial password(old) is right!
        }

        if (dto.newPassword().equals(dto.oldPassword())) {
            throw new EntityInvalidArgumentException("Password", "New password must be different from the old one");
        }

        user.setPassword(passwordEncoder.encode(dto.newPassword()));
        user.setMustChangePassword(false);
        user.setTemporaryPasswordExpiresAt(null);

        userRepository.save(user);
        auditLogRepository.save(new AuditLog(ownUser.getUuid(), AuditAction.PASSWORD_CHANGED, uuid));

        eventPublisher.publishEvent(new PasswordChangedEvent(user.getEmail(), user.getUsername()));

        log.info("Password changed successfully for user with uuid={}", uuid);
    }

    @Override
    @PreAuthorize("hasAuthority('RESET_USER_PASSWORD')")
    @Transactional(rollbackFor = EntityNotFoundException.class)
    public void resetPassword(UUID uuid)
            throws EntityNotFoundException {

        User actor = getAuthenticatedUser();

        User user = userRepository.findByUuid(uuid)
                .orElseThrow(() -> new EntityNotFoundException("User", "User with uuid=" + uuid + " not found"));

        issueTemporaryPassword(user);

        userRepository.save(user);
        auditLogRepository.save(new AuditLog(actor.getUuid(), AuditAction.RESET_USER_PASSWORD, uuid));

        log.info("Password reset successfully for user with uuid={}", user.getUuid());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByEmail(String email) {
        return userRepository.existsByEmail(email);
    }

    @Override
    @Transactional
    public void recordFailedLogin(String username) {

        userRepository.findByUsername(username).ifPresent(user -> {

            user.setFailedLoginAttempts(user.getFailedLoginAttempts() + 1);

            if (user.getFailedLoginAttempts() >= maxUnsuccessfulAttempts) {
                user.setLockedUntil(Instant.now().plus(lockDurationInMins, ChronoUnit.MINUTES));
                user.setFailedLoginAttempts(0);
                log.warn("User with uuid={} locked for {} minutes after repeated failed logins", user.getUuid(), lockDurationInMins);
            }

            userRepository.save(user);
        });
    }

    @Override
    @Transactional
    public void resetFailedLogins(String username) {

        userRepository.findByUsername(username).ifPresent(user -> {

            user.setFailedLoginAttempts(0);
            user.setLockedUntil(null);
            userRepository.save(user);
        });
    }

    private void issueTemporaryPassword(User user) {

        String temporaryPassword = passwordGenerator.generateSecurePassword();
        user.setPassword(passwordEncoder.encode(temporaryPassword));
        user.setMustChangePassword(true);

        Instant expiresAt = Instant.now().plus(temporaryPasswordValidityHours, ChronoUnit.HOURS);
        user.setTemporaryPasswordExpiresAt(expiresAt);

        eventPublisher.publishEvent(new TemporaryPasswordIssuedEvent(
                user.getEmail(),
                user.getUsername(),
                temporaryPassword,
                expiresAt
        ));
    }

    private User getAuthenticatedUser() {

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (!(authentication != null && authentication.getPrincipal() instanceof User user)) {
            throw new IllegalStateException("Authenticated principal is not a User");
        }

        return user;
    }
}
