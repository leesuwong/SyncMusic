package syncmusic;

import javafx.animation.*;
import javafx.application.*;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.*;
import javafx.css.PseudoClass;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.scene.media.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.stage.*;
import javafx.util.Duration;

import syncmusic.controller.HomeController;
import syncmusic.controller.RoomControlsController;
import syncmusic.model.*;
import syncmusic.online.AudioStreamProxy;
import syncmusic.online.AudiusClient;
import syncmusic.playback.PlaybackQueue;
import syncmusic.transfer.*;
import syncmusic.ui.*;
import syncmusic.ui.ChatView;
import syncmusic.ui.Motion;
import syncmusic.ui.TrackCover;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** 기존 화면/소켓 클라이언트에 계정, DB 보관함, 독립 개인 재생을 연결합니다. */
public final class SyncMusicApp extends Application {
    private final TextField host = new TextField("localhost"),
            port = new TextField("5555"),
            username = new TextField(),
            nickname = new TextField(),
            roomName = new TextField(),
            search = new TextField();
    private final TextArea chat = new TextArea();
    private String pendingChatId, pendingChatText;
    private final PasswordField password = new PasswordField();
    private final Button connect = new Button("로그인"),
            register = new Button("회원가입"),
            disconnect = new Button("연결 종료");
    private final Button createRoom = new Button("방 만들기"),
            joinRoom = new Button("입장"),
            leaveRoom = new Button("나가기"),
            refreshRooms = new Button("새로고침"),
            sendChat = new Button("전송");
    private final Button play = new Button(),
            previous = new Button("이전 곡"),
            next = new Button("다음 곡"),
            returnShared = new Button("함께 듣기 복귀"),
            openQueue = new Button("재생목록");
    private final Label song = new Label("음악을 선택하세요"),
            fileStatus = new Label("로그인 후 음악을 등록하세요"),
            time = new Label("00:00 / 00:00"),
            mode = new Label("함께 듣기"),
            status = new Label("서버에 로그인하세요"),
            connectionBadge = new Label("오프라인"),
            onlineCount = new Label("접속 0명"),
            roomTitle = new Label("함께 듣기"),
            serverSong = new Label("방에 입장하고 음악을 선택하세요"),
            membersTitle = new Label("접속자 0명"),
            transferLabel = new Label(),
            timerLabel = new Label("타이머 꺼짐");
    private final Slider seek = new Slider(0, 1, 0), volume = new Slider(0, 1, .7);
    private final ProgressBar transferProgress = new ProgressBar(0);
    private final TableView<PlaylistItem> sharedPlaylist = new TableView<>(),
            personalTable = new TableView<>();
    private final TableView<RankingItem> rankingTable = new TableView<>();
    private final ListView<UserPlaylist> collections = new ListView<>();
    private final ListView<RoomInfo> roomList = new ListView<>();
    private final ListView<RoomMember> users = new ListView<>();
    private final ChatView messages = new ChatView();
    private final List<PlaylistItem> personalRows = new ArrayList<>();
    private final StackPane pages = new StackPane();
    private final Pane motionLayer = new Pane();
    private final TrackCover miniCover = new TrackCover(54);
    private BorderPane expandedPlayer;
    private VBox playerBar;
    private Button expandPlayer, expandedPlay;
    private final Label expandedArtist = new Label(), expandedTitle = new Label();
    private VBox activePage;
    private Animation pageMotion, playerMotion;
    private boolean playerExpanded, awaitingSave;
    private String displayedTrack;
    private HomeController homePage;
    private syncmusic.controller.FavoritesController favoritesPage;
    private syncmusic.ui.FavoriteState favoriteState;
    private final AppearanceSettings appearance =
            new AppearanceSettings(
                    Path.of(
                            System.getProperty("syncmusic.data", ".syncmusic-data"),
                            "appearance.properties"));
    private ThemeManager themes;
    private syncmusic.controller.AuthController authView;
    private BorderPane mainRoot;
    private boolean authPending;
    private int probeGeneration;
    private final java.util.Map<String, java.util.function.Consumer<syncmusic.model.EmailResult>>
            emailReplies = new java.util.HashMap<>();
    private final syncmusic.auth.LoginPreferences loginPreferences =
            new syncmusic.auth.LoginPreferences(
                    Path.of(
                            System.getProperty("syncmusic.data", ".syncmusic-data"),
                            "login.properties"));
    private syncmusic.controller.PreferencesController preferencesView;
    private VBox connectionPage;
    private boolean settingsLoading;
    private long restoredPosition;
    private javafx.beans.property.ReadOnlyObjectProperty<javafx.scene.image.Image> backgroundArt;
    private final javafx.beans.value.ChangeListener<javafx.scene.image.Image> backgroundChanged =
            (o, a, b) -> updateCoverBackground();
    private final PauseTransition preferenceSave = new PauseTransition(Duration.millis(350));
    private final GlassBackground glassBackground = new GlassBackground();
    private LpView expandedLp;
    private Boolean displayedPlaying;
    private final Label miniArtist = new Label();
    private Button recentNav, playlistNav, favoritesNav;
    private double unmutedVolume = .7;
    private syncmusic.controller.SettingsController connectionSettings;
    private Button homeNav;
    private ChartPeriod chartPeriod = ChartPeriod.ALL;
    private VBox roomPage, myPage, rankingPage, settingsPage, onlinePage;
    private Button roomNav, myNav, rankingNav, settingsNav, onlineNav;
    private final TextField onlineSearch = new TextField();
    private final TableView<Song> onlineTable = new TableView<>();
    private final Label onlineStatus = new Label("제목이나 아티스트를 검색하세요.");
    private final AudiusClient audius = new AudiusClient();
    private AudioStreamProxy onlineAudio;
    private syncmusic.controller.SearchController searchController;
    private String onlineRequest;
    private final PersonalLibrary preferences =
            new PersonalLibrary(
                    Path.of(
                            System.getProperty("syncmusic.data", ".syncmusic-data"),
                            "library.json"));
    private final Path cacheDirectory =
            Path.of(System.getProperty("syncmusic.cache", ".syncmusic-cache/audio"));
    private final ExecutorService background =
            Executors.newFixedThreadPool(
                    3,
                    r -> {
                        Thread t = new Thread(r, "client-background");
                        t.setDaemon(true);
                        return t;
                    });
    private static final DataFormat PLAYLIST_DRAG =
            new DataFormat("application/x-syncmusic-item-v2");
    private MusicClient client;
    private FileTransferClient files;
    private Stage window;
    private Timeline ticker;
    private UserInfo account;
    private Message state;
    private final syncmusic.network.ClientEvents events =
            new syncmusic.network.ClientEvents(Platform::runLater);
    private final syncmusic.playback.PlaybackStateMachine
            personalPlayback = new syncmusic.playback.PlaybackStateMachine(),
            sharedPlayback = new syncmusic.playback.PlaybackStateMachine();
    private RoomInfo currentRoom;
    private List<?> roomMenuState;
    private RoomControlsController roomControls;
    private Button sharedRemove;
    private VBox roomLobby, roomInside;
    private HBox roomHeadingActions;
    private syncmusic.controller.HomeArtwork artwork;
    private final Map<Long, String> sharedContributors = new HashMap<>();
    private long personalPosition;
    private boolean personalStartedRecorded;
    private javafx.scene.image.Image sharedMetadataImage;
    private final PlaybackQueue personalPolicy = new PlaybackQueue();
    private final List<Button> shuffleButtons = new ArrayList<>(),
            repeatButtons = new ArrayList<>();
    private String roomId,
            sharedHash,
            downloadingHash,
            readySession,
            preparingDownload,
            personalToken;
    private long generation, roomGeneration, playingCollectionId, sleepDeadline;
    private MediaPlayer player, probe;
    private Song personalSong;
    private List<Song> personalQueue = List.of();
    private boolean personalMode, ready, dragging, stopped, uploadBusy, personalEnded;

    private record UploadJob(
            File file, boolean shared, long collectionId, long generation, String roomId) {}

    private final ArrayDeque<UploadJob> uploads = new ArrayDeque<>();
    private TableView<PlaylistItem> draggingTable;
    private double dragPointerY;

