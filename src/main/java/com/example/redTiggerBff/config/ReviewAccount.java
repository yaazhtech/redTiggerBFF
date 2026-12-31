

package com.example.redTiggerBff.config;

import com.example.redTiggerBff.entity.Member;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.Year;
import java.util.Locale;
import java.util.UUID;

/**
 * Fixed-code login for the Google Play / App Store reviewers.
 * Only works for a plain MEMBER account. Set app.review.email or app.review.otp
 * to an empty value to switch it off.
 */
@Slf4j
@Configuration
public class ReviewAccount {

    private final String email;
    private final String otp;

    public ReviewAccount(@Value("${app.review.email:}") String email,
                         @Value("${app.review.otp:}") String otp) {
        this.email = email.trim().toLowerCase(Locale.ROOT);
        this.otp = otp.trim();
    }

    public boolean appliesTo(Member member) {
        return !email.isEmpty() && !otp.isEmpty()
                && email.equals(member.getEmail())
                && "MEMBER".equals(member.getRole());
    }

    public boolean matches(String candidate) {
        return MessageDigest.isEqual(
                otp.getBytes(StandardCharsets.UTF_8),
                candidate.getBytes(StandardCharsets.UTF_8));
    }

    @Bean
    @Order(2)
    public ApplicationRunner seedReviewAccount(DynamoDbTable<Member> table) {
        return args -> {
            if (email.isEmpty() || otp.isEmpty()) return;

            Member existing = table.getItem(Key.builder().partitionValue(email).build());
            if (existing != null) {
                if (!"MEMBER".equals(existing.getRole())) {
                    log.warn("Review login disabled: the review email belongs to a non-member account");
                }
                return;
            }

            Member m = new Member();
            m.setEmail(email);
            m.setMemberId(UUID.randomUUID().toString());
            m.setFullName("App Reviewer");
            m.setRole("MEMBER");
            m.setStatus("ACTIVE");
//            m.setFeePaymentStatus("PAID");
//            m.setFeePaidYear(Year.now().getValue());
            m.setCreatedAt(Instant.now());
            table.putItem(m);
        };
    }
}