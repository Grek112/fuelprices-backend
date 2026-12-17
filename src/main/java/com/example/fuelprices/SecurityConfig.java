package com.example.fuelprices;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;

@Configuration
public class SecurityConfig {

    @Bean
    public SecretKey jwtSecretKey(
            @Value("${FUEL_JWT_SECRET}") String secret
    ) {
        byte[] bytes = Base64.getDecoder().decode(secret);

        if (bytes.length < 32) {
            throw new IllegalArgumentException(
                "JWT secret must be at least 32 bytes"
            );
        }

        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    @Bean
    public JwtEncoder jwtEncoder(SecretKey key) {
        return new NimbusJwtEncoder(
            new ImmutableSecret<>(key)
        );
    }

    @Bean
    public JwtDecoder jwtDecoder(SecretKey key, AppUserRepository users) {
        NimbusJwtDecoder decoder =
            NimbusJwtDecoder.withSecretKey(key)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();

        decoder.setJwtValidator(
            new DelegatingOAuth2TokenValidator<Jwt>(
                JwtValidators.createDefaultWithIssuer("fuelprices-backend"),
                jwt -> {
                    try {
                        var user = users.findById(Long.valueOf(jwt.getSubject())).orElse(null);
                        Object version = jwt.getClaim("ver");
                        if (user != null && !user.isDeleted() && version instanceof Number n && n.longValue() == user.getTokenVersion()
                                && user.getRole().equals(jwt.getClaimAsString("role")))
                            return OAuth2TokenValidatorResult.success();
                    } catch (IllegalArgumentException ignored) {}
                    return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Session expired", null));
                })
        );

        return decoder;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http
    ) throws Exception {

        JwtGrantedAuthoritiesConverter roles =
            new JwtGrantedAuthoritiesConverter();

        roles.setAuthoritiesClaimName("role");
        roles.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter converter =
            new JwtAuthenticationConverter();

        converter.setJwtGrantedAuthoritiesConverter(roles);

        http
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session ->
                session.sessionCreationPolicy(
                    SessionCreationPolicy.STATELESS
                )
            )
            .formLogin(AbstractHttpConfigurer::disable)
            .httpBasic(AbstractHttpConfigurer::disable)

            .authorizeHttpRequests(auth -> auth
                .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()

                .requestMatchers(
                    HttpMethod.GET,
                    "/api/stations",
                    "/api/stations/**",
                    "/api/promotions",
                    "/api/promotions/**"
                ).permitAll()

                .requestMatchers(
                    HttpMethod.POST,
                    "/api/auth/register",
                    "/api/auth/login"
                ).permitAll()

                
                .requestMatchers(HttpMethod.GET, "/api/auth/me/summary").hasAnyRole("REPORTER", "ADMIN")
                .requestMatchers(HttpMethod.PUT, "/api/auth/me", "/api/auth/me/password").hasAnyRole("REPORTER", "ADMIN")
                .requestMatchers(HttpMethod.POST, "/api/auth/me/delete").hasAnyRole("REPORTER", "ADMIN")

                .requestMatchers(
                    HttpMethod.GET,
                     "/api/auth/me"
                ).authenticated()

                .requestMatchers(
                    HttpMethod.POST,
                    "/api/station-fuels/*/price"
                ).hasAnyRole("REPORTER", "ADMIN")

                .requestMatchers(
                    "/api/favorites",
                    "/api/favorites/**"
                ).authenticated()

                .requestMatchers(HttpMethod.GET, "/api/profile/price-history")
                    .hasAnyRole("REPORTER", "ADMIN")

                .requestMatchers("/api/admin/**").hasRole("ADMIN")

                .anyRequest().denyAll()

            )

            .oauth2ResourceServer(oauth2 ->
                oauth2.jwt(jwt ->
                    jwt.jwtAuthenticationConverter(converter)
                )
            );

        return http.build();
    }
}
