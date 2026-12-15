package com.company.hrerp.employee;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import org.junit.jupiter.api.Test;

class TemporaryPasswordTest {
    @Test void temporaryPasswordsAreLongMixedAndDifferentEveryTime() {
        var seen = new HashSet<String>();
        for (int i = 0; i < 2000; i++) {
            String password = EmployeeLoginService.temporaryPassword();
            assertThat(password).matches("[A-Za-z0-9]{4}(-[A-Za-z0-9]{4}){3}");
            assertThat(password).matches(".*[A-Z].*").matches(".*[a-z].*").matches(".*[0-9].*");
            assertThat(password).doesNotContain("0", "O", "1", "l", "I");
            seen.add(password);
        }
        assertThat(seen).hasSize(2000);
    }
}
