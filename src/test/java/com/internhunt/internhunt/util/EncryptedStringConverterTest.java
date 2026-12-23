package com.internhunt.internhunt.util;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for EncryptedStringConverter — this guards resume text at
 * rest, so it's worth verifying directly rather than only trusting it
 * works because the app boots. No Spring context needed: the converter
 * reads its key from a static field set once here, mirroring how
 * EncryptionConfig sets it for real at app startup.
 */
class EncryptedStringConverterTest
{
    private final EncryptedStringConverter converter = new EncryptedStringConverter();

    @BeforeAll
    static void setTestKey()
    {
        byte[] key = Base64.getDecoder().decode("dGVzdC1vbmx5LWtleS1kby1ub3QtdXNlLWluLXByb2Q=");
        EncryptedStringConverter.setKey(new SecretKeySpec(key, "AES"));
    }

    @Test
    void encryptThenDecryptReturnsOriginalText()
    {
        String original = "B.Tech CSE, Python, Java, React — full resume text goes here.";

        String ciphertext = converter.convertToDatabaseColumn(original);
        String decrypted = converter.convertToEntityAttribute(ciphertext);

        assertEquals(original, decrypted);
    }

    @Test
    void ciphertextDoesNotContainThePlaintext()
    {
        String original = "a very findable needle string 12345";
        String ciphertext = converter.convertToDatabaseColumn(original);

        assertFalse(ciphertext.contains(original));
    }

    @Test
    void sameInputProducesDifferentCiphertextEachTime()
    {
        String original = "identical resume text";

        String a = converter.convertToDatabaseColumn(original);
        String b = converter.convertToDatabaseColumn(original);

        // Random IV per write is required for GCM's security guarantees —
        // if this ever fails, someone removed the random IV and made the
        // encryption weaker, not stronger.
        assertNotEquals(a, b);
        assertEquals(original, converter.convertToEntityAttribute(a));
        assertEquals(original, converter.convertToEntityAttribute(b));
    }

    @Test
    void nullInputStaysNullBothWays()
    {
        assertNull(converter.convertToDatabaseColumn(null));
        assertNull(converter.convertToEntityAttribute(null));
    }

    @Test
    void tamperedCiphertextFailsLoudlyRatherThanReturningGarbage()
    {
        String ciphertext = converter.convertToDatabaseColumn("sensitive content");
        byte[] raw = Base64.getDecoder().decode(ciphertext);
        raw[raw.length - 1] ^= 0x01; // flip a bit in the GCM tag/ciphertext
        String tampered = Base64.getEncoder().encodeToString(raw);

        // GCM's authentication tag must catch this — decrypting tampered
        // ciphertext should throw, never silently return wrong plaintext.
        assertThrows(IllegalStateException.class, () -> converter.convertToEntityAttribute(tampered));
    }

    @Test
    void nonBase64InputFailsLoudly()
    {
        assertThrows(IllegalStateException.class,
                () -> converter.convertToEntityAttribute("not valid base64!!! ###"));
    }
}
