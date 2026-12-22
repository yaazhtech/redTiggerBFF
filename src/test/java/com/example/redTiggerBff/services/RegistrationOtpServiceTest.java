//package com.example.redTiggerBff.services;
//
//import com.example.redTiggerBff.entity.Member;
//import com.example.redTiggerBff.entity.RegistrationOtp;
//import org.junit.jupiter.api.BeforeEach;
//import org.junit.jupiter.api.Test;
//import org.junit.jupiter.api.extension.ExtendWith;
//import org.springframework.web.server.ResponseStatusException;
//import org.mockito.Mock;
//import org.mockito.junit.jupiter.MockitoExtension;
//import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
//import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
//import software.amazon.awssdk.enhanced.dynamodb.Key;
//import software.amazon.awssdk.enhanced.dynamodb.model.DeleteItemEnhancedRequest;
//import software.amazon.awssdk.enhanced.dynamodb.model.UpdateItemEnhancedRequest;
//import software.amazon.awssdk.services.ses.SesClient;
//import software.amazon.awssdk.services.ses.model.SesException;
//
//import javax.crypto.Mac;
//import javax.crypto.spec.SecretKeySpec;
//import java.nio.charset.StandardCharsets;
//import java.time.Instant;
//import java.util.HexFormat;
//
//import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
//import static org.junit.jupiter.api.Assertions.assertEquals;
//import static org.junit.jupiter.api.Assertions.assertSame;
//import static org.junit.jupiter.api.Assertions.assertThrows;
//import static org.junit.jupiter.api.Assertions.assertTrue;
//import static org.mockito.ArgumentMatchers.any;
//import static org.mockito.Mockito.verify;
//import static org.mockito.Mockito.when;
//
//@ExtendWith(MockitoExtension.class)
//class RegistrationOtpServiceTest {
//
//    private static final String SECRET = "a-test-secret-that-is-at-least-32-bytes-long";
//
//    @Mock
//    private DynamoDbTable<RegistrationOtp> otpTable;
//    @Mock
//    private DynamoDbTable<Member> memberTable;
//    @Mock
//    private SesClient sesClient;
//
//    private RegistrationOtpService service;
//
//    @BeforeEach
//    void setUp() {
//        service = new RegistrationOtpService(otpTable, memberTable, sesClient, "verified@example.com", SECRET);
//    }
//
//    @Test
//    void consumesAValidCodeOnce() throws Exception {
//        String email = "applicant@example.com";
//        String otp = "123456";
//        RegistrationOtp record = record(email, otp, 0);
//        when(otpTable.getItem(any(Key.class))).thenReturn(record);
//
//        assertDoesNotThrow(() -> service.verifyAndConsume(email, otp));
//
//        verify(otpTable).deleteItem(any(DeleteItemEnhancedRequest.class));
//    }
//
//    @Test
//    void countsInvalidAttemptsAndRejectsTheFifth() throws Exception {
//        String email = "applicant@example.com";
//        RegistrationOtp record = record(email, "123456", 4);
//        when(otpTable.getItem(any(Key.class))).thenReturn(record);
//
//        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
//                () -> service.verifyAndConsume(email, "000000"));
//
//        assertEquals(400, exception.getStatusCode().value());
//        verify(otpTable).updateItem(any(UpdateItemEnhancedRequest.class));
//        verify(otpTable).deleteItem(any(DeleteItemEnhancedRequest.class));
//    }
//
//    @Test
//    void loginConsumesOtpAndUpgradesPreviouslyApprovedMember() throws Exception {
//        String email = "applicant@example.com";
//        String otp = "123456";
//        Member member = new Member();
//        member.setEmail(email);
//        member.setStatus("APPROVED");
//        when(memberTable.getItem(any(Key.class))).thenReturn(member);
//        when(otpTable.getItem(any(Key.class))).thenReturn(record(email, otp, 0));
//
//        Member verified = service.verifyLoginOtp(email, otp);
//
//        assertSame(member, verified);
//        assertEquals("ACTIVE", member.getStatus());
//        assertEquals("MEMBER", member.getRole());
//        verify(otpTable).deleteItem(any(DeleteItemEnhancedRequest.class));
//        verify(memberTable).putItem(member);
//    }
//
//    @Test
//    void loginRepairsActiveMemberWithMissingRole() throws Exception {
//        String email = "applicant@example.com";
//        String otp = "123456";
//        Member member = new Member();
//        member.setEmail(email);
//        member.setStatus("ACTIVE");
//        when(memberTable.getItem(any(Key.class))).thenReturn(member);
//        when(otpTable.getItem(any(Key.class))).thenReturn(record(email, otp, 0));
//
//        Member verified = service.verifyLoginOtp(email, otp);
//
//        assertSame(member, verified);
//        assertEquals("MEMBER", member.getRole());
//        verify(otpTable).deleteItem(any(DeleteItemEnhancedRequest.class));
//        verify(memberTable).putItem(member);
//    }
//
//    @Test
//    void reportsMissingSenderAsServiceUnavailable() {
//        RegistrationOtpService unconfigured = new RegistrationOtpService(
//                otpTable, memberTable, sesClient, " ", SECRET);
//
//        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
//                () -> unconfigured.sendRegistrationOtp("applicant@example.com"));
//
//        assertEquals(503, exception.getStatusCode().value());
//    }
//
//    @Test
//    void explainsInvalidAwsCredentialsReturnedBySes() {
//        when(memberTable.getItem(any(Key.class))).thenReturn(null);
//        when(sesClient.sendEmail(any(software.amazon.awssdk.services.ses.model.SendEmailRequest.class)))
//                .thenThrow(SesException.builder()
//                        .awsErrorDetails(AwsErrorDetails.builder()
//                                .errorCode("InvalidClientTokenId")
//                                .errorMessage("The security token included in the request is invalid")
//                                .build())
//                        .build());
//
//        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
//                () -> service.sendRegistrationOtp("applicant@example.com"));
//
//        assertEquals(503, exception.getStatusCode().value());
//        assertTrue(exception.getReason().contains("AWS rejected the SES credentials"));
//        assertTrue(exception.getReason().contains("AWS_SESSION_TOKEN"));
//    }
//
//    private static RegistrationOtp record(String email, String otp, int attempts) throws Exception {
//        Mac mac = Mac.getInstance("HmacSHA256");
//        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
//
//        RegistrationOtp record = new RegistrationOtp();
//        record.setEmail(email);
//        record.setOtpHash(HexFormat.of().formatHex(
//                mac.doFinal((email + ":" + otp).getBytes(StandardCharsets.UTF_8))));
//        record.setExpiresAtEpochSeconds(Instant.now().getEpochSecond() + 600);
//        record.setAttempts(attempts);
//        return record;
//    }
//}
