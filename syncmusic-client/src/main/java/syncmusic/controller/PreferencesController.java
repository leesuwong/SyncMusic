package syncmusic.controller;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;

import syncmusic.model.UserInfo;
import syncmusic.ui.*;

import java.util.*;
import java.util.function.*;

/** Consumer-facing preferences; connection and playback objects are never recreated here. */
public final class PreferencesController extends VBox {
    private final AppearanceSettings model;
    private final Consumer<String> changed;
    private final Supplier<UserInfo> account;
    private final BiConsumer<String, String> updateAccount;
    private final Runnable logout, connect;
    private final Function<String, Node> icons;
    private int selected;
    private final Supplier<Node> sleep;
    private final Runnable enroll;
    private final StackPane details = new StackPane();
    private final List<VBox> sections = new ArrayList<>();
    private final List<ToggleButton> categories = new ArrayList<>();
    private final Map<String, List<CheckBox>> checks = new HashMap<>();

    public PreferencesController(
            AppearanceSettings model,
            Consumer<String> changed,
            Supplier<UserInfo> account,
            BiConsumer<String, String> updateAccount,
            Runnable logout,
            Runnable connect,
            Function<String, Node> icons,
            Supplier<Node> sleep,
            Runnable enroll) {
        this.model = model;
        this.changed = changed;
        this.account = account;
        this.updateAccount = updateAccount;
        this.logout = logout;
        this.connect = connect;
        this.icons = icons;
        this.sleep = sleep;
        this.enroll = enroll;
        setId("preferencesPage");
        getStyleClass().addAll("page", "preferences-page");
        setSpacing(20);
        refresh();
    }

    public void refresh() {
        getChildren().clear();
        sections.clear();
        categories.clear();
        checks.clear();
        details.getChildren().clear();
        var navigation = new VBox(10);
        navigation.setPrefWidth(210);
        navigation.setMinWidth(190);
        navigation.setMaxWidth(220);
        navigation.getStyleClass().add("preferences-navigation");
        String[] titles = {"화면 및 테마", "음악 및 재생", "함께 듣기", "알림", "계정", "프로그램 정보"};
        String[] descriptions = {
            "테마, 글자 크기, 애니메이션",
            "재생 경험 및 음량 설정",
            "친구와 함께 듣는 환경",
            "알림과 방해 금지",
            "프로필 및 계정 관리",
            "버전 및 기본값 복원"
        };
        String[] symbols = {"palette", "headphones", "people", "bell", "person", "info"};
        for (int i = 0; i < titles.length; i++) {
            final int index = i;
            ToggleButton button = new ToggleButton();
            button.setId("settingsCategory" + i);
            button.setMaxWidth(Double.MAX_VALUE);
            button.getStyleClass().add("settings-category");
            VBox text = new VBox(7, label(titles[i], "row-title"), label(descriptions[i], "muted"));
            text.setMinWidth(0);
            HBox line = new HBox(12, icons.apply(symbols[i]), text);
            line.setAlignment(Pos.CENTER_LEFT);
            button.setGraphic(line);
            button.setOnAction(e -> select(index));
            categories.add(button);
            navigation.getChildren().add(button);
        }
        sections.add(design());
        sections.add(playback());
        sections.add(together());
        sections.add(notifications());
        sections.add(profile());
        sections.add(about());
        for (int i = 0; i < sections.size(); i++) {
            VBox page = sections.get(i);
            page.getStyleClass().add("preferences-detail");
            page.getChildren()
                    .add(
                            0,
                            new VBox(
                                    8,
                                    label(titles[i], "section-title"),
                                    label(descriptions[i], "muted")));
            ScrollPane scroll = new ScrollPane(page);
            scroll.setFitToWidth(true);
            scroll.setId("settingsDetail" + i);
            details.getChildren().add(scroll);
        }
        HBox body = new HBox(20, navigation, details);
        HBox.setHgrow(details, Priority.ALWAYS);
        details.setMinWidth(0);
        VBox.setVgrow(body, Priority.ALWAYS);
        getChildren().addAll(label("설정", "page-title"), body);
        select(selected);
    }

