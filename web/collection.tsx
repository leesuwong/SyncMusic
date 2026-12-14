import {
  createContext,
  useContext,
  useState,
  useRef,
  useEffect,
  type ReactNode,
} from "react";
import {
  Heart,
  Ellipsis,
  ListPlus,
  Plus,
  ArrowUp,
  ArrowDown,
  Pencil,
  Trash2,
  Play,
  Pause,
  ListMusic,
  ChevronRight,
  Check,
  Music2,
  X,
  RefreshCw,
} from "lucide-react";
import type { Song } from "./library";
import type { Deck } from "./vinyl";
import { Pop } from "./Pop";
import "./collection.css";
type Track = Song & { count?: number };
type Folder = { id: string; name: string; songs: Track[] };
type Data = {
  lists: Folder[];
  likes: Track[];
  recent: Track[];
  charts: Record<string, Track[]>;
};
type Cmd = {
  op: string;
  url?: string;
  list?: string;
  name?: string;
  dir?: number;
  token?: string;
};
type Editor = { op: string; song?: Song; folder?: Folder };
const endpoint = "/api/music";
async function send(cmd: Cmd) {
  const r = await fetch(endpoint, {
    method: "POST",
    headers: { "Content-Type": "application/json", "X-SyncMusic": "web" },
    body: JSON.stringify(cmd),
  });
  if (!r.ok)
    throw Error(
      r.status === 409
        ? "같은 이름의 재생목록이 있습니다."
        : "저장할 수 없습니다. 연결과 곡 상태를 확인하세요.",
    );
  return (await r.json()) as { token?: string; id?: string };
}
function useStore() {
  const [data, set] = useState<Data>({
    lists: [],
    likes: [],
    recent: [],
    charts: {},
  });
  const [editor, edit] = useState<Editor | null>(null),
    [error, warn] = useState(""),
    [ready, enable] = useState(false);
  const pending = useRef(new Set<string>()),
    rev = useRef(0);
  const [busy, mark] = useState(new Set<string>());
  async function refresh() {
    const version = ++rev.current;
    try {
      const r = await fetch(endpoint, { cache: "no-store" });
      if (!r.ok) throw Error();
      const next = await r.json();
      if (version === rev.current) {
        set(next);
        enable(true);
        warn("");
      }
    } catch {
      if (version === rev.current) warn("보관함 서버 연결을 확인하세요.");
    }
  }
  useEffect(() => {
    refresh();
    const onReturn = () => {
      if (!document.hidden && !pending.current.size) refresh();
    };
    const tick = setInterval(onReturn, 60000);
    window.addEventListener("focus", onReturn);
    return () => {
      clearInterval(tick);
      window.removeEventListener("focus", onReturn);
    };
  }, []);
  async function change(cmd: Cmd, key = cmd.op) {
    if (pending.current.has(key)) return false;
    pending.current.add(key);
    mark(new Set(pending.current));
    try {
      const r = await send(cmd);
      if (cmd.op === "create" && cmd.url)
        await send({ op: "add", list: r.id, url: cmd.url });
      await refresh();
      return true;
    } catch (e) {
      warn((e as Error).message);
      return false;
    } finally {
      pending.current.delete(key);
      mark(new Set(pending.current));
    }
  }
  const events = useRef(Promise.resolve());
  function record(url: string) {
    events.current = events.current
      .then(async () => {
        const { token } = await send({ op: "prepare", url });
        await send({ op: "started", token });
        await refresh();
      })
      .catch(() => warn("이번 재생 기록을 저장하지 못했습니다."));
  }
  return {
    data,
    change,
    busy,
    editor,
    edit,
    refresh,
    ready,
    error,
    warn,
    record,
  };
}
const Context = createContext<ReturnType<typeof useStore>>(null!);
export const useCollection = () => useContext(Context);
export function Provider({ children }: { children: ReactNode }) {
  const c = useStore();
  return (
    <Context.Provider value={c}>
      {children}
      {c.error && !c.editor && (
        <div role="alert" className="warning">
          {c.error}
          <button onClick={c.refresh} aria-label="다시 불러오기">
            <RefreshCw />
          </button>
          <button aria-label="닫기" onClick={() => c.warn("")}>
            <X />
          </button>
        </div>
      )}
      {c.editor && <EditorBox key={c.editor.op} editor={c.editor} />}
    </Context.Provider>
  );
}
function EditorBox({ editor: e }: { editor: Editor }) {
  const c = useCollection(),
    dialog = useRef<HTMLDialogElement>(null),
    [name, type] = useState(e.folder?.name ?? "");
  const heading = (
    {
      create: "새 재생목록",
      rename: "이름 변경",
      delete: "재생목록 삭제",
      pick: "재생목록에 추가",
    } as Record<string, string>
  )[e.op];
  useEffect(() => {
    dialog.current!.showModal();
    return () => dialog.current?.close();
  }, []);
  function close() {
    c.edit(null);
  }
  async function submit() {
    if (
      await c.change(
        { op: e.op, list: e.folder?.id, name: name.trim(), url: e.song?.url },
        "editor",
      )
    )
      close();
  }
  return (
    <dialog
      ref={dialog}
      className="editor"
      aria-label={heading}
      onCancel={close}
      onClick={(ev) => {
        if (ev.target === dialog.current) close();
      }}
    >
      <div>
        <h2>
          {heading}
          <button aria-label="닫기" onClick={close}>
            <span>
              <X />
            </span>
          </button>
        </h2>
        {e.op === "pick" ? (
          <>
            <p>{e.song?.name}</p>
            {c.data.lists.map((f) => {
              const has = f.songs.some((s) => s.url === e.song?.url);
              return (
                <button
                  className="pick"
                  key={f.id}
                  disabled={has || c.busy.has("editor")}
                  onClick={async () => {
                    if (
                      await c.change(
                        { op: "add", url: e.song?.url, list: f.id },
                        "editor",
                      )
                    )
                      close();
                  }}
                >
                  <span>
                    {has ? <Check /> : <ListMusic />}
                    {f.name}
                  </span>
                </button>
              );
            })}
            <button
              className="primary"
              onClick={() => c.edit({ op: "create", song: e.song })}
            >
              <span>
                <Plus />새 재생목록
              </span>
            </button>
          </>
        ) : (
          <>
            {e.op === "delete" ? (
              <p>‘{name}’ 목록을 삭제할까요? 원본 곡은 유지됩니다.</p>
            ) : (
              <input
                autoFocus
                aria-label="재생목록 이름"
                maxLength={80}
                placeholder="재생목록 이름"
                value={name}
                onChange={(ev) => type(ev.target.value)}
                onKeyDown={(ev) => {
                  if (
                    ev.key === "Enter" &&
                    !ev.nativeEvent.isComposing &&
                    name.trim()
                  )
                    submit();
                }}
              />
            )}
            <button
              className={e.op === "delete" ? "danger" : "primary"}
              disabled={!name.trim() || c.busy.has("editor")}
              onClick={submit}
            >
              <span>{e.op === "delete" ? "삭제" : "저장"}</span>
            </button>
          </>
        )}
        {c.error && <p role="alert">{c.error}</p>}
      </div>
    </dialog>
  );
}
export function SongTools({
  song,
  d,
  folder,
}: {
  song: Song;
  d: Deck;
  folder?: Folder;
}) {
  const c = useCollection(),
    url = song.url,
    liked = c.data.likes.some((s) => s.url === url);
  return (
    <div className="songtools">
      <button
        disabled={!c.ready || c.busy.has(url)}
        aria-label={liked ? "좋아요 취소" : "좋아요"}
        aria-pressed={liked}
        onClick={() => c.change({ op: liked ? "unlike" : "like", url }, url)}
      >
        <span>
          <Heart fill={liked ? "currentColor" : "none"} />
        </span>
      </button>
      <Pop label={song.name + " 더보기"} trigger={<Ellipsis />}>
        <button onClick={() => c.edit({ op: "pick", song })}>
          <span>
            <ListPlus />
            재생목록에 추가
          </span>
        </button>
        <button
          disabled={d.queue.some((i) => d.catalog[i].url === url)}
          onClick={() => d.enqueue([song])}
        >
          <span>
            <Plus />
            대기열에 추가
          </span>
        </button>
        {folder && (
          <button
            className="danger"
            onClick={() =>
              c.change({ op: "remove", list: folder.id, url }, folder.id)
            }
          >
            <span>
              <Trash2 />
              목록에서 제거
            </span>
          </button>
        )}
      </Pop>
    </div>
  );
}
export function Rows({
  rows,
  d,
  rank = false,
  folder,
  compact = false,
}: {
  rows: Track[];
  d: Deck;
  rank?: boolean;
  folder?: Folder;
  compact?: boolean;
}) {
  const c = useCollection();
  return (
    <div className={compact ? "musicrows compact" : "musicrows"}>
      {rows.map((s, i) => {
        const active = d.track?.url === s.url;
        return (
          <div className="musicrow" key={s.url} data-current={active}>
            {rank && <b>{i + 1}</b>}
            <button className="playrow" onClick={() => d.enqueue([s], true)}>
              <span>
                <i>{s.cover ? <img src={s.cover} alt="" /> : <Music2 />}</i>
                <div>
                  {s.name}
                  <small>{s.artist}</small>
                </div>
                {active && d.playing ? <Pause /> : <Play />}
              </span>
            </button>
            {rank && <small>{s.count}회</small>}
            {folder &&
              [-1, 1].map((dir) => (
                <button
                  key={dir}
                  aria-label={dir < 0 ? "위로 이동" : "아래로 이동"}
                  disabled={
                    c.busy.has(folder.id) ||
                    i + dir < 0 ||
                    i + dir >= rows.length
                  }
                  onClick={() =>
                    c.change(
                      { op: "move", list: folder.id, url: s.url, dir },
                      folder.id,
                    )
                  }
                >
                  <span>{dir < 0 ? <ArrowUp /> : <ArrowDown />}</span>
                </button>
              ))}
            {!compact && <SongTools song={s} d={d} folder={folder} />}
          </div>
        );
      })}
    </div>
  );
}
export function Shelf({ d, page }: { d: Deck; page: number }) {
  const c = useCollection(),
    [period, select] = useState("DAY"),
    [id, open] = useState("");
  const folder = c.data.lists.find((f) => f.id === id);
  const rows =
    page === 2
      ? (c.data.charts[period] ?? [])
      : page === 4
        ? c.data.likes
        : page === 5
          ? c.data.recent
          : (folder?.songs ?? []);
  return (
    <section className="glass shelf">
      <div className="shelfhead">
        {page === 2 ? (
          <div>
            {["DAY", "WEEK", "ALL"].map((key, i) => (
              <button
                key={key}
                aria-pressed={key === period}
                onClick={() => select(key)}
              >
                <span>{["일간", "주간", "전체"][i]}</span>
              </button>
            ))}
          </div>
        ) : page === 3 ? (
          <>
            <button
              className="primary"
              onClick={() => c.edit({ op: "create" })}
            >
              <span>
                <Plus />새 재생목록
              </span>
            </button>
          </>
        ) : (
          <b>{rows.length}곡</b>
        )}
        <button aria-label="새로고침" onClick={c.refresh}>
          <span>
            <RefreshCw />
          </span>
        </button>
      </div>
      {page === 2 && (
        <small>
          서울 기준 ·{" "}
          {period === "WEEK"
            ? "월요일 0시부터"
            : period === "DAY"
              ? "오늘 0시부터"
              : "전체 기간"}{" "}
          · 공개 곡 TOP 10
        </small>
      )}
      {page === 3 && (
        <div className="folders">
          {c.data.lists.map((f) => (
            <div key={f.id} className="folder" data-selected={f === folder}>
              <button onClick={() => open(f.id)}>
                <span>
                  <ListMusic />
                  <div>
                    {f.name}
                    <small>{f.songs.length}곡</small>
                  </div>
                  <ChevronRight />
                </span>
              </button>
              <Pop label={f.name + " 관리"} trigger={<Ellipsis />}>
                <button onClick={() => c.edit({ op: "rename", folder: f })}>
                  <span>
                    <Pencil />
                    이름 변경
                  </span>
                </button>
                <button
                  className="danger"
                  onClick={() => c.edit({ op: "delete", folder: f })}
                >
                  <span>
                    <Trash2 />
                    목록 삭제
                  </span>
                </button>
              </Pop>
            </div>
          ))}
        </div>
      )}
      {folder && (
        <div className="shelfhead">
          <h3>{folder.name}</h3>
          <button disabled={!rows.length} onClick={() => d.playList(rows)}>
            <span>
              <Play />
              전체 재생
            </span>
          </button>
        </div>
      )}
      {rows.length ? (
        <Rows d={d} rows={rows} rank={page === 2} folder={folder} />
      ) : (
        <p>
          {!c.ready
            ? "보관함 연결 중…"
            : page === 3
              ? folder
                ? "곡의 ··· 메뉴에서 이 목록에 추가하세요."
                : c.data.lists.length
                  ? "재생목록을 선택하세요."
                  : "첫 재생목록을 만들어 보세요."
              : page === 2
                ? "이 기간에 집계된 공개 곡이 없습니다."
                : page === 4
                  ? "곡 옆의 하트를 눌러 좋아요를 남겨 보세요."
                  : "아직 재생 기록이 없습니다."}
        </p>
      )}
      {rows.some((s) => s.url.startsWith("/api/uploads/")) && (
        <small>업로드 곡의 파일은 업로드 세션이 끝나면 만료됩니다.</small>
      )}
    </section>
  );
}
