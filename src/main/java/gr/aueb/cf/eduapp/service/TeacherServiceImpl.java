package gr.aueb.cf.eduapp.service;

import gr.aueb.cf.eduapp.core.enums.AllowedFileType;
import gr.aueb.cf.eduapp.core.enums.RoleName;
import gr.aueb.cf.eduapp.core.exceptions.EntityAlreadyExistsException;
import gr.aueb.cf.eduapp.core.exceptions.EntityInvalidArgumentException;
import gr.aueb.cf.eduapp.core.exceptions.EntityNotFoundException;
import gr.aueb.cf.eduapp.core.exceptions.FileUploadException;
import gr.aueb.cf.eduapp.core.exceptions.InvalidFileException;
import gr.aueb.cf.eduapp.core.exceptions.ServerConfigurationException;
import gr.aueb.cf.eduapp.core.filters.TeacherFilters;
import gr.aueb.cf.eduapp.dto.TeacherInsertDTO;
import gr.aueb.cf.eduapp.dto.TeacherReadOnlyDTO;
import gr.aueb.cf.eduapp.dto.TeacherUpdateDTO;
import gr.aueb.cf.eduapp.mapper.Mapper;
import gr.aueb.cf.eduapp.model.Attachment;
import gr.aueb.cf.eduapp.model.PersonalInfo;
import gr.aueb.cf.eduapp.model.Region;
import gr.aueb.cf.eduapp.model.Role;
import gr.aueb.cf.eduapp.model.Teacher;
import gr.aueb.cf.eduapp.model.User;
import gr.aueb.cf.eduapp.repository.PersonalInfoRepository;
import gr.aueb.cf.eduapp.repository.RegionRepository;
import gr.aueb.cf.eduapp.repository.RoleRepository;
import gr.aueb.cf.eduapp.repository.TeacherRepository;
import gr.aueb.cf.eduapp.repository.UserRepository;
import gr.aueb.cf.eduapp.specification.TeacherSpecification;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.tika.Tika;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service                        // IoC Container
@RequiredArgsConstructor        // DI
@Slf4j                          // Logger
public class TeacherServiceImpl implements ITeacherService {

    private final TeacherRepository teacherRepository;
    private final RegionRepository regionRepository;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PersonalInfoRepository personalInfoRepository;
    private final Mapper mapper;
    private final PasswordEncoder passwordEncoder;
    private static final Tika TIKA = new Tika();                // detects the real file type from its content, not from the filename or Content-Type

    @Value("${file.upload.dir}")
    private String uploadDir;

