package com.example.redTiggerBff.services;

import com.example.redTiggerBff.config.ReviewAccount;
import com.example.redTiggerBff.entity.Member;
import com.example.redTiggerBff.entity.RegistrationOtp;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Expression;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.model.DeleteItemEnhancedRequest;
import software.amazon.awssdk.enhanced.dynamodb.model.PutItemEnhancedRequest;
import software.amazon.awssdk.enhanced.dynamodb.model.UpdateItemEnhancedRequest;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.Body;
import software.amazon.awssdk.services.ses.model.Content;
import software.amazon.awssdk.services.ses.model.Destination;
import software.amazon.awssdk.services.ses.model.Message;
import software.amazon.awssdk.services.ses.model.SendEmailRequest;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;

@Service
@Slf4j
public class RegistrationOtpService {

    private static final long LOGIN_OTP_TTL_SECONDS = 600;          // 10 minutes
    private static final long REGISTRATION_OTP_TTL_SECONDS = 1800;  // 30 minutes: the form is long
    private static final long RESEND_WAIT_SECONDS = 60;
    private static final int MAX_ATTEMPTS = 5;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final DynamoDbTable<RegistrationOtp> otpTable;
    private final DynamoDbTable<Member> memberTable;
    private final SesClient sesClient;
    private final String fromEmail;
    private final String hashSecret;
    private final ReviewAccount reviewAccount;

    public RegistrationOtpService(
            DynamoDbTable<RegistrationOtp> otpTable,
            DynamoDbTable<Member> memberTable,
            SesClient sesClient,
            @Value("${app.otp.from:}") String fromEmail,
            @Value("${JWT_SECRET}") String hashSecret,
            ReviewAccount reviewAccount) {
        this.otpTable = otpTable;
        this.memberTable = memberTable;
        this.sesClient = sesClient;
        this.fromEmail = fromEmail;
        this.hashSecret = hashSecret;
        this.reviewAccount = reviewAccount;
    }

    @PostConstruct
    void validateConfiguration() {
        if (hashSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET must contain at least 32 bytes");
        }
    }

