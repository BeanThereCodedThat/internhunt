package com.internhunt.internhunt.service;

/**
 * Sends the one thing this app needs SMS for: a phone-verification OTP.
 * Two implementations exist, chosen at startup via app.sms.provider,
 * exactly the same pattern as EmailService/ConsoleEmailService/SmtpEmailService:
 *
 *  - "console" (default, no config needed): ConsoleSmsService just logs
 *    the code. Fine for local dev, useless for real users.
 *  - "twilio": TwilioSmsService sends a real SMS via Twilio's REST API
 *    over plain java.net.http.HttpClient — no Twilio SDK dependency added,
 *    consistent with how the RemoteOK/Arbeitnow scrapers already talk to
 *    external APIs directly rather than pulling in a client library.
 *    Requires TWILIO_ACCOUNT_SID/TWILIO_AUTH_TOKEN/TWILIO_FROM_NUMBER env
 *    vars — see TwilioSmsService's class comment.
 */
public interface SmsService
{
    void sendOtp(String toPhone, String otpCode);
}
