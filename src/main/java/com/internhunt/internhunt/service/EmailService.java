package com.internhunt.internhunt.service;

/**
 * Sends transactional emails (verification, password reset). Two
 * implementations exist, chosen at startup via app.email.provider:
 *
 *  - "console" (default, no config needed): ConsoleEmailService just logs
 *    the link. Fine for local dev, useless for real users.
 *  - "smtp": SmtpEmailService sends real mail via Spring's JavaMailSender.
 *    Requires SMTP_HOST/SMTP_USERNAME/SMTP_PASSWORD (and usually
 *    SMTP_PORT) env vars — see application.properties for the full list
 *    and SmtpEmailService's class comment for provider-specific notes
 *    (Gmail app passwords, SendGrid/Postmark/SES SMTP relay, etc).
 */
public interface EmailService
{
    void sendVerificationEmail(String toEmail, String name, String verificationLink);
    void sendPasswordResetEmail(String toEmail, String name, String resetLink);
}
