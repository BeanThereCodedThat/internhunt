package com.internhunt.internhunt.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

/**
 * Sends real SMS via Twilio's REST API — plain HttpClient calls, no
 * twilio-java SDK dependency (same approach RemoteOKScraper/
 * ArbeitnowScraper already use for their APIs, kept consistent rather
 * than introducing a new library whose exact version behavior can't be
 * verified without Maven Central access in the dev sandbox this was
 * built in).
 *
 * Active when app.sms.provider=twilio. Needs:
 *   TWILIO_ACCOUNT_SID   starts with "AC..." — from the Twilio console
 *   TWILIO_AUTH_TOKEN    from the same console page, keep this secret
 *   TWILIO_FROM_NUMBER   a Twilio phone number you've purchased/verified,
 *                         E.164 format e.g. +15551234567
 *
 * Twilio trial accounts can only send to phone numbers you've manually
 * verified in their console first — if OTPs aren't arriving, that's the
 * first thing to check before assuming this code is broken.
 *
 * Failures are logged and swallowed, not thrown — same reasoning as
 * SmtpEmailService: a flaky SMS provider shouldn't turn "send me a code"
 * into a 500. The user can just tap "resend" again.
 */
@Service
@ConditionalOnProperty(name = "app.sms.provider", havingValue = "twilio")
public class TwilioSmsService implements SmsService
{
    private static final Logger log = LoggerFactory.getLogger(TwilioSmsService.class);

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @Value("${app.sms.twilio.account-sid}")
    private String accountSid;

    @Value("${app.sms.twilio.auth-token}")
    private String authToken;

    @Value("${app.sms.twilio.from-number}")
    private String fromNumber;

    @Override
    public void sendOtp(String toPhone, String otpCode)
    {
        try
        {
            String body = "To=" + encode(toPhone)
                    + "&From=" + encode(fromNumber)
                    + "&Body=" + encode("Your InternHunt verification code is " + otpCode + ". It expires in 10 minutes.");

            String credentials = Base64.getEncoder()
                    .encodeToString((accountSid + ":" + authToken).getBytes(StandardCharsets.UTF_8));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.twilio.com/2010-04-01/Accounts/" + accountSid + "/Messages.json"))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Basic " + credentials)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() >= 300)
            {
                // Common causes: unverified "To" number on a trial account,
                // wrong TWILIO_FROM_NUMBER format, bad credentials. Twilio's
                // response body usually names the exact problem.
                log.error("Twilio SMS send failed: status={} body={}", response.statusCode(), response.body());
            }
        }
        catch (Exception e)
        {
            log.error("Failed to send SMS OTP to {}: {}", toPhone, e.getMessage(), e);
        }
    }

    private String encode(String value)
    {
        return java.net.URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }
}
