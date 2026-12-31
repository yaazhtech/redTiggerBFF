package com.example.redTiggerBff.entity;


import lombok.Data;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;
import java.time.LocalDate;
import java.time.Instant;

@Data
@DynamoDbBean
public class Member {

    public static final String TABLE_NAME = "RedTigersMembers";

    private String email;
    private String memberId;
    private String fullName;
    private String phone;
    private LocalDate dateOfBirth; // 1998-09-22
    private String street;
    private String postalCode;
    private String city;
    private String country;
    private String federalState;
    private String interest;
    private String cricketExperience;
    private String occupation;
    private String company;
    private String jobTitle;
   // private String paymentMethod;
   // private Integer annualFeeEur;
    private Boolean newsletterOptIn;
    private Instant privacyAcceptedAt;
    private Instant statutesAcceptedAt;
    private String message;
    private String status;
    private Instant createdAt;
    private String role;
  //  private Integer feePaidYear;
  //  private String feePaymentStatus;
    private String university;
    private String enrolledUntil;
    private String occupationDetail;

//    private String paymentReference;
//    private String paymentTransactionId;
//    private String paymentVerifiedAt;
//    private String paymentVerifiedBy;




    @DynamoDbPartitionKey
    public String getEmail() { return email; }



}