package org.eclipse.slm.ansible_service.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecretPlaceholderTest {

    @Test
    void replacesEveryPlaceholder() {
        var text = "a: " + SecretPlaceholder.of("client_secret") + "\nb: x" + SecretPlaceholder.of("pw") + "y"
                + SecretPlaceholder.of("client_secret");

        assertThat(SecretPlaceholder.resolve(text, Map.of("client_secret", "s-1", "pw", "s-2")))
                .isEqualTo("a: s-1\nb: xs-2ys-1");
    }

    @Test
    void insertsValuesLiterallyAndOnlyOnce() {
        var value = "$1\\" + SecretPlaceholder.of("other");

        assertThat(SecretPlaceholder.resolve(SecretPlaceholder.of("pw"), Map.of("pw", value, "other", "no")))
                .isEqualTo(value);
    }

    @Test
    void leavesOtherTextAlone() {
        assertThat(SecretPlaceholder.resolve(null, Map.of())).isNull();
        assertThat(SecretPlaceholder.resolve("__init__ ${X} {{ y }}", null)).isEqualTo("__init__ ${X} {{ y }}");
    }

    @Test
    void unknownSecretVariableIsRejected() {
        assertThatThrownBy(() -> SecretPlaceholder.resolve(SecretPlaceholder.of("pw"), Map.of("other", "value-1")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("'pw'").hasMessageNotContaining("value-1");
        assertThatThrownBy(() -> SecretPlaceholder.resolve(SecretPlaceholder.of("pw"), null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "a b", "a__b", "_a", "a_", "a-b"})
    void ambiguousNamesAreRejected(String name) {
        assertThatThrownBy(() -> SecretPlaceholder.of(name)).isInstanceOf(IllegalArgumentException.class);
    }
}