    private void select(int index) {
        selected = index;
        for (int i = 0; i < categories.size(); i++) {
            categories.get(i).setSelected(i == index);
            Node n = details.getChildren().get(i);
            n.setVisible(i == index);
            n.setManaged(i == index);
        }
    }

    private VBox design() {
        VBox box = new VBox(20);
        FlowPane previews = new FlowPane(12, 14);
        previews.setId("themePreviews");
        ComboBox<GlassTheme> selector = new ComboBox<>();
        selector.setId("themeSelector");
        selector.getItems().setAll(GlassTheme.values());
        selector.setValue(model.theme);
        selector.setVisible(false);
        selector.setManaged(false);
        Map<GlassTheme, ToggleButton> cards = new EnumMap<>(GlassTheme.class);
        for (var theme : GlassTheme.values()) {
            Canvas preview = new Canvas(100, 76);
            var g = preview.getGraphicsContext2D();
            g.setFill(
                    new javafx.scene.paint.LinearGradient(
                            0,
                            0,
                            1,
                            1,
                            true,
                            javafx.scene.paint.CycleMethod.NO_CYCLE,
                            new javafx.scene.paint.Stop(0, Color.web(theme.blue)),
                            new javafx.scene.paint.Stop(.5, Color.web(theme.teal)),
                            new javafx.scene.paint.Stop(1, Color.web(theme.violet))));
            g.fillRoundRect(0, 0, 100, 76, 16, 16);
            g.setFill(Color.web(theme.base));
            g.fillPolygon(new double[] {0, 100, 100, 0}, new double[] {62, 39, 76, 76}, 4);
            g.setFill(Color.web(theme.dark ? "#f0bed0" : "#f9e6d4"));
            g.fillOval(65, 14, 19, 19);
            Label name = label(theme.title.replace(" Glass", "\nGlass"), "theme-card-name");
            name.setAlignment(Pos.CENTER);
            name.setMaxWidth(Double.MAX_VALUE);
            ToggleButton card = new ToggleButton();
            card.getStyleClass().add("theme-preview");
            card.setId("themeCard" + theme.name());
            card.setAccessibleText(theme.title);
            card.setGraphic(new VBox(8, preview, name));
            card.setSelected(theme == model.theme);
            card.setOnAction(e -> {
                card.setSelected(true);
                selector.setValue(theme);
            });
            cards.put(theme, card);
            previews.getChildren().add(card);
        }
        selector.valueProperty()
                .addListener((o, a, b) -> {
                    if (b != null) {
                        model.theme = b;
                        cards.forEach((t, c) -> c.setSelected(t == b));
                        changed.accept("design");
                    }
                });
        ComboBox<String> font = new ComboBox<>();
        font.setId("textSizeSelector");
        font.getItems().addAll("작게", "보통", "크게");
        font.setValue(model.textSize);
        font.setOnAction(e -> {
            model.textSize = font.getValue();
            changed.accept("design");
        });
        Button reset = new Button("디자인 기본값 복원");
        reset.setId("resetDesignButton");
        reset.setOnAction(e -> {
            model.resetDesign();
            changed.accept("design");
            refresh();
        });
        box.getChildren()
                .addAll(
                        label("테마 선택", "row-title"),
                        previews,
                        selector,
                        row("글자 크기", "화면의 글자 크기를 조절합니다.", font),
                        toggle("animations", "화면 애니메이션", "LP 회전과 부드러운 화면 전환", "animationsEnabled"),
                        toggle(
                                "coverBackground",
                                "앨범 커버 배경",
                                "커버의 색을 차분하게 보정해 배경에 적용합니다.",
                                "coverBackgroundEnabled"),
                        reset);
        return box;
    }

