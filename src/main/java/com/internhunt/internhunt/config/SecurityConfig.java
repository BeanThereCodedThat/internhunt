package com.internhunt.internhunt.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

@Configuration
@EnableWebSecurity
public class SecurityConfig
{
    @Autowired private JwtAuthFilter jwtAuthFilter;
    @Autowired private RateLimitFilter rateLimitFilter;

    @Value("${app.cors.allowed-origins:http://localhost:5173}")
    private String allowedOrigins;

    @Bean
    public PasswordEncoder passwordEncoder()
    {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception
    {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            // Stateless JWT auth — no server-side session, no login form/redirects.
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .httpBasic(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .authorizeHttpRequests(auth -> auth
                // Registration/login themselves obviously can't require a token yet.
                .requestMatchers("/api/auth/**").permitAll()
                // Browsing the board is public — no account needed to look at
                // listings, same as any other job board. Personalized features
                // (saved searches, applications, resume, notifications, match
                // scores) are what actually require an account.
                .requestMatchers(HttpMethod.GET, "/api/jobs/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/stats").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/scraper/health").permitAll()
                // Scam-report reads are protective public-interest info — same
                // reasoning as public job browsing. Reporting (POST) still
                // requires an account so it's not trivially spammable, and
                // deletion requires the ADMIN role specifically (enforced
                // both here and again in ScamReportController, belt-and-suspenders).
                .requestMatchers(HttpMethod.GET, "/api/scam-reports/**").permitAll()
                // Admin endpoints — the role check also happens inside
                // AdminController itself (SecurityUtils.isAdmin()); this is
                // the same check enforced a second time at the security-filter
                // layer, so a non-admin gets rejected before the controller
                // even runs.
                .requestMatchers("/api/admin/**").hasAuthority("ROLE_ADMIN")
                .requestMatchers(HttpMethod.DELETE, "/api/scam-reports/**").hasAuthority("ROLE_ADMIN")
                .requestMatchers(HttpMethod.POST, "/api/skills/backfill").hasAuthority("ROLE_ADMIN")
                // Stateless parse-only endpoint, deliberately usable before an
                // account exists — it prefills the registration form, doesn't
                // persist anything. /api/users/{id}/resume (the persisting
                // variant) is NOT in this list and still requires auth.
                .requestMatchers(HttpMethod.POST, "/api/resume/parse").permitAll()
                // Shared data and expensive jobs are admin-only.
                .requestMatchers(HttpMethod.POST, "/api/scraper/**", "/api/skills", "/api/skills/extract/**").hasAuthority("ROLE_ADMIN")
                .requestMatchers(HttpMethod.DELETE, "/api/skills/**").hasAuthority("ROLE_ADMIN")
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .anyRequest().authenticated()
            )
            .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
            // Runs before auth so an attacker pays the throttling cost
            // before the app parses their JWT / hits the DB at all.
            .addFilterBefore(rateLimitFilter, JwtAuthFilter.class);
        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource()
    {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(Arrays.asList(allowedOrigins.split(",")));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.setCorsConfigurations(Map.of("/**", config));
        return source;
    }
}