    public void sendRegistrationOtp(String requestedEmail) {
        String email = normalizeEmail(requestedEmail);
        if (memberTable.getItem(Key.builder().partitionValue(email).build()) != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "An application with this email already exists");
        }
        createOtp(email, "registration");
    }

    public void sendLoginOtp(String requestedEmail) {
        String email = normalizeEmail(requestedEmail);
        Member member = memberTable.getItem(Key.builder().partitionValue(email).build());
        if (member == null || !canLogin(member)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "No active member account found for this email.");
        }
        if (reviewAccount.appliesTo(member)) {
            return; // fixed code, no email is sent
        }
        createOtp(email, "login");
    }

    public Member verifyLoginOtp(String requestedEmail, String otp) {
        String email = normalizeEmail(requestedEmail);
        Member member = memberTable.getItem(Key.builder().partitionValue(email).build());
        if (member == null || !canLogin(member)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "No active member account found for this email.");
        }
        if (!reviewAccount.appliesTo(member)) {
            verifyAndConsumeNormalized(email, otp, true);
        } else if (!reviewAccount.matches(otp)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid login code.");
        }

        // Repair legacy accounts and activate accounts approved before the OTP-only flow.
        boolean memberChanged = false;
        if (!"ACTIVE".equals(member.getStatus())) {
            member.setStatus("ACTIVE");
            memberChanged = true;
        }
        if (member.getRole() == null) {
            member.setRole("MEMBER");
            memberChanged = true;
        }
        if (memberChanged) {
            memberTable.putItem(member);
        }
        return member;
    }

    private void createOtp(String email, String purpose) {
        if (fromEmail.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "OTP email is not configured. Set OTP_FROM_EMAIL to an SES-verified sender address "
                            + "and restart the application.");
        }

        long now = Instant.now().getEpochSecond();
        String otp = "%06d".formatted(RANDOM.nextInt(1_000_000));
        String otpHash = hashOtp(email, otp);
        long ttl = "registration".equals(purpose)
                ? REGISTRATION_OTP_TTL_SECONDS
                : LOGIN_OTP_TTL_SECONDS;

        RegistrationOtp record = new RegistrationOtp();
        record.setEmail("OTP#" + email);
        record.setOtpHash(otpHash);
        record.setExpiresAtEpochSeconds(now + ttl);
        record.setAttempts(0);

        Expression availableOrExpired = Expression.builder()
                .expression("attribute_not_exists(email) OR expiresAtEpochSeconds <= :cutoff")
                // a new code may replace the old one after RESEND_WAIT_SECONDS
                .putExpressionValue(":cutoff", AttributeValue.builder()
                        .n(Long.toString(now + ttl - RESEND_WAIT_SECONDS)).build())
                .build();
        try {
            otpTable.putItem(PutItemEnhancedRequest.builder(RegistrationOtp.class)
                    .item(record)
                    .conditionExpression(availableOrExpired)
                    .build());
        } catch (ConditionalCheckFailedException e) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "An OTP was already sent. Please wait before requesting another.");
        }

        try {
            sesClient.sendEmail(SendEmailRequest.builder()
                    .source(fromEmail)
                    .destination(Destination.builder().toAddresses(email).build())
                    .message(Message.builder()
                            .subject(Content.builder().data("Red Tigers " + purpose + " OTP")
                                    .build())
                            .body(Body.builder()
                                    .text(Content.builder().data(
                                            "Your Red Tigers " + purpose + " OTP is  " + otp
                                                    + ". It expires in " + (ttl / 60) + " minutes.").build())
                                    .build())
                            .build())
                    .build());
        } catch (SdkException e) {
            try {
                deleteIfHashMatches(email, otpHash);
            } catch (SdkException cleanupException) {
                log.error("Could not remove unsent OTP record for {}", email, cleanupException);
            }
            if (e instanceof AwsServiceException serviceException
                    && serviceException.awsErrorDetails() != null) {
                String code = serviceException.awsErrorDetails().errorCode();
                String message = serviceException.awsErrorDetails().errorMessage();
                log.error("SES rejected OTP email for {}: {} - {}", email, code, message, e);
                if ("InvalidClientTokenId".equals(code)
                        || "UnrecognizedClientException".equals(code)
                        || "SignatureDoesNotMatch".equals(code)) {
                    throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                            "AWS rejected the SES credentials (" + code + "). Replace any revoked or "
                                    + "incorrect AWS access key and secret in the application run configuration. "
                                    + "For temporary credentials, also set the matching AWS_SESSION_TOKEN, "
                                    + "then restart the application.");
                }
                if ("ExpiredToken".equals(code) || "TokenRefreshRequired".equals(code)) {
                    throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                            "The AWS session token has expired. Refresh the temporary AWS credentials, "
                                    + "update AWS_ACCESS_KEY_ID, AWS_SECRET_ACCESS_KEY, and AWS_SESSION_TOKEN, "
                                    + "then restart the application.");
                }
                if ("AccessDenied".equals(code) || "AccessDeniedException".equals(code)) {
                    throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                            "The AWS identity is valid but is not allowed to send email with SES. "
                                    + "Grant ses:SendEmail permission in the configured SES region.");
                }
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "SES rejected the email (" + code
                                + "). Check sender/recipient verification, SES sandbox status, and AWS region.");
            }
            if (e instanceof SdkClientException
                    && e.getMessage() != null
                    && e.getMessage().toLowerCase(Locale.ROOT).contains("credential")) {
                log.error("AWS credentials are unavailable while sending OTP email for {}", email, e);
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "AWS credentials are not configured for SES. Set amazon.ses.accessKey and "
                                + "amazon.ses.secretKey in the active properties file, then restart.");
            }
            log.error("Could not connect to SES to send OTP email for {}", email, e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Could not send the email through SES. Check AWS credentials, SES permissions, network access, "
                            + "and the configured AWS region.");
        }
    }

    public void verifyAndConsume(String requestedEmail, String otp) {
        verifyAndConsumeNormalized(normalizeEmail(requestedEmail), otp, true);
    }

    public void verifyRegistrationOtp(String requestedEmail, String otp) {
        verifyAndConsumeNormalized(normalizeEmail(requestedEmail), otp, false);
    }

    private void verifyAndConsumeNormalized(String email, String otp, boolean consume) {
        RegistrationOtp record = otpTable.getItem(Key.builder().partitionValue("OTP#" + email).build());
        if (record == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "No registration code found. Please request a new one.");
        }
        long now = Instant.now().getEpochSecond();
        if (record.getExpiresAtEpochSeconds() <= now) {
            deleteIfHashMatches(email, record.getOtpHash());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Registration code expired. Please request a new one.");
        }
        if (record.getAttempts() >= MAX_ATTEMPTS) {
            deleteIfHashMatches(email, record.getOtpHash());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Too many failed attempts. Please request a new code.");
        }

        String candidateHash = hashOtp(email, otp);
        if (!MessageDigest.isEqual(
                record.getOtpHash().getBytes(StandardCharsets.US_ASCII),
                candidateHash.getBytes(StandardCharsets.US_ASCII))) {
            record.setAttempts(record.getAttempts() + 1);
            Expression unchanged = Expression.builder()
                    .expression("otpHash = :hash AND attempts = :attempts AND expiresAtEpochSeconds > :now")
                    .putExpressionValue(":hash", AttributeValue.builder().s(record.getOtpHash()).build())
                    .putExpressionValue(":attempts",
                            AttributeValue.builder().n(Integer.toString(record.getAttempts() - 1)).build())
                    .putExpressionValue(":now", AttributeValue.builder().n(Long.toString(now)).build())
                    .build();
            try {
                otpTable.updateItem(UpdateItemEnhancedRequest.builder(RegistrationOtp.class)
                        .item(record)
                        .conditionExpression(unchanged)
                        .build());
            } catch (ConditionalCheckFailedException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Registration code changed. Please request a new one.");
            }
            if (record.getAttempts() >= MAX_ATTEMPTS) {
                deleteIfHashMatches(email, record.getOtpHash());
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Too many failed attempts. Please request a new code.");
            }
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid registration code. " + (MAX_ATTEMPTS - record.getAttempts())
                            + " attempt(s) remaining.");
        }

        // The code is correct. Keep it if it is still needed for final registration.
        if (!consume) {
            return;
        }

        Expression stillValid = Expression.builder()
                .expression("otpHash = :hash AND expiresAtEpochSeconds > :now AND attempts < :max")
                .putExpressionValue(":hash", AttributeValue.builder().s(record.getOtpHash()).build())
                .putExpressionValue(":now", AttributeValue.builder().n(Long.toString(now)).build())
                .putExpressionValue(":max", AttributeValue.builder().n(Integer.toString(MAX_ATTEMPTS)).build())
                .build();
        try {
            otpTable.deleteItem(DeleteItemEnhancedRequest.builder()
                    .key(Key.builder().partitionValue("OTP#" + email).build())
                    .conditionExpression(stillValid)
                    .build());
        } catch (ConditionalCheckFailedException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Registration code is no longer valid. Please request a new one.");
        }
    }

    private void deleteIfHashMatches(String email, String otpHash) {
        Expression matches = Expression.builder()
                .expression("otpHash = :hash")
                .putExpressionValue(":hash", AttributeValue.builder().s(otpHash).build())
                .build();
        try {
            otpTable.deleteItem(DeleteItemEnhancedRequest.builder()
                    .key(Key.builder().partitionValue(email).build())
                    .conditionExpression(matches)
                    .build());
        } catch (ConditionalCheckFailedException ignored) {
            // A newer OTP has replaced this record; leave it intact.
        }
    }

    private String hashOtp(String email, String otp) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hashSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((email + ":" + otp).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Unable to hash registration code", e);
        }
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private boolean canLogin(Member member) {
        return member != null
                && "ACTIVE".equals(member.getStatus());
    }
}