package com.internhunt.internhunt.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * Stand-in SmsService: logs the OTP instead of sending a real text.
 * Default implementation — active whenever app.sms.provider is unset or
 * "console". See SmsService for the full picture and TwilioSmsService for
 * the real implementation.
 */
@Service
@ConditionalOnProperty(name = "app.sms.provider", havingValue = "console", matchIfMissing = true)
public class ConsoleSmsService implements SmsService
{
    private static final Logger log = LoggerFactory.getLogger(ConsoleSmsService.class);

    @Override
    public void sendOtp(String toPhone, String otpCode)
    {
        log.info("[DEV SMS — no provider configured] OTP for {}: {} (valid 10 minutes)", toPhone, otpCode);
    }
}
