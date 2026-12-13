package gr.aueb.cf.eduapp.api;

import gr.aueb.cf.eduapp.core.exceptions.EntityAlreadyExistsException;
import gr.aueb.cf.eduapp.core.exceptions.EntityInvalidArgumentException;
import gr.aueb.cf.eduapp.core.exceptions.EntityNotFoundException;
import gr.aueb.cf.eduapp.core.exceptions.ValidationException;
import gr.aueb.cf.eduapp.dto.ErrorResponseDTO;
import gr.aueb.cf.eduapp.dto.MfaConfirmRequestDTO;
import gr.aueb.cf.eduapp.dto.MfaSetupResponseDTO;
import gr.aueb.cf.eduapp.dto.ValidationErrorResponseDTO;
import gr.aueb.cf.eduapp.service.IMfaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/mfa")
@RequiredArgsConstructor
public class MfaRestController {

    private final IMfaService mfaService;


    @Operation(
            summary = "Starts MFA enrollment for the authenticated user",
            description = "Returns a new TOTP secret and a QR code (data URI) to scan with an authenticator app." +
                    " MFA is enabled only after /confirm."
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "MFA enrollment started. The secret is returned only this once; MFA is enabled after /confirm."
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "Missing, invalid or expired token",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponseDTO.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "403",
                    description = "Password change required first",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponseDTO.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "User not found",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponseDTO.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "409",
                    description = "MFA already enabled",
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
    @SecurityRequirement(name = "Bearer Authentication")
    @PostMapping("/setup")
    public ResponseEntity<MfaSetupResponseDTO> setup(
            Authentication authentication) throws EntityNotFoundException, EntityAlreadyExistsException {

        MfaSetupResponseDTO response = mfaService.setup(authentication.getName());     // getName() is the username derived from JWT

        return ResponseEntity.ok(response);   // HTTP 200
    }

    @Operation(
            summary = "Confirms MFA enrollment for the authenticated user",
            description = "Verifies the 6-digit code from the authenticator app against the pending TOTP secret" +
                    " and enables MFA. Requires a previous call to /setup."
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "204",
                    description = "MFA enabled"
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Validation error (code must be exactly 6 digits), invalid code, or enrollment not started",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(oneOf = {ValidationErrorResponseDTO.class, ErrorResponseDTO.class})
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "Missing, invalid or expired token",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponseDTO.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "403",
                    description = "Password change required first",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponseDTO.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "User not found",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponseDTO.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "409",
                    description = "MFA already enabled",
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
    @SecurityRequirement(name = "Bearer Authentication")
    @PostMapping("/confirm")
    public ResponseEntity<Void> confirm(
            @Valid @RequestBody MfaConfirmRequestDTO dto,
            BindingResult bindingResult, Authentication authentication)
            throws EntityNotFoundException, EntityAlreadyExistsException, EntityInvalidArgumentException,ValidationException {

        if (bindingResult.hasErrors()) {
            throw new ValidationException("Mfa", "Invalid MFA code data", bindingResult);
        }

        mfaService.confirm(authentication.getName(), dto.code());

        return ResponseEntity.noContent().build();   // HTTP 204
    }
}