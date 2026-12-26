package com.example.redTiggerBff.controller;



import com.example.redTiggerBff.entity.Member;
import com.example.redTiggerBff.model.RegisterRequest;
import com.example.redTiggerBff.services.MembershipService;
import com.example.redTiggerBff.services.RegistrationOtpService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.exc.InvalidFormatException;

import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/membership")
@RequiredArgsConstructor
public class MembershipController {

    private final MembershipService service;
    private final RegistrationOtpService registrationOtpService;

    public record RegistrationOtpRequest(
            @NotBlank @Email @Size(max = 150) String email) {}

    @CrossOrigin
    @PostMapping("/registration-otp")
    public Map<String, String> sendRegistrationOtp(@Valid @RequestBody RegistrationOtpRequest request) {
        registrationOtpService.sendRegistrationOtp(request.email());
        return Map.of("message", "Registration code sent to "
                + request.email().trim().toLowerCase(Locale.ROOT));
    }

    @CrossOrigin
    @PostMapping("/memberRegistration")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> memberRegistration(@Valid @RequestBody RegisterRequest registerRequest) {
        Member m = service.register(registerRequest);
        return Map.of(
                "memberId", m.getMemberId(),
                "status", m.getStatus(),
                "feePaymentStatus", m.getFeePaymentStatus(),
                "annualFeeEur", m.getAnnualFeeEur());
    }

    public record VerifyRegistrationOtpRequest(
            @NotBlank @Email @Size(max = 150) String email,
            @NotBlank
            @jakarta.validation.constraints.Pattern(regexp = "[0-9]{6}")
            String otp
    ) {}

    @CrossOrigin
    @PostMapping("/verify-registration-otp")
    public Map<String, Object> verifyRegistrationOtp(
            @Valid @RequestBody VerifyRegistrationOtpRequest request) {

        registrationOtpService.verifyRegistrationOtp(
                request.email(),
                request.otp()
        );

        return Map.of(
                "verified", true,
                "message", "Email verified successfully"
        );
    }
@CrossOrigin
    @GetMapping("/payment/status")
    public ResponseEntity<Member> getPaymentStatus(
            @RequestParam String email) {

        return ResponseEntity.ok(
                service.getPaymentStatus(email)
        );
    }
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleResponseStatusException(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode())
                .body(Map.of("message", String.valueOf(e.getReason())));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidationException(MethodArgumentNotValidException e) {
        Map<String, String> errors = e.getBindingResult().getFieldErrors().stream()
                .collect(Collectors.toMap(
                        FieldError::getField,
                        error -> error.getDefaultMessage() == null ? "Invalid value" : error.getDefaultMessage(),
                        (first, ignored) -> first,
                        TreeMap::new));
        return ResponseEntity.badRequest().body(Map.of(
                "message", "Registration request validation failed",
                "errors", errors));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> handleUnreadableRequest(HttpMessageNotReadableException e) {
        Throwable cause = e.getMostSpecificCause();
        if (cause instanceof InvalidFormatException invalidFormat) {
            Class<?> targetType = invalidFormat.getTargetType();
            if (targetType != null && targetType.isEnum()) {
                String allowedValues = java.util.Arrays.stream(targetType.getEnumConstants())
                        .map(String::valueOf)
                        .collect(Collectors.joining(", "));
                return ResponseEntity.badRequest().body(Map.of(
                        "message", "Invalid enum value. Allowed values: " + allowedValues));
            }
            if (targetType != null && targetType.getSimpleName().equals("LocalDate")) {
                return ResponseEntity.badRequest().body(Map.of(
                        "message", "Invalid dateOfBirth. Use the YYYY-MM-DD format, for example 1995-04-15."));
            }
            if (targetType != null) {
                return ResponseEntity.badRequest().body(Map.of(
                        "message", "Invalid JSON field type. Expected " + targetType.getSimpleName() + "."));
            }
        }
        return ResponseEntity.badRequest().body(Map.of(
                "message", "Malformed JSON or invalid field value. Check quotation marks, commas, date format, "
                        + "enum values, and field types."));
    }
}
