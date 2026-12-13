package com.comebackroom.domain.member.validation;

import java.util.regex.Pattern;

public final class NicknameValidator {

    private static final Pattern NICKNAME_PATTERN = Pattern.compile("[가-힣a-zA-Z0-9]{2,10}");

    private NicknameValidator() {
    }

    public static boolean isValid(String nickname) {
        return nickname != null && NICKNAME_PATTERN.matcher(nickname).matches();
    }
}
