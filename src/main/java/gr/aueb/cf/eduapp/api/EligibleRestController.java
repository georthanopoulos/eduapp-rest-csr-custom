package gr.aueb.cf.eduapp.api;

import gr.aueb.cf.eduapp.dto.ErrorResponseDTO;
import gr.aueb.cf.eduapp.dto.JobStatusDTO;
import gr.aueb.cf.eduapp.service.IEligibleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/eligible")
@SecurityRequirement(name = "Bearer Authentication")
@RequiredArgsConstructor
public class EligibleRestController {

    private final IEligibleService eligibleService;

    // 1. Trigger the async report generation
    @Operation(
            summary = "Starts the generation of the eligible teachers report",
            description = "The report is generated asynchronously. Returns a jobId to poll with GET /report/{jobId}." +
                    " Requires the VIEW_TEACHER_REPORT authority."
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "202",
                    description = "Report generation started. The body contains the jobId."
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
                    description = "Missing VIEW_TEACHER_REPORT authority, or password change required first",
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
    @PostMapping("/report")
    public ResponseEntity<Map<String, String>> startReport() {
        String jobId = UUID.randomUUID().toString();
        eligibleService.generateReport(jobId);
        return ResponseEntity.accepted().body(Map.of("jobId", jobId));
    }

    // 2. Poll for the result
    @Operation(
            summary = "Gets the status or result of a report job",
            description = "Returns the job status and, when the job is finished, the report data." +
                    " Requires the VIEW_TEACHER_REPORT authority."
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Job found. The status shows whether the report is still in progress, finished or failed."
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
                    description = "Missing VIEW_TEACHER_REPORT authority, or password change required first",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponseDTO.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "No job with this id (empty response body)"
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
    @GetMapping("/report/{jobId}")
    public ResponseEntity<JobStatusDTO> getReport(@PathVariable String jobId) {
        JobStatusDTO status = eligibleService.getJobStatus(jobId);

        if (status == null) {
            return ResponseEntity.notFound().build();
        }

        return ResponseEntity.ok(status);
    }
}