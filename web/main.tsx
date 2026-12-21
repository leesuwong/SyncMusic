import {Moon,Sun,Plus,LibraryBig,Headphones} from "lucide-react";
import {Artwork,useTone} from "./signature";
import {RoomRail,type Hub} from "./rooms";
import {useCollection,SongTools} from "./collection";
import { Install } from "./Install";
import { Admin } from "./Admin";
import { MyPage, Preferences } from "./mypage";
import { usePrefs, type Settings as SettingsModel } from "./preferences";
import { AccountView, useAccount } from "./account";

import { useRoom, Together } from "./rooms";
import {
  useState,
  useRef,
  useEffect,
  useLayoutEffect,
  memo,
  type ReactNode,
  type ButtonHTMLAttributes,
} from "react";
import { createRoot } from "react-dom/client";
import {
  AudioLines,
  House,
  Users,
  ChartNoAxesColumn,
  Heart,
  History,
  ListMusic,
  Settings,
  Search,
  UserRound,
  ChevronDown,
  ArrowUpRight,
  Music2,
  Shuffle,
  SkipBack,
  Play,
  SkipForward,
  Repeat,
  Volume2,
  VolumeX,
  ListEnd,
  Menu,
  X,
  Ellipsis,
  ArrowLeft,
  Palette,
  Check,
  ArrowRight,
} from "lucide-react";

import "@fontsource-variable/noto-sans-kr";
import "./style.css";

const pages = [
  "홈",
  "함께 듣기",
  "인기 차트",
  "보관함",
  "좋아요",
  "최근 들은 음악",
  "설정",
  "계정",
  "음악 검색",
  "재생 대기열",
  "마이페이지",
];
const icons = [
  House,
  Users,
  ChartNoAxesColumn,
  LibraryBig,
  Heart,
  History,
  Settings,
  UserRound,
  Search,
  ListEnd,
  UserRound,
];

