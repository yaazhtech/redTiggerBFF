package com.example.redTiggerBff.config;

import com.example.redTiggerBff.entity.Member;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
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
import java.util.UUID;

@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, DynamoDbTable<Member> table) throws Exception {
        CorsConfiguration cors = new CorsConfiguration();
        cors.addAllowedOrigin("http://localhost:8081");
        cors.addAllowedMethod("GET");
        cors.addAllowedMethod("POST");
        cors.addAllowedMethod("PUT");
        cors.addAllowedHeader("Content-Type");
        cors.addAllowedHeader("Authorization");
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cors);

        return http
                .cors(c -> c.configurationSource(source))
                .csrf(c -> c.disable())   // safe here: token in a header, no cookies
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**",
                                "/error", "/api/auth/**", "/api/membership/memberRegistration").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                // role is read from the database on each request, so changes apply immediately
                .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(jwt -> {
                    Member m = table.getItem(Key.builder().partitionValue(jwt.getSubject()).build());
                    boolean active = m != null && "ACTIVE".equals(m.getStatus());
                    return new UsernamePasswordAuthenticationToken(jwt.getSubject(), null,
                            active ? AuthorityUtils.createAuthorityList("ROLE_" + m.getRole())
                                    : AuthorityUtils.NO_AUTHORITIES);
                })))
                .build();
    }

    @Bean
    public SecretKey jwtKey(@Value("${app.jwt.secret}") String secret) {
        return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    @Bean
    public JwtEncoder jwtEncoder(SecretKey key) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }

    @Bean
    public JwtDecoder jwtDecoder(SecretKey key) {
        return NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** Creates the first admin once, from environment variables. */
    @Bean
    public ApplicationRunner seedAdmin(DynamoDbTable<Member> table, PasswordEncoder encoder,
                                       @Value("${app.admin.email:}") String email,
                                       @Value("${app.admin.password:}") String password) {
        return args -> {
            String id = email.trim().toLowerCase();
            if (id.isBlank() || password.length() < 8
                    || table.getItem(Key.builder().partitionValue(id).build()) != null) {
                return;
            }
            Member m = new Member();
            m.setEmail(id);
            m.setMemberId(UUID.randomUUID().toString());
            m.setFullName("Administrator");
            m.setRole("ADMIN");
            m.setStatus("ACTIVE");
            m.setPasswordHash(encoder.encode(password));
            m.setCreatedAt(Instant.now());
            table.putItem(m);
        };
    }
}