package com.internhunt.internhunt.controller;

import com.internhunt.internhunt.entity.User;
import com.internhunt.internhunt.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Regression guard for a real bug found while building phone
 * verification: updateUser() used to take the whole User entity straight
 * from the request body and save() it as-is. Since the frontend form only
 * ever sends {name, phone, college, graduationYear, resumeUrl, githubUrl,
 * linkedinUrl}, every other field a freshly-deserialized User() defaults
 * to — role, emailVerified, phoneVerified — got silently reset on every
 * single profile save, because JPA's save() does a full-row UPDATE from
 * the entity's in-memory fields, not a partial patch. An admin saving
 * their own profile was demoting themselves to USER every time.
 *
 * These tests call the controller method directly with a mocked
 * UserService rather than going through a full HTTP+DB round trip,
 * because the fix is precisely "don't let unrelated fields change" — a
 * fast, deterministic unit test proves that far more directly than an
 * integration test would, and unlike the OTP flow (whose code is only
 * observable via server logs, not the HTTP response), there's no reason
 * this one needs the real stack.
 */
@ExtendWith(MockitoExtension.class)
class UserControllerTest
{
    @Mock private UserService userService;
    private UserController controller;

    private static final int USER_ID = 1;

    @BeforeEach
    void setUp()
    {
        controller = new UserController();
        setField(controller, "userService", userService);
        // Simulate JwtAuthFilter having authenticated this request as USER_ID.
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(USER_ID, null, java.util.List.of()));
    }

    @AfterEach
    void tearDown()
    {
        SecurityContextHolder.clearContext();
    }

    private void setField(Object target, String name, Object value)
    {
        try
        {
            var field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        }
        catch (ReflectiveOperationException e)
        {
            throw new RuntimeException(e);
        }
    }

    private User existingAdminUser()
    {
        User u = new User();
        u.setId(USER_ID);
        u.setName("Original Name");
        u.setEmail("admin@example.com");
        u.setPasswordHash("some-bcrypt-hash");
        u.setPhone("+15551110000");
        u.setPhoneVerified(true);
        u.setEmailVerified(true);
        u.setRole(User.Role.ADMIN);
        return u;
    }

    @Test
    void savingProfileWithSamePhoneKeepsRoleEmailVerifiedAndPhoneVerifiedIntact()
    {
        User existing = existingAdminUser();
        when(userService.getUserById(USER_ID)).thenReturn(Optional.of(existing));
        when(userService.updateUser(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        var req = new UserController.UpdateProfileRequest(
                "Updated Name", "+15551110000" /* same phone */, null, null, null, "MIT", 2027);

        ResponseEntity<User> response = controller.updateUser(USER_ID, req);

        User saved = response.getBody();
        assertEquals("Updated Name", saved.getName());
        assertEquals("MIT", saved.getCollege());
        // The whole point of this test: fields the form never touched
        // must survive the save unchanged.
        assertEquals(User.Role.ADMIN, saved.getRole(), "role must not reset on a profile save");
        assertTrue(saved.getEmailVerified(), "emailVerified must not reset on a profile save");
        assertTrue(saved.getPhoneVerified(), "phoneVerified must not reset when the phone number didn't change");
        assertEquals("admin@example.com", saved.getEmail(), "email is not editable from this form");
        assertEquals("some-bcrypt-hash", saved.getPasswordHash(), "password hash is not editable from this form");
    }

    @Test
    void changingThePhoneNumberResetsPhoneVerified()
    {
        User existing = existingAdminUser();
        when(userService.getUserById(USER_ID)).thenReturn(Optional.of(existing));
        when(userService.updateUser(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        var req = new UserController.UpdateProfileRequest(
                "Updated Name", "+15559998888" /* different phone */, null, null, null, null, null);

        ResponseEntity<User> response = controller.updateUser(USER_ID, req);

        assertFalse(response.getBody().getPhoneVerified(),
                "a phone number change must invalidate the previous verification");
        // Role/emailVerified still must not be touched by an unrelated field change.
        assertEquals(User.Role.ADMIN, response.getBody().getRole());
    }

    @Test
    void userCannotUpdateAnotherUsersProfile()
    {
        var req = new UserController.UpdateProfileRequest("Someone Else", null, null, null, null, null, null);

        ResponseEntity<User> response = controller.updateUser(999, req); // not USER_ID

        assertEquals(403, response.getStatusCode().value());
        verify(userService, never()).updateUser(any());
    }
}