    private VBox playback() {
        Slider volume = new Slider(0, 1, model.defaultVolume);
        volume.setId("defaultVolume");
        volume.setPrefWidth(160);
        Label percent = label(Math.round(model.defaultVolume * 100) + "%", "muted");
        volume.valueProperty()
                .addListener((o, a, b) -> {
                    model.defaultVolume = b.doubleValue();
                    percent.setText(Math.round(b.doubleValue() * 100) + "%");
                    changed.accept("defaultVolume");
                });
        ComboBox<String> repeat = new ComboBox<>();
        repeat.setId("defaultRepeat");
        repeat.getItems().addAll("반복 없음", "전체 반복", "한 곡 반복");
        repeat.getSelectionModel().select(List.of("OFF", "ALL", "ONE").indexOf(model.repeat));
        repeat.setOnAction(e -> {
            model.repeat =
                    List.of("OFF", "ALL", "ONE").get(repeat.getSelectionModel().getSelectedIndex());
            changed.accept("policy");
        });
        return new VBox(
                10,
                row("기본 음량", "다음 실행에서 사용할 시작 음량", new HBox(8, volume, percent)),
                toggle("rememberVolume", "마지막 음량 기억", "기본 음량 대신 마지막 음량으로 시작합니다.", "rememberVolume"),
                toggle("rememberSong", "마지막 재생곡 기억", "다시 실행해도 자동 재생하지 않습니다.", "rememberSong"),
                toggle(
                        "rememberPosition",
                        "개인 재생 위치 기억",
                        "마지막 곡을 기억할 때 재생 위치도 복원합니다.",
                        "rememberPosition"),
                toggle("autoNext", "자동 다음 곡 재생", "개인 음악이 끝나면 다음 곡을 재생합니다.", "autoNext"),
                row("기본 반복 모드", "개인 재생에만 적용됩니다.", repeat),
                toggle("shuffle", "기본 랜덤 재생", "개인 재생에만 적용됩니다.", "defaultShuffle"),
                new Separator(),
                sleep.get());
    }

    private VBox together() {
        return new VBox(
                10,
                toggle("membership", "입장 및 퇴장 알림", "참여자 목록과 동기화에는 영향을 주지 않습니다.", "roomMembership"),
                toggle("chatSound", "채팅 알림음", "전체 알림음과 채팅 알림이 켜져 있을 때 재생합니다.", "roomChatSound"),
                toggle("invitations", "음악방 초대 알림", "받은 초대를 알립니다.", "roomInvitations"));
    }

    private VBox notifications() {
        return new VBox(
                10,
                toggle("chat", "채팅 알림", "메시지는 알림을 꺼도 채팅에 남습니다.", "notifyChat"),
                toggle("invitations", "초대 알림", "함께 듣기 설정과 동일한 옵션입니다.", "notifyInvitations"),
                toggle("membership", "입장 및 퇴장 알림", "함께 듣기 설정과 동일한 옵션입니다.", "notifyMembership"),
                toggle("sound", "알림음", "모든 알림음 사용", "notificationSound"),
                toggle("doNotDisturb", "방해 금지 모드", "필수 오류와 보안 경고는 계속 표시합니다.", "doNotDisturb"));
    }

