package syncmusic;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import syncmusic.model.*;
import syncmusic.network.Transport;
import syncmusic.transfer.FileTransferClient;

import java.io.*;
import java.net.Socket;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Real localhost TCP and MySQL workload, opt-in because it creates 10/50/100 test accounts. */
@EnabledIfSystemProperty(named = "syncmusic.load", matches = "true")
class LoadTest {
    @Test
    @Timeout(240)
    void measureTenFiftyAndOneHundredClients() throws Exception {
        List<Map<String, Object>> reports = new ArrayList<>();
        for (int count : new int[] {10, 50, 100}) reports.add(measure(count));
        Path directory = Files.createDirectories(Path.of("target", "performance"));
        new com.fasterxml.jackson.databind.ObjectMapper()
                .writerWithDefaultPrettyPrinter()
                .writeValue(
                        directory.resolve("load.json").toFile(),
                        Map.of(
                                "java",
                                System.getProperty("java.version"),
                                "os",
                                System.getProperty("os.name"),
                                "processors",
                                Runtime.getRuntime().availableProcessors(),
                                "transport",
                                "explicit localhost plaintext",
                                "results",
                                reports));
        for (var report : reports) {
            org.junit.jupiter.api.Assertions.assertEquals(
                    0, report.get("errors"), report.toString());
            org.junit.jupiter.api.Assertions.assertEquals(
                    report.get("chatRequests"), report.get("chatResponses"));
        }
    }

