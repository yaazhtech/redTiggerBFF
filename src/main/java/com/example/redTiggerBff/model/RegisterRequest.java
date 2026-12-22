package com.example.redTiggerBff.model;

import com.example.redTiggerBff.utils.Enums;
import jakarta.validation.constraints.*;
import java.time.LocalDate;

public record RegisterRequest(
        @NotBlank @Size(max = 100) String fullName,
        @NotBlank @Email @Size(max = 150) String email,
        @NotBlank @Pattern(regexp = "[0-9]{6}") String otp,
        @NotBlank @Pattern(regexp = "^\\+?[0-9 ()/-]{6,20}$") String phone,
        @NotNull @Past LocalDate dateOfBirth,
        @NotBlank @Size(max = 150) String street,
        @NotBlank @Size(max = 12) String postalCode,
        @NotBlank @Size(max = 100) String city,
        @NotBlank @Size(max = 60) String country,
        @Size(max = 40) String federalState,
        @NotNull Enums.Interest interest,
        Enums.CricketExperience cricketExperience,
        @NotNull Enums.Occupation occupation,
        @Size(max = 150) String company,
        @Size(max = 100) String jobTitle,
        @NotNull Enums.PaymentMethod paymentMethod,
        @AssertTrue boolean privacyAccepted,
        @AssertTrue boolean statutesAccepted,
        boolean newsletterOptIn,
        @Size(max = 1000) String message


) {}