    private VBox profile() {
        UserInfo user = account.get();
        if (user == null) {
            Button login = new Button("로그인 화면으로 이동");
            login.setOnAction(e -> connect.run());
            return new VBox(18, label("로그인하면 프로필을 관리할 수 있습니다.", "muted"), login);
        }
        TextField name = new TextField(user.nickname());
        name.setId("profileNickname");
        Button rename = new Button("닉네임 변경");
        rename.setId("updateNickname");
        rename.setOnAction(e -> updateAccount.accept("ACCOUNT_NICKNAME", name.getText()));
        PasswordField current = new PasswordField(),
                next = new PasswordField(),
                confirm = new PasswordField();
        current.setPromptText("현재 비밀번호");
        next.setPromptText("새 비밀번호");
        confirm.setPromptText("새 비밀번호 확인");
        current.setId("currentPassword");
        next.setId("newPassword");
        confirm.setId("confirmPassword");
        Label error = label("", "muted");
        Button password = new Button("비밀번호 변경");
        password.setId("updatePassword");
        password.setOnAction(e -> {
            if (!next.getText().equals(confirm.getText())) {
                error.setText("새 비밀번호가 일치하지 않습니다.");
                return;
            }
            try {
                String json =
                        new com.fasterxml.jackson.databind.ObjectMapper()
                                .writeValueAsString(
                                        Map.of(
                                                "current",
                                                current.getText(),
                                                "next",
                                                next.getText()));
                updateAccount.accept("ACCOUNT_PASSWORD", json);
                current.clear();
                next.clear();
                confirm.clear();
                error.setText("변경 요청을 보냈습니다.");
            } catch (Exception ex) {
                error.setText("입력 내용을 확인하세요.");
            }
        });
        Button email = new Button("이메일 등록 / 변경 및 소유권 인증");
        email.setId("enrollEmailButton");
        email.setOnAction(e -> enroll.run());
        Button exit = new Button("로그아웃");
        exit.setId("settingsLogout");
        exit.setOnAction(e -> logout.run());
        return new VBox(
                16,
                label(user.nickname(), "favorites-title"),
                label(user.username(), "muted"),
                row("닉네임", "함께 듣기와 채팅에 표시됩니다.", new HBox(8, name, rename)),
                new Separator(),
                label("비밀번호 변경", "row-title"),
                current,
                next,
                confirm,
                password,
                error,
                new Separator(),
                email,
                exit);
    }

    private VBox about() {
        String version = "";
        try (var in = getClass().getResourceAsStream("/syncmusic/build-info.properties")) {
            var p = new Properties();
            if (in != null) p.load(in);
            version = p.getProperty("version", "");
        } catch (Exception ignored) {
        }
        if (version.isBlank())
            version = Objects.toString(getClass().getPackage().getImplementationVersion(), "개발 빌드");
        Button reset = new Button("설정 기본값 복원");
        reset.setId("resetSettingsButton");
        reset.setOnAction(e -> {
            model.reset();
            changed.accept("reset");
            refresh();
        });
        return new VBox(
                20,
                label("SyncMusic", "favorites-title"),
                label("버전 " + version, "row-title"),
                label("음악을 함께 듣는 나만의 공간", "muted"),
                new Separator(),
                label("계정, 음악 파일, 좋아요 및 재생목록은 유지됩니다.", "muted"),
                reset);
    }

    private Node toggle(String key, String title, String description, String id) {
        CheckBox control = new CheckBox();
        control.setId(id);
        control.setAccessibleText(title);
        control.getStyleClass().add("settings-switch");
        try {
            control.setSelected(model.getClass().getField(key).getBoolean(model));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        checks.computeIfAbsent(key, k -> new ArrayList<>()).add(control);
        control.selectedProperty()
                .addListener((o, a, b) -> {
                    try {
                        var field = model.getClass().getField(key);
                        if (field.getBoolean(model) == b) return;
                        field.setBoolean(model, b);
                        for (var other : checks.get(key)) other.setSelected(b);
                        changed.accept(key);
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException(e);
                    }
                });
        return row(title, description, control);
    }

    private static HBox row(String title, String description, Node control) {
        VBox text = new VBox(7, label(title, "row-title"), label(description, "muted"));
        text.setMinWidth(0);
        HBox.setHgrow(text, Priority.ALWAYS);
        HBox row = new HBox(16, text, control);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("preference-row");
        return row;
    }

    private static Label label(String text, String css) {
        Label l = new Label(text);
        l.getStyleClass().add(css);
        l.setWrapText(true);
        l.setMinWidth(0);
        return l;
    }
}
