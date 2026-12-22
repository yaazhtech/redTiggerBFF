package com.example.redTiggerBff.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.ses.SesClient;

@Configuration
public class SesConfig {

    @Bean
    public SesClient sesClient(@Value("${amazon.aws.region}") String region) {
        return SesClient.builder().region(Region.of(region)).build();
    }
}
