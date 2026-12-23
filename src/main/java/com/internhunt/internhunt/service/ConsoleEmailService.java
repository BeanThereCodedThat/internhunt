package com.internhunt.internhunt.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * Stand-in EmailService: logs the link instead of sending real mail.
 *
 * This is the DEFAULT implementation — active whenever app.email.provider
 * is unset or set to "console" (see application.properties). It requires
 * no credentials, so local dev and tests work out of the box. In this
 * state, registration and password reset both "work" in the sense that
 * tokens are correctly generated and validated, but a real user has no
 * way to receive the link — only the server log shows it.
 *
 * To actually deliver email, set app.email.provider=smtp (and the
 * SMTP_HOST/SMTP_USERNAME/SMTP_PASSWORD env vars) so Spring activates
 * SmtpEmailService instead. See EmailService for the interface both
 * implementations share.
 */
@Service
@ConditionalOnProperty(name = "app.email.provider", havingValue = "console", matchIfMissing = true)
public class ConsoleEmailService implements EmailService
{
    @Override
    public void sendVerificationEmail(String toEmail, String name, String verificationLink)
    {
        System.out.println("=================================================================");
        System.out.println("[EMAIL — NOT ACTUALLY SENT, see ConsoleEmailService] Verify email");
        System.out.println("To: " + toEmail + " (" + name + ")");
        System.out.println("Link: " + verificationLink);
        System.out.println("=================================================================");
    }

    @Override
    public void sendPasswordResetEmail(String toEmail, String name, String resetLink)
    {
        System.out.println("=================================================================");
        System.out.println("[EMAIL — NOT ACTUALLY SENT, see ConsoleEmailService] Reset password");
        System.out.println("To: " + toEmail + " (" + name + ")");
        System.out.println("Link: " + resetLink);
        System.out.println("=================================================================");
    }
}
