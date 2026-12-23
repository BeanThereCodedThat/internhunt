package com.internhunt.internhunt.service;

import com.internhunt.internhunt.entity.User;
import com.internhunt.internhunt.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Covers the phone OTP flow — a real BCryptPasswordEncoder is used
 * rather than mocked, since the whole point of these tests is verifying
 * the actual hash/match/expiry behavior, not a stubbed stand-in for it.
 */
@ExtendWith(MockitoExtension.class)
class PhoneVerificationServiceTest
{
    @Mock private UserRepository userRepository;
    @Mock private SmsService smsService;

    private PhoneVerificationService service;

    @BeforeEach
    void setUp()
    {
        service = new PhoneVerificationService();
        setField("userRepository", userRepository);
        setField("smsService", smsService);
        setField("passwordEncoder", new BCryptPasswordEncoder());
    }

    private void setField(String name, Object value)
    {
        try
        {
            var field = PhoneVerificationService.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(service, value);
        }
        catch (ReflectiveOperationException e)
        {
            throw new RuntimeException(e);
        }
    }

    @Test
    void sendOtpStoresAHashNotTheRawCodeAndSendsViaSms()
    {
        User user = new User();

        service.sendOtp(user, "+15551234567");

        assertEquals("+15551234567", user.getPhone());
        assertFalse(user.getPhoneVerified());
        assertNotNull(user.getPhoneOtpCodeHash());
        assertNotNull(user.getPhoneOtpExpiry());
        assertTrue(user.getPhoneOtpExpiry().isAfter(LocalDateTime.now()));

        ArgumentCaptor<String> codeCaptor = ArgumentCaptor.forClass(String.class);
        verify(smsService).sendOtp(eq("+15551234567"), codeCaptor.capture());
        String sentCode = codeCaptor.getValue();

        assertEquals(6, sentCode.length(), "OTP should be a 6-digit code: " + sentCode);
        assertTrue(sentCode.chars().allMatch(Character::isDigit));
        // The stored hash must not just be the plaintext code sitting there —
        // confirms it's actually hashed, not stored as-is.
        assertNotEquals(sentCode, user.getPhoneOtpCodeHash());
        verify(userRepository, atLeastOnce()).save(user);
    }

    @Test
    void correctCodeWithinExpiryVerifiesSuccessfully()
    {
        User user = new User();
        service.sendOtp(user, "+15551234567");

        ArgumentCaptor<String> codeCaptor = ArgumentCaptor.forClass(String.class);
        verify(smsService).sendOtp(anyString(), codeCaptor.capture());
        String realCode = codeCaptor.getValue();

        boolean result = service.verifyOtp(user, realCode);

        assertTrue(result);
        assertTrue(user.getPhoneVerified());
        assertNull(user.getPhoneOtpCodeHash(), "hash should be cleared after successful verification");
        assertNull(user.getPhoneOtpExpiry());
    }

    @Test
    void wrongCodeIsRejectedAndDoesNotVerify()
    {
        User user = new User();
        service.sendOtp(user, "+15551234567");

        boolean result = service.verifyOtp(user, "000000");

        assertFalse(result);
        assertFalse(user.getPhoneVerified());
        // A failed attempt must not clear the pending OTP — otherwise one
        // bad guess would lock the user out of the code they were actually
        // sent, before it even expires.
        assertNotNull(user.getPhoneOtpCodeHash());
    }

    @Test
    void expiredCodeIsRejectedEvenIfCorrect()
    {
        User user = new User();
        service.sendOtp(user, "+15551234567");

        ArgumentCaptor<String> codeCaptor = ArgumentCaptor.forClass(String.class);
        verify(smsService).sendOtp(anyString(), codeCaptor.capture());
        String realCode = codeCaptor.getValue();

        // Simulate time having passed the 10-minute expiry.
        user.setPhoneOtpExpiry(LocalDateTime.now().minusMinutes(1));

        boolean result = service.verifyOtp(user, realCode);

        assertFalse(result);
        assertFalse(user.getPhoneVerified());
    }

    @Test
    void verifyingWithNoOtpEverRequestedFails()
    {
        User user = new User(); // never called sendOtp

        boolean result = service.verifyOtp(user, "123456");

        assertFalse(result);
    }
}
