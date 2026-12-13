package syncmusic;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Device-local collection. Only file references are saved; audio is never copied here. */
final class PersonalLibrary {
    public record Entry(String path, String hash) {}

    public record Data(
            List<Entry> tracks,
            Map<String, List<String>> playlists,
            Set<String> favorites,
            double volume,
            String nickname) {}

    final Map<String, LocalTrack> tracks = new LinkedHashMap<>();
    final Map<String, List<String>> playlists = new LinkedHashMap<>();
    final Set<String> favorites = new LinkedHashSet<>();
    double volume = .7;
    String nickname = "리스너";
    private final Path file;
    private boolean writable = true;

    PersonalLibrary(Path file) {
        this.file = file;
    }

    void load() throws IOException {
        if (!Files.exists(file)) return;
        try {
            Data data = new ObjectMapper().readValue(file.toFile(), Data.class);
            if (data == null
                    || data.tracks == null
                    || data.playlists == null
                    || data.favorites == null) throw new IOException("저장 데이터 형식을 확인하세요.");
            for (Entry e : data.tracks)
                if (e != null && e.path != null && e.hash != null && e.hash.matches("[a-f0-9]{64}"))
                    tracks.put(e.hash, new LocalTrack(Path.of(e.path), e.hash));
            data.playlists.forEach((key, hashes) -> {
                if (validName(key) && hashes != null)
                    playlists.put(
                            key,
                            new ArrayList<>(
                                    hashes.stream()
                                            .filter(tracks::containsKey)
                                            .distinct()
                                            .toList()));
            });
            favorites.addAll(data.favorites);
            favorites.retainAll(tracks.keySet());
            volume = Double.isFinite(data.volume) ? Math.max(0, Math.min(1, data.volume)) : .7;
            if (data.nickname != null
                    && data.nickname.matches("[^\\p{Cntrl}]{1,24}")
                    && !data.nickname.isBlank()) nickname = data.nickname;
        } catch (IOException | RuntimeException e) {
            writable = false;
            throw new IOException("저장 파일을 읽지 못했습니다. 원본을 보존하므로 이번 변경은 저장되지 않습니다.", e);
        }
    }

    void save() throws IOException {
        if (!writable) throw new IOException("저장 파일 오류로 원본을 보존하고 있습니다.");
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path temp = Files.createTempFile(file.toAbsolutePath().getParent(), "library-", ".tmp");
        try {
            new ObjectMapper()
                    .writerWithDefaultPrettyPrinter()
                    .writeValue(
                            temp.toFile(),
                            new Data(
                                    tracks.values().stream()
                                            .map(t -> new Entry(t.path().toString(), t.hash()))
                                            .toList(),
                                    playlists,
                                    favorites,
                                    volume,
                                    nickname));
            try {
                Files.move(
                        temp,
                        file,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    static boolean validName(String name) {
        return name != null
                && !name.isBlank()
                && name.length() <= 40
                && !name.matches(".*\\p{Cntrl}.*")
                && !Set.of("전체 음악", "좋아하는 곡").contains(name.strip());
    }

    void create(String name) {
        if (!validName(name))
            throw new IllegalArgumentException("이름은 1~40자로 입력하세요. 기본 목록 이름은 사용할 수 없습니다.");
        if (playlists.putIfAbsent(name.strip(), new ArrayList<>()) != null)
            throw new IllegalArgumentException("같은 이름의 플레이리스트가 있어요.");
    }

    void rename(String oldName, String name) {
        if (oldName.equals(name.strip())) return;
        if (!playlists.containsKey(oldName)) throw new IllegalArgumentException("플레이리스트를 선택하세요.");
        create(name);
        playlists.put(name.strip(), playlists.remove(oldName));
    }

    void removeTrack(String hash) {
        tracks.remove(hash);
        favorites.remove(hash);
        playlists.values().forEach(list -> list.remove(hash));
    }
}