import { Button, Pop } from "./Pop";
import { Provider, Shelf } from "./collection";
import { Album, Home, Timeline, useDeck, Cover, type Deck } from "./vinyl";
import { BrowserList, useSearch } from "./library";
import { Pause, Repeat1 } from "lucide-react";
const Player = memo(function Player({
  queue,
  hub,
  prefs,
  deck,
}: {
  queue: () => void;
  hub:Hub;
  prefs: SettingsModel;
  deck: Deck;
}) {
  const room=hub.listening?hub.room:null;
  const song=room?room.queue[room.index]:deck.track;
  const can=room&&hub.connected&&(room.all||room.host===hub.me);
  const [full,expand]=useState(false),startY=useRef(0),dock=useRef<HTMLElement>(null);
  const tone=useTone(full?song:undefined);
  useEffect(()=>{
    if(!full)return;
    const node=dock.current!,siblings=Array.from(node.parentElement!.children).filter(el=>el!==node&&el instanceof HTMLElement&&!el.hasAttribute("inert")) as HTMLElement[];
    siblings.forEach(el=>el.inert=true);
    node.querySelector<HTMLButtonElement>(".shrink")?.focus();
    const close=(e:KeyboardEvent)=>{if(e.key==="Escape")expand(false)};
    window.addEventListener("keydown",close);
    return ()=>{siblings.forEach(el=>el.inert=false);window.removeEventListener("keydown",close);node.querySelector<HTMLButtonElement>(".expand")?.focus()};
  },[full]);
  const audio = deck.audio,
    vol = prefs.volume,
    set = prefs.setVolume,
    [mute, toggle] = useState(false);
  useEffect(() => {
    audio.current!.volume = mute ? 0 : vol;
  }, [vol, mute]);
  return (
    <footer ref={dock} data-full={full} role={full?"dialog":undefined} aria-modal={full||undefined} aria-label="음악 플레이어" style={full?tone:undefined}
      onTouchStart={e=>{startY.current=(e.target as HTMLElement).closest("input,button")?-1:e.touches[0].clientY}}
      onTouchEnd={e=>{if(full&&startY.current>=0&&dock.current?.scrollTop===0&&e.changedTouches[0].clientY-startY.current>85)expand(false)}}>
      {full&&<div className="playerArt"><button className="shrink" onClick={()=>expand(false)} aria-label="플레이어 접기">⌄</button>
      <small>{room?"함께 듣기 · "+room.title:"개인 감상"}</small>
      {room?<Album d={{id:0,track:song,playing:hub.playing,recent:song?[0]:[],catalog:song?[song]:[]}}/>:<Album d={deck}/>}</div>}
      <audio ref={audio} />
      <div className="track">
        {!full&&<button className="expand" aria-label="전체 플레이어 열기" onClick={()=>expand(true)}/>}

        {song?<Artwork song={song}/>:<i><Music2/></i>}
        <div className="sigMeta">
          <b title={song?.name}>{song?.name??"재생 중인 곡이 없습니다"}</b>
          <small>{!room&&deck.error?"재생할 수 없는 음원입니다":song?.artist||"음악을 선택해 주세요"}</small>
          {room&&<button onClick={()=>{expand(false);queue()}} className="sigBadge"><Users/>{room.title} · {room.members.length}명</button>}
        </div>
        {song&&<SongTools d={deck} song={song}/>}
      </div>
      <div className="center">
      {room?<><div className="controls">
        <Button aria-label="다시 맞추기" disabled={!hub.connected} onClick={hub.resync}><AudioLines/></Button>
        <Button aria-label="이전 곡" disabled={!can||room.index<=0} onClick={()=>hub.send("choose",{index:room.index-1,url:room.queue[room.index-1].url})}><SkipBack fill="currentColor"/></Button>
        <Button title={room.playing?"방 전체 일시정지":"방 전체 재생"} aria-label={room.playing?"함께 듣기 일시정지":"함께 듣기 재생"} disabled={!can||!song} onClick={()=>hub.send(room.playing?"pause":"play")}>{room.playing?<Pause fill="currentColor"/>:<Play fill="currentColor"/>}</Button>
        <Button aria-label="다음 곡" disabled={!can||!song||room.index+1>=room.queue.length} onClick={()=>hub.send("choose",{index:room.index+1,url:room.queue[room.index+1].url})}><SkipForward fill="currentColor"/></Button>
        <Button title="내 기기에서만 함께 듣기 중지" aria-label="개인 감상으로 전환" onClick={hub.stop}><Headphones/></Button>
      </div><RoomRail r={room} h={hub} label="함께 듣기 위치"/></>:<>
        <div className="controls">
          {[
            Shuffle,
            SkipBack,
            deck.playing ? Pause : Play,
            SkipForward,
            deck.repeat === 2 ? Repeat1 : Repeat,
          ].map((Icon, i) => (
            <Button
              key={i}
              disabled={i >= 1 && i <= 3 && !deck.queue.length}
              aria-pressed={
                i === 0 ? deck.shuffle : i === 4 ? !!deck.repeat : undefined
              }
              aria-label={
                [
                  "셔플",
                  "이전 곡",
                  deck.playing ? "일시정지" : "재생",
                  "다음 곡",
                  ["반복 꺼짐", "전체 반복", "한 곡 반복"][deck.repeat],
                ][i]
              }
              onClick={() => {
                if (i === 0) deck.mix(!deck.shuffle);
                else if (i === 4) deck.loop((deck.repeat + 1) % 3);
                else if (i === 2) deck.toggle();
                else deck.skip(i === 1 ? -1 : 1);
              }}
            >
              <Icon
                key={String(i === 2 && deck.playing)}
                fill={i > 0 && i < 4 ? "currentColor" : "none"}
              />
            </Button>
          ))}
        </div>
        <Timeline deck={deck} /></>}
      </div>
      <div className="volume">
        <Button
          title={room?"내 소리만 켜거나 끄기":"음소거 전환"} aria-label={mute || !vol ? "음소거 해제" : "음소거"}
          onClick={() => {
            if (!vol) set(0.7);
            toggle(vol ? !mute : false);
          }}
        >
          {mute || !vol ? <VolumeX /> : <Volume2 />}
        </Button>
        <input
          type="range"
          aria-label="볼륨"
          value={mute ? 0 : Math.round(vol * 100)}
          onChange={(e) => {
            toggle(false);
            set(+e.target.value / 100);
          }}
        />
        <Button aria-label="재생 대기열" onClick={()=>{expand(false);queue()}}>
          <ListEnd />
        </Button>
      </div>
    </footer>
  );
});
function App({ account }: { account: ReturnType<typeof useAccount> }) {
  const prefs = usePrefs(account);
  const deck = useDeck(prefs),
    results = useSearch();
  const [page, set] = useState(() => sessionStorage.getItem("smInvite") ? 1 : 0),
    [q, type] = useState("");

  const collection=useCollection();
  const [folder,selectFolder]=useState("");
  const light=prefs.values.theme==="Pearl";
  useLayoutEffect(()=>{
    const color=light?"#f7f7f9":"#10121a";
    document.documentElement.style.backgroundColor=color;
    document.querySelector('meta[name="theme-color"]')?.setAttribute("content",color);
  },[light]);
  const profile = account.status?.profile;
  const [suggest,suggesting]=useState(false),[roomFilter,showRoom]=useState(""),[owner,adminAccess]=useState(false);
  const [historyTerms,terms]=useState<string[]>(()=>{try{const a=JSON.parse(sessionStorage.getItem("sm-terms")||"[]");return Array.isArray(a)?a.filter(t=>typeof t==="string").slice(0,5):[]}catch{return []}});
  const hub = useRoom(deck, page === 1||suggest);
  const match=(s:string)=>s.toLowerCase().includes(q.trim().toLowerCase());
  useEffect(()=>{if(!profile?.verified){adminAccess(false);return}
    const ac=new AbortController();
    fetch("/api/admin/access",{signal:ac.signal,cache:"no-store"}).then(r=>r.ok?r.json():false).then(ok=>adminAccess(ok===true)).catch(()=>{});
    return ()=>ac.abort();
  },[profile?.verified,profile?.username]);
  const [toast, setToast] = useState(""),
    prevRoom = useRef(hub.room);
  useEffect(() => {
    const before = prevRoom.current,
      r = hub.room;
    prevRoom.current = r;
    if (!r || before?.id !== r.id || prefs.active.current.doNotDisturb) return;
    const last = r.messages.at(-1);
    if (
      prefs.active.current.chat &&
      page !== 1 &&
      last &&
      last.id !== hub.me &&
      last.at !== before.messages.at(-1)?.at
    )
      setToast(r.title + " · " + last.name + "님의 새 메시지");
    if (prefs.active.current.membership) {
      const joined = r.members.find(
          (m) => !before.members.some((b) => b.id === m.id),
        ),
        left = before.members.find(
          (m) => !r.members.some((b) => b.id === m.id),
        );
      if (joined) setToast(joined.name + "님이 입장했습니다.");
      if (left) setToast(left.name + "님이 퇴장했습니다.");
    }
  }, [hub.room]);
  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(""), 3800);
    return () => clearTimeout(t);
  }, [toast]);

  const search = useRef<HTMLInputElement>(null),
    drawer = useRef<HTMLDialogElement>(null),
    Icon = icons[page];
  const content = useRef<HTMLElement>(null);
  const positions=useRef(new Map<string,number>());
  useLayoutEffect(()=>{
    const el=content.current,key=page+":"+folder;
    if(!el)return;
    el.scrollTop=positions.current.get(key)||0;
    const save=()=>positions.current.set(key,el.scrollTop);
    el.addEventListener("scroll",save,{passive:true});
    return ()=>el.removeEventListener("scroll",save);
  },[page,folder]);
  useEffect(() => {
    function openInvite() {
      drawer.current?.close();
      set(1);
    }
    window.addEventListener("sm-invite", openInvite);
    return () => window.removeEventListener("sm-invite", openInvite);
  }, []);
  function go(i: number, list="") {
    suggesting(false);showRoom("");selectFolder(list);
    drawer.current?.close();
    set(i);
    if (i === 8) search.current?.focus();
  }
  useEffect(() => {
    function shortcut(e: KeyboardEvent) {
      if (!document.querySelector("dialog[open],footer[data-full=true]") && (e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "k") {
        e.preventDefault();
        drawer.current?.close();
        search.current?.focus();suggesting(true);
      }
    }
    window.addEventListener("keydown", shortcut);
    return () => window.removeEventListener("keydown", shortcut);
  }, []);
  function link(i: number) {
    const Symbol = icons[i];
    return (
      <Button
        key={i}
        aria-current={i === page ? "page" : undefined}
        onClick={() => go(i)}
      >
        <Symbol />
        {pages[i]}
        {i === 1 && hub.room && (
          <small>{hub.listening ? "ON" : "참여 중"}</small>
        )}
      </Button>
    );
  }
  const nav = (
    <nav>
      <strong>
        <AudioLines />
        SyncMusic
      </strong>
      {[0,1,3,2].map(link)}
      <div className="sideTitle">내 플레이리스트<Button aria-label="새 플레이리스트" onClick={()=>{drawer.current?.close();collection.edit({op:"create"})}}><Plus/></Button></div>
      <div className="sideLists">
        {[4,5].map(link)}
        {collection.data.lists.map(f=><Button key={f.id} onClick={()=>go(3,f.id)} aria-current={page===3&&folder===f.id?"page":undefined}>
          <Artwork song={f.songs[0]}/><b>{f.name}</b>{deck.playlist===f.id&&deck.playing&&<AudioLines className="eq"/>}
        </Button>)}
      </div><div className="push"/>
      {link(10)}
      {link(6)}
      <Install closeMenu={()=>drawer.current?.close()}/>
    </nav>
  );
  return (
    <div
      className="shell"
      data-theme={light?"Pearl":"Midnight"}
      data-motion={prefs.values.animations ? "on" : "off"}
    >
      <aside>{nav}</aside>
      <dialog
        aria-label="주 메뉴"
        ref={drawer}
        onClick={(e) => {
          if (e.target === drawer.current) drawer.current.close();
        }}
      >
        <Button aria-label="메뉴 닫기" onClick={() => drawer.current?.close()}>
          <X />
        </Button>
        {nav}
      </dialog>
      <header>
        <Button
          className="mobile"
          aria-label="메뉴 열기"
          onClick={() => drawer.current?.showModal()}
        >
          <Menu />
        </Button>
        <form className="smartSearch" onBlur={e=>{if(!e.currentTarget.contains(e.relatedTarget))suggesting(false)}} onKeyDown={e=>{
            if(e.key==="Escape"){suggesting(false);search.current?.blur()}
            if(e.key==="ArrowDown"||e.key==="ArrowUp"){
              e.preventDefault();const items=Array.from(e.currentTarget.querySelectorAll<HTMLElement>("input,.suggestions button"));
              items[(items.indexOf(document.activeElement as HTMLElement)+(e.key==="ArrowDown"?1:-1)+items.length)%items.length]?.focus()
            }
          }}
          onSubmit={(e) => {
            e.preventDefault();
            if(!q.trim())return;
            const saved=[q.trim(),...historyTerms.filter(t=>t!==q.trim())].slice(0,5);
            terms(saved);try{sessionStorage.setItem("sm-terms",JSON.stringify(saved))}catch{}
            go(8);suggesting(false);search.current?.blur();results.search(q);
          }}
        >
          <Search />
          <input
            type="search"
            maxLength={120}
            aria-label="음악 검색"
            ref={search}
            placeholder="음악, 재생목록, 방 검색" onFocus={()=>suggesting(true)} onClick={()=>suggesting(true)}
            value={q}
            onChange={(e) => {type(e.target.value);suggesting(true)}}
          />
          {!q&&<kbd>{navigator.platform.includes("Mac")?"⌘ K":"Ctrl K"}</kbd>}
          {suggest&&<div className="suggestions glass">
            {q.trim()&&<button type="submit"><Search/>음악 검색 · {q}</button>}
            {!q.trim()&&historyTerms.length>0&&<><small>최근 검색</small>{historyTerms.map(t=><button type="button" key={t} onClick={()=>{type(t);search.current?.focus()}}>{t}</button>)}</>}
            <small>내 재생목록</small>{collection.data.lists.filter(f=>match(f.name)).slice(0,4).map(f=><button type="button" key={f.id} onClick={()=>go(3,f.id)}>{f.name}</button>)}
            <small>함께 듣기</small>{hub.list.filter(r=>match(r.title)).slice(0,4).map(r=><button type="button" key={r.id} onClick={()=>{go(1);showRoom(r.id)}}>{r.title} · {r.count}명</button>)}
            <button type="button" onClick={()=>go(1)}>음악방 모두 보기</button>
          </div>}
          <button className="jump" type="submit" aria-label="검색 실행">
            <ArrowRight />
          </button>
        </form>
        <Button className="themeSwitch" disabled={!prefs.ready} aria-label={light?"다크 모드":"라이트 모드"} onClick={()=>prefs.change({theme:light?"Midnight":"Pearl"})}>{light?<Moon/>:<Sun/>}</Button>
        {!profile ? (
          <Button
            className="loginLink" title="게스트 기록과 회원 보관함은 별도로 저장돼요"
            onClick={() => {
              sessionStorage.removeItem("smGuest");
              location.assign("/login");
            }}
          >
            <em>게스트 · </em>로그인
          </Button>
        ) : (
          <Pop
            label="사용자 메뉴"
            trigger={
              <>
                <i>
                  <UserRound />
                </i>
                <b>{owner?"관리자 · ":""}{profile?.nickname ?? "게스트"}</b>
                <ChevronDown />
              </>
            }
          >
            <Button
              onClick={() => {
                account.show(profile ? "PROFILE" : "LOGIN");
                go(7);
              }}
            >
              <UserRound />
              {profile ? "내 계정" : "로그인"}
            </Button>

            {owner&&<Button onClick={()=>location.assign("/admin")}>관리자 페이지</Button>}
            {link(10)}
            {link(6)}
          </Pop>
        )}
      </header>
      <main ref={content} aria-label={pages[page]}>
        <article key={page+":"+folder}>
          {page === 7 ? (
            <AccountView
              a={account}
              leave={() => {
                if (hub.room) hub.send("leave");
              }}
            />
          ) : page === 1 ? (
            <Together h={hub} filterId={roomFilter} clear={()=>showRoom("")}/>
          ) : page === 0 ? (
            <>
              <Home deck={deck} go={go} hub={hub}/>
              <div className="library">
                <div className="title">
                  <h2>내 라이브러리</h2>
                  <Pop label="라이브러리 더보기" trigger={<Ellipsis />}>
                    {[3, 4, 5].map(link)}
                  </Pop>
                </div>
                <div className="cards">
                  {[3, 4, 5].map((id, j) => {
                    const Symbol = icons[id];
                    return (
                      <Button key={id} className="glass" onClick={() => go(id)}>
                        <i>
                          <Symbol />
                        </i>
                        {pages[id]}
                        <ArrowUpRight />
                      </Button>
                    );
                  })}
                </div>
              </div>
            </>
          ) : (
            <>
              <div className="title">
                <h2>{pages[page]}</h2>
                <Button onClick={() => go(0)}>
                  <ArrowLeft />홈
                </Button>
              </div>
              {page === 10 ? (
                <MyPage a={account} d={deck} go={go} />
              ) : page === 6 ? (
                <Preferences s={prefs} guest={!profile} />
              ) : [2, 3, 4, 5].includes(page) ? (
                <Shelf go={go} d={deck} page={page} initial={folder}/>
              ) : [8, 9].includes(page) ? (
                <>
                  {page === 8 && (
                    <div className="providers">
                      <Button
                        disabled={!q.trim() || results.busy}
                        onClick={() => results.search(q)}
                      >
                        Audius에서 검색
                      </Button>
                    </div>
                  )}
                  <BrowserList page={page} d={deck} s={results} />
                </>
              ) : (
                <section className="empty glass">
                  <Icon />
                  {pages[page]}
                </section>
              )}
            </>
          )}
        </article>
      </main>
      {toast && !prefs.values.doNotDisturb && (
        <button
          className="roomToast"
          role="status"
          onClick={() => {
            setToast("");
            go(1);
          }}
        >
          {toast}
        </button>
      )}
      <Player hub={hub} prefs={prefs} deck={deck} queue={() => go(hub.listening?1:9)} />
      <audio ref={hub.shared} data-shared="true" hidden />
    </div>
  );
}

