package com.example.redTiggerBff.services;

import com.example.redTiggerBff.entity.Member;
import com.example.redTiggerBff.model.RegisterRequest;
import com.example.redTiggerBff.utils.Enums;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Expression;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.model.PutItemEnhancedRequest;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MembershipService {

    private final DynamoDbTable<Member> memberTable;

    // NEW: Inject OTP verification service
    private final RegistrationOtpService registrationOtpService;

    public Member register(RegisterRequest r) {

        // Validate registration details
        validate(r);

        // Normalize email
        String email = r.email()
                .trim()
                .toLowerCase(Locale.ROOT);

        // Check the OTP, but keep it until the member is saved
        registrationOtpService.verifyRegistrationOtp(
                email,
                r.otp()
        );

        Instant now = Instant.now();

        Member m = new Member();

        m.setEmail(email);
        m.setMemberId(UUID.randomUUID().toString());
        m.setFullName(r.fullName().trim());
        m.setPhone(r.phone());
        m.setDateOfBirth(r.dateOfBirth());
        m.setStreet(r.street());
        m.setPostalCode(r.postalCode());
        m.setCity(r.city());
        m.setCountry(r.country());
        m.setFederalState(r.federalState());
        m.setInterest(r.interest().name());

        m.setCricketExperience(
                r.cricketExperience() == null
                        ? null
                        : r.cricketExperience().name()
        );

        m.setOccupation(r.occupation().name());
        m.setCompany(r.company());
        m.setJobTitle(r.jobTitle());
//        m.setPaymentMethod(r.paymentMethod().name());
//
//        // Fee is decided by the server
//        boolean isStudent =
//                r.occupation() == Enums.Occupation.STUDENT;
//
//        m.setAnnualFeeEur(30);
//        m.setFeePaymentStatus("OUTSTANDING");
//        m.setPaymentMethod("BANK_TRANSFER");

        // Free membership for all categories
//        m.setAnnualFeeEur(0);
//        m.setFeePaymentStatus("NOT_REQUIRED");
        m.setNewsletterOptIn(r.newsletterOptIn());
        m.setPrivacyAcceptedAt(now);
        m.setStatutesAcceptedAt(now);
        m.setMessage(r.message());
        m.setRole("MEMBER");
        m.setStatus("ACTIVE");// payment is not required for now
        m.setCreatedAt(now);

        try {

            // Save member in DynamoDB
            memberTable.putItem(
                    PutItemEnhancedRequest.builder(Member.class)
                            .item(m)
                            .conditionExpression(
                                    Expression.builder()
                                            .expression(
                                                    "attribute_not_exists(email)"
                                            )
                                            .build()
                            )
                            .build()
            );

        } catch (ConditionalCheckFailedException e) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "An application with this email already exists"
            );
        }

        // Consume OTP ONLY after successful member registration
        registrationOtpService.verifyAndConsume(
                email,
                r.otp()
        );

        return m;
    }
    public Member getPaymentStatus(String email) {

        String normalizedEmail = email.trim()
                .toLowerCase(Locale.ROOT);

        Key key = Key.builder()
                .partitionValue(normalizedEmail)
                .build();

        Member member = memberTable.getItem(key);

        if (member == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Member application not found"
            );
        }

        return member;
    }
    private void validate(RegisterRequest r) {

        if (r.interest() != Enums.Interest.TECH_BUSINESS
                && r.cricketExperience() == null) {

            badRequest("Cricket experience is required");
        }

        if (r.occupation() == Enums.Occupation.IT_PROFESSIONAL
                && isBlank(r.company())) {

            badRequest("Company is required for IT professionals");
        }

        if ("Germany".equalsIgnoreCase(r.country())
                && isBlank(r.federalState())) {

            badRequest("Federal state is required");
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static void badRequest(String msg) {

        throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                msg
        );
    }
}