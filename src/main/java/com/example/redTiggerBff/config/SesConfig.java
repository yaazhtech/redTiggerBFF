package com.example.redTiggerBff.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.SesClientBuilder;

@Configuration
public class SesConfig {

    @Bean
    public SesClient sesClient(
            @Value("${amazon.ses.region}") String region,
            @Value("${amazon.ses.accessKey}") String accessKey,
            @Value("${amazon.ses.secretKey}") String secretKey) {
        SesClientBuilder builder = SesClient.builder().region(Region.of(region));
        if (!accessKey.isBlank() || !secretKey.isBlank()) {
            if (accessKey.isBlank() || secretKey.isBlank()) {
                throw new IllegalStateException(
                        "Set both amazon.ses.accessKey and amazon.ses.secretKey for SES");
            }
            builder.credentialsProvider(StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(accessKey, secretKey)));
        }
        return builder.build();
    }
}
