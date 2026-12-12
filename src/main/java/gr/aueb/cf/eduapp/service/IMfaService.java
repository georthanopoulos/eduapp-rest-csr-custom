package gr.aueb.cf.eduapp.service;

import gr.aueb.cf.eduapp.dto.MfaSetupResponseDTO;

public interface IMfaService {

    MfaSetupResponseDTO setup(String username);

    void confirm(String username, String code);
}
