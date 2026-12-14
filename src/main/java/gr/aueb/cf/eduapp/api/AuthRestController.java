package gr.aueb.cf.eduapp.api;

import gr.aueb.cf.eduapp.authentication.AuthenticationService;
import gr.aueb.cf.eduapp.core.exceptions.ValidationException;
import gr.aueb.cf.eduapp.dto.AuthenticationRequestDTO;
import gr.aueb.cf.eduapp.dto.AuthenticationResponseDTO;
import gr.aueb.cf.eduapp.dto.ErrorResponseDTO;
import gr.aueb.cf.eduapp.dto.MfaVerifyRequestDTO;
import gr.aueb.cf.eduapp.dto.ValidationErrorResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthRestController {

    private final AuthenticationService authenticationService;

    @Operation(
            summary = "Authenticates a user (step 1 of login)",
            description = "Checks username and password. If the user has no MFA, the response contains the access token." +
                    " If MFA is enabled, the response has mfaRequired=true, no access token and a short-lived mfaToken" +
                    " that must be sent to /mfa/verify together with the 6-digit code."
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Login successful (access token), or MFA code required (mfaRequired=true and mfaToken)"
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Validation error (e.g. missing fields, username longer than 20 or password longer than 72 characters)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(oneOf = {ValidationErrorResponseDTO.class, ErrorResponseDTO.class})
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "Invalid credentials (INVALID_CREDENTIALS) or account temporarily locked after repeated failures (ACCOUNT_LOCKED)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponseDTO.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "500",
                    description = "Unexpected server error",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponseDTO.class)
                    )
            )
    })
    @PostMapping("/authenticate")
    public ResponseEntity<AuthenticationResponseDTO> authenticate(
            @Valid @RequestBody AuthenticationRequestDTO dto,
            BindingResult bindingResult) throws ValidationException {

        if (bindingResult.hasErrors()) {
            throw new ValidationException("Authentication", "Invalid credentials data", bindingResult);
        }

        AuthenticationResponseDTO responseDTO = authenticationService.authenticate(dto);
        return ResponseEntity.ok(responseDTO);
    }

    @Operation(
            summary = "Completes a login that requires MFA (step 2 of login)",
            description = "Verifies the mfaToken from /authenticate and the 6-digit code from the authenticator app." +
                    " Returns the access token. Wrong codes count toward the same account lockout as wrong passwords."
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "MFA verified, access token returned"
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Validation error (mfaToken is required, code must be exactly 6 digits)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(oneOf = {ValidationErrorResponseDTO.class, ErrorResponseDTO.class})
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "Invalid or expired MFA token, wrong code (INVALID_CREDENTIALS), or account locked (ACCOUNT_LOCKED)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponseDTO.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "500",
                    description = "Unexpected server error",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponseDTO.class)
                    )
            )
    })
    @PostMapping("/mfa/verify")
    public ResponseEntity<AuthenticationResponseDTO> verifyMfa(
            @Valid @RequestBody MfaVerifyRequestDTO dto,
            BindingResult bindingResult) throws ValidationException {

        if (bindingResult.hasErrors()) {
            throw new ValidationException("MFA", "Invalid MFA verification data", bindingResult);
        }

        AuthenticationResponseDTO responseDTO = authenticationService.verifyMfa(dto);
        return ResponseEntity.ok(responseDTO);
    }
}