    private Map<String, Object> measure(int count) throws Exception {
        TestDatabase database = new TestDatabase();
        database.reset();
        Path directory = Files.createTempDirectory(Path.of("target"), "load-" + count + "-");
        var store = database.store;
        Song song = database.song(directory, 1, 30000);
        List<UserInfo> users = new ArrayList<>();
        List<RoomRecord> rooms = new ArrayList<>();
        List<Long> itemIds = new ArrayList<>();
        for (int i = 0; i < count; i++)
            users.add(store.register("load_" + i, "LoadTestPassword9!", "부하 " + i));
        for (int i = 0; i < count; i += 10) {
            var room = store.rooms().create("부하 방 " + (i / 10), users.get(i).id());
            rooms.add(room);
            itemIds.add(store.rooms().add(room.id(), List.of(song), users.get(i).id()).get(0).id());
        }
        AtomicInteger errors = new AtomicInteger(), poolPeak = new AtomicInteger();
        AtomicLong heapPeak = new AtomicLong();
        List<Double> roundTrips = new CopyOnWriteArrayList<>(),
                deliveries = new CopyOnWriteArrayList<>(),
                rtts = new CopyOnWriteArrayList<>();
        Map<String, Long> sentTimes = new ConcurrentHashMap<>();
        List<LoadPeer> peers = new CopyOnWriteArrayList<>();
        var os =
                (com.sun.management.OperatingSystemMXBean)
                        java.lang.management.ManagementFactory.getOperatingSystemMXBean();
        long totalStart = System.nanoTime(), cpuStart = os.getProcessCpuTime();
        ScheduledExecutorService monitor = Executors.newSingleThreadScheduledExecutor();
        ExecutorService downloads = Executors.newFixedThreadPool(4);
        double downloadSeconds = 0, chatSeconds = 0;
        long transferred = 0;
        try (MusicServer server = new MusicServer("127.0.0.1", 0, store)) {
            store.bindMetrics(server.metrics().registry);
            monitor.scheduleAtFixedRate(
                    () -> {
                        heapPeak.accumulateAndGet(
                                java.lang.management.ManagementFactory.getMemoryMXBean()
                                        .getHeapMemoryUsage()
                                        .getUsed(),
                                Math::max);
                        try {
                            poolPeak.accumulateAndGet(
                                    database.db
                                            .dataSource()
                                            .getHikariPoolMXBean()
                                            .getActiveConnections(),
                                    Math::max);
                        } catch (Exception ignored) {
                        }
                    },
                    0,
                    100,
                    TimeUnit.MILLISECONDS);
            monitor.scheduleAtFixedRate(
                    () ->
                            peers.forEach(peer -> {
                                try {
                                    peer.send(Message.ping(Message.now()));
                                } catch (IOException e) {
                                    errors.incrementAndGet();
                                }
                            }),
                    0,
                    2,
                    TimeUnit.SECONDS);
            for (int i = 0; i < count; i++) {
                LoadPeer peer =
                        new LoadPeer(
                                server.port(), "load_" + i, errors, sentTimes, deliveries, rtts);
                peers.add(peer);
                peer.send(Message.joinRoom(rooms.get(i / 10).id()));
                peer.await("ROOM_JOINED");
                peer.files =
                        new FileTransferClient(
                                "127.0.0.1",
                                peer.welcome.filePort(),
                                peer.welcome.sessionToken(),
                                directory.resolve("cache-" + i));
            }
            long filesStarted = System.nanoTime();
            List<Future<?>> transfers = new ArrayList<>();
            AtomicLong downloadedBytes = new AtomicLong();
            for (var peer : peers)
                transfers.add(
                        downloads.submit(() -> {
                            try {
                                peer.files.ensure(song, p -> {});
                                downloadedBytes.addAndGet(song.fileSize());
                            } catch (Exception e) {
                                errors.incrementAndGet();
                            }
                        }));
            for (var transfer : transfers) transfer.get(30, TimeUnit.SECONDS);
            downloadSeconds = (System.nanoTime() - filesStarted) / 1e9;
            transferred = downloadedBytes.get();
            for (int i = 0; i < count; i += 10)
                peers.get(i)
                        .send(
                                Message.item("PLAY_ITEM", itemIds.get(i / 10), 0)
                                        .inRoom(rooms.get(i / 10).id()));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
            while (System.nanoTime() < deadline
                    && peers.stream().anyMatch(peer -> peer.state == null || !peer.state.playing()))
                Thread.sleep(20);
            if (peers.stream().anyMatch(peer -> peer.state == null || !peer.state.playing()))
                errors.incrementAndGet();
            long chatStarted = System.nanoTime();
            List<CompletableFuture<Double>> pending = new ArrayList<>();
            for (int round = 0; round < 3; round++)
                for (int i = 0; i < peers.size(); i++) {
                    LoadPeer peer = peers.get(i);
                    Message message =
                            Message.chat("부하 검사 🎵 " + round)
                                    .inRoom(rooms.get(i / 10).id())
                                    .identified();
                    var future = new CompletableFuture<Double>();
                    peer.acks.put(message.requestId(), future);
                    sentTimes.put(message.requestId(), System.nanoTime());
                    pending.add(future.orTimeout(8, TimeUnit.SECONDS));
                    peer.send(message);
                }
            for (var future : pending)
                try {
                    roundTrips.add(future.get());
                } catch (Exception e) {
                    errors.incrementAndGet();
                }
            chatSeconds = (System.nanoTime() - chatStarted) / 1e9;
            Thread.sleep(150);
            List<Double> drift = new ArrayList<>();
            long now = Message.now();
            for (int i = 0; i < count; i += 10) {
                long min = Long.MAX_VALUE, max = Long.MIN_VALUE;
                for (int n = i; n < Math.min(i + 10, count); n++) {
                    var peer = peers.get(n);
                    if (peer.state != null) {
                        long position = peer.clock.target(peer.state, now);
                        min = Math.min(min, position);
                        max = Math.max(max, position);
                    }
                }
                if (min != Long.MAX_VALUE) drift.add((double) (max - min));
            }
            double seconds = (System.nanoTime() - totalStart) / 1e9;
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("clients", count);
            result.put("rooms", rooms.size());
            result.put("seconds", seconds);
            result.put("chatRequests", count * 3);
            result.put("chatResponses", roundTrips.size());
            result.put("errors", errors.get());
            result.put("chatRequestsPerSecond", roundTrips.size() / chatSeconds);
            result.put("chatRoundTripMs", summary(roundTrips));
            result.put("broadcastDeliveryMs", summary(deliveries));
            result.put("heartbeatRttMs", summary(rtts));
            result.put("predictedPositionSpreadMs", summary(drift));
            result.put("fileBytes", transferred);
            result.put("fileMiBPerSecond", transferred / 1048576.0 / downloadSeconds);
            result.put("heapPeakMiB", heapPeak.get() / 1048576.0);
            result.put("dbPoolPeakActive", poolPeak.get());
            result.put(
                    "processCpuPercentOfMachine",
                    (os.getProcessCpuTime() - cpuStart)
                            / (seconds * 1e9 * Runtime.getRuntime().availableProcessors())
                            * 100);
            monitor.shutdownNow();
            peers.forEach(LoadPeer::close);
            return result;
        } finally {
            monitor.shutdownNow();
            downloads.shutdownNow();
            peers.forEach(LoadPeer::close);
            database.db.close();
        }
    }

