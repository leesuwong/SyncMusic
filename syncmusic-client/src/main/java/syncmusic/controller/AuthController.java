package syncmusic.controller;

import javafx.animation.*;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.util.Duration;

import syncmusic.auth.LoginPreferences;
import syncmusic.model.*;
import syncmusic.ui.*;

import java.util.*;
import java.util.function.*;

/** Minimal opaque authentication UI. Secrets live only in fields while the request is in flight. */
public final class AuthController extends BorderPane implements AutoCloseable {
    private final StackPane forms = new StackPane();
    private final VBox login = new VBox(16), verification = new VBox(12);
    private final TextField username,
            email = new TextField(),
            identity = new TextField(),
            nick = new TextField(),
            code = new TextField();
    private final PasswordField password,
            newPassword = new PasswordField(),
            confirm = new PasswordField(),
            proof = new PasswordField();
    private final Label message = new Label(),
            connection = new Label("서버 연결 확인 전"),
            countdown = new Label(),
            heading = new Label(),
            policy = new Label(PasswordPolicy.DESCRIPTION);
    private final CheckBox remember = new CheckBox("아이디 기억하기");
    private final Button send = new Button("인증번호 보내기"),
            verify = new Button("확인"),
            finish = new Button(),
            loginButton;
    private final LoginPreferences preferences;
    private final BiConsumer<EmailAction, Consumer<EmailResult>> remote;
    private final Supplier<UserInfo> account;
    private final Runnable enrollmentClosed;
    private final LpView lp;
    private final Timeline timer;
    private String purpose = "RESET", challenge, grant;
    private long expires, retry;
    private int generation;
    private boolean busy;
    private final Node newPasswordBox, confirmBox, proofBox;

