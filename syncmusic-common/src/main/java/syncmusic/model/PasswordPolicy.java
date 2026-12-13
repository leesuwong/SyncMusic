package syncmusic.model;

public final class PasswordPolicy {
    public static final String DESCRIPTION = "비밀번호는 8~128자로 입력하세요.";

    public static void validate(String value) {
        if (value == null || value.length() < 8 || value.length() > 128)
            throw new IllegalArgumentException(DESCRIPTION);
    }

    private PasswordPolicy() {}
}
