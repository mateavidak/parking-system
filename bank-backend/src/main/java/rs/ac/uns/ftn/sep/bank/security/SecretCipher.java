package rs.ac.uns.ftn.sep.bank.security;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import rs.ac.uns.ftn.sep.bank.config.SecurityProperties;

/**
 * Envelope encryption of secrets (Z2). Every value gets its own random data key (DEK); the value
 * is encrypted with the DEK and the DEK with the master key, both with AES-256-GCM. Stored format:
 * {@code "v1:" + Base64(IV || encrypted DEK || tag) + ":" + Base64(IV || encrypted value || tag)}.
 */
@Component
public class SecretCipher {

    private static final String VERSION = "v1";
    private static final String SEPARATOR = ":";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int KEY_BYTES = 32;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecureRandom random = new SecureRandom();
    private final SecretKeySpec masterKey;

    @Autowired
    public SecretCipher(SecurityProperties properties) {
        this(properties.masterKey());
    }

    SecretCipher(String base64MasterKey) {
        byte[] key = decodeMasterKey(base64MasterKey);
        try {
            this.masterKey = new SecretKeySpec(key, "AES");
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    private static byte[] decodeMasterKey(String base64MasterKey) {
        byte[] key;
        try {
            key = Base64.getDecoder().decode(base64MasterKey == null ? "" : base64MasterKey.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("BANK_MASTER_KEY nije ispravan Base64 zapis");
        }
        if (key.length != KEY_BYTES) {
            Arrays.fill(key, (byte) 0);
            throw new IllegalStateException("BANK_MASTER_KEY mora biti tačno " + KEY_BYTES + " bajta (Base64)");
        }
        return key;
    }

    public String encrypt(String plaintext) {
        if (plaintext == null) {
            throw new IllegalArgumentException("plaintext must not be null");
        }
        byte[] dek = new byte[KEY_BYTES];
        random.nextBytes(dek);
        byte[] value = plaintext.getBytes(StandardCharsets.UTF_8);
        try {
            byte[] encryptedValue = seal(new SecretKeySpec(dek, "AES"), value);
            byte[] encryptedDek = seal(masterKey, dek);
            Base64.Encoder b64 = Base64.getEncoder();
            return VERSION + SEPARATOR + b64.encodeToString(encryptedDek) + SEPARATOR
                    + b64.encodeToString(encryptedValue);
        } catch (GeneralSecurityException ex) {
            throw new SecretCipherException("Šifrovanje nije uspelo", ex);
        } finally {
            Arrays.fill(dek, (byte) 0);
            Arrays.fill(value, (byte) 0);
        }
    }

    public String decrypt(String stored) {
        String[] parts = stored == null ? new String[0] : stored.split(SEPARATOR, -1);
        if (parts.length != 3 || !VERSION.equals(parts[0])) {
            throw new SecretCipherException("Neispravan format šifrovanog zapisa", null);
        }
        byte[] dek = null;
        try {
            Base64.Decoder b64 = Base64.getDecoder();
            dek = open(masterKey, b64.decode(parts[1]));
            if (dek.length != KEY_BYTES) {
                throw new SecretCipherException("Neispravan ključ podataka", null);
            }
            byte[] value = open(new SecretKeySpec(dek, "AES"), b64.decode(parts[2]));
            try {
                return new String(value, StandardCharsets.UTF_8);
            } finally {
                Arrays.fill(value, (byte) 0);
            }
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            throw new SecretCipherException("Dešifrovanje nije uspelo", ex);
        } finally {
            if (dek != null) {
                Arrays.fill(dek, (byte) 0);
            }
        }
    }

    /** Returns IV || ciphertext || tag. */
    private byte[] seal(SecretKeySpec key, byte[] plaintext) throws GeneralSecurityException {
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
        byte[] sealed = cipher.doFinal(plaintext);
        return ByteBuffer.allocate(IV_BYTES + sealed.length).put(iv).put(sealed).array();
    }

    private static byte[] open(SecretKeySpec key, byte[] data) throws GeneralSecurityException {
        if (data.length <= IV_BYTES) {
            throw new GeneralSecurityException("ciphertext too short");
        }
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, data, 0, IV_BYTES));
        return cipher.doFinal(data, IV_BYTES, data.length - IV_BYTES);
    }

    /** Encryption or decryption failure; never contains the secret value. */
    public static class SecretCipherException extends RuntimeException {
        public SecretCipherException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
