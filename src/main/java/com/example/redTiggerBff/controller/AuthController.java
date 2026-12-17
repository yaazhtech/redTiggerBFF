package com.example.redTiggerBff.controller;

import com.example.redTiggerBff.entity.Member;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.Principal;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AuthController {

    public record Login(String email, String password) {}
    public record Activate(String email, String code, String password) {}
    public record Decision(boolean approve) {}
    public record RoleChange(String role) {}
    public record Fee(int year) {}

    private final DynamoDbTable<Member> table;
    private final PasswordEncoder encoder;
    private final JwtEncoder jwtEncoder;

    @PostMapping("/auth/login")
    public Map<String, Object> login(@RequestBody Login r) {
        Member m = find(r.email());
        if (m == null || !"ACTIVE".equals(m.getStatus()) || r.password() == null
                || !encoder.matches(r.password(), m.getPasswordHash())) {
            throw error(HttpStatus.UNAUTHORIZED, "Wrong email or password, or account not activated");
        }
        return session(m);
    }

    @PostMapping("/auth/activate")
    public Map<String, Object> activate(@RequestBody Activate r) {
        Member m = find(r.email());
        if (m == null || !"APPROVED".equals(m.getStatus()) || r.code() == null
                || m.getTokenExpiresAt().isBefore(Instant.now())
                || !hash(r.code().trim()).equals(m.getActivationToken())) {
            throw error(HttpStatus.BAD_REQUEST, "Invalid or expired activation code");
        }
        if (r.password() == null || r.password().length() < 8 || r.password().length() > 64) {
            throw error(HttpStatus.BAD_REQUEST, "Password needs 8 to 64 characters");
        }
        m.setPasswordHash(encoder.encode(r.password()));
        m.setStatus("ACTIVE");
        m.setActivationToken(null);
        m.setTokenExpiresAt(null);
        table.putItem(m);
        return session(m);
    }

    @GetMapping("/members/me")
    public Map<String, Object> me(Principal principal) {
        return profile(require(principal.getName()));
    }

    @GetMapping("/admin/applications")
    public List<Map<String, Object>> applications() {
        return table.scan().items().stream()
                .filter(m -> m.getStreet() != null)   // skips the seeded admin
                .map(this::application).toList();
    }

    /** Approving returns a one-time code. Approving again issues a new one. */
    @PostMapping("/admin/applications/{email}/decision")
    public Map<String, String> decide(@PathVariable String email, @RequestBody Decision d) {
        Member m = require(email);
        if (!"PENDING".equals(m.getStatus()) && !"APPROVED".equals(m.getStatus())) {
            throw error(HttpStatus.CONFLICT, "Already decided");
        }
        Map<String, String> result = new HashMap<>();
        if (d.approve()) {
            String code = UUID.randomUUID().toString();
            m.setStatus("APPROVED");
            m.setRole("MEMBER");
            m.setActivationToken(hash(code));
            m.setTokenExpiresAt(Instant.now().plus(Duration.ofDays(7)));
            result.put("activationCode", code);
        } else {
            m.setStatus("REJECTED");
            m.setRole(null);
            m.setActivationToken(null);
        }
        table.putItem(m);
        return result;
    }

    @GetMapping("/admin/members")
    public List<Map<String, Object>> members() {
        return table.scan().items().stream()
                .filter(m -> m.getRole() != null)
                .map(this::profile).toList();
    }

    @PutMapping("/admin/members/{email}/role")
    public void role(@PathVariable String email, @RequestBody RoleChange r, Principal principal) {
        if (email.equalsIgnoreCase(principal.getName())) {
            throw error(HttpStatus.BAD_REQUEST, "You cannot change your own role");
        }
        if (!Set.of("admin", "member", "user").contains(r.role())) {
            throw error(HttpStatus.BAD_REQUEST, "Unknown role");
        }
        Member m = require(email);
        m.setRole(r.role().toUpperCase(Locale.ROOT));
        table.putItem(m);
    }

    @PutMapping("/admin/members/{email}/fee")
    public void fee(@PathVariable String email, @RequestBody Fee f) {
        Member m = require(email);
        m.setFeePaidYear(f.year());
        table.putItem(m);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> onError(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("message", String.valueOf(e.getReason())));
    }

    private Map<String, Object> session(Member m) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(m.getEmail()).issuedAt(now).expiresAt(now.plus(Duration.ofHours(8))).build();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return Map.of("token", token, "profile", profile(m));
    }

    private Map<String, Object> profile(Member m) {
        Map<String, Object> p = new HashMap<>();
        p.put("id", m.getEmail());
        p.put("email", m.getEmail());
        p.put("fullName", m.getFullName());
        p.put("role", m.getRole() == null ? "user" : m.getRole().toLowerCase(Locale.ROOT));
        p.put("membershipStatus", "active");
        p.put("feePaidYear", m.getFeePaidYear());
        p.put("activated", m.getPasswordHash() != null);
        return p;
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

        String status = switch (m.getStatus()) {
            case "PENDING" -> "pending";
            case "REJECTED" -> "rejected";
            default -> "approved";
        };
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

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}