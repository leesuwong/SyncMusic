import {AlbumImage,Artwork,Rail,useSpin,useTone} from "./signature";
import {Headphones} from "lucide-react";
import type { Settings } from "./preferences";
import { useCollection, Rows, SongTools } from "./collection";
import { useEffect, useRef, useState, type CSSProperties } from "react";
import {
  AudioLines,
  Search,
  Users,
  ArrowRight,
  Play,
  Pause,
  History,
  ChartNoAxesColumn,
  ChevronRight,
} from "lucide-react";
import Sky from "./Sky";
import "./vinyl.css";

import { type Song, Thumb } from "./library";
export function useDeck(prefs: Settings) {
  const c = useCollection(),
    fresh = useRef(false);
  const audio = useRef<HTMLAudioElement>(null);
  const catalog = useRef<Song[]>([]).current;
  const [id, select] = useState(-1),
    [playing, run] = useState(false),
    [recent, history] = useState<number[]>([]),
    [error, fail] = useState(false);
  const [queue, setQueue] = useState<number[]>([]);
  const { shuffle, repeat, autoNext } = prefs.values;
  function mix(shuffle: boolean) {
    prefs.change({ shuffle });
  }
  function loop(repeat: number) {
    prefs.change({ repeat });
  }
  const [uploading, upload] = useState(false),
    [message, notice] = useState("");
  const [playlist,setPlaylist]=useState<string>();
  const current = useRef(-1),
    past = useRef<number[]>([]);
  useEffect(() => {
    const a = audio.current!;
    function start() {
      run(true);
      if (fresh.current) {
        fresh.current = false;
        c.record(catalog[current.current].url);
      }
      fail(false);
      history((prev) =>
        [current.current, ...prev.filter((x) => x !== current.current)].slice(
          0,
          50,
        ),
      );
    }
    function stop() {
      run(false);
    }
    a.addEventListener("playing", start);
    const stops = ["pause", "waiting", "ended", "emptied", "error"];
    stops.forEach((e) => a.addEventListener(e, stop));
    return () => {
      a.removeEventListener("playing", start);
      stops.forEach((e) => a.removeEventListener(e, stop));

      catalog.forEach((s) => {
        if (s.url.startsWith("blob:")) URL.revokeObjectURL(s.url);
      });
    };
  }, []);
  const restored = useRef(false);
  useEffect(() => {
    if (!prefs.ready || !c.ready || restored.current) return;
    restored.current = true;
    const v = prefs.active.current;
    if (current.current !== -1 || !v.rememberSong || !v.lastSong) return;
    const song = [
      ...catalog,
      ...c.data.recent,
      ...c.data.likes,
      ...c.data.lists.flatMap((f) => f.songs),
    ].find((s) => s.url === v.lastSong);
    if (!song) return;
    const next = catalog.includes(song)
      ? catalog.indexOf(song)
      : catalog.push(song) - 1;
    const a = audio.current!;
    select(next);
    current.current = next;
    fresh.current = true;
    setQueue([next]);
    a.preload = "metadata";
    a.src = song.url;
    if (v.rememberPosition && v.lastPosition > 0)
      a.currentTime = v.lastPosition;
  }, [prefs.ready, c.ready]);
  useEffect(() => {
    if (!prefs.ready || id < 0 || !prefs.values.rememberSong) return;
    const a = audio.current!,
      url = catalog[id].url;
    if (!url.startsWith("/api/stream/")) return;
    let saved = 0;
    function save() {
      if (
        current.current !== id ||
        !prefs.active.current.rememberSong ||
        a.error
      )
        return;
      const pos =
        prefs.active.current.rememberPosition && !a.ended
          ? Math.floor(a.currentTime)
          : 0;
      prefs.change({ lastSong: url, lastPosition: pos });
      saved = Date.now();
    }
    function periodic() {
      if (!a.paused && Date.now() - saved > 5000) save();
    }
    if (!a.paused) save();
    a.addEventListener("playing", save);
    a.addEventListener("pause", save);
    a.addEventListener("seeked", save);
    a.addEventListener("timeupdate", periodic);
    window.addEventListener("pagehide", save);
    return () => {
      a.removeEventListener("playing", save);
      a.removeEventListener("pause", save);
      a.removeEventListener("seeked", save);
      a.removeEventListener("timeupdate", periodic);
      window.removeEventListener("pagehide", save);
    };
  }, [
    id,
    prefs.ready,
    prefs.values.rememberSong,
    prefs.values.rememberPosition,
  ]);
  function play(next: number, restart = false) {
    const a = audio.current!;
    if (current.current !== next || restart || a.ended || a.error)
      fresh.current = true;
    if (current.current !== next || a.error) {
      current.current = next;
      select(next);
      a.src = catalog[next].url;
    } else if (restart || a.ended) a.currentTime = 0;
    fail(false);
    a.play().catch((e) => {
      if (e.name !== "AbortError" && current.current === next) fail(true);
    });
  }
  function toggle(next = id < 0 ? queue[0] : id) {
    if (!catalog[next]) return;
    setQueue((q) => (q.includes(next) ? q : [...q, next]));
    if (current.current === next && !audio.current!.paused)
      audio.current!.pause();
    else play(next);
  }
  function enqueue(songs: Song[], now = false) {
    const ids = songs.map((song) => {
      const i = catalog.findIndex((s) => s.url === song.url);
      return i < 0 ? catalog.push(song) - 1 : i;
    });
    setQueue((q) => Array.from(new Set([...q, ...ids])));
    if (now) {setPlaylist(undefined);toggle(ids[0])}
  }
  function move(i: number, dir: number) {
    const q = queue.slice();
    q.splice(i + dir, 0, ...q.splice(i, 1));
    setQueue(q);
  }
  function remove(n: number) {
    const q = queue.filter((x) => x !== n);
    setQueue(q);
    past.current = past.current.filter((i) => i !== n);
    if (id === n) {
      const a = audio.current!;
      a.pause();
      a.removeAttribute("src");
      a.load();
      select(-1);
      current.current = -1;
      fail(false);
    }
  }
  function skip(dir: number, automatic = false) {
    if (!queue.length) return;
    if (automatic && repeat === 2) {
      play(id, true);
      return;
    }
    if (automatic && !autoNext) return;
    let n = queue.indexOf(id) + dir;
    if (shuffle && queue.length > 1) {
      if (dir < 0 && past.current.length) {
        play(past.current.pop()!, true);
        return;
      }
      const options = queue.filter((i) => i !== id);
      if (dir > 0) past.current.push(id);
      play(options[Math.floor(Math.random() * options.length)], true);
      return;
    }
    if (automatic && n >= queue.length && !repeat) return;
    play(queue[(n + queue.length) % queue.length], true);
  }
  useEffect(() => {
    const a = audio.current!;
    a.onended = () => skip(1, true);
    a.onerror = () => {
      if (a.hasAttribute("src")) fail(true);
    };
    return () => {
      a.onended = a.onerror = null;
    };
  }, [id, queue, repeat, shuffle, autoNext]);
  return {
    audio,
    id,
    playing,
    recent,
    toggle,
    error,
    track: catalog[id],
    catalog,
    queue,
    move,
    remove,
    skip,
    shuffle,
    mix,
    repeat,
    loop,
    enqueue,
    playlist,
    playList: (songs: Song[],folder?:string) => {
      setPlaylist(folder);
      const ids = songs.map((song) => {
        let i = catalog.findIndex((s) => s.url === song.url);
        return i < 0 ? catalog.push(song) - 1 : i;
      });
      setQueue(ids);
      past.current = [];
      play(ids[0], true);
    },
    uploading,
    upload,
    message,
    notice,
  };
}
export type Deck = ReturnType<typeof useDeck>;
export function time(s: number) {
  return Math.floor(s / 60) + ":" + String(Math.floor(s % 60)).padStart(2, "0");
}
export function Timeline({ deck }: { deck: Deck }) {
  const [[t, len], update] = useState([0, 0]);
  useEffect(() => {
    const a = deck.audio.current!;
    function tick() {
      update([a.currentTime, Number.isFinite(a.duration) ? a.duration : 0]);
    }
    const ev = ["timeupdate", "durationchange", "emptied"];
    tick();
    ev.forEach((e) => a.addEventListener(e, tick));
    return () => ev.forEach((e) => a.removeEventListener(e, tick));
  }, [deck.audio]);
  return <Rail label="재생 위치" song={deck.track} value={t} length={len} seek={v=>deck.audio.current!.currentTime=v}/>;
}
export function Cover({ id, song }: { id: number; song?: Song }) {
  return (
    <div className="art" data-id={id}>
      <Sky/>
      <AlbumImage key={song?.cover} src={song?.cover}/>
    </div>
  );
}
export function Home({
  deck: d,
  hub,
  go,
}: {
  deck: Deck;
  hub:import("./rooms").Hub;
  go: (page: number) => void;
}) {
  const collection = useCollection();
  const room=hub.listening?hub.room:null;
  const song=room?room.queue[room.index]:d.track;
  const tone=useTone(song);
  const Action = !d.track ? Search : d.playing ? Pause : Play;
  const local=d.recent.map(id=>d.catalog[id]).filter(s=>s&&!collection.data.recent.some(v=>v.url===s.url));
  const recent=[...local,...collection.data.recent].slice(0,6);
  return (
    <>
      <section className="studio glass" style={tone}>
        {room?<Album d={{track:song,id:song?0:-1,playing:hub.playing,catalog:song?[song]:[],recent:hub.heardToken===room.token?[0]:[]}}/>:<Album d={d} />}
        {room?<div className="liner"><div className="eyebrow"><Users/>함께 듣기 중</div><h1>{song?.name??room.title}</h1><p>{song?.artist??"방에서 음악을 선택하세요"}</p><div className="actions"><button className="sigPrimary" onClick={()=>go(1)}><span>방으로 이동</span></button><button onClick={hub.stop}><span>개인 감상</span></button></div></div>:
        <div className="liner">
          <div className="eyebrow"><Headphones/>{d.track ? (d.playing ? "개인 감상 중" : "일시정지") : "개인 감상"}</div>
          <h1 key={d.id} title={d.track?.name}>{d.track?.name??"SyncMusic"}</h1>
          <p>{d.error?"재생 버튼을 다시 눌러 주세요.":d.track?.artist||"오늘은 어떤 음악을 들을까요?"}</p>
          <div className="actions">
            <button className="sigPrimary" onClick={()=>d.track?d.toggle():go(8)}><span><Action fill={d.track?"currentColor":"none"}/>{d.playing?"일시정지":d.track?"재생":"음악 찾기"}</span></button>
            {d.track?<SongTools d={d} song={d.track}/>:<button onClick={()=>go(1)}><span><Users/>함께 듣기</span></button>}
          </div>
        </div>
      }</section>
      <div className="shelves">
        <section className="glass">
          <h2>최근 재생<button onClick={()=>go(5)}><span>전체 보기<ChevronRight/></span></button></h2>
          {recent.length?<div className="sigRecent">{recent.map(s=>{
            const playing=d.playing&&s.url===d.track?.url;
            return <div key={s.url} data-current={playing}>
              <button className="sigCard" onClick={()=>playing?d.toggle():d.enqueue([s],true)} aria-label={s.name+(playing?" 일시정지":" 재생")}><Artwork song={s}/>
                <i className="reveal">{playing?<span className="equal"><i/><i/><i/></span>:<Play fill="currentColor"/>}</i><b>{s.name}</b><small>{s.artist}</small>
              </button>
              <SongTools song={s} d={d}/>
            </div>})}</div>:<p>처음 들은 곡부터 이곳에 모아 둘게요.</p>}
        </section>
        <section className="glass">
          <h2>
            <ChartNoAxesColumn />
            인기 차트
            <button aria-label="차트 열기" onClick={() => go(2)}>
              <span>
                <ChevronRight />
              </span>
            </button>
          </h2>
          {collection.data.charts.DAY?.length ? (
            <Rows
              rank
              rows={collection.data.charts.DAY.slice(0, 5)}
              d={d}
            />
          ) : (
            <p>오늘 집계된 공개 곡이 없습니다.</p>
          )}
        </section>
      </div>
    </>
  );
}

export function Album({
  d,
}: {
  d: Pick<Deck, "id" | "playing" | "catalog" | "recent"> & { track?: Song };
}) {
  const rotation=useSpin(d.playing,d.track?.url);
  const idle=!d.track||(!d.playing&&!d.recent.includes(d.id));
  return <div className="album" data-idle={idle}>
    <div className="record" aria-label="SyncMusic LP">
      <div className="rotor" ref={rotation}>
        <div className="platter" data-playing={d.playing}/>
        <div className="label">
          {!idle&&<Cover id={d.id} song={d.track}/>}
          {idle&&<div className="sigLogo"><AudioLines/>SyncMusic</div>}
        </div>
      </div>
    </div>
    <div className="sleeve">{!idle&&<div key={d.track?.url} className="layer"><Cover id={d.id} song={d.track}/></div>}</div>
  </div>;
}
