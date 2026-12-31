package com.example.redTiggerBff.controller;

import com.example.redTiggerBff.entity.Event;
import com.example.redTiggerBff.entity.Member;
import com.example.redTiggerBff.services.EventService;
import com.example.redTiggerBff.services.RegistrationOtpService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import org.springframework.beans.factory.annotation.Value;

import java.security.Principal;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AuthController {

    public record EmailRequest(@NotBlank @Email @Size(max = 150) String email) {}
    public record VerifyOtp(
            @NotBlank @Email @Size(max = 150) String email,
            @NotBlank @Pattern(regexp = "[0-9]{6}") String otp) {}
    public record RoleChange(String role) {}
    public record Fee(int year) {}

    private final DynamoDbTable<Member> table;
    private final JwtEncoder jwtEncoder;
    private final EventService eventService;
    private final RegistrationOtpService registrationOtpService;

    @Value("${app.jwt.ttl-hours:8}")
    private long jwtTtlHours;
@CrossOrigin
    @PostMapping("/auth/send-otp")
    public Map<String, String> sendLoginOtp(@Valid @RequestBody EmailRequest request) {
        registrationOtpService.sendLoginOtp(request.email());
        return Map.of("message", "Login code sent to " + normalize(request.email()));
    }
@CrossOrigin
    @PostMapping("/auth/verify-otp")
    public Map<String, Object> verifyLoginOtp(@Valid @RequestBody VerifyOtp request) {
        Member m = registrationOtpService.verifyLoginOtp(request.email(), request.otp());
        return session(m);
    }
@CrossOrigin
    @GetMapping("/members/me")
    public Map<String, Object> me(Principal principal) {
        return profile(require(principal.getName()));
    }
@CrossOrigin
    @GetMapping("/admin/applications")
    public List<Map<String, Object>> applications() {
        return table.scan().items().stream()
                .filter(m -> m.getStreet() != null)   // skips the seeded admin
                .map(this::application).toList();
    }

    @CrossOrigin
    @GetMapping("/admin/members")
    public List<Map<String, Object>> members() {
        return table.scan().items().stream()
                .filter(m -> m.getEmail() != null)
                .filter(m -> !m.getEmail().startsWith("OTP#"))
                .filter(m -> m.getRole() != null)
                .map(this::profile)
                .toList();
    }
@CrossOrigin
    @PutMapping("/admin/members/{email}/role")
    public void role(@PathVariable String email, @RequestBody RoleChange r, Principal principal) {
        if (email.equalsIgnoreCase(principal.getName())) {
            throw error(HttpStatus.BAD_REQUEST, "You cannot change your own role");
        }
        if (r == null || r.role() == null ||
                !Set.of("ADMIN", "MEMBER")
                        .contains(r.role().toUpperCase(Locale.ROOT))) {

            throw error(
                    HttpStatus.BAD_REQUEST,
                    "Role must be ADMIN or MEMBER"
            );
        }
        Member m = require(email);
        m.setRole(r.role().toUpperCase(Locale.ROOT));
        table.putItem(m);
    }
//@CrossOrigin
//    @PutMapping("/admin/members/{email}/fee")
//    public void fee(@PathVariable String email, @RequestBody Fee f) {
//        Member m = require(email);
//        m.setFeePaidYear(f.year());
//        m.setFeePaymentStatus("PAID");
//        table.putItem(m);
//    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> onError(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("message", String.valueOf(e.getReason())));
    }

    private Map<String, Object> session(Member m) {

        Instant now = Instant.now();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(m.getEmail())
                .issuedAt(now)
                .expiresAt(now.plus(Duration.ofHours(jwtTtlHours)))
                .claim("role", m.getRole())
                .build();

        String token = jwtEncoder.encode(
                JwtEncoderParameters.from(
                        JwsHeader.with(MacAlgorithm.HS256).build(),
                        claims
                )
        ).getTokenValue();

        return Map.of(
                "token", token,
                "profile", profile(m)
        );
    }

    private Map<String, Object> profile(Member m) {

        Map<String, Object> p = new HashMap<>();

        p.put("id", m.getEmail());
        p.put("email", m.getEmail());
        p.put("fullName", m.getFullName());

        p.put("role", m.getRole() == null
                ? "user"
                : m.getRole().toLowerCase(Locale.ROOT));

        p.put("membershipStatus", m.getStatus() == null
                ? "inactive"
                : m.getStatus().toLowerCase(Locale.ROOT));

//        p.put("feePaidYear", m.getFeePaidYear());
//
//        p.put("feePaymentStatus",
//                m.getFeePaymentStatus() == null
//                        ? "OUTSTANDING"
//                        : m.getFeePaymentStatus());

        return p;
    }
    //for home page
    @CrossOrigin
    @GetMapping("/allEvents")
    public List<Event> getEvents(Authentication authentication) {

        boolean canViewMembersOnly =
                authentication != null
                        && authentication.isAuthenticated()
                        && authentication.getAuthorities().stream()
                        .anyMatch(a ->
                                "ROLE_ADMIN".equals(a.getAuthority())
                                        || "ROLE_MEMBER".equals(a.getAuthority())
                        );

        return eventService.getAllEvents()
                .stream()
                .filter(event ->
                        !Boolean.TRUE.equals(event.getMembersOnly())
                                || canViewMembersOnly
                )
                .toList();
    }

    private Map<String, Object> application(Member m) {
        String category = switch (String.valueOf(m.getOccupation())) {
            case "STUDENT" -> "student";
            case "IT_PROFESSIONAL" -> "itProfessional";
            default -> "other";
        };
        Map<String, Object> data = new HashMap<>();
        data.put("category", category);
        data.put("phone", m.getPhone());
        data.put("university", m.getUniversity());
        data.put("enrolledUntil", m.getEnrolledUntil());
        data.put("employer", m.getCompany());
        data.put("jobTitle", m.getJobTitle());
        data.put("occupation", m.getOccupationDetail());

        String status = m.getStatus() == null ? "inactive" : m.getStatus().toLowerCase(Locale.ROOT);
        Map<String, Object> a = new HashMap<>();
        a.put("id", m.getEmail());
        a.put("email", m.getEmail());
        a.put("fullName", m.getFullName());
        a.put("createdAt", String.valueOf(m.getCreatedAt()));
        a.put("status", status);
        a.put("category", category);
        a.put("city", m.getCity());
        a.put("data", data);
        return a;
    }

    private Member find(String email) {
        if (email == null || email.isBlank()) return null;
        return table.getItem(Key.builder().partitionValue(email.trim().toLowerCase(Locale.ROOT)).build());
    }

    private Member require(String email) {
        Member m = find(email);
        if (m == null) throw error(HttpStatus.NOT_FOUND, "Member not found");
        return m;
    }

    private static ResponseStatusException error(HttpStatus status, String message) {
        return new ResponseStatusException(status, message);
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}