package com.motogear.dropshopback.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

import com.motogear.dropshopback.diagnostics.DtcCatalogController;
import com.motogear.dropshopback.users.components.JwtAuthenticationFilter;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@RequiredArgsConstructor
@Slf4j
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final UserDetailsService userDetailsService;

    @Value("${scraping.api.url}")
    private String apiScrapUrl;

    @Value("${front.url}")
    private String frontUrl;

    @Value("${front.admin.security.url}")
    private String frontAdminUrl;
    @Value("${front.url.www}")
    private String frontWwwUrl;

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http, @Value("${dtc.catalog.key:}") String catalogKey) throws Exception {
        byte[] expectedCatalogKey = catalogKey.getBytes(StandardCharsets.UTF_8);
        http
                .cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers.frameOptions(frameOptions -> frameOptions.sameOrigin()))
                .authorizeHttpRequests(auth -> auth
                        // ADMIN: exige JWT válido de un usuario con rol ADMIN.
                        // Va lo primero para que ninguna regla pública de abajo lo tape.
                        // La cabecera Origin la puede falsificar cualquiera, así que no sirve como seguridad.
                        .requestMatchers("/api/*/admin", "/api/*/admin/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/config/**").hasRole("ADMIN")
                        // El cliente no debe poder cambiar el estado de su pedido (p. ej. a PAID sin pagar)
                        .requestMatchers(HttpMethod.PATCH, "/api/orders/*/status").hasRole("ADMIN")

                        .requestMatchers(HttpMethod.GET, DtcCatalogController.CATALOG)
                        .access((authentication, context) -> {
                            String key = context.getRequest().getHeader("X-MotoGear-Catalog-Key");
                            return new AuthorizationDecision(!catalogKey.isBlank() && key != null
                                    && MessageDigest.isEqual(expectedCatalogKey, key.getBytes(StandardCharsets.UTF_8)));
                        })
                        .requestMatchers("/api/v1/dtc/**", "/api/dtc/**").denyAll()

                        // Endpoints públicos
                        .requestMatchers(
                                "/api/auth/register",
                                "/api/auth/login",
                                "/api/payments/success",
                                "/api/auth/firebase-login",
                                "/api/payments/stripe/webhook"
                        ).permitAll()
                        // Documentación: solo responde si SWAGGER_ENABLED=true (desactivada por defecto)
                        .requestMatchers(
                                "/swagger-ui/**",
                                "/v3/api-docs/**",
                                "/swagger-ui.html",
                                "/api-docs/**"
                        ).permitAll()

                        // Lectura pública de la tienda (las rutas /admin/ ya se han resuelto arriba)
                        .requestMatchers(
                                "/api/products/**",
                                "/api/categories/**",
                                "/api/review/list/**",
                                "/api/users/name/**",
                                "/api/products-images/get-image/**",
                                "/api/best/**",
                                "/api/home-banners/**",
                                "/api/blog/**",
                                "/api/leads/**",
                                "/api/leads"
                        ).permitAll()

                        // Endpoints de usuario requieren autenticación (JWT)
                        .requestMatchers("/api/users/**").authenticated()

                        // Regla general para todos los /api/** basada en ORIGIN
                        .requestMatchers("/api/**").access((authentication, context) -> {
                            HttpServletRequest request = context.getRequest();
                            String origin = request.getHeader("Origin");

                            boolean allowed =
                                    sameOrigin(apiScrapUrl, origin) ||
                                            sameOrigin(frontAdminUrl, origin) ||
                                            sameOrigin(frontUrl, origin) ||
                                            sameOrigin(frontWwwUrl, origin);

                            return new AuthorizationDecision(allowed);
                        })

                        // Cualquier otra cosa autenticada
                        .anyRequest().authenticated()
                )
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider authProvider = new DaoAuthenticationProvider();
        authProvider.setUserDetailsService(userDetailsService);
        authProvider.setPasswordEncoder(passwordEncoder());
        return authProvider;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();

        // Permitimos los 3 orígenes conocidos
        configuration.setAllowedOrigins(List.of(
                normalizeOrigin(apiScrapUrl),
                normalizeOrigin(frontUrl),
                normalizeOrigin(frontAdminUrl),
                normalizeOrigin(frontWwwUrl),
                "http://localhost:8080"
        ));

        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    private boolean sameOrigin(String configuredOrigin, String requestOrigin) {
        return requestOrigin != null && normalizeOrigin(configuredOrigin).equals(normalizeOrigin(requestOrigin));
    }

    private String normalizeOrigin(String origin) {
        String normalized = origin == null ? "" : origin.trim();
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }
}
