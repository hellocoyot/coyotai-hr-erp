package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.coyot.hr.privacy.FieldCipher;
import java.lang.reflect.Constructor;
import java.util.Base64;
import org.junit.jupiter.api.Test;

/** Known-answer style checks of the lock on sensitive values. */
class FieldCipherTest {

    static final String KEY = Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());

    private static FieldCipher cipher(String key) throws Exception {
        Constructor<FieldCipher> constructor = FieldCipher.class.getDeclaredConstructor(String.class);
        constructor.setAccessible(true);
        return constructor.newInstance(key);
    }

    @Test
    void aValueComesBackAsItWentIn() throws Exception {
        var cipher = cipher(KEY);
        var sealed = cipher.encrypt("field.a", "ABCDE1234F");
        assertThat(sealed).startsWith("v1:").doesNotContain("ABCDE1234F");
        assertThat(cipher.decrypt("field.a", sealed)).isEqualTo("ABCDE1234F");
        // Each lock uses its own starting value, so equal values do not look equal.
        assertThat(cipher.encrypt("field.a", "ABCDE1234F")).isNotEqualTo(sealed);
    }

    @Test
    void aValueMovedToAnotherFieldOrKeyWillNotOpen() throws Exception {
        var sealed = cipher(KEY).encrypt("field.a", "secret");
        assertThatThrownBy(() -> cipher(KEY).decrypt("field.b", sealed)).isInstanceOf(IllegalStateException.class);
        var other = Base64.getEncoder().encodeToString("ffffffffffffffffffffffffffffffff".getBytes());
        assertThatThrownBy(() -> cipher(other).decrypt("field.a", sealed)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> cipher(KEY).decrypt("field.a", sealed.substring(0, sealed.length() - 4) + "AAAA"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void theFingerprintIsSteadyAndDependsOnTheFieldAndKey() throws Exception {
        var cipher = cipher(KEY);
        assertThat(cipher.fingerprint("a", "123")).isEqualTo(cipher.fingerprint("a", "123")).hasSize(64);
        assertThat(cipher.fingerprint("a", "123")).isNotEqualTo(cipher.fingerprint("b", "123"))
                .isNotEqualTo(cipher.fingerprint("a", "124"));
        var other = cipher(Base64.getEncoder().encodeToString("ffffffffffffffffffffffffffffffff".getBytes()));
        assertThat(other.fingerprint("a", "123")).isNotEqualTo(cipher.fingerprint("a", "123"));
    }

    @Test
    void maskingShowsOnlyTheLastFourCharacters() {
        assertThat(FieldCipher.mask("ABCDE1234F")).isEqualTo("••••••234F");
        assertThat(FieldCipher.mask("123456789012")).isEqualTo("••••••••9012");
        assertThat(FieldCipher.mask("1234")).isEqualTo("••••");
        assertThat(FieldCipher.mask("12")).isEqualTo("••••");
    }

    @Test
    void aBadKeyStopsTheApplication() {
        assertThatThrownBy(() -> cipher("not base64!!")).cause().hasMessageContaining("APP_DATA_KEY");
        assertThatThrownBy(() -> cipher(Base64.getEncoder().encodeToString("short".getBytes())))
                .cause().hasMessageContaining("APP_DATA_KEY");
    }
}
