package com.company.hrerp.identity.provisioning;

import java.security.SecureRandom;

/** One-time temporary passwords for new logins. Never stored or logged by the application. */
public final class TemporaryPasswords {
    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ", LOWER = "abcdefghijkmnopqrstuvwxyz", DIGITS = "23456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private TemporaryPasswords() {}

    /** Four groups of four characters, always with an upper-case letter, a lower-case letter and a digit. */
    public static String generate() {
        String all = UPPER + LOWER + DIGITS;
        while (true) {
            var chars = new StringBuilder();
            for (int i = 0; i < 16; i++) chars.append(all.charAt(RANDOM.nextInt(all.length())));
            String s = chars.toString();
            if (s.chars().anyMatch(Character::isUpperCase) && s.chars().anyMatch(Character::isLowerCase) && s.chars().anyMatch(Character::isDigit))
                return s.substring(0, 4) + "-" + s.substring(4, 8) + "-" + s.substring(8, 12) + "-" + s.substring(12);
        }
    }
}
