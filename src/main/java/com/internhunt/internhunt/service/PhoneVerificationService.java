package com.internhunt.internhunt.service;

import com.internhunt.internhunt.entity.User;
import com.internhunt.internhunt.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.LocalDateTime;

/**
 * Phone-number verification via a 6-digit OTP — the phone equivalent of
 * the email verification flow in AuthController, pulled into its own
 * service (rather than living directly in the controller, the way email
 * verification does) so the OTP logic is unit-testable without spinning
 * up a full Spring context or a real SMS provider.
 */
@Service
public class PhoneVerificationService
{
    private static final long OTP_VALID_MINUTES = 10;
    private static final SecureRandom RANDOM = new SecureRandom();

    @Autowired private UserRepository userRepository;
    @Autowired private SmsService smsService;
    @Autowired private PasswordEncoder passwordEncoder;

    /**
     * Generates a fresh OTP, stores its hash + expiry against the user,
     * associates the given phone number, and sends it via SmsService.
     * Re-requesting (e.g. "resend code") just overwrites the previous
     * pending OTP — only the most recently sent code is ever valid.
     */
    public void sendOtp(User user, String phone)
    {
        String code = generateCode();
        user.setPhone(phone);
        user.setPhoneVerified(false);
        user.setPhoneOtpCodeHash(passwordEncoder.encode(code));
        user.setPhoneOtpExpiry(LocalDateTime.now().plusMinutes(OTP_VALID_MINUTES));
        userRepository.save(user);

        smsService.sendOtp(phone, code);
    }

    /**
     * @return true if the code matched and wasn't expired (and the user
     *         is now marked phoneVerified), false otherwise. Doesn't
     *         distinguish "wrong code" from "expired" in the return value
     *         on purpose — same reasoning as login's generic "invalid
     *         email or password": don't give an attacker brute-forcing
     *         the 6-digit code extra signal about which guesses are
     *         "closer" to correct.
     */
    public boolean verifyOtp(User user, String code)
    {
        if (user.getPhoneOtpCodeHash() == null || user.getPhoneOtpExpiry() == null)
        {
            return false;
        }
        if (user.getPhoneOtpExpiry().isBefore(LocalDateTime.now()))
        {
            return false;
        }
        if (!passwordEncoder.matches(code, user.getPhoneOtpCodeHash()))
        {
            return false;
        }

        user.setPhoneVerified(true);
        user.setPhoneOtpCodeHash(null);
        user.setPhoneOtpExpiry(null);
        userRepository.save(user);
        return true;
    }

    private String generateCode()
    {
        return String.format("%06d", RANDOM.nextInt(1_000_000));
    }
}