function captureInvite(){
  if (!location.hash.startsWith("#invite=") || location.pathname==="/admin") return;
  const code=location.hash.slice(8);
  history.replaceState(null,"",location.pathname+location.search);
  sessionStorage.setItem("smInvite", /^[a-f0-9-]{36}\.[a-f0-9-]{36}$/.test(code) ? code : "invalid");
  window.dispatchEvent(new Event("sm-invite"));
}
captureInvite();
window.addEventListener("hashchange",captureInvite);

function Service(){
  const [state,show]=useState<{notice:string;maintenance:boolean}>();
  const [dismissed,dismiss]=useState("");
  useEffect(()=>{
    const tab=crypto.randomUUID?.() ?? "";
    const controller=new AbortController();
    let busy=false;
    async function update(){
      if(busy) return;
      busy=true;
      try{
        const res=await fetch("/api/status",{headers:{"X-SyncMusic-Tab":tab},signal:controller.signal});
        if(res.ok)show(await res.json());
      }catch{}finally{busy=false}
    }
    update();
    const tick=setInterval(update,30000);
    return ()=>{clearInterval(tick);controller.abort()};
  },[]);
  useEffect(()=>dismiss(""),[state?.notice]);
  if(location.pathname==="/admin") return <Entry/>;
  if(state?.maintenance) return <div className="ops"><main><h1>SyncMusic 점검 중</h1><article>{state.notice || "점검이 끝나면 자동으로 다시 연결돼요."}</article></main></div>;
  return <><Entry/>{state?.notice && state.notice!==dismissed && <aside className="serviceNotice" role="status"><b>공지</b><div>{state.notice}</div><button aria-label="공지 닫기" onClick={()=>dismiss(state.notice)}>×</button></aside>}</>;
}

