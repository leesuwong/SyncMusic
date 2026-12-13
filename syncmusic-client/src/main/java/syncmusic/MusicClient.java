package syncmusic;

import syncmusic.model.ResumeSession;
import syncmusic.network.Transport;
import syncmusic.reconnect.ReconnectPolicy;

import java.io.*;
import java.net.Socket;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** One bounded queue per connection; failed commands are never silently replayed. */
public final class MusicClient implements AutoCloseable {
    private final String host;
    private final int port;
    private final Consumer<Message> listener;
    private final Consumer<String> disconnected;
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final ReconnectPolicy policy = new ReconnectPolicy();
    private volatile PlaybackClock clock = new PlaybackClock();
    private volatile Connection connection;
    private volatile ResumeSession resume;
    private volatile int attempts;
    private volatile boolean reconnectEnabled = true;
    private ScheduledFuture<?> reconnect;

    public MusicClient(
            String host,
            int port,
            String name,
            Consumer<Message> listener,
            Consumer<String> disconnected)
            throws IOException {
        this(host, port, Message.hello(name), listener, disconnected);
    }

    public MusicClient(
            String host,
            int port,
            Message handshake,
            Consumer<Message> listener,
            Consumer<String> disconnected)
            throws IOException {
        this.host = host;
        this.port = port;
        this.listener = listener;
        this.disconnected = disconnected;
        try {
            open(handshake, false);
        } catch (IOException | RuntimeException e) {
            close();
            throw e;
        }
        synchronized (this) {
            if (!closed.get())
                timer.scheduleAtFixedRate(
                        () -> send(Message.ping(Message.now())), 0, 2, TimeUnit.SECONDS);
        }
    }

    public PlaybackClock clock() {
        return clock;
    }

    public boolean isClosed() {
        return closed.get();
    }

    public synchronized void setReconnectEnabled(boolean enabled) {
        reconnectEnabled = enabled;
        if (!enabled && connection == null && !closed.get()) terminal("자동 재접속을 중지했습니다. 다시 로그인하세요.");
    }

    public synchronized void reconnectNow() {
        if (closed.get() || connection != null || resume == null) return;
        if (reconnect != null) reconnect.cancel(false);
        reconnect = timer.schedule(this::restoreConnection, 0, TimeUnit.MILLISECONDS);
    }

    private void restoreConnection() {
        synchronized (this) {
            if (closed.get() || connection != null || resume == null) return;
        }
        try {
            open(Message.command("RESUME").withResume(resume), true);
        } catch (javax.net.ssl.SSLException e) {
            terminal("TLS 인증 실패. 인증서와 서버 주소를 확인하세요.");
        } catch (IOException e) {
            schedule("서버에 연결할 수 없습니다.");
        }
    }

    public boolean isConnected() {
        Connection current = connection;
        return !closed.get() && current != null && !current.ended.get() && current.authenticated;
    }

    public boolean send(Message message) {
        Connection current = connection;
        if (closed.get() || current == null || current.ended.get()) return false;
        if (!current.authenticated && !message.type().equals("PING")) return false;
        if (current.outgoing.offer(message.identified())) return true;
        lost(current, "송신 대기열이 가득 찼습니다.");
        return false;
    }

    private void open(Message handshake, boolean restoring) throws IOException {
        Socket socket = Transport.connect(host, port, 10000);
        synchronized (this) {
            if (closed.get()) {
                socket.close();
                return;
            }
            clock = new PlaybackClock();
            Connection created = new Connection(socket, restoring);
            connection = created;
            created.outgoing.add(handshake);
            created.io.execute(created::read);
            created.io.execute(created::write);
        }
    }

    private synchronized void lost(Connection failed, String reason) {
        if (connection != failed || closed.get()) return;
        connection = null;
        failed.close();
        if (!reconnectEnabled
                || resume == null
                || resume.expiresAt() <= System.currentTimeMillis()) {
            terminal(reason);
            return;
        }
        schedule(reason);
    }

