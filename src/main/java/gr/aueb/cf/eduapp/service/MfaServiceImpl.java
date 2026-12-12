package gr.aueb.cf.eduapp.service;

import gr.aueb.cf.eduapp.dto.MfaSetupResponseDTO;
import org.springframework.stereotype.Service;

@Service
public class MfaServiceImpl implements IMfaService {


    @Override
    public MfaSetupResponseDTO setup(String username) {
        return null;
    }

    @Override
    public void confirm(String username, String code) {

    }
}
