package ai.coyot.hr.privacy;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Locks sensitive values (ID numbers, bank accounts) before they reach the database.
 *
 * <p>AES-256-GCM: each value gets its own random starting value, and is tied to the kind of field it belongs to,
 * so a value copied into another field will not open. The key comes from the {@code APP_DATA_KEY} setting
 * (32 random bytes, base64), never from the database or from git. Stored text looks like {@code v1:<base64>}; the
 * "v1" lets a later key change tell old and new values apart.
 */
@Component
public class FieldCipher {

    private static final String VERSION = "v1:";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecretKeySpec indexKey;
    private final SecureRandom random = new SecureRandom();

    FieldCipher(@Value("${app.data-key}") String base64Key) {
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(base64Key.strip());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("APP_DATA_KEY must be base64 text of 32 bytes", e);
        }
        if (raw.length != 32) {
            throw new IllegalStateException("APP_DATA_KEY must be base64 text of 32 bytes");
        }
        key = new SecretKeySpec(raw, "AES");
        // A second key made from the first, so the search fingerprint and the lock never share a key.
        indexKey = new SecretKeySpec(hmac(raw, "index".getBytes(StandardCharsets.UTF_8)), "HmacSHA256");
    }

    /** {@code purpose} names the field, for example "employee_identifiers.value". */
    public String encrypt(String purpose, String plain) {
        try {
            var iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(purpose.getBytes(StandardCharsets.UTF_8));
            var sealed = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            var joined = new byte[IV_BYTES + sealed.length];
            System.arraycopy(iv, 0, joined, 0, IV_BYTES);
            System.arraycopy(sealed, 0, joined, IV_BYTES, sealed.length);
            return VERSION + Base64.getEncoder().encodeToString(joined);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not encrypt", e);
        }
    }

    public String decrypt(String purpose, String stored) {
        if (!stored.startsWith(VERSION)) {
            throw new IllegalStateException("Unknown encryption version");
        }
        try {
            var joined = Base64.getDecoder().decode(stored.substring(VERSION.length()));
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, joined, 0, IV_BYTES));
            cipher.updateAAD(purpose.getBytes(StandardCharsets.UTF_8));
            return new String(cipher.doFinal(joined, IV_BYTES, joined.length - IV_BYTES), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("Could not decrypt", e);
        }
    }

    /** The same input always gives the same fingerprint, so equal numbers can be found without opening them. */
    public String fingerprint(String purpose, String plain) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(indexKey);
            mac.update(purpose.getBytes(StandardCharsets.UTF_8));
            mac.update((byte) 0);
            return HexFormat.of().formatHex(mac.doFinal(plain.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not fingerprint", e);
        }
    }

    /** Shows only the last four characters, for people without the right to see the whole value. */
    public static String mask(String plain) {
        var shown = plain.length() > 4 ? plain.substring(plain.length() - 4) : "";
        return "•".repeat(Math.max(4, plain.length() - shown.length())) + shown;
    }

    private static byte[] hmac(byte[] rawKey, byte[] data) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(rawKey, "HmacSHA256"));
            return mac.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