    public AuthController(
            TextField username,
            PasswordField password,
            TextField host,
            TextField port,
            Button loginButton,
            ThemeManager themes,
            LoginPreferences preferences,
            BiConsumer<EmailAction, Consumer<EmailResult>> remote,
            Supplier<UserInfo> account,
            Runnable enrollmentClosed,
            Runnable probe,
            Runnable minimize,
            Runnable maximize,
            Runnable close,
            Function<String, Node> icons) {
        this.username = username;
        this.password = password;
        this.loginButton = loginButton;
        this.preferences = preferences;
        this.remote = remote;
        this.account = account;
        this.enrollmentClosed = enrollmentClosed;
        setId("authScreen");
        getStyleClass().add("auth-screen");
        HBox chrome =
                new HBox(
                        12,
                        icons.apply("logo"),
                        label("SyncMusic", "brand"),
                        spacer(),
                        chrome("최소화", icons.apply("minimize"), minimize),
                        chrome("최대화", icons.apply("maximize"), maximize),
                        chrome("닫기", icons.apply("close"), close));
        chrome.setId("authChrome");
        chrome.setAlignment(Pos.CENTER_LEFT);
        chrome.getStyleClass().add("auth-chrome");
        setTop(chrome);
        lp = new LpView(540, themes.motion);
        lp.setId("authLp");
        lp.setPlaying(true);
        lp.setFloating(true);
        StackPane art = new StackPane(lp);
        art.setMinWidth(0);
        art.setPrefWidth(540);
        art.getStyleClass().add("auth-art");
        login.setMaxWidth(490);
        login.setMaxHeight(Region.USE_PREF_SIZE);
        login.getStyleClass().add("auth-form");
        login.setId("loginForm");
        Label brand = label("SyncMusic", "auth-brand"),
                tagline = label("같은 음악, 같은 순간.", "auth-tagline");
        brand.setGraphic(icons.apply("logo"));
        brand.setGraphicTextGap(14);
        username.setPromptText("아이디를 입력하세요");
        password.setPromptText("비밀번호를 입력하세요");
        remember.setId("rememberUsername");
        remember.setSelected(!preferences.username.isBlank());
        username.setText(preferences.username);
        remember.setOnAction(e -> {
            if (!remember.isSelected()) saveUsername();
        });
        loginButton.setText("로그인");
        loginButton.setMaxWidth(Double.MAX_VALUE);
        loginButton.getStyleClass().add("primary");
        loginButton.setId("connectButton");
        password.setOnAction(e -> loginButton.fire());
        username.setOnAction(e -> loginButton.fire());
        Button signup = new Button("회원가입"), reset = new Button("비밀번호 찾기");
        signup.setId("openSignup");
        reset.setId("openReset");
        signup.setOnAction(e -> show("REGISTER"));
        reset.setOnAction(e -> show("RESET"));
        signup.getStyleClass().add("auth-link");
        reset.getStyleClass().add("auth-link");
        HBox options = new HBox(12, remember, spacer(), reset);
        options.setAlignment(Pos.CENTER_LEFT);
        HBox links = new HBox(10, label("아직 계정이 없으신가요?", "muted"), signup);
        links.setAlignment(Pos.CENTER);
        Button retryButton = new Button("다시 연결");
        retryButton.setId("authRetry");
        retryButton.getStyleClass().add("auth-link");
        retryButton.setOnAction(e -> probe.run());
        HBox server = new HBox(12, connection, retryButton);
        server.setAlignment(Pos.CENTER_LEFT);
        VBox address = new VBox(8, label("서버 주소 / 포트", "muted"), new HBox(8, host, port));
        TitledPane endpoint = new TitledPane("서버 연결", address);
        endpoint.setExpanded(false);
        endpoint.setAnimated(false);
        login.getChildren()
                .addAll(
                        brand,
                        tagline,
                        label("친구와 함께하는 음악 감상", "muted"),
                        usernameBox(username, icons),
                        passwordBox(password, icons),
                        options,
                        loginButton,
                        links,
                        server,
                        endpoint);
        verification.getStyleClass().add("auth-form");
        verification.setMaxWidth(570);
        verification.setMaxHeight(Region.USE_PREF_SIZE);
        verification.setId("verificationForm");
        heading.getStyleClass().add("auth-tagline");
        identity.setPromptText("아이디");
        identity.setId("verificationUsername");
        email.setPromptText("가입 이메일");
        email.setId("verificationEmail");
        nick.setPromptText("닉네임");
        nick.setId("signupNickname");
        code.setPromptText("이메일 인증번호 6자리");
        code.setId("verificationCode");
        code.setTextFormatter(
                new TextFormatter<String>(change ->
                        change.getControlNewText().matches("[0-9]{0,6}") ? change : null));
        newPassword.setPromptText("새 비밀번호");
        newPassword.setId("verificationPassword");
        confirm.setPromptText("새 비밀번호 확인");
        confirm.setId("verificationConfirm");
        proof.setPromptText("현재 비밀번호로 본인 확인");
        proof.setId("emailCurrentPassword");
        newPasswordBox = passwordBox(newPassword, icons);
        confirmBox = passwordBox(confirm, icons);
        proofBox = passwordBox(proof, icons);
        send.setId("sendVerification");
        verify.setId("verifyCode");
        finish.setId("finishVerification");
        finish.getStyleClass().add("primary");
        send.setOnAction(e -> request());
        verify.setOnAction(e -> submit("VERIFY"));
        finish.setOnAction(e -> {
            if (!purpose.equals("ENROLL")) {
                try {
                    PasswordPolicy.validate(newPassword.getText());
                    if (!newPassword.getText().equals(confirm.getText()))
                        throw new IllegalArgumentException("비밀번호 확인이 일치하지 않습니다.");
                    if (purpose.equals("REGISTER")
                            && (nick.getText().isBlank() || nick.getText().length() > 24))
                        throw new IllegalArgumentException("닉네임은 1~24자로 입력하세요.");
                } catch (IllegalArgumentException error) {
                    message(error.getMessage());
                    return;
                }
            }
            submit("FINISH");
        });
        Button back = new Button("로그인으로 돌아가기");
        back.setId("authBack");
        back.setOnAction(e -> {
            if (purpose.equals("ENROLL")) enrollmentClosed.run();
            showLogin();
        });
        verification
                .getChildren()
                .addAll(
                        heading,
                        label("이메일 소유권을 확인한 뒤 계속합니다.", "muted"),
                        identity,
                        nick,
                        email,
                        proofBox,
                        new HBox(10, send, verify),
                        code,
                        countdown,
                        newPasswordBox,
                        confirmBox,
                        policy,
                        new HBox(12, back, finish));
        identity.textProperty().addListener((o, a, b) -> invalidate());
        email.textProperty().addListener((o, a, b) -> invalidate());
        forms.getChildren().addAll(login, verification);
        forms.setMinWidth(0);
        forms.setPadding(new Insets(30));
        ScrollPane scroll = new ScrollPane(forms);
        scroll.setFitToWidth(true);
        scroll.setFitToHeight(true);
        scroll.getStyleClass().add("auth-scroll");
        HBox center = new HBox(art, scroll);
        HBox.setHgrow(art, Priority.ALWAYS);
        HBox.setHgrow(scroll, Priority.ALWAYS);
        scroll.setMinWidth(490);
        scroll.setPrefWidth(650);
        setCenter(center);
        message.setWrapText(true);
        message.setId("authMessage");
        message.getStyleClass().add("auth-message");
        setBottom(message);
        BorderPane.setMargin(message, new Insets(0, 40, 24, 40));
        timer = new Timeline(new KeyFrame(Duration.seconds(1), e -> tick()));
        timer.setCycleCount(Animation.INDEFINITE);
        visibleProperty()
                .addListener((o, a, b) -> {
                    if (b) timer.play();
                    else timer.stop();
                });
        timer.play();
        showLogin();
    }

