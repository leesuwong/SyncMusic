package syncmusic.model;

public final class PasswordPolicy {
    public static final String DESCRIPTION = "비밀번호는 8자 이상 입력하세요.";

    public static void validate(String value) {
        if (value == null || value.length() < 8)
            throw new IllegalArgumentException(DESCRIPTION);
        if (value.length() > 128)
            throw new IllegalArgumentException("비밀번호가 너무 깁니다.");
    }

    private PasswordPolicy() {}
}
