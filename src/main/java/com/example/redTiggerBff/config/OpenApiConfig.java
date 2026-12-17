package com.example.redTiggerBff.config;



import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI redTigersOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Red Tigers API")
                .description("Membership registration for Red Tigers Tech & Sports Network")
                .version("1.0.0"));
    }
}
