import { SongTools } from "./collection";
import { useState, useRef, useEffect } from "react";
import {
  Upload,
  Plus,
  Play,
  Pause,
  X,
  ArrowUp,
  ArrowDown,
  Music2,
} from "lucide-react";
import type { Deck } from "./vinyl";
import "./library.css";
export type Song = {
  name: string;
  artist: string;
  url: string;
  cover?: string;
  color?: string;
};
const local = location.protocol === "file:";
const api = "https://api.audius.co/v1/tracks/";
type Row = {
  id: string;
  title: string;
  user: { name: string };
  artwork?: { "480x480": string };
  access?: { stream: boolean };
  is_gated: boolean;
  is_available: boolean;
  is_streamable: boolean;
  is_unlisted: boolean;
  is_delete: boolean;
  stream_conditions: unknown;
};
type Result = {
  song: { title: string; artist: string; externalId: string };
  cover: string;
};
export function useSearch() {
  const [results, put] = useState<Song[]>([]),
    [status, say] = useState(""),
    [busy, set] = useState(false),
    [query, save] = useState("");
  const request = useRef<AbortController | null>(null);
  async function search(q: string) {
    q = q.trim();
    if (busy && q === query) return;
    request.current?.abort();
    save(q);
    put([]);
    say("");
    if (!q) {
      set(false);
      return;
    }
    const c = (request.current = new AbortController());
    set(true);
    const timeout = setTimeout(() => c.abort(), 25000);
    try {
      const uri = local
        ? api + "search?limit=30&app_name=SyncMusic&query="
        : "/api/search?q=";
      const res = await fetch(uri + encodeURIComponent(q), {
        signal: c.signal,
      });
      if (!res.ok) throw Error();
      const json = await res.json();
      const data: Result[] = local
        ? (json.data as Row[])
            .filter(
              (t) =>
                t.access?.stream &&
                t.is_available &&
                t.is_streamable &&
                !t.is_unlisted &&
                !t.is_gated &&
                !t.is_delete &&
                !t.stream_conditions,
            )
            .map((t) => ({
              song: { title: t.title, artist: t.user.name, externalId: t.id },
              cover: t.artwork?.["480x480"],
            }))
        : json;
      if (c !== request.current) return;
      const rows = data
        .filter((r) => /^[A-Za-z0-9]{1,32}$/.test(r.song.externalId))
        .map(({ song: s, cover }) => ({
          name: s.title,
          artist: s.artist,
          url: local
            ? api + s.externalId + "/stream?app_name=SyncMusic"
            : "/api/stream/" + s.externalId,
          cover: cover?.startsWith("https://") ? cover : undefined,
        }));
      put(rows);
      if (!rows.length) say("공개 재생이 가능한 검색 결과가 없습니다.");
    } catch {
      if (request.current === c)
        say("Audius에 연결하지 못했습니다. 잠시 후 다시 검색해 주세요.");
    } finally {
      clearTimeout(timeout);
      if (request.current === c) set(false);
    }
  }
  return { results, status, busy, query, search };
}
export function Thumb({ song }: { song: Song }) {
  return (
    <i className="thumb">
      <Music2 />
      {song.cover && (
        <img
          loading="lazy"
          alt=""
          src={song.cover}
          onError={(e) => (e.currentTarget.hidden = true)}
        />
      )}
    </i>
  );
}
function probe(file: File) {
  return new Promise<boolean>((resolve) => {
    const a = new Audio(),
      url = URL.createObjectURL(file);
    const end = (valid: boolean) => {
      clearTimeout(timer);
      a.onerror = a.onloadedmetadata = null;
      URL.revokeObjectURL(url);
      resolve(valid);
    };
    const timer = setTimeout(() => end(false), 12000);
    a.onloadedmetadata = () =>
      end(Number.isFinite(a.duration) && a.duration > 0);
    a.onerror = () => end(false);
    a.preload = "metadata";
    a.src = url;
  });
}
export function MyMusic({ d, member }: { d: Deck; member: boolean }) {
  const input = useRef<HTMLInputElement>(null);
  const [tracks, setTracks] = useState<Song[]>([]);
  const [failed, setFailed] = useState(false);
  const [loading, setLoading] = useState(member);
  useEffect(() => {
    if (!member || local || d.uploading) return;
    const ctrl = new AbortController();
    setLoading(true);
    fetch("/api/audio", { signal: ctrl.signal, cache: "no-store" })
      .then((r) => {
        if (!r.ok) throw Error();
        return r.json();
      })
      .then((songs) => {
        if (!ctrl.signal.aborted) {
          setTracks(songs);
          setFailed(false);
        }
      })
      .catch(() => {
        if (!ctrl.signal.aborted) setFailed(true);
      })
      .finally(() => {
        if (!ctrl.signal.aborted) setLoading(false);
      });
    return () => ctrl.abort();
  }, [member, d.uploading]);
  const saved =
    member && !local
      ? tracks
      : d.catalog.filter(
          (x) => x.url.startsWith("/api/uploads/") || x.url.startsWith("blob:"),
        );
  async function add(files: File[]) {
    if (d.uploading) return;
    d.upload(true);
    d.notice("");
    const added: Song[] = [];
    let rejected = 0;
    try {
      for (const file of files) {
        try {
          if (
            file.size > 80 * 1024 * 1024 ||
            !/[.](mp3|wav|ogg|opus|m4a|mp4|flac|webm|aac)$/i.test(file.name) ||
            !(await probe(file))
          )
            throw Error();
          let url,
            artist = "내 기기";
          if (local) url = URL.createObjectURL(file);
          else {
            const body = new FormData();
            body.append("file", file);
            const res = await fetch("/api/uploads", {
              method: "POST",
              headers: { "X-SyncMusic": "web" },
              body,
              signal: AbortSignal.timeout(60000),
            });
            if (!res.ok) throw Error();
            const saved = await res.json();
            url = saved.url;
            artist = saved.artist;
          }
          added.push({
            name: file.name.replace(/\.[^.]+$/, ""),
            artist,
            url,
          });
        } catch {
          rejected++;
        }
      }
      if (added.length) {
        d.enqueue(added);
      }
      d.notice(
        "대기열에 " +
          added.length +
          "곡 추가" +
          (rejected
            ? " · " + rejected + "곡 실패. 형식과 용량을 확인하세요."
            : ""),
      );
    } finally {
      d.upload(false);
    }
  }
  return (
    <section className="glass browser">
      <div className="tools">
        <div>
          <b>내 음악 · {saved.length}곡</b>
          <small>
            {member && !local
              ? "내 계정에만 저장됩니다."
              : "현재 세션에서만 들을 수 있습니다."}{" "}
            파일당 80MB · 총 300MB
          </small>
        </div>
        <input
          hidden
          type="file"
          multiple
          ref={input}
          accept="audio/*,.m4a,.flac,.opus"
          onChange={(e) => {
            add(Array.from(e.target.files ?? []));
            e.target.value = "";
          }}
        />
        <button
          className="upload"
          disabled={d.uploading}
          onClick={() => input.current?.click()}
        >
          <span>
            <Upload />
            {d.uploading ? "처리 중…" : local ? "파일 열기" : "음악 업로드"}
          </span>
        </button>
      </div>
      <p role="status">{d.message}</p>
      {failed ? (
        <p role="alert">저장한 음악을 불러오지 못했습니다.</p>
      ) : loading ? (
        <p>불러오는 중…</p>
      ) : !saved.length && !d.uploading ? (
        <p>기기에 있는 음악을 추가해 보세요.</p>
      ) : null}
      {saved.map((song) => (
        <div key={song.url} className="song">
          <button className="listen" onClick={() => d.enqueue([song], true)}>
            <span>
              <Thumb song={song} />
              <div>
                {song.name}
                <small>{song.artist}</small>
              </div>
              {d.playing && d.track?.url === song.url ? <Pause /> : <Play />}
            </span>
          </button>
          <SongTools song={song} d={d} />
        </div>
      ))}
    </section>
  );
}
export function BrowserList({
  d,
  s,
  page,
}: {
  d: Deck;
  s: ReturnType<typeof useSearch>;
  page: number;
}) {
  const queue = page === 9;
  const ids = queue ? d.queue : page === 5 ? d.recent : [];
  const rows = page === 8 ? s.results : ids.map((i) => d.catalog[i]);
  return (
    <section className="glass browser">
      <div className="tools">
        <div>
          <b>
            {queue
              ? "재생 순서"
              : page === 5
                ? "이번 세션"
                : s.query
                  ? "“" + s.query + "” · Audius"
                  : "Audius 검색"}{" "}
            · {rows.length}곡
          </b>
        </div>
      </div>
      {page === 8 && (
        <p aria-live="polite">
          {s.busy
            ? "Audius 검색 중…"
            : s.status ||
              (!s.query
                ? "제목이나 아티스트를 입력하고 Enter를 누르세요."
                : "")}
        </p>
      )}
      {!rows.length && page !== 8 && (
        <p>
          {queue
            ? "재생 대기열이 비어 있습니다."
            : "최근 재생한 곡이 없습니다."}
        </p>
      )}
      {rows.map((song, i) => {
        const active = d.track === song || d.track?.url === song.url,
          playing = active && d.playing;
        const included = d.queue.some((id) => d.catalog[id].url === song.url);
        return (
          <div className="song" key={song.url} data-active={active}>
            <button
              className="listen"
              onClick={() =>
                page === 8 ? d.enqueue([song], true) : d.toggle(ids[i])
              }
            >
              <span>
                <Thumb song={song} />
                <div>
                  {song.name}
                  <small>{song.artist}</small>
                </div>
                {playing ? <Pause /> : <Play />}
              </span>
            </button>
            <SongTools song={song} d={d} />
            {queue ? (
              <>
                <button
                  disabled={!i}
                  aria-label="위로"
                  onClick={() => d.move(i, -1)}
                >
                  <span>
                    <ArrowUp />
                  </span>
                </button>
                <button
                  disabled={i === rows.length - 1}
                  aria-label="아래로"
                  onClick={() => d.move(i, 1)}
                >
                  <span>
                    <ArrowDown />
                  </span>
                </button>
                <button aria-label="제거" onClick={() => d.remove(ids[i])}>
                  <span>
                    <X />
                  </span>
                </button>
              </>
            ) : (
              <button
                disabled={included}
                aria-label="대기열 추가"
                onClick={() => d.enqueue([song])}
              >
                <span>{included ? "추가됨" : <Plus />}</span>
              </button>
            )}
          </div>
        );
      })}
    </section>
  );
}
