package com.internhunt.internhunt.util;

import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Reads the authenticated user id JwtAuthFilter puts into the
 * SecurityContext. Controllers should prefer this over trusting a
 * client-supplied userId in a path/body param — a path variable like
 * GET /api/notifications/user/{userId} lets any authenticated user pass
 * *anyone's* id and read their data unless the controller checks it
 * against who's actually logged in.
 */
public final class SecurityUtils
{
    private SecurityUtils() {}

    /** Returns the authenticated user's id, or null if the request isn't authenticated. */
    public static Integer currentUserId()
    {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Integer)) return null;
        return (Integer) auth.getPrincipal();
    }

    /** True if the current request is authenticated as a user with the ADMIN role. */
    public static boolean isAdmin()
    {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return false;
        return auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
    }
}
