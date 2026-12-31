
package com.example.redTiggerBff.config;

import com.example.redTiggerBff.entity.Member;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;

@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(
            HttpSecurity http,
            DynamoDbTable<Member> table,
            @Value("${CORS_ORIGINS}") String origins
    ) throws Exception {

        CorsConfiguration cors = new CorsConfiguration();

        cors.setAllowedOrigins(
                Arrays.stream(origins.split(","))
                        .map(String::trim)
                        .filter(s -> !s.isBlank())
                        .toList()
        );

        cors.setAllowedMethods(
                Arrays.asList("GET", "POST", "PUT", "DELETE", "OPTIONS")
        );

        cors.setAllowedHeaders(Arrays.asList("*"));
        cors.setAllowCredentials(false);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/api/**", cors);

        return http
                .cors(c -> c.configurationSource(source))
                .csrf(c -> c.disable())
                .sessionManagement(s ->
                        s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/v3/api-docs/**",
                                "/error",
                                "/api/auth/**",
                                "/api/membership/memberRegistration",
                                "/api/membership/registration-otp",
                                "/api/membership/payment/status",
                                "/api/auth/send-otp",
                                "/api/auth/verify-otp",
                                "/api/membership/verify-registration-otp",
                                "/api/allEvents"
                        ).permitAll()
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/admin/events/allEvents"
                        ).permitAll()
                        .requestMatchers("/api/admin/**")
                        .hasRole("ADMIN")
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated()
                )
                .oauth2ResourceServer(o -> o.jwt(j ->
                        j.jwtAuthenticationConverter(jwt -> {

                            Member member = table.getItem(
                                    Key.builder()
                                            .partitionValue(jwt.getSubject())
                                            .build()
                            );

                            if (member == null ||
                                    !("ACTIVE".equals(member.getStatus())
                                            || "APPROVED".equals(member.getStatus()))
                                    || member.getRole() == null) {

                                throw new BadCredentialsException(
                                        "Account is not active"
                                );
                            }

                            return new UsernamePasswordAuthenticationToken(
                                    jwt.getSubject(),
                                    null,
                                    AuthorityUtils.createAuthorityList(
                                            "ROLE_" + member.getRole()
                                                    .toUpperCase(Locale.ROOT)
                                    )
                            );
                        })
                ))
                .build();
    }

    @Bean
    public SecretKey jwtKey(
            @Value("${JWT_SECRET}") String secret
    ) {

        if (secret == null ||
                secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException(
                    "JWT secret must contain at least 32 characters"
            );
        }

        return new SecretKeySpec(
                secret.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        );
    }

    @Bean
    public JwtEncoder jwtEncoder(SecretKey key) {
        return new NimbusJwtEncoder(
                new ImmutableSecret<>(key)
        );
    }

    @Bean
    public JwtDecoder jwtDecoder(SecretKey key) {
        return NimbusJwtDecoder.withSecretKey(key)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
    }

    // Create the first admin account automatically.
    // This account can log in using email OTP.
    @Bean
    @Order(1)
    public ApplicationRunner seedAdmin(
            DynamoDbTable<Member> table,
            @Value("${ADMIN_EMAIL}") String email
    ) {

        return args -> {

            if (email == null || email.isBlank()) {
                throw new IllegalStateException(
                        "ADMIN_EMAIL is required"
                );
            }

            String adminEmail = email.trim()
                    .toLowerCase(Locale.ROOT);

            Member existing = table.getItem(
                    Key.builder()
                            .partitionValue(adminEmail)
                            .build()
            );

            if (existing != null) {

                if (!"ADMIN".equalsIgnoreCase(
                        existing.getRole())) {

                    throw new IllegalStateException(
                            "Configured admin email already belongs to a non-admin account"
                    );
                }

                if (!"ACTIVE".equals(existing.getStatus())) {

                    existing.setStatus("ACTIVE");

                    table.putItem(existing);
                }

                return;
            }

            Member admin = new Member();

            admin.setEmail(adminEmail);
            admin.setMemberId(UUID.randomUUID().toString());
            admin.setFullName("Administrator");
            admin.setRole("ADMIN");
            admin.setStatus("ACTIVE");
            admin.setCreatedAt(Instant.now());

            table.putItem(admin);
        };
    }


}