    private synchronized void schedule(String reason) {
        if (closed.get()) return;
        if (!reconnectEnabled) {
            terminal(reason);
            return;
        }
        if (++attempts > 10) {
            terminal("자동 재접속 10회 실패. 연결 설정에서 다시 로그인하세요.");
            return;
        }
        long delay = policy.delay(attempts);
        listener.accept(
                Message.notice(
                        "CONNECTION_RETRY",
                        null,
                        reason
                                + " 재접속 "
                                + attempts
                                + "/10 · "
                                + String.format(java.util.Locale.ROOT, "%.1f", delay / 1000.0)
                                + "초 후"));
        reconnect = timer.schedule(this::restoreConnection, delay, TimeUnit.MILLISECONDS);
    }

    private void terminal(String reason) {
        if (shutdown()) disconnected.accept(reason);
    }

    private synchronized boolean shutdown() {
        if (!closed.compareAndSet(false, true)) return false;
        resume = null;
        if (reconnect != null) reconnect.cancel(false);
        Connection old = connection;
        connection = null;
        if (old != null) old.close();
        timer.shutdownNow();
        return true;
    }

    /**
     * Explicit UI logout revokes the resume credential; AutoCloseable close is an abrupt connection
     * close.
     */
    public synchronized void logout() {
        resume = null;
        if (reconnect != null) reconnect.cancel(false);
        Connection current = connection;
        if (current == null || !current.authenticated) {
            close();
            return;
        }
        if (!current.outgoing.offer(Message.command("BYE"))) {
            close();
            return;
        }
        timer.schedule(this::close, 1, TimeUnit.SECONDS);
    }

    @Override
    public void close() {
        shutdown();
    }

    private final class Connection implements AutoCloseable {
        final Socket socket;
        final boolean restoring;
        final AtomicBoolean ended = new AtomicBoolean();
        final BlockingQueue<Message> outgoing = new ArrayBlockingQueue<>(128);
        final ExecutorService io = Executors.newFixedThreadPool(2);
        volatile boolean authenticated;

        Connection(Socket socket, boolean restoring) {
            this.socket = socket;
            this.restoring = restoring;
        }

        void read() {
            try (var in = new DataInputStream(socket.getInputStream())) {
                while (!ended.get()) {
                    Message message = Wire.read(in);
                    long now = Message.now();
                    if (message.type().equals("PONG")) {
                        clock.observePong(message.clientTime(), now, message.serverTime());
                        continue;
                    }
                    if (message.type().equals("ACCOUNT_UPDATED") && message.resumeSession() != null)
                        resume = message.resumeSession();
                    if (message.type().equals("WELCOME")) {
                        authenticated = true;
                        resume = message.resumeSession();
                        attempts = 0;
                        listener.accept(message);
                        if (restoring)
                            listener.accept(
                                    Message.notice("CONNECTION_RESTORED", null, "다시 연결되었습니다."));
                        continue;
                    }
                    if (!authenticated && message.type().equals("ERROR")) {
                        if (restoring && "DATABASE_UNAVAILABLE".equals(message.name())) {
                            lost(this, "서버 DB가 준비되지 않았습니다.");
                            return;
                        }
                        listener.accept(message);
                        terminal("인증에 실패했습니다. 다시 로그인하세요.");
                        return;
                    }
                    if (message.type().equals("STATE"))
                        clock.observeState(message.serverTime(), now);
                    listener.accept(message);
                }
            } catch (IOException | RuntimeException e) {
                lost(this, "서버 연결이 끊겼습니다.");
            }
        }

        void write() {
            try (var out = new DataOutputStream(socket.getOutputStream())) {
                while (!ended.get()) {
                    Message message = outgoing.take();
                    Wire.write(out, message);
                    // Wait for the server to revoke the session and close; logout has a bounded
                    // fallback timer.
                }
            } catch (IOException | InterruptedException e) {
                if (!ended.get()) lost(this, "서버로 전송할 수 없습니다.");
            }
        }

        public void close() {
            if (!ended.compareAndSet(false, true)) return;
            try {
                socket.close();
            } catch (IOException ignored) {
            }
            outgoing.clear();
            io.shutdownNow();
        }
    }
}
