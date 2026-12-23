package com.internhunt.internhunt.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import jakarta.mail.internet.MimeMessage;

/**
 * Sends real transactional email over SMTP via Spring's JavaMailSender.
 *
 * Active when app.email.provider=smtp. Needs these env vars set (see
 * application.properties for the property names/defaults):
 *
 *   SMTP_HOST       e.g. smtp.gmail.com, smtp.sendgrid.net, smtp.postmarkapp.com
 *   SMTP_PORT       usually 587 (STARTTLS) — default here
 *   SMTP_USERNAME   full email address, or provider-specific API key id
 *   SMTP_PASSWORD   account password / app password / provider API key
 *   EMAIL_FROM      the From: address shown to recipients
 *
 * Provider notes:
 *   - Gmail: needs an "app password" (Google Account > Security > App
 *     passwords), not your normal login password — 2FA must be on first.
 *   - SendGrid/Postmark/SES: each offers an SMTP relay; username/password
 *     are usually an API key, not a personal account. Check their docs
 *     for the exact host/port and whether the "username" is literally
 *     the string "apikey" (SendGrid does this) or something else.
 *
 * Failures here are logged and swallowed rather than thrown, so a flaky
 * mail provider doesn't turn into a 500 on registration/reset — the user
 * can retry (e.g. "resend verification email") rather than lose the
 * whole request.
 */
@Service
@ConditionalOnProperty(name = "app.email.provider", havingValue = "smtp")
public class SmtpEmailService implements EmailService
{
    private static final Logger log = LoggerFactory.getLogger(SmtpEmailService.class);

    private final JavaMailSender mailSender;

    @Value("${app.email.from}")
    private String fromAddress;

    @Value("${app.email.from-name:InternHunt}")
    private String fromName;

    public SmtpEmailService(JavaMailSender mailSender)
    {
        this.mailSender = mailSender;
    }

    @Override
    public void sendVerificationEmail(String toEmail, String name, String verificationLink)
    {
        String subject = "Verify your InternHunt email";
        String html = wrapTemplate(
            "Verify your email",
            "Hi " + escape(name) + ",",
            "Thanks for signing up for InternHunt. Click below to verify your email address.",
            verificationLink,
            "Verify email",
            "If you didn't create an InternHunt account, you can safely ignore this email."
        );
        send(toEmail, subject, html);
    }

    @Override
    public void sendPasswordResetEmail(String toEmail, String name, String resetLink)
    {
        String subject = "Reset your InternHunt password";
        String html = wrapTemplate(
            "Reset your password",
            "Hi " + escape(name) + ",",
            "We received a request to reset your InternHunt password. Click below to choose a new one. This link expires soon, so use it promptly.",
            resetLink,
            "Reset password",
            "If you didn't request a password reset, you can safely ignore this email — your password won't change."
        );
        send(toEmail, subject, html);
    }

    private void send(String toEmail, String subject, String html)
    {
        try
        {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
            helper.setTo(toEmail);
            helper.setSubject(subject);
            helper.setText(html, true);
            helper.setFrom(fromAddress, fromName);
            mailSender.send(message);
        }
        catch (MailException | java.io.UnsupportedEncodingException | jakarta.mail.MessagingException e)
        {
            // Don't let an SMTP hiccup fail registration/reset outright —
            // log it loudly so it's visible in monitoring, but let the
            // caller's flow (token already persisted) continue. The user
            // can request the email again.
            log.error("Failed to send email to {} (subject: {}): {}", toEmail, subject, e.getMessage(), e);
        }
    }

    private String wrapTemplate(String heading, String greeting, String body, String link, String buttonText, String footer)
    {
        return "<!DOCTYPE html><html><body style=\"font-family:sans-serif;background:#f5f5f0;padding:24px;\">"
            + "<div style=\"max-width:480px;margin:0 auto;background:#ffffff;border-radius:8px;padding:32px;\">"
            + "<h2 style=\"margin-top:0;color:#1a1a1a;\">" + escape(heading) + "</h2>"
            + "<p style=\"color:#333;\">" + greeting + "</p>"
            + "<p style=\"color:#333;\">" + escape(body) + "</p>"
            + "<p style=\"text-align:center;margin:32px 0;\">"
            + "<a href=\"" + link + "\" style=\"background:#d9622b;color:#ffffff;padding:12px 24px;border-radius:6px;text-decoration:none;font-weight:bold;\">"
            + escape(buttonText) + "</a></p>"
            + "<p style=\"color:#999;font-size:13px;\">Or paste this link into your browser: " + link + "</p>"
            + "<p style=\"color:#999;font-size:13px;\">" + escape(footer) + "</p>"
            + "</div></body></html>";
    }

    private String escape(String s)
    {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
