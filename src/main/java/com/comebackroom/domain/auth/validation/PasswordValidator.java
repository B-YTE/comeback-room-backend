package com.comebackroom.domain.auth.validation;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

public final class PasswordValidator {

    private static final Pattern ENGLISH_LETTER = Pattern.compile("[a-zA-Z]");
    private static final Pattern DIGIT = Pattern.compile("[0-9]");
    private static final int BCRYPT_MAX_PASSWORD_BYTES = 72;

    private PasswordValidator() {
    }

    public static boolean isValid(String password, String passwordConfirm) {
        return password != null
                && password.codePointCount(0, password.length()) >= 8
                && password.getBytes(StandardCharsets.UTF_8).length <= BCRYPT_MAX_PASSWORD_BYTES
                && ENGLISH_LETTER.matcher(password).find()
                && DIGIT.matcher(password).find()
                && password.equals(passwordConfirm);
    }
}
