package com.internhunt.internhunt.controller;

import com.internhunt.internhunt.entity.User;
import com.internhunt.internhunt.repository.UserRepository;
import com.internhunt.internhunt.service.EmailService;
import com.internhunt.internhunt.service.PhoneVerificationService;
import com.internhunt.internhunt.util.JwtService;
import com.internhunt.internhunt.util.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * Registration, login, email verification, and password reset. Register
 * and login both return { token, user } — the frontend stores the token
 * and attaches it as "Authorization: Bearer <token>" on every subsequent
 * request (see api.js).
 *
 * IMPORTANT CAVEAT: no real email provider is configured in this project
 * (see ConsoleEmailService) — verification and reset links are logged to
 * the server console, not actually emailed anywhere. The token generation
 * and validation logic here is real and correct; only delivery is a stub.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController
{
    @Autowired private UserRepository    userRepository;
    @Autowired private PasswordEncoder   passwordEncoder;
    @Autowired private JwtService        jwtService;
    @Autowired private EmailService      emailService;
    @Autowired private PhoneVerificationService phoneVerificationService;

    @Value("${app.frontend-url}")
    private String frontendUrl;

    private static final long RESET_TOKEN_VALID_MINUTES = 60;

    public record RegisterRequest(String name, String email, String password) {}
    public record LoginRequest(String email, String password) {}
    public record AuthResponse(String token, User user) {}
    public record ForgotPasswordRequest(String email) {}
    public record ResetPasswordRequest(String token, String newPassword) {}
    public record SendPhoneOtpRequest(String phone) {}
    public record VerifyPhoneOtpRequest(String code) {}

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody RegisterRequest req)
    {
        if (req.email() == null || req.email().isBlank() || !req.email().contains("@"))
            return ResponseEntity.badRequest().body(Map.of("error", "A valid email is required."));
        if (req.name() == null || req.name().isBlank())
            return ResponseEntity.badRequest().body(Map.of("error", "Name is required."));
        if (req.password() == null || req.password().length() < 8)
            return ResponseEntity.badRequest().body(Map.of("error", "Password must be at least 8 characters."));

        String email = req.email().trim().toLowerCase();
        if (userRepository.existsByEmail(email))
            return ResponseEntity.status(409).body(Map.of("error", "An account with this email already exists."));

        User user = new User();
        user.setName(req.name().trim());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setEmailVerified(false);
        user.setVerificationToken(UUID.randomUUID().toString());
        // Bootstrap: the very first account created becomes an admin, since
        // there's no other way to get one without direct DB access. Every
        // account after that is a normal user by default — promote further
        // admins by hand (there's no self-serve "make me admin" flow, and
        // there shouldn't be).
        user.setRole(userRepository.count() == 0 ? User.Role.ADMIN : User.Role.USER);
        user = userRepository.save(user);

        String verifyLink = frontendUrl + "/verify-email?token=" + user.getVerificationToken();
        emailService.sendVerificationEmail(user.getEmail(), user.getName(), verifyLink);

        // Logged in immediately — verification unlocks nothing gating right
        // now (no feature currently checks emailVerified), it's tracked so
        // that gating can be added later without a migration.
        String token = jwtService.issueToken(user.getId(), user.getEmail(), user.getRole().name());
        user.setPasswordHash(null);
        return ResponseEntity.ok(new AuthResponse(token, user));
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest req)
    {
        if (req.email() == null || req.password() == null)
            return ResponseEntity.badRequest().body(Map.of("error", "Email and password are required."));

        String email = req.email().trim().toLowerCase();
        var userOpt = userRepository.findByEmail(email);

        // Same generic message whether the email doesn't exist or the
        // password is wrong — don't help an attacker enumerate accounts.
        if (userOpt.isEmpty() || userOpt.get().getPasswordHash() == null
                || !passwordEncoder.matches(req.password(), userOpt.get().getPasswordHash()))
            return ResponseEntity.status(401).body(Map.of("error", "Invalid email or password."));

        User user = userOpt.get();
        String token = jwtService.issueToken(user.getId(), user.getEmail(), user.getRole().name());
        user.setPasswordHash(null);
        return ResponseEntity.ok(new AuthResponse(token, user));
    }

    /** Resolves the logged-in user from the Authorization header — used on app load to restore a session from a stored token. */
    @GetMapping("/me")
    public ResponseEntity<?> me()
    {
        Integer userId = SecurityUtils.currentUserId();
        if (userId == null) return ResponseEntity.status(401).build();

        return userRepository.findById(userId)
                .map(user -> { user.setPasswordHash(null); return ResponseEntity.ok(user); })
                .orElse(ResponseEntity.status(401).build());
    }

    @GetMapping("/verify-email")
    public ResponseEntity<?> verifyEmail(@RequestParam String token)
    {
        return userRepository.findByVerificationToken(token)
                .map(user -> {
                    user.setEmailVerified(true);
                    user.setVerificationToken(null);
                    userRepository.save(user);
                    return ResponseEntity.ok(Map.of("message", "Email verified."));
                })
                .orElseGet(() -> ResponseEntity.badRequest().body(Map.of("error", "Invalid or already-used verification link.")));
    }

    /**
     * Was a real gap: there was no way to get a second verification email
     * if the first failed to send, landed in spam, or the link expired
     * out of habit (it doesn't actually expire, but people assume it
     * does). Requires auth — resending is something a logged-in user does
     * for their own account, same reasoning as phone verification.
     * Issues a fresh token rather than resending the old one, so an old
     * leaked/stale link stops working once a new one's requested.
     */
    @PostMapping("/resend-verification")
    public ResponseEntity<?> resendVerification()
    {
        Integer userId = SecurityUtils.currentUserId();
        if (userId == null) return ResponseEntity.status(401).build();

        return userRepository.findById(userId)
                .map(user -> {
                    if (Boolean.TRUE.equals(user.getEmailVerified()))
                        return ResponseEntity.ok(Map.of("message", "Your email is already verified."));

                    user.setVerificationToken(UUID.randomUUID().toString());
                    userRepository.save(user);

                    String verifyLink = frontendUrl + "/verify-email?token=" + user.getVerificationToken();
                    emailService.sendVerificationEmail(user.getEmail(), user.getName(), verifyLink);

                    return ResponseEntity.ok(Map.of("message", "Verification email sent."));
                })
                .orElse(ResponseEntity.status(401).build());
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<?> forgotPassword(@RequestBody ForgotPasswordRequest req)
    {
        if (req.email() != null)
        {
            userRepository.findByEmail(req.email().trim().toLowerCase()).ifPresent(user -> {
                user.setResetToken(UUID.randomUUID().toString());
                user.setResetTokenExpiry(LocalDateTime.now().plusMinutes(RESET_TOKEN_VALID_MINUTES));
                userRepository.save(user);

                String resetLink = frontendUrl + "/reset-password?token=" + user.getResetToken();
                emailService.sendPasswordResetEmail(user.getEmail(), user.getName(), resetLink);
            });
        }

        // Always the same response whether or not that email has an
        // account — otherwise this endpoint becomes an account-enumeration
        // oracle (try an email, see if the response differs).
        return ResponseEntity.ok(Map.of("message",
                "If an account exists for that email, a reset link has been sent."));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<?> resetPassword(@RequestBody ResetPasswordRequest req)
    {
        if (req.newPassword() == null || req.newPassword().length() < 8)
            return ResponseEntity.badRequest().body(Map.of("error", "Password must be at least 8 characters."));
        if (req.token() == null || req.token().isBlank())
            return ResponseEntity.badRequest().body(Map.of("error", "Missing reset token."));

        return userRepository.findByResetToken(req.token())
                .map(user -> {
                    if (user.getResetTokenExpiry() == null || user.getResetTokenExpiry().isBefore(LocalDateTime.now()))
                        return ResponseEntity.badRequest().body(Map.of("error", "This reset link has expired — request a new one."));

                    user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
                    user.setResetToken(null);
                    user.setResetTokenExpiry(null);
                    userRepository.save(user);
                    return ResponseEntity.ok(Map.of("message", "Password updated — you can log in now."));
                })
                .orElseGet(() -> ResponseEntity.badRequest().body(Map.of("error", "Invalid or already-used reset link.")));
    }

    /**
     * Requires auth — unlike email verification (which happens via a link
     * clicked before the person necessarily has a session open in that
     * browser), phone verification is something a logged-in user attaches
     * to their existing account from their profile, so there's always a
     * JWT to check ownership against.
     */
    @PostMapping("/phone/send-otp")
    public ResponseEntity<?> sendPhoneOtp(@RequestBody SendPhoneOtpRequest req)
    {
        Integer userId = SecurityUtils.currentUserId();
        if (userId == null) return ResponseEntity.status(401).build();

        String phone = req.phone() == null ? null : req.phone().trim();
        // Loose sanity check, not full E.164 validation — this just
        // catches empty/junk input before we bother generating a code and
        // calling out to the SMS provider.
        if (phone == null || phone.isBlank() || phone.length() < 8 || phone.length() > 15)
            return ResponseEntity.badRequest().body(Map.of("error", "Enter a valid phone number, digits only, with country code."));

        return userRepository.findById(userId)
                .map(user -> {
                    phoneVerificationService.sendOtp(user, phone);
                    return ResponseEntity.ok(Map.of("message", "Verification code sent."));
                })
                .orElse(ResponseEntity.status(401).build());
    }

    @PostMapping("/phone/verify-otp")
    public ResponseEntity<?> verifyPhoneOtp(@RequestBody VerifyPhoneOtpRequest req)
    {
        Integer userId = SecurityUtils.currentUserId();
        if (userId == null) return ResponseEntity.status(401).build();
        if (req.code() == null || req.code().isBlank())
            return ResponseEntity.badRequest().body(Map.of("error", "Verification code is required."));

        return userRepository.findById(userId)
                .map(user -> {
                    boolean verified = phoneVerificationService.verifyOtp(user, req.code().trim());
                    if (!verified)
                        return ResponseEntity.badRequest().body(Map.of("error", "Invalid or expired code."));
                    return ResponseEntity.ok(Map.of("message", "Phone number verified."));
                })
                .orElse(ResponseEntity.status(401).build());
    }
}