function Entry() {
  const admin=location.pathname==="/admin";
  const account = useAccount();
  const member = account.status?.profile;
  const guest =
    sessionStorage.getItem("smGuest") === "yes" &&
    location.pathname !== "/login" && !admin;
  const ready = account.status || account.offline;
  const login = ready && !member && !guest;
  useLayoutEffect(() => {
    if (!ready) return;
    const path = admin ? "/admin" : login ? "/login" : "/";
    if (location.pathname !== path) history.replaceState(null, "", path);
    document.title = admin ? "관리자 · SyncMusic" : login
      ? "로그인 · SyncMusic"
      : "SyncMusic · 같은 음악, 같은 순간.";
  }, [!!ready, !!login]);
  if (!ready)
    return (
      <div className="shell entry" data-theme={localStorage.getItem("sm-signature-mode")==="dark"?"Midnight":"Pearl"} role="status">
        SyncMusic
      </div>
    );
  if (login)
    return (
      <div className="shell entry" data-theme={localStorage.getItem("sm-signature-mode")==="dark"?"Midnight":"Pearl"}>
        <main aria-label="SyncMusic 로그인">
          <AccountView a={account} leave={() => {}} />
        </main>
      </div>
    );
  if(admin) return <Admin />;
  return (
    <Provider>
      <App account={account} />
    </Provider>
  );
}
createRoot(document.getElementById("root")!).render(<Service />);
import "./sleeve.css";
import "./signature.css";
import "./refine.css";
