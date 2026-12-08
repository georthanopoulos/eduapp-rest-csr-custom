package gr.aueb.cf.eduapp.validator;

import gr.aueb.cf.eduapp.core.exceptions.EntityNotFoundException;
import gr.aueb.cf.eduapp.dto.TeacherReadOnlyDTO;
import gr.aueb.cf.eduapp.dto.TeacherUpdateDTO;
import gr.aueb.cf.eduapp.service.ITeacherService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.validation.Errors;

import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class TeacherEditValidator {

    private final ITeacherService teacherService;

    public void validate(UUID uuid, TeacherUpdateDTO teacherUpdateDTO, Errors errors)
            throws EntityNotFoundException {

        TeacherReadOnlyDTO readOnlyDTO = teacherService.getTeacherByUUIDDeletedFalse(uuid);

        if (!readOnlyDTO.vat().equals(teacherUpdateDTO.vat())) {
            if (teacherService.isTeacherExists(teacherUpdateDTO.vat())) {
                log.warn("Update failed. Teacher with this vat already exists");
                errors.rejectValue("vat", "teacher.vat.exists", "Teacher with this vat already exists");
            }
        }
    }
}