    @Override
    @Transactional(rollbackFor = {EntityAlreadyExistsException.class, EntityInvalidArgumentException.class, ServerConfigurationException.class})
    public TeacherReadOnlyDTO saveTeacher(TeacherInsertDTO dto)
            throws EntityAlreadyExistsException, EntityInvalidArgumentException, ServerConfigurationException {

        if (dto.vat() != null && teacherRepository.existsByVat(dto.vat())) {
            throw new EntityAlreadyExistsException("Teacher", "Teacher with this vat already exists");
        }
        if (personalInfoRepository.existsByAmka(dto.personalInfoInsertDTO().amka())) {
            throw new EntityAlreadyExistsException("AMKA", "User with this AMKA already exists");
        }

        if (userRepository.existsByUsername(dto.teacherUserInsertDTO().username())) {
            throw new EntityAlreadyExistsException("Username", "User with this username already exists");
        }

        if (userRepository.existsByEmail(dto.teacherUserInsertDTO().email())) {
            throw new EntityAlreadyExistsException("Email", "User with this email already exists");
        }

        if (personalInfoRepository.existsByIdentityNumber(dto.personalInfoInsertDTO().identityNumber())) {
            throw new EntityAlreadyExistsException("IdentityNumber", "User with this identity number already exists");
        }

        Region region = regionRepository.findById(dto.regionId())
                .orElseThrow(() -> new EntityInvalidArgumentException("Region", "Region id=" + dto.regionId() + " invalid"));

        Role role = roleRepository.findByName(RoleName.TEACHER.name())      // name() -> returns the actual roleName "TEACHER"
                .orElseThrow(() -> new ServerConfigurationException("Role", "Role '%s' not found in database. Check that the Flyway migrations in db/migration have been applied.".formatted(RoleName.TEACHER.name())));

        Teacher teacher = mapper.mapToTeacherEntity(dto);

        User user = teacher.getUser();
        user.setPassword(passwordEncoder.encode(dto.teacherUserInsertDTO().password()));

        region.addTeacher(teacher);

        role.addUser(user);

        teacherRepository.save(teacher);        // saved teacher

        log.info("Teacher with uuid={} saved successfully.", teacher.getUuid());
        return mapper.mapToTeacherReadOnlyDTO(teacher);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByVat(String vat) {
        return teacherRepository.existsByVat(vat);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByAmka(String amka) {
        return personalInfoRepository.existsByAmka(amka);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByIdentityNumber(String identityNumber) {
        return personalInfoRepository.existsByIdentityNumber(identityNumber);
    }

    @Override
    @PreAuthorize("hasAuthority('EDIT_TEACHER')")
    @Transactional(rollbackFor = {EntityNotFoundException.class, EntityAlreadyExistsException.class, EntityInvalidArgumentException.class})
    public TeacherReadOnlyDTO updateTeacher(UUID uuid, TeacherUpdateDTO dto)
            throws EntityNotFoundException, EntityAlreadyExistsException, EntityInvalidArgumentException {

        Teacher teacher = teacherRepository.findByUuid(uuid)
                .orElseThrow(() -> new EntityNotFoundException("Teacher", "Teacher with uuid=" + uuid + " not found"));

        if (!teacher.getVat().equals(dto.vat())) {
            if (teacherRepository.existsByVat(dto.vat())) {
                throw new EntityAlreadyExistsException("Teacher", "Teacher with this vat already exists");
            }
        }

        if (!teacher.getPersonalInfo().getIdentityNumber().equals(dto.personalInfoUpdateDTO().identityNumber()) &&
                personalInfoRepository.existsByIdentityNumber(dto.personalInfoUpdateDTO().identityNumber())) {
            throw new EntityAlreadyExistsException("Teacher", "Teacher with this identity number already exists");
        }

        mapper.updateTeacherFromDTO(teacher, dto);

        Long currentRegionId = teacher.getRegion() != null ? teacher.getRegion().getId() : null;

        if (!Objects.equals(dto.regionId(), currentRegionId)) {

            Region region = regionRepository.findById(dto.regionId())
                    .orElseThrow(() -> new EntityInvalidArgumentException("Region", "Region id=" + dto.regionId() + " invalid"));

            Region oldRegion = teacher.getRegion();

            if (oldRegion != null) {
                oldRegion.removeTeacher(teacher);
            }
            region.addTeacher(teacher);
        }

        teacherRepository.save(teacher);

        log.info("Teacher with uuid={} updated successfully", uuid);
        return mapper.mapToTeacherReadOnlyDTO(teacher);
    }

    @Override
    @PreAuthorize("hasAuthority('DELETE_TEACHER')")
    @Transactional(rollbackFor = EntityNotFoundException.class)
    public TeacherReadOnlyDTO deleteTeacherByUUID(UUID uuid) throws EntityNotFoundException {

        Teacher teacher = teacherRepository.findByUuidAndDeletedFalse(uuid)
                .orElseThrow(() -> new EntityNotFoundException("Teacher", "Teacher with uuid=" + uuid + " not found"));

        teacher.softDelete();
        teacher.getPersonalInfo().softDelete();
        teacher.getUser().softDelete();

        log.info("Teacher with uuid={} deleted successfully", uuid);
        return mapper.mapToTeacherReadOnlyDTO(teacher);
    }

    @Override
    @PreAuthorize("hasAuthority('VIEW_TEACHER') or (hasAuthority('VIEW_ONLY_TEACHER') and @securityService.isOwnTeacherProfile(#uuid, authentication))")
    @Transactional(readOnly = true)
    public TeacherReadOnlyDTO getTeacherByUUIDDeletedFalse(UUID uuid) throws EntityNotFoundException {

        Teacher teacher = teacherRepository.findByUuidAndDeletedFalse(uuid)
                .orElseThrow(() -> new EntityNotFoundException("Teacher", "Teacher with uuid=" + uuid + " not found"));
        log.debug("Get non-deleted teacher by uuid={} returned successfully", uuid);
        return mapper.mapToTeacherReadOnlyDTO(teacher);
    }

    @Override
    @Transactional(rollbackFor = EntityNotFoundException.class)
    @PreAuthorize("hasAuthority('UPLOAD_OWN_AMKA_FILE') and @securityService.isOwnTeacherProfile(#uuid, authentication)")
    public void saveAmkaFile(UUID uuid, MultipartFile amkaFile)
            throws FileUploadException, EntityNotFoundException, InvalidFileException {

        if (amkaFile.isEmpty()) {
            throw new InvalidFileException("TeacherAmka", "The uploaded file is empty");
        }

        try {

            Teacher teacher = teacherRepository.findByUuid(uuid).orElseThrow(()
                    -> new EntityNotFoundException("Teacher", "Teacher with uuid=" + uuid + " not found"));   // fail-test

            PersonalInfo personalInfo = teacher.getPersonalInfo();

            String originalFilename = amkaFile.getOriginalFilename();
            String contentType = TIKA.detect(amkaFile.getBytes());

            AllowedFileType allowedFileType = AllowedFileType.getByContentType(contentType)
                    .orElseThrow(() -> new InvalidFileException("TeacherAmka", "The file type is not supported. " +
                            "Please upload a valid amka-file in pdf, png or jpg format"));

            String savedName = UUID.randomUUID() + allowedFileType.getExtension();
            Path filePath = Path.of(uploadDir).resolve(savedName);

            Path oldFilePath = personalInfo.getAmkaFile() != null               // Keeping the old file path before replacing it (null if there is none)
                    ? Path.of(personalInfo.getAmkaFile().getFilePath())
                    : null;

            Files.createDirectories(filePath.getParent());       // Writes the new file and registers its cleanup immediately
            amkaFile.transferTo(filePath);                    // safe for large files, more efficient
            registerFileCleanup(filePath, oldFilePath);

            Attachment attachment = new Attachment();                       // Updating the database
            attachment.setFilename(originalFilename);
            attachment.setSavedName(savedName);
            attachment.setFilePath(filePath.toString());
            attachment.setContentType(contentType);
            attachment.setExtension(allowedFileType.getExtension());

            if (personalInfo.getAmkaFile() != null) {
                personalInfo.removeAmkaFile();                          // orphanRemoval handles DB deletion
            }
            personalInfo.addAmkaFile(attachment);
            teacherRepository.save(teacher);
            log.info("Attachment for teacher with uuid={} saved", uuid);
        } catch (IOException e) {
            throw new FileUploadException("TeacherAmka", "Error saving attachment for teacher with uuid=" + uuid, e);
        }
    }

    @Override
    @PreAuthorize("hasAuthority('VIEW_TEACHERS')")
    @Transactional(readOnly = true)
    public Page<TeacherReadOnlyDTO> getTeachersPaginatedFiltered(Pageable pageable, TeacherFilters filters)
            throws EntityNotFoundException {

        if (filters.getUuid() != null) {
            Teacher teacher = teacherRepository.findByUuid(filters.getUuid())
                    .orElseThrow(() -> new EntityNotFoundException("Teacher", "Teacher with uuid=" + filters.getUuid() + " not found"));
            return singleResultPage(teacher, pageable);
        }

        if (filters.getVat() != null) {
            Teacher teacher = teacherRepository.findByVat(filters.getVat())
                    .orElseThrow(() -> new EntityNotFoundException("Teacher", "Teacher with this vat was not found"));
            return singleResultPage(teacher, pageable);
        }

        if (filters.getAmka() != null) {
            Teacher teacher = teacherRepository.findByPersonalInfo_Amka(filters.getAmka())
                    .orElseThrow(() -> new EntityNotFoundException("Teacher", "Teacher with this amka was not found"));
            return singleResultPage(teacher, pageable);
        }

        var filtered = teacherRepository.findAll(TeacherSpecification.build(filters), pageable);

        log.debug("Filtered and paginated teachers were returned successfully with page={} and size={}", pageable.getPageNumber(),
                pageable.getPageSize());
        return filtered.map(mapper::mapToTeacherReadOnlyDTO);
    }

    private Page<TeacherReadOnlyDTO> singleResultPage(Teacher teacher, Pageable pageable) {
        return new PageImpl<>(
                List.of(mapper.mapToTeacherReadOnlyDTO(teacher)),
                pageable,
                1
        );
    }

    /**
     * Runs when the transaction finishes:
     * - committed  -> the old file is no longer needed, delete it
     * - rolled back -> the new file is not referenced by the database, delete it
     */
    private void registerFileCleanup(Path newFile, Path oldFile) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                Path fileToDelete = (status == STATUS_COMMITTED) ? oldFile : newFile;
                if (fileToDelete == null) {
                    return;
                }
                try {
                    Files.deleteIfExists(fileToDelete);
                } catch (IOException e) {
                    log.warn("Could not delete file {}", fileToDelete, e);
                }
            }
        });
    }
}