    private Map<String, Object> summary(List<Double> values) {
        if (values.isEmpty()) return Map.of("samples", 0);
        var sorted = values.stream().sorted().toList();
        return Map.of(
                "samples",
                sorted.size(),
                "mean",
                values.stream().mapToDouble(Double::doubleValue).average().orElse(0),
                "p95",
                sorted.get(Math.min(sorted.size() - 1, (int) Math.ceil(sorted.size() * .95) - 1)),
                "p99",
                sorted.get(Math.min(sorted.size() - 1, (int) Math.ceil(sorted.size() * .99) - 1)));
    }

    private static final class LoadPeer implements AutoCloseable {
        final Socket socket;
        final DataOutputStream out;
        final ExecutorService reader = Executors.newSingleThreadExecutor();
        final AtomicBoolean closed = new AtomicBoolean();
        final BlockingQueue<Message> events = new LinkedBlockingQueue<>();
        final Map<String, CompletableFuture<Double>> acks = new ConcurrentHashMap<>();
        final PlaybackClock clock = new PlaybackClock();
        final Set<String> ready = new HashSet<>();
        final Message welcome;
        volatile Message state;
        FileTransferClient files;

        LoadPeer(
                int port,
                String user,
                AtomicInteger errors,
                Map<String, Long> sent,
                List<Double> deliveries,
                List<Double> rtts)
                throws Exception {
            socket = Transport.connect("127.0.0.1", port, 15000);
            out = new DataOutputStream(socket.getOutputStream());
            reader.execute(() -> {
                try (var in = new DataInputStream(socket.getInputStream())) {
                    while (!closed.get()) {
                        Message m = Wire.read(in);
                        long now = Message.now();
                        switch (m.type()) {
                            case "PONG" -> {
                                clock.observePong(m.clientTime(), now, m.serverTime());
                                rtts.add((double) (now - m.clientTime()));
                            }
                            case "STATE" -> {
                                state = m;
                                clock.observeState(m.serverTime(), now);
                                if (m.preparing() && ready.add(m.playbackSessionId()))
                                    send(
                                            Message.command("READY")
                                                    .session(m.playbackSessionId(), false, 0)
                                                    .inRoom(m.roomId()));
                            }
                            case "CHAT" -> {
                                Long start = sent.get(m.requestId());
                                if (start != null) {
                                    double delay = (System.nanoTime() - start) / 1e6;
                                    deliveries.add(delay);
                                    var ack = acks.remove(m.requestId());
                                    if (ack != null) ack.complete(delay);
                                }
                            }
                            case "ERROR" -> {
                                errors.incrementAndGet();
                                events.add(m);
                            }
                            case "WELCOME", "ROOM_JOINED" -> events.add(m);
                            default -> {}
                        }
                    }
                } catch (Exception e) {
                    if (!closed.get()) errors.incrementAndGet();
                }
            });
            send(Message.auth(false, user, "LoadTestPassword9!", null));
            welcome = await("WELCOME");
        }

        synchronized void send(Message message) throws IOException {
            Wire.write(out, message);
        }

        Message await(String type) throws Exception {
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (System.nanoTime() < end) {
                Message m = events.poll(200, TimeUnit.MILLISECONDS);
                if (m != null && m.type().equals(type)) return m;
            }
            throw new AssertionError("Load peer timed out: " + type);
        }

        public void close() {
            if (!closed.compareAndSet(false, true)) return;
            try {
                send(Message.command("BYE"));
                socket.shutdownOutput();
            } catch (IOException ignored) {
            }
            reader.shutdown();
            try {
                reader.awaitTermination(2, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (files != null) files.close();
            try {
                socket.close();
            } catch (IOException ignored) {
            }
            reader.shutdownNow();
        }
    }
}