    private static Node usernameBox(TextField field, Function<String, Node> icons) {
        HBox row = new HBox(12, icons.apply("person"), field);
        HBox.setHgrow(field, Priority.ALWAYS);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("auth-input-shell");
        field.setAccessibleText("아이디");
        return row;
    }

    private static Node passwordBox(PasswordField secret, Function<String, Node> icons) {
        TextField visible = new TextField();
        visible.textProperty().bindBidirectional(secret.textProperty());
        visible.setPromptText(secret.getPromptText());
        visible.setOnAction(e -> {
            if (secret.getOnAction() != null) secret.getOnAction().handle(e);
        });
        visible.setVisible(false);
        visible.setManaged(false);
        Button eye = new Button();
        eye.setGraphic(icons.apply("eye-off"));
        eye.getStyleClass().add("auth-eye");
        eye.setAccessibleText("비밀번호 표시 / 숨김");
        StackPane fields = new StackPane(secret, visible);
        HBox.setHgrow(fields, Priority.ALWAYS);
        eye.setOnAction(e -> {
            boolean reveal = !visible.isVisible();
            eye.setGraphic(icons.apply(reveal ? "eye" : "eye-off"));
            visible.setVisible(reveal);
            visible.setManaged(reveal);
            secret.setVisible(!reveal);
            secret.setManaged(!reveal);
        });
        HBox row = new HBox(12, icons.apply("lock"), fields, eye);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().addAll("auth-password", "auth-input-shell");
        return row;
    }

    public Node chrome() {
        return lookup("#authChrome");
    }

    public void saveUsername() {
        try {
            preferences.save(remember.isSelected() ? username.getText().strip() : "");
        } catch (Exception e) {
            message("아이디 기억 설정을 저장하지 못했습니다.");
        }
    }

    public void connection(String value) {
        connection.setText(value);
    }

    public void message(String value) {
        message.setText(value);
    }

    public void showLogin() {
        generation++;
        busy = false;
        login.setVisible(true);
        login.setManaged(true);
        verification.setVisible(false);
        verification.setManaged(false);
        password.clear();
        message("");
        clearProof();
        tick();
    }

