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
  "재생목록",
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
  ListMusic,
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
import { Home, Timeline, useDeck, Cover, type Deck } from "./vinyl";
import { BrowserList, useSearch } from "./library";
import { Pause, Repeat1 } from "lucide-react";
const Player = memo(function Player({
  queue,
  prefs,
  deck,
}: {
  queue: () => void;
  prefs: SettingsModel;
  deck: Deck;
}) {
  const audio = deck.audio,
    vol = prefs.volume,
    set = prefs.setVolume,
    [mute, toggle] = useState(false);
  useEffect(() => {
    audio.current!.volume = mute ? 0 : vol;
  }, [vol, mute]);
  return (
    <footer>
      <audio ref={audio} />
      <div className="track">
        {deck.track ? (
          <div className="mini">
            <Cover id={deck.id} song={deck.track} />
          </div>
        ) : (
          <i>
            <Music2 />
          </i>
        )}
        <div>
          {deck.track?.name ?? "재생 중인 곡이 없습니다"}
          <small>
            {deck.error
              ? "재생할 수 없는 음원입니다"
              : (deck.track?.artist ?? "SyncMusic")}
          </small>
        </div>
      </div>
      <div className="center">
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
        <Timeline deck={deck} />
      </div>
      <div className="volume">
        <Button
          aria-label={mute || !vol ? "음소거 해제" : "음소거"}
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
        <Button aria-label="재생 대기열" onClick={queue}>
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

  const profile = account.status?.profile;
  const hub = useRoom(deck, page === 1);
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
  useLayoutEffect(() => {
    content.current?.scrollTo(0, 0);
  }, [page]);
  useEffect(() => {
    function openInvite() {
      drawer.current?.close();
      set(1);
    }
    window.addEventListener("sm-invite", openInvite);
    return () => window.removeEventListener("sm-invite", openInvite);
  }, []);
  function go(i: number) {
    drawer.current?.close();
    set(i);
    if (i === 8) search.current?.focus();
  }
  useEffect(() => {
    function shortcut(e: KeyboardEvent) {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "k") {
        e.preventDefault();
        drawer.current?.close();
        search.current?.focus();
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
      {[0, 8, 1, 2].map(link)}
      <small>내 라이브러리</small>
      {[3, 4, 5].map(link)}
      <div className="push" />
      {link(10)}
      {link(6)}
      <Install closeMenu={()=>drawer.current?.close()}/>
    </nav>
  );
  return (
    <div
      className="shell"
      data-theme={prefs.values.theme}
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
        <form
          onSubmit={(e) => {
            e.preventDefault();
            go(8);
            results.search(q);
          }}
        >
          <Search />
          <input
            type="search"
            maxLength={120}
            aria-label="음악 검색"
            ref={search}
            placeholder="음악 검색"
            value={q}
            onChange={(e) => type(e.target.value)}
          />
          <button className="jump" type="submit" aria-label="검색 실행">
            <ArrowRight />
          </button>
        </form>
        {!profile ? (
          <Button
            className="loginLink"
            onClick={() => {
              sessionStorage.removeItem("smGuest");
              location.assign("/login");
            }}
          >
            로그인
          </Button>
        ) : (
          <Pop
            label="사용자 메뉴"
            trigger={
              <>
                <i>
                  <UserRound />
                </i>
                <b>{profile?.nickname ?? "게스트"}</b>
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

            {link(10)}
            {link(6)}
          </Pop>
        )}
      </header>
      <main ref={content} aria-label={pages[page]}>
        <article key={page}>
          {page === 7 ? (
            <AccountView
              a={account}
              leave={() => {
                if (hub.room) hub.send("leave");
              }}
            />
          ) : page === 1 ? (
            <Together h={hub} />
          ) : page === 0 ? (
            <>
              <Home deck={deck} go={go} />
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
                <Shelf d={deck} page={page} />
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
      <Player prefs={prefs} deck={deck} queue={() => go(9)} />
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
      <div className="shell entry" role="status">
        SyncMusic
      </div>
    );
  if (login)
    return (
      <div className="shell entry">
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
