package com.internhunt.internhunt.config;

import com.internhunt.internhunt.util.JwtService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Reads "Authorization: Bearer <token>" if present, validates it, and — if
 * valid — puts the authenticated user id into the SecurityContext as the
 * principal, with the role claim ("USER"/"ADMIN") attached as a
 * "ROLE_USER"/"ROLE_ADMIN" GrantedAuthority so @PreAuthorize/hasAuthority
 * checks work for admin-only endpoints. Doesn't reject requests with a
 * missing/bad token itself; that decision belongs to SecurityConfig's
 * authorizeHttpRequests rules, so public endpoints (browsing listings,
 * /api/auth/**) still work with no token at all.
 */
@Component
public class JwtAuthFilter extends OncePerRequestFilter
{
    @Autowired private JwtService jwtService;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException
    {
        String header = request.getHeader("Authorization");

        if (header != null && header.startsWith("Bearer "))
        {
            String token = header.substring(7);
            Integer userId = jwtService.validateAndGetUserId(token);

            if (userId != null && SecurityContextHolder.getContext().getAuthentication() == null)
            {
                String role = jwtService.validateAndGetRole(token);
                var authorities = List.of(new SimpleGrantedAuthority("ROLE_" + (role != null ? role : "USER")));
                var auth = new UsernamePasswordAuthenticationToken(userId, null, authorities);
                SecurityContextHolder.getContext().setAuthentication(auth);
            }
        }

        filterChain.doFilter(request, response);
    }
}
