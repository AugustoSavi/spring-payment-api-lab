package com.example.demo.infrastructure.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Stateless security boundary for the payment API.
 *
 * <p>Probes stay anonymous so Kubernetes and the chart's smoke tests keep
 * working. The business API under {@code /ledger/**} requires the API-key
 * authentication established by {@link ApiKeyAuthenticationFilter}; every
 * other application path is denied by default. Prometheus scraping is kept
 * anonymous on the phone's host-network path, matching the existing homelab
 * monitoring topology; actuator health/info remain available for operations.
 */
@Configuration
public class SecurityConfig {

  /**
   * Prevents Spring Boot's generated in-memory user (and its startup log
   * line) from being created. The API-key filter above is the only
   * authentication mechanism; username/password login is intentionally
   * unsupported.
   */
  @Bean
  UserDetailsService userDetailsService() {
    return username -> {
      throw new UsernameNotFoundException("API-key authentication only");
    };
  }

  @Bean
  ApiKeyAuthenticationFilter apiKeyAuthenticationFilter(
      @Value("${payment.security.api-key-sha256:}") String apiKeyHashes) {
    return new ApiKeyAuthenticationFilter(apiKeyHashes);
  }

  @Bean
  SecurityFilterChain securityFilterChain(HttpSecurity http,
      ApiKeyAuthenticationFilter apiKeyAuthenticationFilter) throws Exception {
    http
        .csrf(AbstractHttpConfigurer::disable)
        .httpBasic(AbstractHttpConfigurer::disable)
        .formLogin(AbstractHttpConfigurer::disable)
        .sessionManagement(session ->
            session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .exceptionHandling(exceptions -> exceptions
            .authenticationEntryPoint((request, response, exception) -> {
              response.setStatus(HttpStatus.UNAUTHORIZED.value());
              response.setContentType(MediaType.APPLICATION_JSON_VALUE);
              response.getWriter().write("{\"error\":\"unauthorized\"}");
            })
            .accessDeniedHandler((request, response, exception) -> {
              response.setStatus(HttpStatus.FORBIDDEN.value());
              response.setContentType(MediaType.APPLICATION_JSON_VALUE);
              response.getWriter().write("{\"error\":\"forbidden\"}");
            }))
        .authorizeHttpRequests(authorize -> authorize
            .requestMatchers(
                "/ping",
                "/whoami",
                "/error",
                "/actuator/health",
                "/actuator/health/**",
                "/actuator/info",
                "/actuator/prometheus",
                "/v3/api-docs",
                "/v3/api-docs/**",
                "/swagger-ui.html",
                "/swagger-ui/**",
                "/webjars/**")
            .permitAll()
            .requestMatchers("/ledger/**")
            .authenticated()
            .anyRequest()
            .denyAll())
        .addFilterBefore(apiKeyAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
    return http.build();
  }
}