    public void show(String purpose) {
        generation++;
        busy = false;
        this.purpose = purpose;
        clearProof();
        login.setVisible(false);
        login.setManaged(false);
        verification.setVisible(true);
        verification.setManaged(true);
        heading.setText(
                purpose.equals("REGISTER")
                        ? "회원가입"
                        : purpose.equals("ENROLL") ? "이메일 등록 및 인증" : "비밀번호 재설정");
        finish.setText(
                purpose.equals("REGISTER")
                        ? "회원가입"
                        : purpose.equals("ENROLL") ? "이메일 등록" : "비밀번호 변경");
        identity.setText(
                purpose.equals("ENROLL") && account.get() != null
                        ? account.get().username()
                        : username.getText());
        identity.setDisable(purpose.equals("ENROLL"));
        email.clear();
        nick.clear();
        show(nick, purpose.equals("REGISTER"));
        show(proofBox, purpose.equals("ENROLL"));
        show(newPasswordBox, !purpose.equals("ENROLL"));
        show(confirmBox, !purpose.equals("ENROLL"));
        show(policy, !purpose.equals("ENROLL"));
        message("");
        tick();
    }

    private static void show(Node n, boolean shown) {
        n.setVisible(shown);
        n.setManaged(shown);
    }

    private void clearProof() {
        challenge = null;
        grant = null;
        expires = 0;
        retry = 0;
        code.clear();
        newPassword.clear();
        confirm.clear();
        proof.clear();
    }

    private void invalidate() {
        challenge = null;
        grant = null;
        expires = 0;
        generation++;
        busy = false;
        tick();
    }

    private void request() {
        if (!identity.getText().matches("[A-Za-z0-9_.-]{3,32}")
                || !email.getText().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
            message("아이디와 이메일 형식을 확인하세요.");
            return;
        }
        submit("REQUEST");
    }

    private void submit(String action) {
        if (busy) return;
        if (action.equals("VERIFY") && !code.getText().matches("[0-9]{6}")) {
            message("인증번호 6자리를 입력하세요.");
            return;
        }
        busy = true;
        int token = generation;
        tick();
        EmailAction data =
                new EmailAction(
                        action,
                        purpose,
                        identity.getText().strip(),
                        email.getText().strip(),
                        code.getText(),
                        grant,
                        action.equals("REQUEST") ? proof.getText() : newPassword.getText(),
                        nick.getText(),
                        challenge);
        remote.accept(
                data,
                result -> {
                    if (token != generation) return;
                    busy = false;
                    message(result.message());
                    if (result.ok()) {
                        if (action.equals("REQUEST")) {
                            challenge = result.challenge();
                            grant = null;
                            expires = System.currentTimeMillis() + 300000;
                            retry = System.currentTimeMillis() + 60000;
                        } else if (action.equals("VERIFY")) {
                            grant = result.grant();
                            expires = System.currentTimeMillis() + 120000;
                            challenge = null;
                        } else {
                            String done = result.message();
                            if (purpose.equals("ENROLL")) enrollmentClosed.run();
                            showLogin();
                            message(done);
                        }
                    }
                    tick();
                });
    }

    private void tick() {
        long now = System.currentTimeMillis();
        if (expires > 0 && now >= expires) {
            grant = null;
            challenge = null;
        }
        send.setDisable(busy || now < retry);
        verify.setDisable(busy || challenge == null);
        finish.setDisable(busy || grant == null);
        newPasswordBox.setDisable(grant == null || busy);
        confirmBox.setDisable(grant == null || busy);
        countdown.setText(
                expires > now
                        ? "남은 인증 시간 "
                                + ((expires - now) / 60000)
                                + ":"
                                + String.format("%02d", ((expires - now) / 1000) % 60)
                                + (retry > now
                                        ? " · 재발송 " + ((retry - now + 999) / 1000) + "초 후"
                                        : "")
                        : "인증번호는 5분, 인증 후 변경 권한은 2분 동안 유효합니다.");
    }

    public void close() {
        timer.stop();
        lp.dispose();
        clearProof();
        password.clear();
    }

    private static Region spacer() {
        Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        return r;
    }

    private static Button chrome(String label, Node icon, Runnable action) {
        Button b = new Button();
        b.setGraphic(icon);
        b.setAccessibleText(label);
        b.getStyleClass().add("icon-button");
        b.setOnAction(e -> action.run());
        return b;
    }

    private static Label label(String value, String css) {
        Label l = new Label(value);
        l.getStyleClass().add(css);
        l.setWrapText(true);
        return l;
    }
}
