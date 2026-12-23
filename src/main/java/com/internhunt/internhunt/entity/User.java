package com.internhunt.internhunt.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.internhunt.internhunt.util.EncryptedStringConverter;
import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "users")
public class User
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, unique = true, length = 150)
    private String email;

    // BCrypt hash — never the raw password. Nullable only so any rows
    // seeded before auth existed don't fail validation; every account
    // created through /api/auth/register always has one.
    @JsonIgnore
    @Column(length = 100)
    private String passwordHash;

    @Column(length = 15)
    private String phone;

    @Column(length = 500)
    private String resumeUrl;

    @Column(length = 255)
    private String resumeFileName;

    // Full extracted text from the last uploaded resume — cached so the
    // matching/suggestion flow doesn't need the original file re-uploaded
    // every time skills are re-derived. Encrypted at rest (AES-256-GCM,
    // see EncryptedStringConverter) since this is PII the user uploaded
    // expecting it to be handled carefully, not scraped listing data —
    // the column stays TEXT-typed; ciphertext is bigger than plaintext
    // but a resume's a few KB at most, nowhere near the TEXT limit.
    @Column(columnDefinition = "TEXT")
    @Convert(converter = EncryptedStringConverter.class)
    private String resumeText;

    @Column(length = 500)
    private String githubUrl;

    @Column(length = 500)
    private String linkedinUrl;

    @Column(length = 200)
    private String college;

    private Integer graduationYear;

    @Column(nullable = false)
    private Boolean emailVerified = false;

    @Column(nullable = false)
    private Boolean phoneVerified = false;

    // BCrypt hash of the current 6-digit OTP, same PasswordEncoder used for
    // login passwords — reused rather than storing the code in plaintext,
    // even though its blast radius is small (10-minute expiry, one-time
    // use). Null once verified or never requested. @JsonIgnore rather than
    // relying on every controller to remember to null this out before
    // returning a User, the way passwordHash's handling does elsewhere in
    // this codebase — that pattern works but is one missed call site away
    // from a leak; this field can't leak by omission.
    @JsonIgnore
    @Column(length = 100)
    private String phoneOtpCodeHash;

    private LocalDateTime phoneOtpExpiry;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role = Role.USER;

    public enum Role { USER, ADMIN }

    @JsonIgnore
    @Column(length = 100)
    private String verificationToken;

    @JsonIgnore
    @Column(length = 100)
    private String resetToken;

    private LocalDateTime resetTokenExpiry;

    @Column(updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate()
    {
        createdAt = LocalDateTime.now();
    }

    // Getters and Setters
    public Integer getId()
    {
        return id;
    }

    public void setId(Integer id)
    {
        this.id = id;
    }

    public String getName()
    {
        return name;
    }

    public void setName(String name)
    {
        this.name = name;
    }

    public String getEmail()
    {
        return email;
    }

    public void setEmail(String email)
    {
        this.email = email;
    }

    public String getPasswordHash()
    {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash)
    {
        this.passwordHash = passwordHash;
    }

    public String getPhone()
    {
        return phone;
    }

    public void setPhone(String phone)
    {
        this.phone = phone;
    }

    public String getResumeUrl()
    {
        return resumeUrl;
    }

    public void setResumeUrl(String resumeUrl)
    {
        this.resumeUrl = resumeUrl;
    }

    public String getResumeFileName()
    {
        return resumeFileName;
    }

    public void setResumeFileName(String resumeFileName)
    {
        this.resumeFileName = resumeFileName;
    }

    public String getResumeText()
    {
        return resumeText;
    }

    public void setResumeText(String resumeText)
    {
        this.resumeText = resumeText;
    }

    public String getGithubUrl()
    {
        return githubUrl;
    }

    public void setGithubUrl(String githubUrl)
    {
        this.githubUrl = githubUrl;
    }

    public String getLinkedinUrl()
    {
        return linkedinUrl;
    }

    public void setLinkedinUrl(String linkedinUrl)
    {
        this.linkedinUrl = linkedinUrl;
    }

    public String getCollege()
    {
        return college;
    }

    public void setCollege(String college)
    {
        this.college = college;
    }

    public Integer getGraduationYear()
    {
        return graduationYear;
    }

    public void setGraduationYear(Integer graduationYear)
    {
        this.graduationYear = graduationYear;
    }

    public LocalDateTime getCreatedAt()
    {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt)
    {
        this.createdAt = createdAt;
    }

    public Boolean getEmailVerified()
    {
        return emailVerified;
    }

    public void setEmailVerified(Boolean emailVerified)
    {
        this.emailVerified = emailVerified;
    }

    public Boolean getPhoneVerified()
    {
        return phoneVerified;
    }

    public void setPhoneVerified(Boolean phoneVerified)
    {
        this.phoneVerified = phoneVerified;
    }

    public String getPhoneOtpCodeHash()
    {
        return phoneOtpCodeHash;
    }

    public void setPhoneOtpCodeHash(String phoneOtpCodeHash)
    {
        this.phoneOtpCodeHash = phoneOtpCodeHash;
    }

    public LocalDateTime getPhoneOtpExpiry()
    {
        return phoneOtpExpiry;
    }

    public void setPhoneOtpExpiry(LocalDateTime phoneOtpExpiry)
    {
        this.phoneOtpExpiry = phoneOtpExpiry;
    }

    public Role getRole()
    {
        return role;
    }

    public void setRole(Role role)
    {
        this.role = role;
    }

    public String getVerificationToken()
    {
        return verificationToken;
    }

    public void setVerificationToken(String verificationToken)
    {
        this.verificationToken = verificationToken;
    }

    public String getResetToken()
    {
        return resetToken;
    }

    public void setResetToken(String resetToken)
    {
        this.resetToken = resetToken;
    }

    public LocalDateTime getResetTokenExpiry()
    {
        return resetTokenExpiry;
    }

    public void setResetTokenExpiry(LocalDateTime resetTokenExpiry)
    {
        this.resetTokenExpiry = resetTokenExpiry;
    }
}