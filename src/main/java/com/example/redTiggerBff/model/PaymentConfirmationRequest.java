package com.example.redTiggerBff.model;



import lombok.Data;
import jakarta.validation.constraints.NotBlank;

@Data
public class PaymentConfirmationRequest {

    @NotBlank
    private String email;

    @NotBlank
    private String transactionId;

    @NotBlank
    private String paymentReference;
}
