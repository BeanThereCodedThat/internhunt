package com.internhunt.internhunt.util;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * JPA converter that transparently encrypts a String column at rest with
 * AES-256-GCM. Apply with @Convert(converter = EncryptedStringConverter.class)
 * on a field — reads/writes stay plain Java Strings everywhere else in the
 * codebase; only the DB column contents are ciphertext.
 *
 * Stored format (all base64-encoded together): [12-byte random IV][ciphertext + 16-byte GCM tag].
 * A fresh random IV is generated per write, so encrypting the same text
 * twice produces different ciphertext — this is expected and required for
 * GCM's security guarantees, not a bug.
 *
 * The key itself is set once at startup by EncryptionConfig (see that
 * class for why this isn't a normal Spring @Value injection). If you see
 * IllegalStateException("Encryption key not initialized"), the app
 * context didn't fully start — check the startup logs for the real
 * error (most likely a missing/invalid RESUME_ENCRYPTION_KEY).
 *
 * Not applied automatically (no autoApply=true) — opt in per-field with
 * @Convert so it's always an explicit, visible decision which columns are
 * encrypted, rather than something that silently changes when a new
 * String field is added to an entity.
 */
@Converter
public class EncryptedStringConverter implements AttributeConverter<String, String>
{
    private static final int GCM_IV_LENGTH_BYTES = 12;
    private static final int GCM_TAG_LENGTH_BITS = 128;

    private static volatile SecretKey key;
    private static final SecureRandom RANDOM = new SecureRandom();

    public static void setKey(SecretKey k)
    {
        key = k;
    }

    @Override
    public String convertToDatabaseColumn(String plainText)
    {
        if (plainText == null) return null;
        try
        {
            byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
            RANDOM.nextBytes(iv);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, requireKey(), new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plainText.getBytes(java.nio.charset.StandardCharsets.UTF_8));

            ByteBuffer buffer = ByteBuffer.allocate(iv.length + ciphertext.length);
            buffer.put(iv);
            buffer.put(ciphertext);
            return Base64.getEncoder().encodeToString(buffer.array());
        }
        catch (GeneralSecurityException e)
        {
            throw new IllegalStateException("Failed to encrypt column value", e);
        }
    }

    @Override
    public String convertToEntityAttribute(String storedValue)
    {
        if (storedValue == null) return null;
        try
        {
            byte[] raw = Base64.getDecoder().decode(storedValue);
            ByteBuffer buffer = ByteBuffer.wrap(raw);
            byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
            buffer.get(iv);
            byte[] ciphertext = new byte[buffer.remaining()];
            buffer.get(ciphertext);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, requireKey(), new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
            byte[] plaintext = cipher.doFinal(ciphertext);
            return new String(plaintext, java.nio.charset.StandardCharsets.UTF_8);
        }
        catch (GeneralSecurityException e)
        {
            // Most common real-world cause: the value was written before
            // encryption was added (plaintext already in the column) or
            // with a different key. We don't silently return garbage —
            // fail loudly so it's investigated rather than shown to a user.
            throw new IllegalStateException(
                "Failed to decrypt column value — wrong key, or value predates encryption being enabled", e);
        }
        catch (IllegalArgumentException e)
        {
            throw new IllegalStateException("Stored value is not valid base64 ciphertext", e);
        }
    }

    private static SecretKey requireKey()
    {
        SecretKey k = key;
        if (k == null)
        {
            throw new IllegalStateException(
                "Encryption key not initialized — EncryptionConfig must run before any entity " +
                "with an @Convert(EncryptedStringConverter) field is loaded or saved.");
        }
        return k;
    }
}
