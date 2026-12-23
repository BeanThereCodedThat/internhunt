package com.internhunt.internhunt.controller;

import com.internhunt.internhunt.entity.User;
import com.internhunt.internhunt.service.UserService;
import com.internhunt.internhunt.util.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * A user can only read/update/delete their own record — every endpoint
 * here checks the path id against SecurityUtils.currentUserId() rather
 * than trusting it. Two endpoints that used to exist here are gone now
 * that real auth exists:
 *   - GET  /api/users        (list everyone) — was leaking every user's
 *     email/phone/college/resume URL to whoever called it, no auth at all.
 *     Nothing in the app has a legitimate reason to see other people's
 *     profiles; add it back deliberately (and admin-gated) if that changes.
 *   - POST /api/users        (raw create, no password) — account creation
 *     now goes through POST /api/auth/register, which actually sets a
 *     password hash. This endpoint let anyone create orphan user rows
 *     that could never log in.
 */
@RestController
@RequestMapping("/api/users")
public class UserController
{
    @Autowired
    private UserService userService;

    @GetMapping("/{id}")
    public ResponseEntity<User> getUserById(@PathVariable Integer id)
    {
        if (!id.equals(SecurityUtils.currentUserId())) return ResponseEntity.status(403).build();
        return userService.getUserById(id)
                .map(u -> { u.setPasswordHash(null); return ResponseEntity.ok(u); })
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Only the fields a person is actually allowed to edit from their own
     * profile form. Deliberately NOT the User entity itself — see the
     * class comment on updateUser() below for why that used to be a real
     * bug, not just a style preference.
     */
    public record UpdateProfileRequest(
            String name, String phone, String resumeUrl, String githubUrl,
            String linkedinUrl, String college, Integer graduationYear) {}

    @PutMapping("/{id}")
    public ResponseEntity<User> updateUser(@PathVariable Integer id, @RequestBody UpdateProfileRequest req)
    {
        if (!id.equals(SecurityUtils.currentUserId())) return ResponseEntity.status(403).build();
        return userService.getUserById(id)
                .map(existingUser ->
                {
                    // This used to take the whole User entity straight from
                    // the request body and pass it to save() as-is. Since
                    // the frontend form only ever sends
                    // {name, phone, college, graduationYear, resumeUrl,
                    // githubUrl, linkedinUrl}, every OTHER field a fresh
                    // User() defaults to — role, emailVerified,
                    // phoneVerified, resumeText, verificationToken,
                    // resetToken — got silently reset on EVERY profile
                    // save, because JPA's save() does a full-row UPDATE
                    // from the entity's in-memory field values, not a
                    // partial patch. An admin clicking "Save Changes" on
                    // their own profile was demoting themselves to USER
                    // every time. Loading the existing entity and only
                    // setting the specific fields this form is allowed to
                    // touch is the actual fix — not just safer, the
                    // previous behavior was a live bug affecting every
                    // save, not a hypothetical.
                    boolean phoneChanged = req.phone() != null && !req.phone().equals(existingUser.getPhone());

                    existingUser.setName(req.name());
                    existingUser.setPhone(req.phone());
                    existingUser.setResumeUrl(req.resumeUrl());
                    existingUser.setGithubUrl(req.githubUrl());
                    existingUser.setLinkedinUrl(req.linkedinUrl());
                    existingUser.setCollege(req.college());
                    existingUser.setGraduationYear(req.graduationYear());

                    // Changing the phone number invalidates any prior
                    // verification — the number that was verified isn't
                    // necessarily the number on file anymore.
                    if (phoneChanged)
                    {
                        existingUser.setPhoneVerified(false);
                    }

                    User saved = userService.updateUser(existingUser);
                    return ResponseEntity.ok(saved);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteUser(@PathVariable Integer id)
    {
        if (!id.equals(SecurityUtils.currentUserId())) return ResponseEntity.status(403).build();
        return userService.getUserById(id)
                .map(user ->
                {
                    userService.deleteUser(id);
                    return ResponseEntity.ok().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }
}