    @Override
    public void start(Stage stage) {
        window = stage;
        stage.initStyle(StageStyle.TRANSPARENT);
        try {
            appearance.load();
        } catch (IOException e) {
            status.setText("화면 설정을 읽지 못해 기본 테마를 적용했습니다.");
        }
        themes = new ThemeManager(appearance.theme, appearance.animations);
        artwork = new syncmusic.controller.HomeArtwork(cacheDirectory);
        expandedLp = new LpView(300, themes.motion);
        expandedLp.setId("expandedLp");
        glassBackground.theme(appearance.theme);
        events.observe(event -> {
            if (event.generation() == generation) receive(event.message());
        });
        personalPlayback.observe(phase -> updateControls());
        for (String weight : List.of("Regular", "SemiBold"))
            if (javafx.scene.text.Font.loadFont(
                            getClass()
                                    .getResource("fonts/Pretendard-" + weight + ".otf")
                                    .toExternalForm(),
                            14)
                    == null) throw new IllegalStateException("Pretendard 글꼴 로드 실패");
        try {
            preferences.load();
        } catch (Exception e) {
            status.setText("이전 설정을 읽지 못했습니다.");
        }
        nickname.setText(preferences.nickname);
        volume.setValue(
                appearance.rememberVolume ? appearance.lastVolume : appearance.defaultVolume);
        personalPolicy.configure(
                appearance.shuffle, PlaybackQueue.Repeat.valueOf(appearance.repeat));
        themes.textSize(appearance.textSize);
        preferenceSave.setOnFinished(e -> saveAppearance());
        if (getParameters() != null) {
            List<String> args = getParameters().getRaw();
            if (!args.isEmpty()) host.setText(args.get(0));
            if (args.size() > 1) port.setText(args.get(1));
        }
        host.setId("hostField");
        port.setId("portField");
        username.setId("usernameField");
        password.setId("passwordField");
        nickname.setId("nameField");
        connect.setId("connectButton");
        register.setId("registerButton");
        roomName.setId("roomNameField");
        createRoom.setId("createRoomButton");
        joinRoom.setId("joinRoomButton");
        roomList.setId("roomList");
        leaveRoom.setId("leaveRoomButton");
        chat.setId("chatField");
        sendChat.setId("sendChatButton");
        messages.setId("messages");
        song.setId("currentSong");
        fileStatus.setId("fileStatus");
        volume.setId("volumeSlider");
        play.setId("personalPlayButton");
        previous.setId("previousButton");
        next.setId("nextButton");
        returnShared.setId("returnSharedButton");
        song.getStyleClass().add("row-title");
        fileStatus.getStyleClass().add("muted");
        mode.getStyleClass().add("mode-badge");
        roomTitle.getStyleClass().add("section-title");
        serverSong.getStyleClass().add("muted");
        Tooltip detail = new Tooltip();
        detail.textProperty().bind(fileStatus.textProperty());
        fileStatus.setTooltip(detail);
        favoriteState =
                new syncmusic.ui.FavoriteState(
                        m -> client != null && client.send(m), status::setText);
        configurePlaylist(sharedPlaylist, true);
        configurePlaylist(personalTable, false);
        myPage = buildMyPage();
        roomPage = buildRoomPage();
        rankingPage = buildRankingPage();
        connectionPage = buildConnectionPage();
        settingsPage = buildSettingsPage();
        onlinePage = buildOnlinePage();
        homePage =
                new HomeController(
                        song -> requestPersonal(song, List.of(song)),
                        period -> send(Message.notice("RANKINGS", null, period.name())),
                        () -> recentNav.fire(),
                        () -> showPage(roomPage),
                        this::favorite,
                        themes.motion,
                        artwork);
        themes.menu(roomControls.settings());
        roomControls.settings().setOnHidden(e -> rebuildRoomSettings());
        homePage.setId("homePage");
        homePage.favorites(favoriteState);
        roomControls.favorites(favoriteState);
        favoritesPage =
                new syncmusic.controller.FavoritesController(
                        favoriteState,
                        artwork,
                        (songs, random) -> {
                            var queue = new ArrayList<>(songs);
                            if (random) Collections.shuffle(queue);
                            playingCollectionId = 0;
                            requestPersonal(queue.get(0), queue);
                        },
                        selected -> saveDialog(selected.id()),
                        this::shareSong,
                        () -> showPage(onlinePage));
        homeNav =
                nav(
                        "홈",
                        "homePageButton",
                        "home",
                        () -> {
                            homePage.recentOnly(false);
                            showPage(homePage);
                        });
        pages.getChildren()
                .addAll(
                        homePage,
                        roomPage,
                        myPage,
                        rankingPage,
                        settingsPage,
                        onlinePage,
                        favoritesPage,
                        connectionPage);
        onlineNav = nav("음악 검색", "onlinePageButton", "search", () -> showPage(onlinePage));
        roomNav = nav("함께 듣기", "roomsPageButton", "room", () -> showPage(roomPage));
        rankingNav = nav("인기 차트", "rankingPageButton", "playlist", () -> showPage(rankingPage));
        myNav = nav("마이페이지", "myPageButton", "person", () -> showPage(myPage));
        settingsNav = nav("설정", "settingsPageButton", "settings", () -> showPage(settingsPage));
        favoritesNav =
                nav(
                        "좋아하는 곡",
                        "favoritesNav",
                        "heart",
                        () -> {
                            showPage(favoritesPage);
                            selectNavigation(favoritesNav);
                            favoriteState.reload();
                        });
        recentNav =
                nav(
                        "최근 들은 음악",
                        "recentPageButton",
                        "history",
                        () -> {
                            homePage.recentOnly(true);
                            showPage(homePage);
                            selectNavigation(recentNav);
                        });
        playlistNav =
                nav(
                        "재생목록",
                        "playlistsPageButton",
                        "playlist",
                        () -> {
                            showPage(myPage);
                            selectNavigation(playlistNav);
                        });
        VBox sidebar =
                new VBox(
                        5,
                        homeNav,
                        roomNav,
                        onlineNav,
                        rankingNav,
                        new Separator(),
                        label("라이브러리", "nav-caption"),
                        myNav,
                        favoritesNav,
                        recentNav,
                        playlistNav,
                        verticalGrow(),
                        settingsNav);
        sidebar.getStyleClass().add("sidebar");
        sidebar.setPrefWidth(210);
        sidebar.setMinWidth(0);
        ScrollPane sidebarScroll = new ScrollPane(sidebar);
        sidebarScroll.setId("sidebarScroll");
        sidebarScroll.setFitToWidth(true);
        sidebarScroll.setFitToHeight(true);
        sidebarScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        sidebarScroll.setPrefWidth(210);
        sidebarScroll.setMinWidth(210);
        sidebarScroll.setMinHeight(0);
        sidebarScroll.setStyle(
                "-fx-background-color:transparent;-fx-padding:0;-fx-border-width:0;");
        BorderPane.setMargin(sidebarScroll, new Insets(0, 0, 0, 24));
        transferProgress.setPrefWidth(100);
        transferProgress.setVisible(false);
        transferProgress.managedProperty().bind(transferProgress.visibleProperty());
        transferLabel.getStyleClass().add("muted");
        Button connectionLink = new Button("연결 설정");
        iconOnly(connectionLink, "settings", "연결 설정");
        connectionLink.setId("connectionPageButton");
        connectionLink.setOnAction(e -> showPage(connectionPage));
        HBox topbar =
                new HBox(
                        12,
                        brandMark(),
                        label("SyncMusic", "brand"),
                        transferLabel,
                        transferProgress,
                        grow(),
                        onlineCount,
                        connectionBadge,
                        connectionLink,
                        iconButton(
                                "최소화",
                                "minimizeWindowButton",
                                "minimize",
                                () -> stage.setIconified(true)),
                        iconButton(
                                "최대화 / 복원",
                                "maximizeWindowButton",
                                "maximize",
                                () -> stage.setMaximized(!stage.isMaximized())),
                        iconButton("닫기", "closeWindowButton", "close", stage::close));
        topbar.setAlignment(Pos.CENTER_LEFT);
        topbar.getStyleClass().add("topbar");
        expandedPlayer = buildExpandedPlayer();
        javafx.scene.shape.Rectangle pageClip = new javafx.scene.shape.Rectangle();
        pageClip.widthProperty().bind(pages.widthProperty());
        pageClip.heightProperty().bind(pages.heightProperty());
        pages.setClip(pageClip);
        pages.setMinSize(0, 0);
        BorderPane center = new BorderPane(new StackPane(pages, expandedPlayer));
        center.setMinSize(0, 0);
        status.getStyleClass().add("status-line");
        status.setMaxWidth(Double.MAX_VALUE);
        BorderPane root =
                new BorderPane(
                        center, topbar, null, new VBox(buildPlayerBar(), status), sidebarScroll);
        root.setMinHeight(0);
        motionLayer.setMouseTransparent(true);
        mainRoot = root;
        try {
            loginPreferences.load();
        } catch (IOException e) {
            status.setText("아이디 기억 설정을 읽지 못했습니다.");
        }
        authView =
                new syncmusic.controller.AuthController(
                        username,
                        password,
                        host,
                        port,
                        connect,
                        themes,
                        loginPreferences,
                        this::emailAction,
                        () -> account,
                        () -> showAuthentication(false),
                        this::probeAuthentication,
                        () -> stage.setIconified(true),
                        () -> stage.setMaximized(!stage.isMaximized()),
                        stage::close,
                        SyncMusicApp::icon);
        StackPane shell = new StackPane(glassBackground, root, motionLayer, authView);
        showAuthentication(true);
        shell.getStyleClass().add("glass-shell");
        themes.attach(shell);
        Scene scene = new Scene(shell, 1440, 1000, Color.TRANSPARENT);
        WindowChrome.install(stage, topbar, scene);
        double[] authDrag = new double[2];
        authView.chrome()
                .setOnMousePressed(e -> {
                    authDrag[0] = e.getScreenX() - stage.getX();
                    authDrag[1] = e.getScreenY() - stage.getY();
                });
        authView.chrome()
                .setOnMouseDragged(e -> {
                    if (e.getTarget() instanceof Node n && !(n instanceof ButtonBase)) {
                        stage.setX(e.getScreenX() - authDrag[0]);
                        stage.setY(e.getScreenY() - authDrag[1]);
                    }
                });
        status.textProperty()
                .addListener((o, a, b) -> {
                    if (authView.isVisible()) authView.message(b);
                });
        scene.addEventFilter(
                KeyEvent.KEY_PRESSED,
                e -> {
                    if (e.getCode() == KeyCode.ESCAPE && playerExpanded) {
                        setPlayerExpanded(false);
                        e.consume();
                    }
                });
        // ThemeManager owns the shared stylesheet and updates this scene in place.
        connect.setOnAction(e -> connect(false));
        register.setOnAction(e -> connect(true));
        disconnect.setOnAction(e -> disconnect());
        createRoom.setOnAction(e -> send(Message.createRoom(roomName.getText())));
        joinRoom.setOnAction(e -> {
            RoomInfo selected = roomList.getSelectionModel().getSelectedItem();
            if (selected != null) send(Message.joinRoom(selected.id()));
        });
        leaveRoom.setOnAction(e -> sendRoom(Message.command("LEAVE_ROOM")));
        refreshRooms.setOnAction(e -> send(Message.command("LIST_ROOMS")));
        roomList.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) joinRoom.fire();
        });
        sendChat.setOnAction(e -> chat());
        chat.setWrapText(true);
        chat.setPrefRowCount(2);
        chat.setMinWidth(0);
        chat.setMinHeight(68);
        chat.setMaxHeight(90);
        chat.addEventFilter(
                KeyEvent.KEY_PRESSED,
                e -> {
                    if (e.getCode() == KeyCode.ENTER && !e.isShiftDown()) {
                        chat();
                        e.consume();
                    }
                });
        chat.setPromptText("같은 방에 메시지 보내기");
        roomName.setPromptText("새 방 이름");
        volume.valueProperty()
                .addListener((o, a, b) -> {
                    preferences.volume = b.doubleValue();
                    appearance.lastVolume = b.doubleValue();
                    if (!settingsLoading) preferenceSave.playFromStart();
                    if (player != null) player.setVolume(b.doubleValue());
                });
        ticker =
                new Timeline(
                        new KeyFrame(
                                Duration.millis(150),
                                e -> {
                                    updatePlayback();
                                    if (sleepDeadline > 0 && System.nanoTime() >= sleepDeadline) {
                                        sleepDeadline = 0;
                                        disconnect();
                                        timerLabel.setText("취침 타이머 종료");
                                    }
                                }));
        ticker.setCycleCount(Animation.INDEFINITE);
        ticker.play();
        showPage(homePage);
        updateControls();
        stage.setTitle("SyncMusic · 함께 듣는 음악");
        stage.setScene(scene);
        stage.setMinWidth(1140);
        stage.setMinHeight(720);
        stage.show();
        probeAuthentication();
    }

    private Node brandMark() {
        var outer = new javafx.scene.shape.Circle(10);
        outer.setFill(Color.TRANSPARENT);
        outer.getStyleClass().add("brand-ring");
        var inner = new javafx.scene.shape.Circle(6);
        inner.getStyleClass().add("brand-dot");
        return new StackPane(outer, inner);
    }

    private void selectNavigation(Button selected) {
        for (Button b :
                List.of(
                        homeNav,
                        roomNav,
                        myNav,
                        rankingNav,
                        settingsNav,
                        onlineNav,
                        recentNav,
                        playlistNav,
                        favoritesNav)) b.getStyleClass().remove("nav-selected");
        selected.getStyleClass().add("nav-selected");
    }

    private void saveAppearance() {
        try {
            appearance.save();
            appearance.rememberAuthenticationTheme();
        } catch (IOException e) {
            status.setText("화면 설정을 저장하지 못했습니다. 저장 폴더 권한을 확인하세요.");
        }
    }

    private Node buildPlayerBar() {
        iconOnly(play, "play", "재생 / 일시정지");
        iconOnly(previous, "previous", "이전 곡");
        iconOnly(next, "next", "다음 곡");
        iconOnly(openQueue, "playlist", "개인 재생목록 열기");
        iconOnly(returnShared, "headphones", "함께 듣기로 돌아가기");
        play.getStyleClass().add("play-control");
        play.setOnAction(e -> {
            togglePersonal();
        });
        previous.setOnAction(e -> {
            stepPersonal(-1);
        });
        next.setOnAction(e -> {
            stepPersonal(1);
        });
        returnShared.setOnAction(e -> returnToShared());
        openQueue.setOnAction(e -> showQueue());
        openQueue.setId("openQueueButton");
        seek.setOnMousePressed(e -> dragging = true);
        seek.setOnMouseReleased(e -> {
            dragging = false;
            seekCurrent();
        });
        seek.setOnKeyReleased(e -> {
            seekCurrent();
        });
        miniArtist.getStyleClass().add("muted");
        miniArtist.setMaxWidth(210);
        VBox info = new VBox(5, song, miniArtist);
        info.setMinWidth(120);
        info.setPrefWidth(240);
        info.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(info, Priority.ALWAYS);
        song.setMaxWidth(Double.MAX_VALUE);
        fileStatus.setMaxWidth(Double.MAX_VALUE);
        volume.setPrefWidth(85);
        volume.setMinWidth(60);
        HBox left = new HBox(14, miniCover, info);
        left.setAlignment(Pos.CENTER_LEFT);
        expandPlayer = new Button();
        expandPlayer.setId("expandPlayerButton");
        expandPlayer.setGraphic(left);
        expandPlayer.setTooltip(new Tooltip("플레이어 펼치기"));
        expandPlayer.setAccessibleText("플레이어 펼치기");
        expandPlayer.getStyleClass().add("player-expand-button");
        expandPlayer.setPrefWidth(310);
        expandPlayer.setOnAction(e -> setPlayerExpanded(!playerExpanded));
        Motion.button(expandPlayer);
        HBox controls =
                new HBox(
                        8,
                        personalPolicyButton(true, false),
                        previous,
                        play,
                        next,
                        personalPolicyButton(false, false));
        controls.setAlignment(Pos.CENTER);
        Button mute =
                iconButton(
                        "음소거 / 해제",
                        "muteButton",
                        "volume",
                        () -> {
                            if (volume.getValue() > 0) {
                                unmutedVolume = volume.getValue();
                                volume.setValue(0);
                            } else volume.setValue(unmutedVolume > 0 ? unmutedVolume : .7);
                        });
        volume.valueProperty()
                .addListener((o, a, b) ->
                        mute.setGraphic(icon(b.doubleValue() == 0 ? "mute" : "volume")));
        HBox right =
                new HBox(
                        12,
                        returnShared,
                        iconButton(
                                "좋아하는 곡에 저장",
                                "favoriteCurrentButton",
                                "heart",
                                () -> favorite(personalSong)),
                        openQueue,
                        mute,
                        volume);
        right.setAlignment(Pos.CENTER_RIGHT);
        right.setPrefWidth(310);
        HBox progress = new HBox(14, seek, time);
        progress.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(seek, Priority.ALWAYS);
        VBox transport = new VBox(8, controls, progress);
        transport.setAlignment(Pos.CENTER);
        BorderPane rowWithProgress = new BorderPane(transport, null, right, null, expandPlayer);
        BorderPane.setMargin(transport, new Insets(0, 20, 0, 20));
        VBox bar = new VBox(rowWithProgress);
        playerBar = bar;
        VBox.setMargin(bar, new Insets(18, 24, 0, 24));
        bar.setId("playerBar");
        bar.getStyleClass().add("player-bar");
        return bar;
    }

    private BorderPane buildExpandedPlayer() {
        BorderPane panel = new BorderPane();
        panel.setId("expandedPlayer");
        panel.getStyleClass().add("expanded-player");
        panel.setVisible(false);
        panel.setManaged(false);
        Button collapse =
                iconButton(
                        "플레이어 접기",
                        "collapsePlayerButton",
                        "collapse",
                        () -> setPlayerExpanded(false));
        HBox heading = new HBox(12, label("지금 듣는 음악", "muted"), grow(), collapse);
        heading.setAlignment(Pos.CENTER_LEFT);
        panel.setTop(heading);
        Label title = expandedTitle;
        title.textProperty().bind(song.textProperty());
        title.getStyleClass().add("expanded-title");
        title.setMaxWidth(650);
        title.setAlignment(Pos.CENTER);
        title.setTextOverrun(OverrunStyle.ELLIPSIS);
        expandedArtist.getStyleClass().add("page-subtitle");
        expandedArtist.setMaxWidth(650);
        expandedArtist.setAlignment(Pos.CENTER);
        Label context = new Label();
        context.textProperty().bind(mode.textProperty());
        context.getStyleClass().add("mode-badge");
        VBox info = new VBox(9, title, expandedArtist, context);
        info.setAlignment(Pos.CENTER);
        Button back = iconButton("이전 곡", "expandedPreviousButton", "previous", previous::fire);
        expandedPlay = iconButton("재생 / 일시정지", "expandedPlayButton", "play", play::fire);
        expandedPlay.getStyleClass().add("expanded-play");
        Button forward = iconButton("다음 곡", "expandedNextButton", "next", next::fire);
        back.disableProperty().bind(previous.disableProperty());
        expandedPlay.disableProperty().bind(play.disableProperty());
        forward.disableProperty().bind(next.disableProperty());
        HBox controls =
                new HBox(
                        24,
                        personalPolicyButton(true, true),
                        back,
                        expandedPlay,
                        forward,
                        personalPolicyButton(false, true));
        controls.setAlignment(Pos.CENTER);
        StackPane coverSpace = new StackPane(expandedLp);
        coverSpace.setMinHeight(0);
        expandedLp
                .scaleXProperty()
                .bind(
                        javafx.beans.binding.Bindings.min(
                                1, coverSpace.heightProperty().divide(340)));
        expandedLp.scaleYProperty().bind(expandedLp.scaleXProperty());
        VBox.setVgrow(coverSpace, Priority.ALWAYS);
        VBox body = new VBox(18, coverSpace, info, controls);
        body.setMinHeight(0);
        body.setAlignment(Pos.CENTER);
        body.setPadding(new Insets(8, 18, 22, 18));
        panel.setCenter(body);
        return panel;
    }

    private void setPlayerExpanded(boolean expanded) {
        if (expandedPlayer == null || playerExpanded == expanded) return;
        playerExpanded = expanded;
        boolean focusInside = false;
        for (Node node = window.getScene().getFocusOwner(); node != null; node = node.getParent())
            if (node == expandedPlayer) {
                focusInside = true;
                break;
            }
        final boolean restoreFocus = focusInside;
        if (playerMotion != null) playerMotion.stop();
        if (expanded) {
            expandedPlayer.setVisible(true);
            expandedPlayer.setManaged(true);
            expandedPlayer.toFront();
            expandedPlayer.setTranslateY(130);
            expandedPlayer.setScaleX(.92);
            expandedPlayer.setScaleY(.92);
            expandedPlayer.setOpacity(0);
        }
        expandedPlayer.setMouseTransparent(!expanded);
        playerMotion =
                new Timeline(
                        new KeyFrame(
                                Duration.millis(expanded ? 380 : 280),
                                new KeyValue(
                                        expandedPlayer.translateYProperty(),
                                        expanded ? 0 : 130,
                                        Motion.EASE),
                                new KeyValue(
                                        expandedPlayer.scaleXProperty(),
                                        expanded ? 1 : .92,
                                        Motion.EASE),
                                new KeyValue(
                                        expandedPlayer.scaleYProperty(),
                                        expanded ? 1 : .92,
                                        Motion.EASE),
                                new KeyValue(
                                        expandedPlayer.opacityProperty(),
                                        expanded ? 1 : 0,
                                        Motion.EASE)));
        playerMotion.setOnFinished(e -> {
            if (!playerExpanded) {
                expandedPlayer.setVisible(false);
                expandedPlayer.setManaged(false);
                if (restoreFocus) expandPlayer.requestFocus();
            } else expandedPlayer.lookup("#collapsePlayerButton").requestFocus();
        });
        AnimationPolicy.play(expandedPlayer, playerMotion);
        pages.setMouseTransparent(expanded);
        // 숨겨진 페이지의 입력 필드가 Tab으로 선택되지 않게 합니다.
        pages.setDisable(expanded);
        expandPlayer.setAccessibleText(expanded ? "플레이어 접기" : "플레이어 펼치기");
        expandPlayer.getTooltip().setText(expandPlayer.getAccessibleText());
    }

    private void updatePresentation() {
        if (favoriteState != null && window != null && window.getScene() != null) {
            Node heart = window.getScene().lookup("#favoriteCurrentButton");
            if (heart instanceof Button button
                    && !button.getStyleClass().contains("favorite-button"))
                favoriteState.bind(button, () -> personalSong);
            favoriteState.refresh();
        }
        Song selected = personalSong;
        String key = selected == null ? "empty" : selected.fileHash();
        if (Objects.equals(key, displayedTrack)) return;
        boolean initial = displayedTrack == null;
        displayedTrack = key;
        if (backgroundArt != null) backgroundArt.removeListener(backgroundChanged);
        backgroundArt = selected == null ? null : artwork.image(selected);
        if (backgroundArt != null) backgroundArt.addListener(backgroundChanged);
        updateCoverBackground();
        miniCover.show(selected);
        expandedLp.show(selected);
        miniArtist.setText(
                selected == null ? "SyncMusic" : Objects.toString(selected.artist(), "아티스트 정보 없음"));
        expandedArtist.setText(
                selected == null
                        ? "마음에 드는 곡을 골라보세요"
                        : Objects.toString(selected.artist(), "나의 음악"));
        if (!initial) {
            Motion.reveal(song, 12, 0, 200);
            Motion.reveal(expandedTitle, 20, 0, 220);
        }
    }

    /** 하단/확장 플레이어는 개인 재생만 제어합니다. */
    private void seekCurrent() {
        personalPosition = (long) seek.getValue();
        if (personalMode && ready) player.seek(Duration.millis(personalPosition));
    }

    private Button personalPolicyButton(boolean shuffle, boolean expanded) {
        Button b =
                iconButton(
                        shuffle ? "랜덤 재생" : "반복 없음",
                        (expanded ? "expanded" : "personal")
                                + (shuffle ? "ShuffleButton" : "RepeatButton"),
                        shuffle ? "shuffle" : "repeat",
                        () -> {
                            personalPolicy.configure(
                                    shuffle ? !personalPolicy.shuffle() : personalPolicy.shuffle(),
                                    shuffle
                                            ? personalPolicy.repeat()
                                            : PlaybackQueue.Repeat.values()[
                                                    (personalPolicy.repeat().ordinal() + 1) % 3]);
                            updateControls();
                        });
        (shuffle ? shuffleButtons : repeatButtons).add(b);
        return b;
    }

    private boolean isRoomHost() {
        return currentRoom != null
                && account != null
                && Objects.equals(currentRoom.ownerId(), account.id());
    }

    private boolean canControlRoom() {
        return currentRoom != null
                && account != null
                && (isRoomHost() || currentRoom.everyoneControls());
    }

    private void roomAction(String action) {
        if (currentRoom == null || !canControlRoom()) return;
        if (action.equals("SHUFFLE") || action.equals("REPEAT")) {
            String repeat =
                    action.equals("REPEAT")
                            ? PlaybackQueue.Repeat.values()[
                                    (PlaybackQueue.Repeat.valueOf(currentRoom.repeatMode())
                                                            .ordinal()
                                                    + 1)
                                            % 3]
                                    .name()
                            : currentRoom.repeatMode();
            roomSettings(
                    currentRoom.everyoneControls(),
                    action.equals("SHUFFLE") ? !currentRoom.shuffle() : currentRoom.shuffle(),
                    repeat);
        } else
            controlShared(
                    action.equals("TOGGLE")
                            ? state != null && state.playing() ? "PAUSE" : "PLAY"
                            : action);
    }

    private void roomSettings(boolean everyone, boolean shuffle, String repeat) {
        sendRoom(
                Message.notice(
                                "ROOM_SETTINGS",
                                null,
                                (everyone ? "ALL" : "HOST") + ":" + shuffle + ":" + repeat)
                        .identified());
    }

    private void rebuildRoomSettings() {
        if (roomControls == null) return;
        var menu = roomControls.settings();
        if (menu.isShowing()) return;
        List<?> nextMenuState =
                currentRoom == null
                        ? List.of()
                        : Arrays.asList(
                                currentRoom.id(),
                                currentRoom.name(),
                                currentRoom.ownerId(),
                                currentRoom.everyoneControls(),
                                currentRoom.participants(),
                                account == null ? null : account.id());
        if (Objects.equals(roomMenuState, nextMenuState)) return;
        roomMenuState = nextMenuState;
        menu.getItems().clear();
        users.refresh();
        if (currentRoom == null) return;
        CheckMenuItem everyone = new CheckMenuItem("모든 참여자 제어", icon("person"));
        everyone.setSelected(currentRoom.everyoneControls());
        everyone.setOnAction(e ->
                roomSettings(
                        everyone.isSelected(), currentRoom.shuffle(), currentRoom.repeatMode()));
        MenuItem rename = new MenuItem("방 이름 변경", icon("edit"));
        rename.setOnAction(e ->
                askName(
                        "방 이름",
                        currentRoom.name(),
                        name -> sendRoom(Message.notice("RENAME_ROOM", null, name).identified())));
        Menu transfer = new Menu("방장 양도"), kick = new Menu("참여자 내보내기");
        if (currentRoom.participants() != null)
            for (RoomMember member : currentRoom.participants())
                if (account != null && member.userId() != account.id()) {
                    MenuItem give = new MenuItem(member.nickname()),
                            remove = new MenuItem(member.nickname());
                    give.setOnAction(
                            e -> sendRoom(Message.item("TRANSFER_HOST", member.userId(), 0)));
                    remove.setOnAction(e -> sendRoom(Message.item("KICK", member.userId(), 0)));
                    transfer.getItems().add(give);
                    kick.getItems().add(remove);
                }
        MenuItem delete = new MenuItem("음악방 삭제", icon("trash"));
        delete.setOnAction(e -> {
            Alert alert =
                    new Alert(
                            Alert.AlertType.CONFIRMATION,
                            "이 방과 공유 재생목록을 삭제할까요?",
                            ButtonType.OK,
                            ButtonType.CANCEL);
            styleDialog(alert, "방 삭제", "trash");
            alert.showAndWait()
                    .filter(ButtonType.OK::equals)
                    .ifPresent(v -> sendRoom(Message.command("DELETE_ROOM")));
        });
        menu.getItems().addAll(everyone, rename, transfer, kick, new SeparatorMenuItem(), delete);
    }

    private VBox buildRoomPage() {
        sharedPlaylist.setId("sharedPlaylist");
        roomTitle.setId("roomTitle");
        roomTitle.getStyleClass().add("row-title");
        roomControls =
                new RoomControlsController(
                        this::roomAction,
                        position -> {
                            if (canControlRoom()) sendRoom(Message.command("SEEK", position));
                        },
                        SyncMusicApp::icon,
                        this::favorite,
                        themes.motion,
                        artwork);
        Button invite = iconButton("초대 정보 복사", "roomInviteButton", "share", this::copyRoomInvite);
        iconOnly(leaveRoom, "leave", "방 나가기");
        Button inviteUser =
                iconButton(
                        "참여자 초대",
                        "inviteUserButton",
                        "person",
                        () -> {
                            TextInputDialog dialog = new TextInputDialog();
                            styleDialog(dialog, "접속한 사용자 초대", "person");
                            dialog.getEditor().setPromptText("초대할 계정 아이디");
                            dialog.showAndWait()
                                    .ifPresent(name ->
                                            sendRoom(
                                                    Message.notice(
                                                            "INVITE_USER", name.strip(), null)));
                        });
        roomHeadingActions = new HBox(8, invite, inviteUser, roomControls.settings(), leaveRoom);
        roomHeadingActions.setAlignment(Pos.CENTER_RIGHT);
        HBox heading = new HBox(12, label("함께 듣기", "page-title"), grow(), roomHeadingActions);
        heading.setAlignment(Pos.CENTER_LEFT);
        HBox details = new HBox(16, roomTitle, roomControls.permission());
        details.setAlignment(Pos.CENTER_LEFT);
        roomControls.permission().setMinWidth(0);
        HBox.setHgrow(roomControls.permission(), Priority.ALWAYS);
        roomTitle.setMinWidth(0);
        roomTitle.setMaxWidth(330);

        Button add = iconButton("음악 추가", "sharedAddButton", "plus", () -> chooseFiles(true));
        add.getStyleClass().add("primary");
        sharedRemove =
                iconButton(
                        "선택한 곡 삭제",
                        "sharedRemoveButton",
                        "trash",
                        () -> {
                            var row = sharedPlaylist.getSelectionModel().getSelectedItem();
                            if (row != null && canControlRoom())
                                send(Message.item("REMOVE_ITEM", row.id(), 0));
                        });
        Button save =
                iconButton(
                        "선택한 곡 내 목록에 저장",
                        "saveSharedButton",
                        "save",
                        () -> {
                            var row = sharedPlaylist.getSelectionModel().getSelectedItem();
                            if (row != null) saveDialog(row.song().id());
                        });
        Button saveAll =
                iconButton(
                        "전체 목록을 내 플레이리스트에 저장", "saveAllSharedButton", "copy", () -> saveDialog(0));
        Label count = label("", "muted");
        count.setId("sharedSongCount");
        count.textProperty()
                .bind(
                        javafx.beans.binding.Bindings.size(sharedPlaylist.getItems())
                                .asString("%d곡"));
        HBox edits =
                new HBox(
                        6,
                        label("공유 재생목록", "section-title"),
                        count,
                        grow(),
                        add,
                        sharedRemove,
                        save,
                        saveAll);
        edits.setAlignment(Pos.CENTER_LEFT);
        VBox queue = new VBox(10, edits, sharedPlaylist);
        queue.setId("sharedQueuePanel");
        queue.getStyleClass().add("room-panel");
        VBox.setVgrow(sharedPlaylist, Priority.ALWAYS);

        users.setId("roomMembers");
        users.setMinSize(0, 0);
        users.setCellFactory(v ->
                new ListCell<>() {
                    @Override
                    protected void updateItem(RoomMember member, boolean empty) {
                        super.updateItem(member, empty);
                        setText(null);
                        setGraphic(null);
                        if (empty || member == null) return;
                        Label name = label(member.nickname(), "row-title");
                        name.setMinWidth(0);
                        Label initial =
                                label(
                                        member.nickname().isEmpty()
                                                ? "♪"
                                                : member.nickname()
                                                        .substring(
                                                                0,
                                                                member.nickname()
                                                                        .offsetByCodePoints(0, 1)),
                                        "member-avatar");
                        var dot = new javafx.scene.shape.Circle(4);
                        dot.getStyleClass().add("member-online");
                        HBox row = new HBox(10, initial, name, grow());
                        row.setAlignment(Pos.CENTER_LEFT);
                        if (currentRoom != null
                                && Objects.equals(currentRoom.ownerId(), member.userId()))
                            row.getChildren().add(icon("crown"));
                        row.getChildren().addAll(dot, label("접속 중", "chat-time"));
                        setGraphic(row);
                    }
                });
        VBox roster = new VBox(12, membersTitle, users);
        roster.setId("roomParticipantsPanel");
        roster.getStyleClass().add("room-panel");
        membersTitle.getStyleClass().add("section-title");
        VBox.setVgrow(users, Priority.ALWAYS);
        messages.setMinHeight(60);
        VBox.setVgrow(messages, Priority.ALWAYS);
        iconOnly(sendChat, "send", "메시지 전송");
        sendChat.getStyleClass().add("primary");
        HBox entry = new HBox(8, chat, sendChat);
        entry.setId("chatEntry");
        entry.setAlignment(Pos.BOTTOM_CENTER);
        HBox.setHgrow(chat, Priority.ALWAYS);
        chat.setMinWidth(0);
        VBox chatPanel = new VBox(10, label("실시간 채팅", "section-title"), messages, entry);
        chatPanel.setId("chatPane");
        chatPanel.getStyleClass().add("room-panel");
        GridPane grid = new GridPane();
        grid.setId("roomGrid");
        grid.setHgap(16);
        grid.setVgap(16);
        ColumnConstraints left = new ColumnConstraints(), right = new ColumnConstraints();
        left.setPercentWidth(64);
        right.setPercentWidth(36);
        grid.getColumnConstraints().addAll(left, right);
        RowConstraints upper = new RowConstraints(224, 260, 280),
                lower = new RowConstraints(230, 340, Double.MAX_VALUE);
        upper.setVgrow(Priority.SOMETIMES);
        lower.setVgrow(Priority.ALWAYS);
        grid.getRowConstraints().addAll(upper, lower);
        grid.add(roomControls, 0, 0);
        grid.add(roster, 1, 0);
        grid.add(queue, 0, 1);
        grid.add(chatPanel, 1, 1);
        for (Node panel : List.of(roomControls, roster, queue, chatPanel)) {
            ((Region) panel).setMinWidth(0);
            ((Region) panel).setMinHeight(0);
            GridPane.setHgrow(panel, Priority.ALWAYS);
            GridPane.setVgrow(panel, Priority.ALWAYS);
        }
        roomInside = new VBox(10, details, grid);
        roomInside.setId("roomInside");
        VBox.setVgrow(grid, Priority.ALWAYS);

        roomList.setMinHeight(180);
        roomList.setId("roomList");
        roomList.setFixedCellSize(100);
        roomList.getStyleClass().add("room-lobby-list");
        roomList.setPlaceholder(wrap("방을 만들거나 친구의 방을 선택하세요."));
        roomList.setCellFactory(v ->
                new ListCell<>() {
                    @Override
                    protected void updateItem(RoomInfo r, boolean empty) {
                        super.updateItem(r, empty);
                        setText(null);
                        setGraphic(null);
                        if (empty || r == null) return;
                        Label title = label(r.name(), "section-title");
                        Label owner =
                                label(
                                        "방장 "
                                                + Objects.toString(r.ownerName(), "없음")
                                                + "  ·  "
                                                + r.members()
                                                + "명",
                                        "muted");
                        Label track =
                                label(
                                        r.currentTitle() == null ? "재생 중인 음악 없음" : r.currentTitle(),
                                        "muted");
                        VBox info = new VBox(5, title, owner, track);
                        info.setMinWidth(0);
                        info.prefWidthProperty().bind(roomList.widthProperty().subtract(52));
                        for (Node n : info.getChildren()) ((Label) n).setMaxWidth(Double.MAX_VALUE);
                        setGraphic(info);
                    }
                });
        iconOnly(joinRoom, "enter", "선택한 방에 입장");
        iconOnly(refreshRooms, "refresh", "방 목록 새로고침");
        iconOnly(createRoom, "plus", "방 만들기");
        HBox lobbyHead =
                new HBox(10, label("음악방 선택", "section-title"), grow(), refreshRooms, joinRoom);
        lobbyHead.setAlignment(Pos.CENTER_LEFT);
        HBox create = new HBox(10, roomName, createRoom);
        HBox.setHgrow(roomName, Priority.ALWAYS);
        roomLobby = new VBox(16, lobbyHead, roomList, create);
        roomLobby.setId("roomPanel");
        roomLobby.getStyleClass().add("room-panel");
        VBox.setVgrow(roomList, Priority.ALWAYS);
        StackPane content = new StackPane(roomLobby, roomInside);
        // Let the surrounding ScrollPane scroll instead of centering oversized panels over the
        // heading.
        content.setMinHeight(Region.USE_COMPUTED_SIZE);
        VBox.setVgrow(content, Priority.ALWAYS);
        VBox body = new VBox(14, heading, content);
        body.getStyleClass().addAll("page", "together-page");
        ScrollPane scroll = new ScrollPane(body);
        scroll.setId("togetherScroll");
        scroll.setFitToWidth(true);
        scroll.setFitToHeight(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox result = new VBox(scroll);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        return result;
    }

    private void copyRoomInvite() {
        if (currentRoom == null) return;
        ClipboardContent content = new ClipboardContent();
        content.putString(
                "SyncMusic 함께 듣기\n서버: "
                        + host.getText().strip()
                        + ":"
                        + port.getText().strip()
                        + "\n음악방: "
                        + currentRoom.name()
                        + "\n방 ID: "
                        + currentRoom.id()
                        + "\n로그인 후 함께 듣기에서 이 방을 선택해 입장하세요.");
        Clipboard.getSystemClipboard().setContent(content);
        status.setText("초대 정보를 복사했어요. localhost로 연결했다면 친구에게 접속 가능한 서버 주소를 알려주세요.");
    }

    private VBox buildMyPage() {
        collections.setId("collectionList");
        personalTable.setId("personalPlaylist");
        search.setPromptText("곡 검색");
        search.setPrefWidth(210);
        search.setMaxWidth(240);
        search.textProperty().addListener((o, a, b) -> filterPersonal());
        Label selectedTitle = label("플레이리스트를 선택하세요", "section-title");
        selectedTitle.setId("selectedPlaylistTitle");
        selectedTitle.setMinWidth(90);
        selectedTitle.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(selectedTitle, Priority.ALWAYS);
        MenuButton options = new MenuButton();
        options.setId("playlistOptionsButton");
        iconOnly(options, "more", "플레이리스트 관리");
        options.setDisable(true);
        collections
                .getSelectionModel()
                .selectedItemProperty()
                .addListener((o, a, b) -> {
                    selectedTitle.setText(b == null ? "플레이리스트를 선택하세요" : b.name());
                    options.setDisable(b == null);
                    if (b != null) send(Message.command("PERSONAL_ITEMS").collection(b.id()));
                });
        collections.setPrefWidth(215);
        collections.setMinWidth(180);
        VBox.setVgrow(collections, Priority.ALWAYS);
        Button create =
                iconButton(
                        "새 플레이리스트",
                        "createPlaylistButton",
                        "plus",
                        () ->
                                askName(
                                        "새 플레이리스트",
                                        "",
                                        value ->
                                                send(
                                                        Message.notice(
                                                                "CREATE_COLLECTION",
                                                                null,
                                                                value))));
        MenuItem rename =
                menuAction(
                        "이름 변경",
                        "renamePlaylistButton",
                        "edit",
                        () -> {
                            var p = selectedCollection();
                            if (p != null)
                                askName(
                                        "이름 변경",
                                        p.name(),
                                        value ->
                                                send(
                                                        Message.notice(
                                                                        "RENAME_COLLECTION",
                                                                        null,
                                                                        value)
                                                                .collection(p.id())));
                        });
        MenuItem delete =
                menuAction(
                        "삭제",
                        "deletePlaylistButton",
                        "trash",
                        () -> {
                            var p = selectedCollection();
                            if (p != null)
                                send(Message.command("DELETE_COLLECTION").collection(p.id()));
                        });
        HBox listHeading = new HBox(8, label("내 플레이리스트", "row-title"), grow(), create);
        listHeading.setAlignment(Pos.CENTER_LEFT);
        VBox lists = new VBox(14, listHeading, collections);
        lists.getStyleClass().add("library-sidebar");
        lists.setPrefWidth(230);
        lists.setMinWidth(220);
        Button add = iconButton("음악 추가", "addMusicButton", "plus", () -> chooseFiles(false));
        Button remove =
                iconButton(
                        "곡 삭제",
                        "removePersonalButton",
                        "trash",
                        () -> {
                            var row = personalTable.getSelectionModel().getSelectedItem();
                            var p = selectedCollection();
                            if (row != null && p != null)
                                send(
                                        Message.personalCommand(
                                                "REMOVE_PERSONAL", p.id(), row.id(), 0, null));
                        });
        Button personalPlay =
                iconButton(
                        "선택한 곡 재생 · 나만 듣기",
                        "playPersonalButton",
                        "play",
                        () -> playPersonalSelected());
        personalPlay.getStyleClass().add("primary");
        Button share =
                iconButton(
                        "곡 공유",
                        "shareTrackButton",
                        "share",
                        () -> {
                            var row = personalTable.getSelectionModel().getSelectedItem();
                            if (row != null) shareSong(row.song());
                        });
        MenuItem shareAll =
                menuAction(
                        "전체 공유",
                        "sharePlaylistButton",
                        "share",
                        () -> {
                            var p = selectedCollection();
                            if (p != null && roomId != null) {
                                returnToShared();
                                sendRoom(Message.command("SHARE_COLLECTION").collection(p.id()));
                            } else status.setText("함께 듣기에서 먼저 방에 입장하세요.");
                        });
        options.getItems().addAll(shareAll, rename, new SeparatorMenuItem(), delete);
        HBox contentHeading = new HBox(12, selectedTitle, options);
        contentHeading.setAlignment(Pos.CENTER_LEFT);
        HBox actions = new HBox(8, personalPlay, add, share, remove, grow(), search);
        actions.setAlignment(Pos.CENTER_LEFT);
        VBox content = new VBox(14, contentHeading, actions, personalTable);
        content.setMinWidth(0);
        HBox.setHgrow(content, Priority.ALWAYS);
        VBox.setVgrow(personalTable, Priority.ALWAYS);
        HBox body = new HBox(24, lists, content);
        body.setMinHeight(0);
        VBox.setVgrow(body, Priority.ALWAYS);
        return page(
                new VBox(8, label("마이페이지", "page-title"), label("내 음악과 플레이리스트", "page-subtitle")),
                body);
    }

    private VBox buildOnlinePage() {
        onlineSearch.setId("onlineSearchField");
        onlineSearch.setPromptText("노래 제목, 아티스트 검색");
        onlineSearch.setOnAction(e -> searchOnline());
        HBox.setHgrow(onlineSearch, Priority.ALWAYS);
        Button find = iconButton("음악 검색", "onlineSearchButton", "search", this::searchOnline);
        HBox searchRow = new HBox(12, onlineSearch, find);
        searchRow.setAlignment(Pos.CENTER_LEFT);
        onlineTable.setId("onlineResults");
        onlineTable.getColumns().add(column("음악", Song::title, 420));
        onlineTable.getColumns().add(column("아티스트", Song::artist, 220));
        onlineTable.getColumns().add(column("길이", s -> format(s.durationMs()), 75));
        fixedWidth(onlineTable.getColumns().get(2), 75);
        addFavoriteColumn(onlineTable, song -> song);
        onlineTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        onlineTable.setFixedCellSize(52);
        onlineTable.setPlaceholder(wrap("Audius에서 공개된 음악을 찾아보세요."));
        onlineTable.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) importOnline("play");
        });
        onlineTable.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER) importOnline("play");
        });
        VBox.setVgrow(onlineTable, Priority.ALWAYS);
        Button playTrack =
                iconButton("선택한 곡 재생", "onlinePlayButton", "play", () -> importOnline("play"));
        playTrack.getStyleClass().add("primary");
        HBox actions =
                new HBox(
                        10,
                        playTrack,
                        iconButton(
                                "내 플레이리스트에 저장",
                                "onlineSaveButton",
                                "save",
                                () -> importOnline("save")),
                        iconButton(
                                "방에서 함께 듣기",
                                "onlineShareButton",
                                "share",
                                () -> importOnline("share")),
                        grow(),
                        onlineStatus);
        actions.setAlignment(Pos.CENTER_LEFT);
        onlineStatus.getStyleClass().add("muted");
        onlineStatus.setMaxWidth(500);
        searchController =
                new syncmusic.controller.SearchController(
                        onlineSearch,
                        onlineTable,
                        onlineStatus,
                        find,
                        () -> client != null && client.isConnected(),
                        this::send);
        searchController.content(
                new VBox(
                        8,
                        label("음악 검색", "page-title"),
                        label("Audius · 새로운 음악을 찾아보세요", "page-subtitle")),
                searchRow,
                actions,
                onlineTable);
        return searchController;
    }

    private void searchOnline() {
        searchController.search();
    }

    private void importOnline(String action) {
        Song selected = onlineTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            onlineStatus.setText("곡을 먼저 선택하세요.");
            return;
        }
        if (account == null) {
            onlineStatus.setText("로그인 후 재생하거나 저장할 수 있습니다.");
            return;
        }
        if (onlineRequest != null) {
            onlineStatus.setText("선택한 곡을 준비 중입니다.");
            return;
        }
        if (action.equals("share") && roomId == null) {
            onlineStatus.setText("함께 듣기에서 먼저 방에 입장하세요.");
            return;
        }
        Message request =
                Message.notice("IMPORT_ONLINE", selected.externalId(), action).identified();
        onlineRequest = request.requestId();
        onlineStatus.setText("곡 확인 중…");
        send(request);
    }

    private VBox buildRankingPage() {
        rankingTable.setId("rankingTable");
        rankingTable.getColumns().add(column("순위", r -> Integer.toString(r.rank()), 65));
        rankingTable.getColumns().add(column("음악", RankingItem::title, 400));
        rankingTable.getColumns().add(column("가수", r -> Objects.toString(r.artist(), "—"), 150));
        rankingTable.getColumns().add(column("재생 횟수", r -> Long.toString(r.playCount()), 110));
        addFavoriteColumn(rankingTable, RankingItem::song);
        fixedWidth(rankingTable.getColumns().get(0), 65);
        fixedWidth(rankingTable.getColumns().get(3), 110);
        rankingTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        rankingTable.setFixedCellSize(52);
        rankingTable.setMinHeight(120);
        VBox.setVgrow(rankingTable, Priority.ALWAYS);
        rankingTable.setPlaceholder(wrap("아직 재생 기록이 없어요. 음악을 재생하면 차트가 만들어집니다."));
        rankingTable.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) rankingPlay();
        });
        Button refresh =
                iconButton(
                        "새로고침",
                        "refreshRankingButton",
                        "refresh",
                        () -> send(Message.notice("RANKINGS", null, chartPeriod.name())));
        HBox heading =
                new HBox(
                        16,
                        new VBox(
                                8,
                                label("인기 차트", "page-title"),
                                label("한국 시간 기준 · 개인 재생과 함께 듣기", "page-subtitle")),
                        grow(),
                        refresh);
        heading.setAlignment(Pos.CENTER_LEFT);
        FlowPane actions =
                new FlowPane(
                        8,
                        8,
                        iconButton(
                                "선택한 곡 재생 · 나만 듣기",
                                "rankingPlayButton",
                                "play",
                                () -> rankingPlay()),
                        iconButton(
                                "내 목록에 저장",
                                "rankingSaveButton",
                                "save",
                                () -> {
                                    var r = rankingTable.getSelectionModel().getSelectedItem();
                                    if (r != null) saveDialog(r.songId());
                                }),
                        iconButton(
                                "함께 듣기에 공유",
                                "rankingShareButton",
                                "share",
                                () -> {
                                    var r = rankingTable.getSelectionModel().getSelectedItem();
                                    if (r != null) shareSong(r.song());
                                }));
        actions.getChildren()
                .add(
                        iconButton(
                                "좋아하는 곡에 저장",
                                "rankingFavoriteButton",
                                "heart",
                                () -> {
                                    var selected =
                                            rankingTable.getSelectionModel().getSelectedItem();
                                    if (selected != null) favorite(selected.song());
                                }));
        ToggleGroup periods = new ToggleGroup();
        HBox tabs = new HBox(8);
        for (ChartPeriod period : ChartPeriod.values()) {
            ToggleButton tab =
                    new ToggleButton(
                            switch (period) {
                                case DAY -> "일간";
                                case WEEK -> "주간";
                                case ALL -> "전체";
                            });
            tab.setId("chart" + period.name());
            tab.getStyleClass().add("home-period");
            Motion.button(tab);
            tab.setToggleGroup(periods);
            tab.setSelected(period == chartPeriod);
            tab.setOnAction(e -> {
                tab.setSelected(true);
                chartPeriod = period;
                send(Message.notice("RANKINGS", null, period.name()));
            });
            tabs.getChildren().add(tab);
        }
        return page(heading, tabs, rankingTable, actions);
    }

    private VBox buildConnectionPage() {
        connectionSettings = new syncmusic.controller.SettingsController(() -> client);
        username.setPromptText("아이디");
        password.setPromptText("비밀번호");
        nickname.setPromptText("회원가입 닉네임");
        VBox form =
                new VBox(
                        14,
                        label("로그인 및 서버 연결", "page-title"),
                        label("서버 주소 / 포트", "muted"),
                        new HBox(10, host, port),
                        username,
                        password,
                        nickname,
                        new HBox(10, connect, register, disconnect));
        form.setMaxWidth(600);
        form.getStyleClass().add("preferences-detail");
        return page(form);
    }

    private VBox sleepControls() {
        ComboBox<Integer> minutes = new ComboBox<>();
        minutes.getItems().addAll(15, 30, 60, 90);
        minutes.setValue(30);
        minutes.setId("sleepMinutes");
        Button start =
                button(
                        "타이머 시작",
                        "startSleepButton",
                        () -> {
                            sleepDeadline =
                                    System.nanoTime()
                                            + TimeUnit.MINUTES.toNanos(minutes.getValue());
                            timerLabel.setText(minutes.getValue() + "분 후 내 연결 종료");
                        });
        Button cancel =
                button(
                        "취소",
                        "cancelSleepButton",
                        () -> {
                            sleepDeadline = 0;
                            timerLabel.setText("타이머 꺼짐");
                        });
        return new VBox(
                10, label("취침 타이머", "row-title"), minutes, new HBox(8, start, cancel), timerLabel);
    }

    private VBox buildSettingsPage() {
        preferencesView =
                new syncmusic.controller.PreferencesController(
                        appearance,
                        this::settingsChanged,
                        () -> account,
                        (type, text) -> send(Message.notice(type, null, text).identified()),
                        this::disconnect,
                        () -> showPage(connectionPage),
                        SyncMusicApp::icon,
                        this::sleepControls,
                        () -> {
                            showAuthentication(true);
                            authView.show("ENROLL");
                        });
        return preferencesView;
    }

    private void settingsChanged(String key) {
        themes.select(appearance.theme);
        themes.textSize(appearance.textSize);
        themes.motion.enabledProperty().set(appearance.animations);
        updateCoverBackground();
        if (key.equals("policy") || key.equals("shuffle") || key.equals("reset"))
            personalPolicy.configure(
                    appearance.shuffle, PlaybackQueue.Repeat.valueOf(appearance.repeat));
        if (key.equals("reset")) {
            volume.setValue(appearance.defaultVolume);
            restoredPosition = 0;
        }
        if (!appearance.rememberSong) {
            appearance.lastSong = null;
            appearance.lastPosition = 0;
        }
        if (!appearance.rememberPosition) appearance.lastPosition = 0;
        saveAppearance();
        updateControls();
    }

    private void updateCoverBackground() {
        if (appearance.coverBackground && backgroundArt != null)
            glassBackground.cover(backgroundArt.get(), appearance.theme);
        else glassBackground.theme(appearance.theme);
    }

    private void rememberListening() {
        if (account == null) return;
        appearance.lastVolume = volume.getValue();
        appearance.lastSong = appearance.rememberSong ? personalSong : null;
        appearance.lastPosition =
                appearance.rememberSong && appearance.rememberPosition ? personalPosition : 0;
        saveAppearance();
    }

    private void loadUserSettings() {
        settingsLoading = true;
        try {
            appearance.profile(
                    host.getText().strip().toLowerCase(Locale.ROOT)
                            + ":"
                            + port.getText().strip()
                            + ":"
                            + account.id());
            themes.select(appearance.theme);
            themes.textSize(appearance.textSize);
            themes.motion.enabledProperty().set(appearance.animations);
            volume.setValue(
                    appearance.rememberVolume ? appearance.lastVolume : appearance.defaultVolume);
            personalPolicy.configure(
                    appearance.shuffle, PlaybackQueue.Repeat.valueOf(appearance.repeat));
            if (appearance.rememberSong && appearance.lastSong != null) {
                personalSong = appearance.lastSong;
                personalQueue = List.of(personalSong);
                personalPolicy.reconcile(List.of(personalSong.id()));
                personalPolicy.select(personalSong.id());
                personalPosition =
                        appearance.rememberPosition
                                ? Math.min(appearance.lastPosition, personalSong.durationMs())
                                : 0;
                restoredPosition = personalPosition;
                song.setText(personalSong.title());
            }
            preferencesView.refresh();
            updateCoverBackground();
        } catch (IOException e) {
            status.setText("개인 설정을 불러오지 못했습니다.");
        } finally {
            settingsLoading = false;
        }
    }

    private void notifyUser(String kind, String message) {
        if (!appearance.notify(kind)) return;
        status.setText(message);
        if (appearance.audible(kind)) java.awt.Toolkit.getDefaultToolkit().beep();
    }

    private void configurePlaylist(TableView<PlaylistItem> table, boolean shared) {
        configurePlaylist(table, shared, true);
    }

    private void configurePlaylist(
            TableView<PlaylistItem> table, boolean shared, boolean editable) {
        table.getStyleClass().add("music-list");
        TableColumn<PlaylistItem, PlaylistItem> track = new TableColumn<>("곡 정보");
        track.setSortable(false);
        track.setReorderable(false);
        track.setPrefWidth(400);
        track.setCellValueFactory(
                v -> new javafx.beans.property.ReadOnlyObjectWrapper<>(v.getValue()));
        track.setCellFactory(v ->
                new TableCell<>() {
                    @Override
                    protected void updateItem(PlaylistItem row, boolean empty) {
                        if (!empty && Objects.equals(row, getItem()) && getGraphic() != null)
                            return;
                        super.updateItem(row, empty);
                        setText(null);
                        setGraphic(null);
                        if (empty || row == null) return;
                        var art = new syncmusic.controller.HomeAlbumCover(row.song(), 52, artwork);
                        Label name = label(row.song().title(), "row-title");
                        Label artist =
                                label(Objects.toString(row.song().artist(), "아티스트 정보 없음"), "muted");
                        name.setMinWidth(0);
                        artist.setMinWidth(0);
                        name.setMaxWidth(Double.MAX_VALUE);
                        artist.setMaxWidth(Double.MAX_VALUE);
                        VBox info = new VBox(5, name, artist);
                        info.setMinWidth(0);
                        HBox.setHgrow(info, Priority.ALWAYS);
                        HBox content = new HBox(12, art, info);
                        content.setAlignment(Pos.CENTER_LEFT);
                        content.prefWidthProperty().bind(widthProperty().subtract(20));
                        setTooltip(new Tooltip(row.song().title() + " · " + artist.getText()));
                        setGraphic(content);
                    }
                });
        table.getColumns().add(track);
        if (shared) {
            var added =
                    column(
                            "추가한 사람",
                            (PlaylistItem row) ->
                                    sharedContributors.getOrDefault(row.id(), "정보 없음"),
                            82);
            fixedWidth(added, 82);
            table.getColumns().add(added);
        }
        var duration = column("시간", (PlaylistItem row) -> format(row.song().durationMs()), 58);
        fixedWidth(duration, 58);
        table.getColumns().add(duration);
        TableColumn<PlaylistItem, PlaylistItem> actions = new TableColumn<>("");
        actions.setSortable(false);
        actions.setReorderable(false);
        fixedWidth(actions, 76);
        actions.setCellValueFactory(
                v -> new javafx.beans.property.ReadOnlyObjectWrapper<>(v.getValue()));
        actions.setCellFactory(v ->
                new TableCell<>() {
                    { getStyleClass().add("playlist-actions"); }
                    @Override
                    protected void updateItem(PlaylistItem row, boolean empty) {
                        if (!empty && Objects.equals(row, getItem()) && getGraphic() != null)
                            return;
                        super.updateItem(row, empty);
                        setText(null);
                        setGraphic(null);
                        if (empty || row == null) return;
                        Button like = favoriteState.button(row.song());
                        MenuButton more = new MenuButton();
                        iconOnly(more, "more", "곡 메뉴");
                        more.setId("trackMenu-" + row.id());
                        MenuItem listen = new MenuItem(shared && editable ? "함께 재생" : "개인 재생");
                        listen.setDisable(shared && editable && !canControlRoom());
                        listen.setOnAction(e -> {
                            if (shared && editable) {
                                if (canControlRoom()) {
                                    returnToShared();
                                    sendRoom(Message.item("PLAY_ITEM", row.id(), 0));
                                }
                            } else
                                requestPersonal(
                                        row.song(),
                                        table.getItems().stream().map(PlaylistItem::song).toList());
                        });
                        listen.setGraphic(icon("play"));
                        MenuItem save = new MenuItem("내 플레이리스트에 저장", icon("playlist"));
                        save.setOnAction(e -> saveDialog(row.song().id()));
                        more.getItems().addAll(listen, save);
                        more.showingProperty()
                                .addListener((o, a, showing) -> {
                                    if (showing)
                                        listen.setDisable(shared && editable && !canControlRoom());
                                });
                        if (editable) {
                            MenuItem remove = new MenuItem("목록에서 삭제", icon("trash"));
                            remove.setDisable(shared && !canControlRoom());
                            remove.setOnAction(e -> {
                                if (shared) {
                                    if (canControlRoom())
                                        send(Message.item("REMOVE_ITEM", row.id(), 0));
                                } else if (selectedCollection() != null)
                                    send(
                                            Message.personalCommand(
                                                    "REMOVE_PERSONAL",
                                                    selectedCollectionId(),
                                                    row.id(),
                                                    0,
                                                    null));
                            });
                            more.getItems().addAll(new SeparatorMenuItem(), remove);
                            more.showingProperty()
                                    .addListener((o, a, showing) -> {
                                        if (showing) remove.setDisable(shared && !canControlRoom());
                                    });
                        }
                        HBox box = new HBox(2, like, more);
                        box.setAlignment(Pos.CENTER);
                        setGraphic(box);
                    }
                });
        table.getColumns().add(actions);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        table.setFixedCellSize(76);
        table.setMinHeight(100);
        table.setPlaceholder(wrap("음악 추가 버튼으로 여러 파일을 등록하세요."));
        table.setRowFactory(v -> playlistRow(table, shared, editable));
        table.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2 && editable) {
                for (Node n = e.getTarget() instanceof Node node ? node : null;
                        n != null && n != table;
                        n = n.getParent()) if (n instanceof ButtonBase) return;
                if (shared) playSharedSelected();
                else playPersonalSelected();
            }
        });
        table.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER && editable) {
                if (shared) playSharedSelected();
                else playPersonalSelected();
            }
        });
    }

    private void updatePlaylistMarkers(TableView<PlaylistItem> table, boolean shared) {
        for (Node node : table.lookupAll(".table-row-cell")) {
            if (node instanceof TableRow<?> row && row.getItem() instanceof PlaylistItem item) {
                boolean current =
                        shared
                                ? state != null
                                        && Objects.equals(item.song().fileHash(), state.track())
                                : personalSong != null && item.song().id() == personalSong.id();
                row.pseudoClassStateChanged(PseudoClass.getPseudoClass("now-playing"), current);
            }
        }
    }

    private TableRow<PlaylistItem> playlistRow(
            TableView<PlaylistItem> table, boolean shared, boolean editable) {
        PseudoClass drop = PseudoClass.getPseudoClass("drop-target");
        TableRow<PlaylistItem> row =
                new TableRow<>() {
                    @Override
                    protected void updateItem(PlaylistItem value, boolean empty) {
                        super.updateItem(value, empty);
                        boolean current =
                                !empty
                                        && value != null
                                        && (shared
                                                ? state != null
                                                        && value.song()
                                                                .fileHash()
                                                                .equals(state.track())
                                                : personalSong != null
                                                        && value.song().id() == personalSong.id());
                        pseudoClassStateChanged(PseudoClass.getPseudoClass("now-playing"), current);
                    }
                };
        if (!editable) return row;
        row.setOnDragDetected(e -> {
            if (row.isEmpty() || account == null || shared && !canControlRoom()) return;
            draggingTable = table;
            dragPointerY = e.getSceneY();
            table.getSelectionModel().select(row.getItem());
            var board = row.startDragAndDrop(TransferMode.MOVE);
            ClipboardContent data = new ClipboardContent();
            data.put(
                    PLAYLIST_DRAG,
                    (shared ? "shared" : Long.toString(selectedCollectionId()))
                            + ":"
                            + row.getItem().id());
            board.setContent(data);
            board.setDragView(row.snapshot(null, null));
            e.consume();
        });
        row.setOnDragOver(e -> {
            if (shared && !canControlRoom()) return;
            if (draggingTable == table) dragPointerY = e.getSceneY();
            if (e.getGestureSource() != row && e.getDragboard().hasContent(PLAYLIST_DRAG)) {
                String source = e.getDragboard().getContent(PLAYLIST_DRAG).toString().split(":")[0];
                if (source.equals(shared ? "shared" : Long.toString(selectedCollectionId()))) {
                    e.acceptTransferModes(TransferMode.MOVE);
                    row.pseudoClassStateChanged(drop, true);
                }
            }
            e.consume();
        });
        row.setOnDragExited(e -> row.pseudoClassStateChanged(drop, false));
        row.setOnDragDropped(e -> {
            draggingTable = null;
            boolean accepted = false;
            try {
                String[] value = e.getDragboard().getContent(PLAYLIST_DRAG).toString().split(":");
                if (account != null
                        && (!shared || canControlRoom())
                        && value[0].equals(
                                shared ? "shared" : Long.toString(selectedCollectionId()))) {
                    long id = Long.parseLong(value[1]),
                            target = row.isEmpty() ? 0 : row.getItem().id();
                    send(
                            shared
                                    ? Message.reorder(id, target)
                                    : Message.personalCommand(
                                            "REORDER_PERSONAL",
                                            selectedCollectionId(),
                                            id,
                                            target,
                                            null));
                    accepted = true;
                }
            } catch (RuntimeException ignored) {
            }
            row.pseudoClassStateChanged(drop, false);
            e.setDropCompleted(accepted);
            e.consume();
        });
        row.setOnDragDone(e -> {
            draggingTable = null;
            row.pseudoClassStateChanged(drop, false);
        });
        return row;
    }

    private static <T> TableColumn<T, String> column(
            String title, java.util.function.Function<T, String> value, double width) {
        TableColumn<T, String> c = new TableColumn<>(title);
        c.setCellValueFactory(v -> new ReadOnlyStringWrapper(value.apply(v.getValue())));
        c.setCellFactory(v ->
                new TableCell<>() {
                    @Override
                    protected void updateItem(String value, boolean empty) {
                        super.updateItem(value, empty);
                        setText(empty ? null : value);
                        setTooltip(empty ? null : new Tooltip(value));
                    }
                });
        c.setPrefWidth(width);
        c.setSortable(false);
        c.setReorderable(false);
        return c;
    }

    private static void fixedWidth(TableColumn<?, ?> column, double width) {
        column.setMinWidth(width);
        column.setMaxWidth(width);
    }

    private Button button(String text, String id, Runnable action) {
        Button b = new Button(text);
        b.setId(id);
        b.setOnAction(e -> action.run());
        Motion.button(b);
        return b;
    }

    private Button iconButton(String description, String id, String image, Runnable action) {
        Button b = button("", id, action);
        iconOnly(b, image, description);
        return b;
    }

    private void iconOnly(ButtonBase button, String image, String description) {
        button.setText("");
        button.setGraphic(icon(image));
        button.setTooltip(new Tooltip(description));
        button.setAccessibleText(description);
        button.getStyleClass().add("icon-button");
        if (button instanceof MenuButton menu) themes.menu(menu);
        Motion.button(button);
    }

    private MenuItem menuAction(String text, String id, String image, Runnable action) {
        MenuItem item = new MenuItem(text, icon(image));
        item.setId(id);
        item.setOnAction(e -> action.run());
        return item;
    }

    private Button nav(String text, String id, String image, Runnable action) {
        Button b = button(text, id, action);
        b.setGraphic(icon(image));
        b.setGraphicTextGap(13);
        b.getStyleClass().add("nav-button");
        b.setMaxWidth(Double.MAX_VALUE);
        return b;
    }

    private static Region verticalGrow() {
        Region r = new Region();
        VBox.setVgrow(r, Priority.ALWAYS);
        return r;
    }

    private void showPage(VBox target) {
        if (account != null) {
            if (target == homePage) {
                send(Message.command("HOME"));
                homePage.refreshChart();
            } else if (activePage == homePage) send(Message.command("HOME_LEAVE"));
            if (target == rankingPage) send(Message.notice("RANKINGS", null, chartPeriod.name()));
        }
        setPlayerExpanded(false);
        VBox previousPage = activePage;
        if (pageMotion != null) pageMotion.stop();
        for (VBox page :
                List.of(
                        homePage,
                        roomPage,
                        myPage,
                        rankingPage,
                        settingsPage,
                        onlinePage,
                        favoritesPage,
                        connectionPage)) {
            page.setVisible(page == target);
            page.setManaged(page == target);
            page.setOpacity(1);
            page.setTranslateX(0);
            page.setMouseTransparent(page != target);
        }
        activePage = target;
        target.toFront();
        if (previousPage != null && previousPage != target) {
            previousPage.setVisible(true);
            previousPage.setManaged(true);
            List<VBox> order =
                    List.of(
                            homePage,
                            roomPage,
                            onlinePage,
                            rankingPage,
                            myPage,
                            settingsPage,
                            favoritesPage,
                            connectionPage);
            int direction = order.indexOf(target) > order.indexOf(previousPage) ? 1 : -1;
            target.setTranslateX(direction * 32);
            target.setOpacity(0);
            FadeTransition enter = new FadeTransition(Duration.millis(280), target);
            enter.setToValue(1);
            enter.setInterpolator(Motion.EASE);
            FadeTransition exit = new FadeTransition(Duration.millis(220), previousPage);
            exit.setToValue(0);
            exit.setInterpolator(Motion.EASE);
            TranslateTransition slide = new TranslateTransition(Duration.millis(280), target);
            slide.setToX(0);
            slide.setInterpolator(Motion.EASE);
            TranslateTransition retreat =
                    new TranslateTransition(Duration.millis(220), previousPage);
            retreat.setToX(-direction * 28);
            retreat.setInterpolator(Motion.EASE);
            pageMotion = new ParallelTransition(enter, exit, slide, retreat);
            pageMotion.setOnFinished(e -> {
                previousPage.setVisible(false);
                previousPage.setManaged(false);
                previousPage.setTranslateX(0);
                previousPage.setOpacity(1);
                themes.motion.finishHidden();
            });
            AnimationPolicy.play(target, pageMotion);
            themes.motion.finishHidden();
        }
        for (Button b :
                List.of(
                        homeNav,
                        roomNav,
                        myNav,
                        rankingNav,
                        settingsNav,
                        onlineNav,
                        recentNav,
                        playlistNav,
                        favoritesNav)) b.getStyleClass().remove("nav-selected");
        (target == homePage
                        ? homeNav
                        : target == roomPage
                                ? roomNav
                                : target == myPage
                                        ? myNav
                                        : target == rankingPage
                                                ? rankingNav
                                                : target == onlinePage ? onlineNav : settingsNav)
                .getStyleClass()
                .add("nav-selected");
    }

    private void askName(String title, String value, java.util.function.Consumer<String> action) {
        TextInputDialog dialog = new TextInputDialog(value);
        styleDialog(dialog, title, "playlist");
        dialog.showAndWait().filter(s -> !s.isBlank()).ifPresent(action);
    }

    /** 앱 테마를 별도 창에도 적용하고 OS 제목 표시줄과 기본 물음표 그림을 제거합니다. */
    private void styleDialog(Dialog<?> dialog, String title, String symbol) {
        dialog.initOwner(window);
        dialog.initStyle(StageStyle.TRANSPARENT);
        dialog.setTitle(title);
        DialogPane pane = dialog.getDialogPane();
        themes.attach(pane);
        pane.getStyleClass().add("midnight-dialog");
        pane.setPrefWidth(460);
        dialog.setGraphic(null);
        dialog.setHeaderText(null);
        Button close = iconButton("닫기", "dialogCloseButton", "close", dialog::close);
        HBox header = new HBox(12, icon(symbol), label(title, "section-title"), grow(), close);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("dialog-heading");
        pane.setHeader(header);
        double[] offset = new double[2];
        header.setOnMousePressed(e -> {
            offset[0] = e.getScreenX() - dialog.getX();
            offset[1] = e.getScreenY() - dialog.getY();
        });
        header.setOnMouseDragged(e -> {
            dialog.setX(e.getScreenX() - offset[0]);
            dialog.setY(e.getScreenY() - offset[1]);
        });
        dialog.setOnShowing(e -> {
            pane.getScene().setFill(Color.TRANSPARENT);
            Node confirm = pane.lookupButton(ButtonType.OK);
            if (confirm instanceof Button b) {
                iconOnly(b, "check", "저장");
                b.getStyleClass().add("primary");
            }
            for (ButtonType type : List.of(ButtonType.CANCEL, ButtonType.CLOSE)) {
                Node cancel = pane.lookupButton(type);
                if (cancel != null) {
                    cancel.setVisible(false);
                    cancel.setManaged(false);
                }
            }
        });
        pane.addEventFilter(
                KeyEvent.KEY_PRESSED,
                e -> {
                    if (e.getCode() == KeyCode.ESCAPE) {
                        dialog.close();
                        e.consume();
                    }
                });
    }

    private UserPlaylist selectedCollection() {
        return collections.getSelectionModel().getSelectedItem();
    }

    private long selectedCollectionId() {
        return selectedCollection() == null ? 0 : selectedCollection().id();
    }

    private void filterPersonal() {
        String q = search.getText().toLowerCase(Locale.ROOT);
        Motion.replaceItems(
                personalTable,
                personalRows.stream()
                        .filter(i ->
                                (i.song().title() + " " + Objects.toString(i.song().artist(), ""))
                                        .toLowerCase(Locale.ROOT)
                                        .contains(q))
                        .toList(),
                motionLayer);
    }

    private void saveDialog(long songId) {
        if (account == null) {
            status.setText("먼저 로그인하세요.");
            return;
        }
        Dialog<ButtonType> dialog = new Dialog<>();
        styleDialog(dialog, songId == 0 ? "공유 목록 전체 저장" : "선택한 음악 저장", "save");
        ComboBox<UserPlaylist> target = new ComboBox<>(collections.getItems());
        target.setMaxWidth(Double.MAX_VALUE);
        target.getSelectionModel().select(selectedCollection());
        if (target.getValue() == null) target.getSelectionModel().selectFirst();
        TextField newName = new TextField();
        newName.setPromptText("또는 새 플레이리스트 이름");
        dialog.getDialogPane().setContent(new VBox(12, target, newName));
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialog.showAndWait()
                .filter(b -> b == ButtonType.OK)
                .ifPresent(b -> {
                    long id =
                            newName.getText().isBlank()
                                    ? (target.getValue() == null ? 0 : target.getValue().id())
                                    : 0;
                    send(Message.personalCommand("SAVE_SHARED", id, songId, 0, newName.getText()));
                    awaitingSave = true;
                });
    }

    private void showAuthentication(boolean visible) {
        if (authView == null) return;
        authView.setVisible(visible);
        authView.setManaged(visible);
        mainRoot.setVisible(!visible);
        mainRoot.setManaged(!visible);
        if (!visible) {
            mainRoot.setOpacity(0);
            FadeTransition fade = new FadeTransition(Duration.millis(300), mainRoot);
            fade.setToValue(1);
            AnimationPolicy.play(mainRoot, fade);
        } else mainRoot.setOpacity(1);
    }

    private void probeAuthentication() {
        int probeToken = ++probeGeneration;
        authView.connection("서버 연결 확인 중…");
        String address = host.getText().strip();
        String number = port.getText();
        background.execute(() -> {
            boolean ok = false;
            try {
                ok =
                        syncmusic.auth.AuthGateway.exchange(
                                        address,
                                        Integer.parseInt(number),
                                        Message.command("AUTH_PROBE"))
                                .type()
                                .equals("SERVER_READY");
            } catch (Exception ignored) {
            }
            final boolean connected = ok;
            Platform.runLater(() -> {
                if (!stopped && probeToken == probeGeneration)
                    authView.connection(
                            connected ? "서버 연결 가능 · 로그인 전" : "서버에 연결할 수 없습니다. 주소와 TLS 설정을 확인하세요.");
            });
        });
    }

    private void emailAction(
            syncmusic.model.EmailAction action,
            java.util.function.Consumer<syncmusic.model.EmailResult> callback) {
        try {
            Message request =
                    Message.notice(
                                    "EMAIL",
                                    null,
                                    new com.fasterxml.jackson.databind.ObjectMapper()
                                            .writeValueAsString(action))
                            .identified();
            if (action.purpose().equals("ENROLL")) {
                if (client == null || account == null) {
                    callback.accept(
                            new syncmusic.model.EmailResult(
                                    false, "로그인 후 진행하세요.", null, null, 0, 0));
                    return;
                }
                emailReplies.put(request.requestId(), callback);
                if (!client.send(request)) {
                    emailReplies.remove(request.requestId());
                    callback.accept(
                            new syncmusic.model.EmailResult(
                                    false, "서버 연결을 확인하세요.", null, null, 0, 0));
                }
                PauseTransition timeout = new PauseTransition(Duration.seconds(15));
                timeout.setOnFinished(e -> {
                    var pending = emailReplies.remove(request.requestId());
                    if (pending != null)
                        pending.accept(
                                new syncmusic.model.EmailResult(
                                        false, "요청 시간이 초과되었습니다.", null, null, 0, 0));
                });
                timeout.play();
                return;
            }
            String address = host.getText().strip();
            int number = Integer.parseInt(port.getText());
            background.execute(() -> {
                syncmusic.model.EmailResult result;
                try {
                    Message response =
                            syncmusic.auth.AuthGateway.exchange(address, number, request);
                    result =
                            response.type().equals("EMAIL_RESULT")
                                    ? new com.fasterxml.jackson.databind.ObjectMapper()
                                            .readValue(
                                                    response.text(),
                                                    syncmusic.model.EmailResult.class)
                                    : new syncmusic.model.EmailResult(
                                            false, "요청을 확인하거나 잠시 후 다시 시도하세요.", null, null, 0, 0);
                } catch (Exception e) {
                    result =
                            new syncmusic.model.EmailResult(
                                    false, "서버에 연결하지 못했습니다. 다시 시도하세요.", null, null, 0, 0);
                }
                var completed = result;
                Platform.runLater(() -> {
                    if (!stopped) callback.accept(completed);
                });
            });
        } catch (Exception e) {
            callback.accept(
                    new syncmusic.model.EmailResult(false, "서버 접속 정보를 확인하세요.", null, null, 0, 0));
        }
    }

    private void connect(boolean signup) {
        if (signup) {
            authView.show("REGISTER");
            return;
        }
        if (authPending) return;
        int number;
        try {
            number = Integer.parseInt(port.getText());
            if (number < 1 || number > 65535) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            status.setText("포트는 1~65535입니다.");
            return;
        }
        if (username.getText().isBlank() || password.getText().isBlank()) {
            status.setText("아이디와 비밀번호를 입력하세요.");
            return;
        }
        authPending = true;
        authView.saveUsername();
        long token = ++generation;
        String address = host.getText().strip();
        Message auth =
                Message.auth(
                        signup, username.getText().strip(), password.getText(), nickname.getText());
        connect.setDisable(true);
        register.setDisable(true);
        status.setText("로그인 중…");
        background.execute(() -> {
            try {
                MusicClient created =
                        new MusicClient(
                                address,
                                number,
                                auth,
                                m -> events.publish(token, m),
                                reason ->
                                        Platform.runLater(() -> {
                                            if (token == generation) {
                                                connectionBadge.setText("오프라인");
                                                if (!personalMode && player != null) player.pause();
                                                pendingChatId = null;
                                                pendingChatText = null;
                                                status.setText(reason);
                                                updateControls();
                                            }
                                        }));
                Platform.runLater(() -> {
                    if (token != generation) created.close();
                    else {
                        client = created;
                        connectionSettings.apply(created);
                        updateControls();
                    }
                });
            } catch (Exception e) {
                Platform.runLater(() -> {
                    if (token == generation) {
                        disconnect();
                        status.setText("연결 실패: " + e.getMessage());
                    }
                });
            }
        });
    }

    private void receive(Message m) {
        if (m.type().equals("EMAIL_RESULT")) {
            var callback = emailReplies.remove(m.requestId());
            if (callback != null) {
                try {
                    callback.accept(
                            new com.fasterxml.jackson.databind.ObjectMapper()
                                    .readValue(m.text(), syncmusic.model.EmailResult.class));
                } catch (Exception e) {
                    callback.accept(
                            new syncmusic.model.EmailResult(
                                    false, "응답을 확인하지 못했습니다.", null, null, 0, 0));
                }
            }
            return;
        }
        if (favoriteState.receive(m)) return;
        if (searchController != null && searchController.receive(m)) return;
        switch (m.type()) {
            case "WELCOME" -> {
                authPending = false;
                boolean restored = account != null;
                if (files != null) {
                    files.close();
                    files = null;
                }
                account = m.user();
                if (account == null) {
                    status.setText("계정/파일 저장을 지원하는 최신 서버에 접속하세요.");
                    disconnect();
                    return;
                }
                if (!restored) loadUserSettings();
                favoriteState.connected();
                password.clear();
                nickname.setText(account.nickname());
                connectionBadge.setText(account.nickname() + " · 연결됨");
                long token = generation;
                String address = host.getText().strip();
                background.execute(() -> {
                    try {
                        FileTransferClient created =
                                new FileTransferClient(
                                        address, m.filePort(), m.sessionToken(), cacheDirectory);
                        Platform.runLater(() -> {
                            if (token != generation) created.close();
                            else {
                                files = created;
                                homePage.account(
                                        account.nickname(),
                                        connectionBadge.getText() + " · " + onlineCount.getText());
                                if (!restored) {
                                    showPage(homePage);
                                    showAuthentication(false);
                                }
                                ensureShared();
                                status.setText(
                                        restored ? "다시 연결되었습니다." : "로그인 완료 · 음악을 추가하거나 방에 입장하세요.");
                                updateControls();
                            }
                        });
                    } catch (IOException e) {
                        Platform.runLater(() -> status.setText("캐시 폴더 오류: " + e.getMessage()));
                    }
                });
                updateControls();
            }
            case "CONNECTION_RETRY" -> {
                favoriteState.disconnected();
                pendingChatId = null;
                pendingChatText = null;
                connectionBadge.setText("재접속 중");
                status.setText(m.text());
                if (!personalMode && player != null) player.pause();
                updateControls();
            }
            case "CONNECTION_RESTORED" -> {
                connectionBadge.setText(account.nickname() + " · 연결됨");
                status.setText(m.text());
                updateControls();
            }
            case "COLLECTIONS" -> {
                long selected = m.playlistId() > 0 ? m.playlistId() : selectedCollectionId();
                collections.getItems().setAll(m.collections());
                collections.getItems().stream()
                        .filter(p -> p.id() == selected)
                        .findFirst()
                        .ifPresentOrElse(
                                p -> collections.getSelectionModel().select(p),
                                () -> collections.getSelectionModel().selectFirst());
                if (collections.getItems().isEmpty()) {
                    personalRows.clear();
                    filterPersonal();
                }
            }
            case "PERSONAL_ITEMS" -> {
                if (awaitingSave) {
                    awaitingSave = false;
                    for (String id :
                            List.of(
                                    "onlineSaveButton",
                                    "saveSharedButton",
                                    "saveAllSharedButton")) {
                        Node saved = window.getScene().lookup("#" + id);
                        if (saved instanceof ButtonBase b) Motion.saved(b);
                    }
                    status.setText("플레이리스트에 저장했어요.");
                }
                if (m.playlistId() == selectedCollectionId()) {
                    personalRows.clear();
                    personalRows.addAll(m.playlist());
                    filterPersonal();
                    if (personalMode && playingCollectionId == m.playlistId())
                        personalQueue = personalRows.stream().map(PlaylistItem::song).toList();
                }
            }
            case "PLAYLIST" -> {
                if (!Objects.equals(roomId, m.roomId())) return;
                sharedContributors.clear();
                if (m.users() != null && m.users().size() == m.playlist().size())
                    for (int i = 0; i < m.playlist().size(); i++)
                        sharedContributors.put(m.playlist().get(i).id(), m.users().get(i));
                long selected =
                        sharedPlaylist.getSelectionModel().getSelectedItem() == null
                                ? 0
                                : sharedPlaylist.getSelectionModel().getSelectedItem().id();
                if (!sharedPlaylist.getItems().equals(m.playlist()))
                    Motion.replaceItems(sharedPlaylist, m.playlist(), motionLayer);
                sharedPlaylist.getItems().stream()
                        .filter(i -> i.id() == selected)
                        .findFirst()
                        .ifPresent(i -> sharedPlaylist.getSelectionModel().select(i));
                ensureShared();
            }
            case "RANKINGS" -> {
                if (m.name() == null && chartPeriod == ChartPeriod.ALL
                        || chartPeriod.name().equals(m.name()))
                    rankingTable.getItems().setAll(m.rankings());
                try {
                    homePage.rankings(
                            m.name() == null ? ChartPeriod.ALL : ChartPeriod.valueOf(m.name()),
                            m.rankings());
                } catch (IllegalArgumentException ignored) {
                }
            }
            case "HOME" -> homePage.history(m.playlist());
            case "ROOM_LIST" -> {
                RoomInfo old = roomList.getSelectionModel().getSelectedItem();
                roomList.getItems().setAll(m.rooms());
                currentRoom =
                        m.rooms().stream()
                                .filter(r -> r.id().equals(roomId))
                                .findFirst()
                                .orElse(null);
                if (currentRoom != null) {
                    roomTitle.setText(currentRoom.name());
                    users.getItems().setAll(currentRoom.participants());
                    users.refresh();
                }
                rebuildRoomSettings();
                updateControls();
                if (old != null)
                    roomList.getItems().stream()
                            .filter(r -> r.id().equals(old.id()))
                            .findFirst()
                            .ifPresent(r -> roomList.getSelectionModel().select(r));
            }
            case "ONLINE" -> {
                onlineCount.setText("접속 " + m.online() + "명");
                homePage.account(
                        account == null ? null : account.nickname(),
                        connectionBadge.getText() + " · " + onlineCount.getText());
            }
            case "ROOM_JOINED" -> {
                resetRoom();
                roomId = m.roomId();
                roomTitle.setText(m.roomName());
                showPage(roomPage);
                updateControls();
            }
            case "ROOM_LEFT" -> {
                resetRoom();
                updateControls();
            }
            case "STATE" -> {
                if (roomId == null
                        || !roomId.equals(m.roomId())
                        || state != null && m.revision() < state.revision()) return;
                String old = state == null ? null : state.track();
                state = m;
                sharedPlayback.follow(
                        m.playbackSessionId(), m.preparing(), m.playing(), m.track() != null);
                if (currentRoom != null) users.getItems().setAll(currentRoom.participants());
                membersTitle.setText("접속자 " + m.users().size() + "명");
                serverSong.setText(
                        m.title() == null
                                ? "음악을 선택하세요"
                                : m.title() + (m.preparing() ? " · 파일 준비 중" : ""));
                if (!Objects.equals(old, m.track())) updatePlaylistMarkers(sharedPlaylist, true);
                if (!personalMode && m.track() == null) {
                    disposePlayer();
                    song.setText("음악을 선택하세요");
                    fileStatus.setText("공유 목록에서 곡을 선택하세요.");
                }
                ensureShared();
                updateControls();
                updatePlayback();
            }
            case "PERSONAL_SESSION" -> startPersonal(m);
            case "ONLINE_IMPORTED" -> {
                if (!Objects.equals(onlineRequest, m.requestId())) return;
                onlineRequest = null;
                onlineStatus.setText("Audius · " + m.song().title());
                if ("save".equals(m.name())) saveDialog(m.song().id());
                else if ("share".equals(m.name())) shareSong(m.song());
                else {
                    playingCollectionId = 0;
                    requestPersonal(m.song(), List.of(m.song()));
                }
            }
            case "ONLINE_ERROR" -> {
                if (Objects.equals(onlineRequest, m.name())) {
                    onlineRequest = null;
                    onlineStatus.setText(m.text());
                }
            }
            case "ACCOUNT_UPDATED" -> {
                account = m.user();
                nickname.setText(account.nickname());
                connectionBadge.setText(account.nickname() + " · 연결됨");
                homePage.account(account.nickname(), connectionBadge.getText());
                preferencesView.refresh();
                status.setText(m.text());
            }
            case "ROOM_INVITE" -> {
                if (appearance.notify("invite")) {
                    notifyUser("invite", m.name() + " 님이 음악방에 초대했습니다.");
                    Alert invitation =
                            new Alert(
                                    Alert.AlertType.CONFIRMATION,
                                    "음악방에 입장할까요?",
                                    ButtonType.OK,
                                    ButtonType.CANCEL);
                    styleDialog(invitation, "음악방 초대", "room");
                    invitation.setOnHidden(e -> {
                        if (invitation.getResult() == ButtonType.OK)
                            send(Message.joinRoom(m.roomId()));
                    });
                    invitation.show();
                }
            }
            case "CHAT" -> {
                if (Objects.equals(roomId, m.roomId())) {
                    if (m.user() != null && account != null && m.user().id() != account.id())
                        notifyUser("chat", m.name() + ": " + m.text());
                    messages.add(
                            new ChatView.Entry(
                                    m.messageId() == null
                                            ? UUID.randomUUID().toString()
                                            : m.messageId(),
                                    m.name(),
                                    m.text(),
                                    java.time.Instant.ofEpochMilli(
                                            m.serverTime() > 0
                                                    ? m.serverTime()
                                                    : System.currentTimeMillis()),
                                    account != null
                                            && m.user() != null
                                            && account.id() == m.user().id(),
                                    false,
                                    currentRoom != null
                                            && m.user() != null
                                            && Objects.equals(
                                                    currentRoom.ownerId(), m.user().id())));
                    if (Objects.equals(pendingChatId, m.requestId())) {
                        if (Objects.equals(chat.getText(), pendingChatText)) chat.clear();
                        pendingChatId = null;
                        pendingChatText = null;
                    }
                }
            }
            case "SYSTEM" -> {
                if (Objects.equals(roomId, m.roomId())) {
                    boolean membership =
                            m.text() != null
                                    && (m.text().contains("입장했습니다") || m.text().contains("나갔습니다"));
                    if (!membership || appearance.notify("membership")) append("[알림] " + m.text());
                    if (membership) notifyUser("membership", m.text());
                }
            }
            case "ERROR" -> {
                pendingChatId = null;
                pendingChatText = null;
                awaitingSave = false;
                String message = m.text();
                if (account == null || "AUTH_FAILED".equals(m.name())) disconnect();
                status.setText(message);
                append("[오류] " + message);
                updateControls();
            }
            default -> {}
        }
    }

    private void chooseFiles(boolean shared) {
        if (account == null || files == null) {
            showPage(connectionPage);
            status.setText("먼저 로그인하세요.");
            return;
        }
        if (!shared && selectedCollection() == null) {
            status.setText("먼저 플레이리스트를 만드세요.");
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("음악 파일 등록");
        chooser.getExtensionFilters()
                .add(new FileChooser.ExtensionFilter("음악 파일", "*.mp3", "*.wav", "*.m4a", "*.aac"));
        List<File> chosen = chooser.showOpenMultipleDialog(window);
        if (chosen != null) queueUploads(chosen, shared);
    }

    void importSharedFiles(List<File> files) {
        queueUploads(files, true);
    }

    void importFiles(List<File> files) {
        queueUploads(files, false);
    }

    private void queueUploads(List<File> selected, boolean shared) {
        if (account == null || files == null) return;
        if (shared && roomId == null) {
            status.setText("함께 듣기에서 먼저 방에 입장하세요.");
            return;
        }
        for (File file : selected)
            uploads.add(new UploadJob(file, shared, selectedCollectionId(), generation, roomId));
        processUpload();
    }

    private void processUpload() {
        if (uploadBusy || uploads.isEmpty() || stopped) return;
        UploadJob job = uploads.remove();
        if (job.generation() != generation) {
            processUpload();
            return;
        }
        uploadBusy = true;
        status.setText("음악 정보 확인: " + job.file().getName());
        background.execute(() -> {
            try {
                AudioFiles.validSize(Files.size(job.file().toPath()));
                AudioFiles.verify(job.file().toPath(), job.file().getName());
                LocalTrack track = LocalTrack.read(job.file().toPath());
                Platform.runLater(() -> probeUpload(job, track));
            } catch (Exception e) {
                Platform.runLater(() -> uploadFinished(job, e));
            }
        });
    }

    private void probeUpload(UploadJob job, LocalTrack track) {
        if (job.generation() != generation || stopped) {
            uploadBusy = false;
            return;
        }
        try {
            MediaPlayer candidate = new MediaPlayer(new Media(track.path().toUri().toString()));
            probe = candidate;
            PauseTransition timeout = new PauseTransition(Duration.seconds(15));
            timeout.setOnFinished(e -> {
                if (probe == candidate) {
                    candidate.dispose();
                    probe = null;
                    uploadFinished(job, new IOException("음악 정보 확인 시간 초과"));
                }
            });
            timeout.play();
            candidate.setOnReady(() -> {
                if (probe != candidate) return;
                timeout.stop();
                double length = candidate.getTotalDuration().toMillis();
                Object title = candidate.getMedia().getMetadata().get("title"),
                        artist = candidate.getMedia().getMetadata().get("artist");
                Song metadata =
                        new Song(
                                0,
                                title == null ? job.file().getName() : title.toString(),
                                artist == null ? null : artist.toString(),
                                job.file().getName(),
                                track.hash(),
                                (long) length);
                candidate.dispose();
                probe = null;
                FileTransferClient transfer = files;
                background.execute(() -> {
                    try {
                        if (!Double.isFinite(length)) throw new IOException("재생 길이를 확인할 수 없습니다.");
                        metadata.validate();
                        Song saved =
                                transfer.upload(
                                        metadata,
                                        track.path(),
                                        p -> progress(job.generation(), "업로드", p));
                        Platform.runLater(() -> {
                            if (job.generation() != generation) return;
                            send(
                                    job.shared()
                                            ? Message.add(saved).inRoom(job.roomId())
                                            : Message.personalCommand(
                                                    "ADD_PERSONAL",
                                                    job.collectionId(),
                                                    saved.id(),
                                                    0,
                                                    null));
                            uploadFinished(job, null);
                        });
                    } catch (Exception e) {
                        Platform.runLater(() -> uploadFinished(job, e));
                    }
                });
            });
            candidate.setOnError(() -> {
                if (probe == candidate) {
                    timeout.stop();
                    candidate.dispose();
                    probe = null;
                    uploadFinished(job, new IOException("지원하지 않는 음악 인코딩입니다."));
                }
            });
        } catch (RuntimeException e) {
            uploadFinished(job, e);
        }
    }

    private void uploadFinished(UploadJob job, Exception error) {
        if (job.generation() != generation) return;
        uploadBusy = false;
        transferProgress.setVisible(false);
        transferLabel.setText("");
        status.setText(
                error == null
                        ? "MySQL 등록 완료: " + job.file().getName()
                        : "등록 실패: " + error.getMessage());
        processUpload();
    }

    private void progress(long token, String label, double value) {
        Platform.runLater(() -> {
            if (token == generation) {
                transferProgress.setVisible(value < 1);
                transferProgress.setProgress(value);
                transferLabel.setText(value < 1 ? label + " " + (int) (value * 100) + "%" : "");
            }
        });
    }

    private Song sharedSong() {
        return state == null
                ? null
                : sharedPlaylist.getItems().stream()
                        .map(PlaylistItem::song)
                        .filter(s -> s.fileHash().equals(state.track()))
                        .findFirst()
                        .orElse(null);
    }

    private void ensureShared() {
        if (state == null || state.track() == null || files == null || roomId == null) return;
        Song selected = sharedSong();
        if (selected == null) return;
        if (personalMode) {
            if (state.preparing()
                    && !Objects.equals(readySession, state.playbackSessionId())
                    && !Objects.equals(preparingDownload, state.playbackSessionId())) {
                String session = state.playbackSessionId();
                preparingDownload = session;
                long token = generation, roomToken = roomGeneration;
                FileTransferClient transfer = files;
                background.execute(() -> {
                    try {
                        mediaSource(selected, transfer, token);
                        Platform.runLater(() -> {
                            if (token == generation
                                    && roomToken == roomGeneration
                                    && state != null
                                    && Objects.equals(state.playbackSessionId(), session)) {
                                readySession = session;
                                sendRoom(Message.command("READY").session(session, false, 0));
                            }
                        });
                    } catch (Exception e) {
                        Platform.runLater(() -> status.setText("공유곡 준비 실패: " + e.getMessage()));
                    }
                });
            }
            return;
        }
        if (selected.fileHash().equals(sharedHash) && player != null) {
            sendReady();
            return;
        }
        if (selected.fileHash().equals(downloadingHash)) return;
        disposePlayer();
        downloadingHash = selected.fileHash();
        fileStatus.setText(selected.online() ? "Audius 음악 연결 중…" : "서버에서 음악 파일 받는 중…");
        long token = generation, roomToken = roomGeneration;
        FileTransferClient transfer = files;
        background.execute(() -> {
            try {
                String source = mediaSource(selected, transfer, token);
                Platform.runLater(() -> {
                    if (token != generation
                            || roomToken != roomGeneration
                            || personalMode
                            || state == null
                            || !selected.fileHash().equals(state.track())) return;
                    createSharedPlayer(selected, source);
                });
            } catch (Exception e) {
                Platform.runLater(() -> {
                    if (token == generation && !personalMode)
                        fileStatus.setText("음악 준비 실패: " + e.getMessage());
                });
            }
        });
    }

    private String mediaSource(Song selected, FileTransferClient transfer, long token)
            throws IOException {
        if (selected.online()) {
            String stream = audius.streamUrl(selected.externalId());
            AudioStreamProxy proxy;
            synchronized (this) {
                if (stopped || token != generation) throw new IOException("재생 요청이 취소됐습니다.");
                if (onlineAudio == null) onlineAudio = new AudioStreamProxy();
                proxy = onlineAudio;
            }
            return proxy.source(stream);
        }
        return transfer.ensure(selected, p -> progress(token, "다운로드", p)).toUri().toString();
    }

    private void createSharedPlayer(Song selected, String source) {
        disposePlayer();
        sharedHash = selected.fileHash();
        downloadingHash = null;
        files.protect(sharedHash);
        try {
            MediaPlayer created = new MediaPlayer(new Media(source));
            player = created;
            created.setVolume(volume.getValue());
            created.setOnReady(() -> {
                if (player == created && !personalMode) {
                    ready = true;
                    fileStatus.setText("함께 듣기 · 서버 위치 동기화");
                    sendReady();
                    updatePlayback();
                }
            });
            created.setOnError(() -> {
                if (player == created) {
                    ready = false;
                    fileStatus.setText("음악 재생 오류 · 지원 형식을 확인하세요.");
                }
            });
            created.setOnEndOfMedia(() -> {});
        } catch (RuntimeException e) {
            fileStatus.setText("음악 재생 오류: " + e.getMessage());
        }
    }

    private void sendReady() {
        if (ready
                && state != null
                && state.preparing()
                && !Objects.equals(readySession, state.playbackSessionId())) {
            readySession = state.playbackSessionId();
            sendRoom(Message.command("READY").session(readySession, false, 0));
        }
    }

    private void playSharedSelected() {
        var row = sharedPlaylist.getSelectionModel().getSelectedItem();
        if (row == null || roomId == null) {
            status.setText("방에 입장하고 곡을 선택하세요.");
            return;
        }
        if (!canControlRoom()) return;
        returnToShared();
        sendRoom(Message.item("PLAY_ITEM", row.id(), 0));
    }

    private void controlShared(String command) {
        if (roomId == null || !canControlRoom()) return;
        returnToShared();
        sendRoom(Message.command(command));
    }

    private void shareSong(Song selected) {
        if (selected == null) return;
        if (roomId == null) {
            status.setText("함께 듣기에서 먼저 방에 입장하세요.");
            return;
        }
        returnToShared();
        sendRoom(Message.item("SHARE_SONG", selected.id(), 0));
        showPage(roomPage);
    }

    private void playPersonalSelected() {
        var row = personalTable.getSelectionModel().getSelectedItem();
        if (row != null) {
            playingCollectionId = selectedCollectionId();
            requestPersonal(row.song(), personalRows.stream().map(PlaylistItem::song).toList());
        }
    }

    private <T> void addFavoriteColumn(
            TableView<T> table, java.util.function.Function<T, Song> songOf) {
        TableColumn<T, T> column = new TableColumn<>("좋아요");
        column.setCellValueFactory(
                v -> new javafx.beans.property.ReadOnlyObjectWrapper<>(v.getValue()));
        column.setMinWidth(60);
        column.setMaxWidth(60);
        column.setSortable(false);
        column.setCellFactory(c ->
                new TableCell<>() {
                    protected void updateItem(T value, boolean empty) {
                        super.updateItem(value, empty);
                        setGraphic(
                                empty || value == null
                                        ? null
                                        : favoriteState.button(songOf.apply(value)));
                    }
                });
        table.getColumns().add(column);
    }

    private void favorite(Song selected) {
        favoriteState.toggle(selected);
    }

    private void rankingPlay() {
        var rank = rankingTable.getSelectionModel().getSelectedItem();
        if (rank != null) {
            playingCollectionId = 0;
            requestPersonal(rank.song(), List.of(rank.song()));
        }
    }

    private void requestPersonal(Song selected, List<Song> queue) {
        if (client == null || !client.isConnected()) {
            status.setText("연결 복구 후 새 음악을 선택할 수 있어요. 재생 중인 개인 음악은 계속 들을 수 있습니다.");
            return;
        }
        if (selected == null || account == null || files == null) return;
        personalMode = true;
        personalSong = selected;
        personalQueue = List.copyOf(queue);
        personalPolicy.reconcile(personalQueue.stream().map(Song::id).toList());
        personalPolicy.select(selected.id());
        personalToken = null;
        personalPosition =
                restoredPosition > 0
                                && appearance.lastSong != null
                                && appearance.lastSong.id() == selected.id()
                        ? restoredPosition
                        : 0;
        restoredPosition = 0;
        personalStartedRecorded = false;
        personalEnded = false;
        disposePlayer();
        song.setText(selected.title());
        fileStatus.setText("개인 음악 준비 중…");
        send(Message.item("PERSONAL_PLAY", selected.id(), 0));
        updatePlaylistMarkers(personalTable, false);
        updateControls();
    }

    private void startPersonal(Message m) {
        if (!personalMode
                || personalSong == null
                || personalSong.id() != m.song().id()
                || files == null) return;
        personalToken = m.playbackSessionId();
        personalPlayback.load(personalToken);
        String session = personalToken;
        long token = generation;
        FileTransferClient transfer = files;
        background.execute(() -> {
            try {
                String source = mediaSource(m.song(), transfer, token);
                Platform.runLater(() -> {
                    if (token != generation
                            || !personalMode
                            || !Objects.equals(session, personalToken)) return;
                    disposePlayer();
                    files.protect(m.song().fileHash());
                    try {
                        MediaPlayer created = new MediaPlayer(new Media(source));
                        player = created;
                        created.setVolume(volume.getValue());
                        created.setOnReady(() -> {
                            if (player != created || !personalMode) return;
                            if (!personalPlayback.apply(
                                    session, syncmusic.playback.PlaybackStateMachine.Event.READY))
                                return;
                            ready = true;
                            personalEnded = false;
                            if (personalPosition > 0)
                                created.seek(Duration.millis(personalPosition));
                            created.play();
                            personalPlayback.apply(
                                    session, syncmusic.playback.PlaybackStateMachine.Event.PLAY);
                            if (!personalStartedRecorded) {
                                send(
                                        Message.command("PERSONAL_STARTED")
                                                .session(session, false, 0));
                                personalStartedRecorded = true;
                            }
                            fileStatus.setText("개인 재생 · 다른 사용자의 음악은 그대로 재생됩니다.");
                            updateControls();
                        });
                        created.setOnStalled(() -> {
                            if (player == created && personalMode)
                                personalPlayback.apply(
                                        session,
                                        syncmusic.playback.PlaybackStateMachine.Event.BUFFER);
                        });
                        created.setOnPlaying(() -> {
                            if (player == created && personalMode)
                                personalPlayback.apply(
                                        session,
                                        syncmusic.playback.PlaybackStateMachine.Event.PLAY);
                        });
                        created.setOnEndOfMedia(() -> {
                            if (player == created && personalMode) {
                                if (!personalPlayback.apply(
                                        session,
                                        syncmusic.playback.PlaybackStateMachine.Event.STOP)) return;
                                personalEnded = true;
                                long next = appearance.autoNext ? personalPolicy.next(true) : 0;
                                if (next != 0) playPersonalId(next);
                                else updateControls();
                            }
                        });
                        created.setOnError(() -> {
                            if (player == created) {
                                personalPlayback.apply(
                                        session,
                                        syncmusic.playback.PlaybackStateMachine.Event.FAIL);
                                ready = false;
                                status.setText("개인 음악 재생에 실패했습니다.");
                            }
                        });
                    } catch (RuntimeException e) {
                        status.setText("개인 재생 실패: " + e.getMessage());
                    }
                });
            } catch (Exception e) {
                Platform.runLater(() -> {
                    if (token == generation && Objects.equals(session, personalToken))
                        fileStatus.setText("음악 준비 실패: " + e.getMessage());
                });
            }
        });
    }

    private int personalIndex() {
        for (int i = 0; i < personalQueue.size(); i++)
            if (personalSong != null && personalQueue.get(i).id() == personalSong.id()) return i;
        return -1;
    }

    private void stepPersonal(int delta) {
        long id = delta < 0 ? personalPolicy.previous() : personalPolicy.next(false);
        if (id != 0) playPersonalId(id);
        else if (delta < 0) {
            personalPosition = 0;
            if (personalMode && ready) player.seek(Duration.ZERO);
        }
    }

    private void playPersonalId(long id) {
        personalQueue.stream()
                .filter(song -> song.id() == id)
                .findFirst()
                .ifPresent(song -> requestPersonal(song, personalQueue));
    }

    private void togglePersonal() {
        if (!personalMode) {
            if (personalSong == null) return;
            if (personalToken == null || personalEnded)
                requestPersonal(personalSong, personalQueue);
            else {
                personalMode = true;
                disposePlayer();
                startPersonal(Message.personalSession(personalSong, personalToken));
                updateControls();
            }
            return;
        }
        if (personalEnded) {
            requestPersonal(personalSong, personalQueue);
            return;
        }
        if (!ready) return;
        if (player.getStatus() == MediaPlayer.Status.PLAYING) {
            player.pause();
            personalPlayback.apply(
                    personalToken, syncmusic.playback.PlaybackStateMachine.Event.PAUSE);
        } else {
            player.play();
            personalPlayback.apply(
                    personalToken, syncmusic.playback.PlaybackStateMachine.Event.PLAY);
        }
        updateControls();
    }

    private void returnToShared() {
        if (personalMode) {
            if (ready && player != null)
                personalPosition = (long) player.getCurrentTime().toMillis();
            personalMode = false;
            personalPlayback.apply(
                    personalToken, syncmusic.playback.PlaybackStateMachine.Event.PAUSE);
            disposePlayer();
            downloadingHash = null;
            readySession = null;
            updatePlaylistMarkers(personalTable, false);
        }
        if (state == null) {
            song.setText("음악을 선택하세요");
            fileStatus.setText("함께 듣기에서 방에 입장하세요.");
            time.setText("00:00 / 00:00");
            seek.setValue(0);
        }
        ensureShared();
        if (roomId != null) sendRoom(Message.command("SYNC"));
        updateControls();
        updatePlayback();
    }

    private void updatePlayback() {
        scrollWhileDragging();
        if (state != null && client != null && client.isConnected()) {
            long target = client.clock().target(state, Message.now());
            if (roomControls != null) roomControls.progress(target, state.duration());
            if (!personalMode) {
                if (ready && player != null) {
                    if (Math.abs(player.getCurrentTime().toMillis() - target) > 250)
                        player.seek(Duration.millis(target));
                    if (state.playing() && client.clock().started(state, Message.now())) {
                        if (player.getStatus() != MediaPlayer.Status.PLAYING) player.play();
                    } else player.pause();
                }
            }
        }
        if (personalSong != null) {
            song.setText(personalSong.title());
            seek.setMax(Math.max(1, personalSong.durationMs()));
            if (personalMode && ready && player != null)
                personalPosition = (long) player.getCurrentTime().toMillis();
            if (!dragging) seek.setValue(personalPosition);
            time.setText(format(personalPosition) + " / " + format(personalSong.durationMs()));
        } else {
            song.setText("개인 음악을 선택하세요");
            time.setText("00:00 / 00:00");
            seek.setValue(0);
        }
        boolean playing =
                personalMode
                        && ready
                        && player != null
                        && player.getStatus() == MediaPlayer.Status.PLAYING;
        if (!Objects.equals(displayedPlaying, playing)) {
            displayedPlaying = playing;
            play.setGraphic(icon(playing ? "pause" : "play"));
            if (expandedPlay != null) expandedPlay.setGraphic(icon(playing ? "pause" : "play"));
        }
        boolean audible =
                ready && player != null && player.getStatus() == MediaPlayer.Status.PLAYING;
        expandedLp.setPlaying(personalMode && audible);
        javafx.scene.image.Image cover =
                player != null
                                && player.getMedia().getMetadata().get("image")
                                        instanceof javafx.scene.image.Image image
                        ? image
                        : null;
        homePage.personalPlayback(
                personalEnded ? null : personalSong,
                personalMode ? cover : null,
                personalMode && audible && !playerExpanded);
        if (roomControls != null) {
            roomControls.track(sharedSong(), state, client != null && client.isConnected());
            roomControls.playing(
                    state != null
                            && state.playing()
                            && !state.preparing()
                            && client != null
                            && client.isConnected()
                            && client.clock().started(state, Message.now()));
            if (!personalMode
                    && cover != null
                    && sharedSong() != null
                    && cover != sharedMetadataImage) {
                sharedMetadataImage = cover;
                artwork.remember(sharedSong(), cover);
            }
            if (personalMode || cover == null) sharedMetadataImage = null;
            if (state == null) roomControls.progress(0, 0);
        }
        updatePresentation();
    }

    /** 작은 목록에서도 가장자리로 끌면 한 행씩 스크롤할 수 있습니다. */
    private void scrollWhileDragging() {
        if (draggingTable == null) return;
        var bounds = draggingTable.localToScene(draggingTable.getBoundsInLocal());
        int first = Integer.MAX_VALUE, last = -1;
        for (Node node : draggingTable.lookupAll(".table-row-cell")) {
            if (node instanceof TableRow<?> row && !row.isEmpty()) {
                var b = row.localToScene(row.getBoundsInLocal());
                if (b.getMaxY() > bounds.getMinY() + 42 && b.getMinY() < bounds.getMaxY() - 8) {
                    first = Math.min(first, row.getIndex());
                    last = Math.max(last, row.getIndex());
                }
            }
        }
        if (first == Integer.MAX_VALUE) return;
        if (dragPointerY < bounds.getMinY() + 58 && first > 0) draggingTable.scrollTo(first - 1);
        else if (dragPointerY > bounds.getMaxY() - 22 && last < draggingTable.getItems().size() - 1)
            draggingTable.scrollTo(first + 1);
    }

    private void updateControls() {
        if (connectionSettings != null) connectionSettings.update();
        boolean online = account != null && client != null && client.isConnected();
        boolean sessionActive = client != null && !client.isClosed();
        connect.setDisable(sessionActive || authPending);
        register.setDisable(sessionActive || authPending);
        disconnect.setDisable(client == null);
        host.setDisable(sessionActive);
        port.setDisable(sessionActive);
        username.setDisable(sessionActive);
        password.setDisable(sessionActive);
        nickname.setDisable(sessionActive);
        createRoom.setDisable(!online);
        joinRoom.setDisable(!online);
        refreshRooms.setDisable(!online);
        leaveRoom.setDisable(!online || roomId == null);
        chat.setDisable(roomId == null);
        sendChat.setDisable(roomId == null || !online);
        play.setDisable(personalSong == null || (personalMode && !ready));
        previous.setDisable(personalQueue.isEmpty());
        next.setDisable(personalQueue.isEmpty());
        seek.setDisable(personalSong == null || (personalMode && !ready));
        if (roomControls != null)
            roomControls.update(
                    currentRoom,
                    state,
                    online && isRoomHost(),
                    online && canControlRoom(),
                    SyncMusicApp::icon);
        if (sharedRemove != null) sharedRemove.setDisable(!online || !canControlRoom());
        for (Button b : shuffleButtons) {
            b.setDisable(personalSong == null);
            b.pseudoClassStateChanged(
                    PseudoClass.getPseudoClass("active"), personalPolicy.shuffle());
        }
        for (Button b : repeatButtons) {
            b.setDisable(personalSong == null);
            b.setGraphic(
                    icon(
                            personalPolicy.repeat() == PlaybackQueue.Repeat.ONE
                                    ? "repeat-one"
                                    : "repeat"));
            b.pseudoClassStateChanged(
                    PseudoClass.getPseudoClass("active"),
                    personalPolicy.repeat() != PlaybackQueue.Repeat.OFF);
            b.getTooltip()
                    .setText(
                            switch (personalPolicy.repeat()) {
                                case OFF -> "반복 없음";
                                case ALL -> "전체 반복";
                                case ONE -> "한 곡 반복";
                            });
        }
        returnShared.setVisible(personalMode);
        returnShared.setManaged(personalMode);
        mode.setText(personalMode ? "개인 재생" : "개인 재생 일시정지");
        String action = "개인 음악 재생 / 일시정지";
        if (roomInside != null) {
            boolean joined = roomId != null;
            roomInside.setVisible(joined);
            roomInside.setManaged(joined);
            roomLobby.setVisible(!joined);
            roomLobby.setManaged(!joined);
            roomHeadingActions.setVisible(joined);
            roomHeadingActions.setManaged(joined);
            membersTitle.setText("참여자 " + users.getItems().size() + "명");
            updatePlaylistMarkers(sharedPlaylist, true);
        }
        play.setAccessibleText(action);
        play.getTooltip().setText(action);
    }

    private void showQueue() {
        Dialog<ButtonType> dialog = new Dialog<>();
        styleDialog(dialog, "재생목록", "playlist");
        dialog.getDialogPane().setPrefWidth(700);
        dialog.getDialogPane().getStyleClass().add("queue-dialog");
        TableView<PlaylistItem> server = new TableView<>(), personal = new TableView<>();
        for (TableView<PlaylistItem> t : List.of(server, personal)) {
            configurePlaylist(t, t == server, false);
            t.setPrefSize(620, 360);
        }
        server.setItems(sharedPlaylist.getItems());
        List<PlaylistItem> rows = new ArrayList<>();
        List<Song> queue =
                personalQueue.isEmpty()
                        ? personalRows.stream().map(PlaylistItem::song).toList()
                        : personalQueue;
        for (int i = 0; i < queue.size(); i++)
            rows.add(new PlaylistItem(queue.get(i).id(), queue.get(i), i));
        personal.getItems().setAll(rows);
        TabPane tabs = new TabPane(new Tab("서버 재생목록", server), new Tab("개인 재생목록", personal));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getSelectionModel().select(1);
        dialog.getDialogPane().setContent(tabs);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        Motion.sheet(dialog, window);
        dialog.showAndWait();
    }

    private void chat() {
        if (pendingChatId != null) {
            status.setText("이전 메시지 전송을 확인 중입니다.");
            return;
        }
        try {
            ChatPolicy.validate(chat.getText());
            if (client == null || roomId == null)
                throw new IllegalArgumentException("방에 입장한 후 전송하세요.");
            Message request = Message.chat(chat.getText()).inRoom(roomId).identified();
            if (!client.send(request)) {
                status.setText("전송하지 못했습니다. 입력한 내용은 유지됩니다.");
                return;
            }
            pendingChatId = request.requestId();
            pendingChatText = chat.getText();
            PauseTransition timeout = new PauseTransition(Duration.seconds(10));
            timeout.setOnFinished(e -> {
                if (Objects.equals(pendingChatId, request.requestId())) {
                    pendingChatId = null;
                    pendingChatText = null;
                    status.setText("전송 결과를 확인하지 못했습니다. 중복 전송에 주의하세요.");
                }
            });
            timeout.play();
        } catch (IllegalArgumentException e) {
            status.setText(e.getMessage());
        }
    }

    private void append(String text) {
        messages.add(
                new ChatView.Entry(
                        UUID.randomUUID().toString(),
                        "알림",
                        text,
                        java.time.Instant.now(),
                        false,
                        true,
                        false));
    }

    private void send(Message message) {
        if (!(message.type().equals("SAVE_SHARED") && message.itemId() != 0)
                && message.roomId() == null
                && Set.of(
                                "ADD_SONG",
                                "REMOVE_ITEM",
                                "REORDER_ITEM",
                                "MOVE_ITEM",
                                "SAVE_SHARED",
                                "LIST_PLAYLIST")
                        .contains(message.type())) {
            if (roomId == null) {
                status.setText("먼저 음악방에 입장하세요.");
                return;
            }
            message = message.inRoom(roomId);
        }
        if (client == null || !client.send(message)) status.setText("서버 연결을 확인하세요.");
    }

    private void sendRoom(Message message) {
        if (roomId != null) send(message.inRoom(roomId));
    }

    private void disposePlayer() {
        if (player != null) player.dispose();
        player = null;
        ready = false;
        sharedHash = null;
    }

    private void resetRoom() {
        sharedPlaylist.getItems().clear();
        sharedContributors.clear();
        currentRoom = null;
        roomGeneration++;
        roomId = null;
        state = null;
        downloadingHash = null;
        readySession = null;
        preparingDownload = null;
        users.getItems().clear();
        messages.clear();
        roomTitle.setText("함께 듣기");
        serverSong.setText("방에 입장하고 음악을 선택하세요");
        membersTitle.setText("접속자 0명");
        if (!personalMode) {
            disposePlayer();
            song.setText("음악을 선택하세요");
            time.setText("00:00 / 00:00");
            seek.setValue(0);
        }
    }

    private void disconnect() {
        authPending = false;
        for (var callback : List.copyOf(emailReplies.values()))
            callback.accept(
                    new syncmusic.model.EmailResult(false, "서버 연결이 종료되었습니다.", null, null, 0, 0));
        emailReplies.clear();
        preferenceSave.stop();
        rememberListening();
        if (favoriteState != null) favoriteState.clear();
        personalPlayback.clear();
        sharedPlayback.clear();
        pendingChatId = null;
        pendingChatText = null;
        awaitingSave = false;
        onlineRequest = null;
        generation++;
        if (client != null) client.logout();
        client = null;
        if (files != null) files.close();
        files = null;
        account = null;
        if (preferencesView != null) preferencesView.refresh();
        homePage.account(null, "오프라인");
        homePage.reset();
        personalMode = false;
        personalToken = null;
        personalSong = null;
        personalPosition = 0;
        personalStartedRecorded = false;
        if (searchController != null) searchController.reset();
        personalQueue = List.of();
        personalPolicy.clear();
        resetRoom();
        if (probe != null) probe.dispose();
        probe = null;
        uploadBusy = false;
        uploads.clear();
        collections.getItems().clear();
        personalRows.clear();
        filterPersonal();
        sharedPlaylist.getItems().clear();
        rankingTable.getItems().clear();
        roomList.getItems().clear();
        onlineCount.setText("접속 0명");
        connectionBadge.setText("오프라인");
        transferLabel.setText("");
        transferProgress.setVisible(false);
        status.setText("연결 종료됨");
        if (authView != null && !stopped) {
            authView.showLogin();
            showAuthentication(true);
        }
        updateControls();
    }

    private static String format(long ms) {
        return String.format("%02d:%02d", ms / 60000, ms / 1000 % 60);
    }

    @Override
    public void stop() {
        events.clear();
        stopped = true;
        if (authView != null) authView.close();
        for (Animation animation : new Animation[] {pageMotion, playerMotion})
            if (animation != null) animation.stop();
        themes.motion.finishAll();
        expandedLp.dispose();
        roomControls.dispose();
        homePage.dispose();
        miniCover.stop();
        Motion.loading((Button) onlinePage.lookup("#onlineSearchButton"), false);
        synchronized (this) {
            if (onlineAudio != null) onlineAudio.close();
        }
        if (ticker != null) ticker.stop();
        preferences.nickname = nickname.getText();
        try {
            preferences.save();
        } catch (Exception ignored) {
        }
        disconnect();
        background.shutdownNow();
    }

    public static void main(String[] args) {
        launch(args);
    }

    private static Label label(String text, String style) {
        Label label = new Label(text);
        label.getStyleClass().add(style);
        return label;
    }

    private static Label wrap(String text) {
        Label label = label(text, "muted");
        label.setWrapText(true);
        label.setMaxWidth(470);
        return label;
    }

    private static Region grow() {
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        return space;
    }

    private static VBox page(Node... children) {
        VBox page = new VBox(24, children);
        page.setMinHeight(0);
        page.getStyleClass().add("page");
        return page;
    }

    private static VBox empty(String title, String hint) {
        VBox box =
                new VBox(
                        16, artwork("music", "empty-art"), label(title, "empty-title"), wrap(hint));
        box.setAlignment(Pos.CENTER);
        box.setMaxWidth(340);
        return box;
    }

    private static StackPane artwork(String type, String style) {
        StackPane art = new StackPane(icon(type));
        art.getStyleClass().add(style);
        art.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        return art;
    }

    private static StackPane icon(String type) {
        SVGPath path = new SVGPath();
        path.setContent(
                switch (type) {
                    case "heart" ->
                            "M12 20S3 14.5 3 8.5C3 3 9 2 12 6C15 2 21 3 21 8.5C21 14.5 12 20 12"
                                    + " 20Z";
                    case "play" -> "M8 4L20 12L8 20Z";
                    case "pause" -> "M8 5V19M16 5V19";
                    case "previous" -> "M5 5V19M19 5L8 12L19 19Z";
                    case "next" -> "M19 5V19M5 5L16 12L5 19Z";
                    case "plus" -> "M12 5V19M5 12H19";
                    case "minimize" -> "M5 12H19";
                    case "maximize" -> "M5 5H19V19H5Z";
                    case "history" -> "M4 6V12H10M4 12A8 8 0 1 1 7 19M12 7V12L15 14";
                    case "mute" -> "M3 9H7L12 5V19L7 15H3ZM17 9L23 15M23 9L17 15";
                    case "close" -> "M6 6L18 18M18 6L6 18";
                    case "collapse" -> "M5 8L12 15L19 8";
                    case "check" -> "M5 12L10 17L20 6";
                    case "search" -> "M18 10A7 7 0 1 1 4 10A7 7 0 1 1 18 10M16 16L22 22";
                    case "trash" -> "M4 6H20M9 6V3H15V6M6 6L7 21H17L18 6M10 10V17M14 10V17";
                    case "save" -> "M6 3H18V21L12 17L6 21Z";
                    case "copy" -> "M8 7H20V21H8ZM4 17V3H16";
                    case "share" -> "M12 16V3M7 8L12 3L17 8M5 13V21H19V13";
                    case "refresh" -> "M20 8A8 8 0 1 0 20 16M20 3V8H15";
                    case "enter" -> "M14 3H21V21H14M3 12H16M11 7L16 12L11 17";
                    case "leave" -> "M10 3H3V21H10M8 12H21M16 7L21 12L16 17";
                    case "send" -> "M3 3L22 12L3 21L7 12ZM7 12H22";
                    case "more" -> "M5 12H5.1M12 12H12.1M19 12H19.1";
                    case "edit" -> "M4 16L16 4L20 8L8 20L3 21ZM13 7L17 11";
                    case "headphones" -> "M3 15V12A9 9 0 0 1 21 12V15M3 13H7V21H3ZM17 13H21V21H17Z";
                    case "volume" -> "M3 9H7L12 5V19L7 15H3ZM16 8Q20 12 16 16M19 5Q25 12 19 19";
                    case "room" ->
                            "M4 6C4 4 6 3 8 3H16C19 3 21 5 21 8V14C21 17 19 19 16 19H9L4 22V6Z";
                    case "person" ->
                            "M16 7A4 4 0 1 1 8 7A4 4 0 1 1 16 7M4 21V19C4 12 20 12 20 19V21";
                    case "logo" ->
                            "M12 2A10 10 0 1 1 12 22A10 10 0 1 1 12 2M12 5A7 7 0 1 1 12 19A7 7 0 1"
                                    + " 1 12 5";
                    case "lock" -> "M5 10H19V22H5ZM8 10V7A4 4 0 0 1 16 7V10";
                    case "eye-off" -> "M3 3L21 21M2 12Q12 0 22 12Q12 24 2 12M15 12A3 3 0 1 1 12 9";
                    case "eye" ->
                            "M2 12Q12 0 22 12Q12 24 2 12ZM15 12A3 3 0 1 1 9 12A3 3 0 1 1 15 12";
                    case "info" -> "M12 3A9 9 0 1 1 12 21A9 9 0 1 1 12 3M12 10V17M12 7H12.1";
                    case "bell" -> "M5 17H19L17 14V9A5 5 0 0 0 7 9V14ZM10 20Q12 23 14 20M12 2V4";
                    case "people" ->
                            "M14 7A3 3 0 1 1 8 7A3 3 0 1 1 14 7M4 21V18C4 12 18 12 18 18V21M18 4Q24"
                                    + " 7 18 10M20 14Q24 15 23 21";
                    case "palette" ->
                            "M12 3C0 3 0 21 12 21H14Q17 21 15 17Q14 15 18 15C25 14 23 3 12 3ZM7"
                                    + " 8H7.1M12 6H12.1M17 8H17.1M6 13H6.1";
                    case "settings" -> "M4 6H20M4 12H20M4 18H20M8 3V9M16 9V15M10 15V21";
                    case "home" -> "M3 10L12 3L21 10V21H15V14H9V21H3Z";
                    case "shuffle" ->
                            "M3 5H6L18 19H21M17 15L21 19L17 22M3 19H6L10 14M14 10L18 5H21M17 2L21"
                                    + " 5L17 9";
                    case "repeat" ->
                            "M4 8C4 5 7 4 10 4H20M17 1L20 4L17 7M20 16C20 19 17 20 14 20H4M7 17L4"
                                    + " 20L7 23";
                    case "repeat-one" ->
                            "M4 8C4 5 7 4 10 4H20M17 1L20 4L17 7M20 16C20 19 17 20 14 20H4M7 17L4"
                                    + " 20L7 23M10 10L12 8V16";
                    case "crown" -> "M3 6L7 11L12 4L17 11L21 6L19 19H5Z";
                    case "playlist" -> "M4 5H20M4 11H20M4 17H14";
                    default ->
                            "M9 18V5L20 3V16M9 7L20 5M9 18C9 22 2 22 2 19C2 16 9 15 9 18M20 16C20"
                                    + " 20 13 20 13 17C13 14 20 13 20 16";
                });
        path.setFill(Color.TRANSPARENT);
        path.getStyleClass().add(type.equals("play") ? "play-glyph" : "ui-glyph");
        path.setStroke(Color.web("#c1bcb9"));
        path.setStrokeWidth(1.7);
        path.setStrokeLineCap(javafx.scene.shape.StrokeLineCap.ROUND);
        path.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND);
        StackPane box = new StackPane(path);
        box.setMinSize(22, 24);
        box.setPrefSize(22, 24);
        box.setMaxSize(22, 24);
        box.setMouseTransparent(true);
        return box;
    }
}
