package com.internhunt.internhunt.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.internhunt.internhunt.util.EncryptedStringConverter;

import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;

/**
 * Loads the AES-256 key used to encrypt sensitive TEXT columns at rest
 * (currently: User.resumeText — see EncryptedStringConverter) and hands
 * it to the converter.
 *
 * Why a separate bean instead of injecting @Value directly into the
 * converter: JPA AttributeConverters are instantiated by Hibernate, not
 * Spring, so they don't get Spring's dependency injection out of the box
 * (that requires extra Hibernate/Spring bean-container wiring). Simpler
 * and more obviously correct to have one small Spring-managed bean read
 * the config and push it into a static field the converter can see —
 * this bean's constructor runs during context startup, well before any
 * entity with an encrypted field is loaded.
 *
 * IMPORTANT: changing app.encryption.key (RESUME_ENCRYPTION_KEY) after
 * data has already been encrypted with the old key makes that existing
 * data permanently unreadable — there's no re-encryption/rotation tool
 * here. Set it once, back it up somewhere safe (e.g. your secrets
 * manager), and treat it like you'd treat a database password.
 */
@Component
public class EncryptionConfig
{
    public EncryptionConfig(@Value("${app.encryption.key}") String base64Key)
    {
        byte[] decoded;
        try
        {
            decoded = Base64.getDecoder().decode(base64Key);
        }
        catch (IllegalArgumentException e)
        {
            throw new IllegalStateException(
                "app.encryption.key (RESUME_ENCRYPTION_KEY) is not valid base64. " +
                "Generate one with: openssl rand -base64 32", e);
        }
        if (decoded.length != 32)
        {
            throw new IllegalStateException(
                "app.encryption.key (RESUME_ENCRYPTION_KEY) must decode to exactly 32 bytes " +
                "for AES-256 — got " + decoded.length + ". Generate one with: openssl rand -base64 32");
        }
        EncryptedStringConverter.setKey(new SecretKeySpec(decoded, "AES"));
    }
}
