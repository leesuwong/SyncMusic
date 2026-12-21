import {Artwork} from "./signature";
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
type Track = Song & { count?: number; duration?:number };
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
  const initialDone=useRef(false);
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
    } finally {initialDone.current=true}
  }
  useEffect(() => {
    refresh();
    const onReturn = () => {
      if(!initialDone.current)return;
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
        {folder&&[-1,1].map(dir=><button key={dir} disabled={c.busy.has(folder.id)||!folder.songs[folder.songs.findIndex(x=>x.url===url)+dir]} onClick={()=>c.change({op:"move",list:folder.id,url,dir},folder.id)}><span>{dir<0?<ArrowUp/>:<ArrowDown/>}{dir<0?"위로 이동":"아래로 이동"}</span></button>)}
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
          <div className="musicrow" key={s.url} data-current={active}
            onDragOver={e=>{if(folder&&rows===folder.songs)e.preventDefault()}}
            onDrop={e=>{e.preventDefault();const url=e.dataTransfer.getData("application/x-syncmusic");if(folder&&rows===folder.songs&&folder.songs.some(x=>x.url===url)&&url!==s.url)c.change({op:"reorder",list:folder.id,url,dir:i},folder.id)}}>
            {folder&&rows===folder.songs&&<button className="grip" draggable aria-label="순서 변경" title="드래그 또는 Alt + ↑ ↓" onDragStart={e=>e.dataTransfer.setData("application/x-syncmusic",s.url)}
              onKeyDown={e=>{const dir=e.key==="ArrowUp"?-1:e.key==="ArrowDown"?1:0;if(e.altKey&&dir&&rows[i+dir]){e.preventDefault();c.change({op:"move",list:folder.id,url:s.url,dir},folder.id)}}}>⠿</button>}
            {rank && <b>{i + 1}</b>}
            <button className="playrow" onClick={() => active?d.toggle():d.enqueue([s], true)}>
              <span>
                <Artwork song={s}/>
                <div>
                  {s.name}
                  <small>{s.artist}</small>
                </div>
                {active && d.playing ? <Pause /> : <Play />}
              </span>
            </button>
            {rank && <small>{s.count}회</small>}
            {!compact&&<time>{duration(s.duration)}</time>}
            {!compact && <SongTools song={s} d={d} folder={folder} />}
          </div>
        );
      })}
    </div>
  );
}

