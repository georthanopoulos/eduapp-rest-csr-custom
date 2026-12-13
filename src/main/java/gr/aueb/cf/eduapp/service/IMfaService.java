package gr.aueb.cf.eduapp.service;

import gr.aueb.cf.eduapp.core.exceptions.EntityAlreadyExistsException;
import gr.aueb.cf.eduapp.core.exceptions.EntityInvalidArgumentException;
import gr.aueb.cf.eduapp.core.exceptions.EntityNotFoundException;
import gr.aueb.cf.eduapp.dto.MfaSetupResponseDTO;

public interface IMfaService {

    MfaSetupResponseDTO setup(String username)
            throws EntityNotFoundException, EntityAlreadyExistsException;

    void confirm(String username, String code)
            throws EntityNotFoundException,  EntityAlreadyExistsException, EntityInvalidArgumentException;
}
