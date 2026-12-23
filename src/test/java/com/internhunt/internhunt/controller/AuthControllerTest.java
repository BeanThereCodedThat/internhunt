package com.internhunt.internhunt.controller;

import com.internhunt.internhunt.entity.User;
import com.internhunt.internhunt.repository.UserRepository;
import com.internhunt.internhunt.service.EmailService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Covers /api/auth/resend-verification — closes a real gap found while
 * auditing: SmtpEmailService's class comment already claimed a failed
 * send was fine because "the user can retry (resend verification
 * email)", but that endpoint didn't actually exist anywhere until this.
 */
@ExtendWith(MockitoExtension.class)
class AuthControllerTest
{
    @Mock private UserRepository userRepository;
    @Mock private EmailService emailService;

    private AuthController controller;

    private static final int USER_ID = 1;

    @BeforeEach
    void setUp()
    {
        controller = new AuthController();
        setField("userRepository", userRepository);
        setField("emailService", emailService);
        setField("frontendUrl", "http://localhost:5173");
    }

    @AfterEach
    void tearDown()
    {
        SecurityContextHolder.clearContext();
    }

    private void setField(String name, Object value)
    {
        try
        {
            var field = AuthController.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(controller, value);
        }
        catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
    }

    private void authenticate()
    {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(USER_ID, null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }

    @Test
    void unauthenticatedRequestCannotResendVerification()
    {
        ResponseEntity<?> response = controller.resendVerification();

        assertEquals(401, response.getStatusCode().value());
        verifyNoInteractions(emailService);
    }

    @Test
    void resendingIssuesAFreshTokenAndSendsANewEmail()
    {
        authenticate();
        User user = new User();
        user.setId(USER_ID);
        user.setEmail("person@example.com");
        user.setName("Person");
        user.setEmailVerified(false);
        user.setVerificationToken("old-stale-token");
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));

        ResponseEntity<?> response = controller.resendVerification();

        assertEquals(200, response.getStatusCode().value());
        // A fresh token, not the old one reused — an old leaked/stale
        // link should stop working once a new one's requested.
        assertNotEquals("old-stale-token", user.getVerificationToken());
        assertNotNull(user.getVerificationToken());

        ArgumentCaptor<String> linkCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendVerificationEmail(eq("person@example.com"), eq("Person"), linkCaptor.capture());
        assertTrue(linkCaptor.getValue().contains(user.getVerificationToken()));
    }

    @Test
    void alreadyVerifiedUserGetsAFriendlyMessageNotAnotherEmail()
    {
        authenticate();
        User user = new User();
        user.setId(USER_ID);
        user.setEmailVerified(true);
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));

        ResponseEntity<?> response = controller.resendVerification();

        assertEquals(200, response.getStatusCode().value());
        verifyNoInteractions(emailService);
    }
}