function duration(ms?:number){
 if(!ms)return "–:––";
 const s=Math.floor(ms/1000);return Math.floor(s/60)+":"+String(s%60).padStart(2,"0");
}
function Mosaic({f}:{f:Folder}){
 const covers=f.songs.filter(x=>x.cover).slice(0,4);
 return <div className="mosaic" data-many={covers.length===4}>{covers.length===4?covers.map(x=><Artwork key={x.url} song={x}/>):<Artwork song={covers[0]||f.songs[0]}/>}</div>
}
function summary(f:Folder){
 return f.songs.length+"곡"+(f.songs.length&&f.songs.every(x=>x.duration)?" · "+duration(f.songs.reduce((n,s)=>n+(s.duration||0),0)):"");
}
export function Shelf({d,page,initial,go}:{d:Deck;page:number;initial?:string;go:(i:number,id?:string)=>void}){
 const c=useCollection(), [period,select]=useState("DAY"),[query,filter]=useState(""),[sort,order]=useState("manual"),[notice,tell]=useState("");
 const f=page===3?c.data.lists.find(x=>x.id===initial):undefined;
 const source=page===2?c.data.charts[period]||[]:page===4?c.data.likes:page===5?c.data.recent:f?.songs||[];
 const rows=query.trim()?source.filter(s=>(s.name+" "+s.artist).toLowerCase().includes(query.trim().toLowerCase())):source;
 const visible=sort==="manual"?rows:[...rows].sort((a,b)=>(sort==="title"?a.name:a.artist).localeCompare(sort==="title"?b.name:b.artist,"ko"));
 const manage=(x:Folder)=><Pop label={x.name+" 관리"} trigger={<Ellipsis/>}>
  <button onClick={()=>c.edit({op:"rename",folder:x})}><span><Pencil/>이름 변경</span></button>
  <button className="danger" onClick={()=>c.edit({op:"delete",folder:x})}><span><Trash2/>목록 삭제</span></button></Pop>;
 async function share(x:Folder){
   const text=[x.name,...x.songs.map(s=>s.name+" — "+s.artist)].join("\n");
   try{if(navigator.share)await navigator.share({title:x.name,text});else{await navigator.clipboard.writeText(text);tell("곡 제목과 아티스트를 복사했어요.")}}
   catch(e){if((e as Error).name!=="AbortError")tell("목록을 공유할 수 없어요. 브라우저 권한을 확인해 주세요.")}
 }
 return <section className="glass shelf">
 <div className="shelfhead"><div className="libTabs">
 {page===2?["DAY","WEEK","ALL"].map((k,i)=><button key={k} aria-pressed={period===k} onClick={()=>select(k)}>{["일간","주간","전체"][i]}</button>):
 [3,4,5].map((k,i)=><button key={k} aria-pressed={page===k} onClick={()=>go(k)}>{["내 재생목록","좋아요","최근 재생"][i]}</button>)}
 </div><button aria-label="새로고침" onClick={c.refresh}><RefreshCw/></button></div>
 {page===2&&<small>서울 기준 · 공개 곡 TOP 10</small>}
 {page===3&&!f?<div className="libGrid">
 {c.data.lists.map(x=><div className="libCard" key={x.id}>
 <button className="libCover" onClick={()=>go(3,x.id)}><Mosaic f={x}/><b>{x.name}</b><small>개인 · {summary(x)}</small></button>
 <div><button disabled={!x.songs.length} aria-label={x.name+" 재생"} onClick={()=>d.playList(x.songs,x.id)}><Play/></button>{manage(x)}</div></div>)}
 <button className="newList" onClick={()=>c.edit({op:"create"})}><Plus/>새 재생목록</button>
 </div>:<>
 {f&&<div className="libHero"><Mosaic f={f}/><div><small>개인 재생목록 · {summary(f)}</small><h3>{f.name}</h3>
 <div className="libActions"><button className="primary" disabled={!visible.length} onClick={()=>d.playList(visible,f.id)}><Play/>{query?"검색 결과 재생":"전체 재생"}</button>
 <button disabled={!visible.length} onClick={()=>{const a=[...visible];for(let i=a.length-1;i>0;i--){const j=Math.floor(Math.random()*(i+1));[a[i],a[j]]=[a[j],a[i]]}d.playList(a,f.id)}}>랜덤 재생</button>
 <button onClick={()=>go(8)}><Plus/>곡 찾기</button><button onClick={()=>share(f)}>곡 목록 공유</button>{manage(f)}</div>
 <small role="status">{notice||"곡의 더보기에서 재생목록에 추가할 수 있어요."}</small></div></div>}
 {page!==2&&<div className="libFilter"><input type="search" placeholder="목록에서 곡 또는 아티스트 검색" aria-label="목록 검색" value={query} onChange={e=>filter(e.target.value)}/>
 <select aria-label="정렬" value={sort} onChange={e=>order(e.target.value)}><option value="manual">기본 순서</option><option value="title">곡 제목순</option><option value="artist">아티스트순</option></select></div>}
 {visible.length?<Rows rows={visible} d={d} rank={page===2} folder={f}/>:<p>{!c.ready?"연결 중…":query?"검색 결과가 없어요.":page===4?"곡 옆의 하트를 눌러 좋아요를 남겨 보세요.":page===5?"아직 재생 기록이 없습니다.":"표시할 음악이 없어요."}</p>}
 {source.some(s=>s.url.startsWith("/api/uploads/"))&&<small>업로드 곡의 파일은 업로드 세션이 끝나면 만료됩니다.</small>}</>}
 </section>
}