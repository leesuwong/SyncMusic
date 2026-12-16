import { useCollection } from "./collection";
import { useState, useRef, useEffect, type CSSProperties } from "react";
import {
  Users,
  Flag,
  Ban,
  UserMinus,
  Link2,
  LockKeyhole,
  RefreshCw,
  Plus,
  Send,
  Music2,
  Headphones,
  Crown,
  LogOut,
  Pause,
  Play,
  SkipBack,
  SkipForward,
  ArrowUp,
  ArrowDown,
  Ellipsis,
  Trash2,
  Search,
  ListMusic,
  Volume2,
  Check,
} from "lucide-react";
import { type Deck, time, Album } from "./vinyl";
import { type Song, Thumb, useSearch } from "./library";
import { Pop } from "./Pop";
import "./rooms.css";
type Summary = { id: string; title: string; count: number };
type Item = Song & { duration: number };
type State = {
  privateRoom: boolean;
  invite?: string;
  id: string;
  title: string;
  host: string;
  all: boolean;
  members: { id: string; name: string; online: boolean; blocked:boolean }[];
  messages: { id: string; name: string; text: string; at: number; ref?:string }[];
  queue: Item[];
  index: number;
  playing: boolean;
  pos: number;
  base: number;
  now: number;
  token: string;
};
const ticket = "sync-room";
const stamp = (r: State, offset: number) =>
  Math.min(
    r.queue[r.index]?.duration || 0,
    r.pos + (r.playing ? Math.max(0, Date.now() + offset - r.base) : 0),
  );
export function useRoom(deck: Deck, visible: boolean) {
  const [list, rooms] = useState<Summary[]>([]),
    [room, setRoom] = useState<State | null>(null),
    [me, identify] = useState(""),
    [connected, online] = useState(false);
  const [error, warn] = useState(""),
    [listening, listen] = useState(false),
    [heardToken, markHeard] = useState(""),
    [playing, spin] = useState(false),
    [pending, wait] = useState(false),
    [draft, write] = useState("");
  const shared = useRef<HTMLAudioElement>(null),
    socket = useRef<WebSocket | null>(null),
    offset = useRef(0),
    best = useRef(Infinity);
  const source = useRef(""),
    latest = useRef<State | null>(null),
    enabled = useRef(false),
    blocked = useRef(false),
    awaitingState = useRef(false),
    stalledAt = useRef(0),
    lastTime = useRef(-1);
  const [invitation, setInvitation]=useState(sessionStorage.getItem("smInvite") || "");
  function clearInvite(){
    sessionStorage.removeItem("smInvite");
    setInvitation("");
    warn("");
  }
  useEffect(()=>{
    const receive=()=>setInvitation(sessionStorage.getItem("smInvite")||"");
    window.addEventListener("sm-invite",receive);
    return ()=>window.removeEventListener("sm-invite",receive);
  },[]);
  useEffect(()=>{
    if(room && invitation.split(".")[0]===room.id) clearInvite();
  },[room?.id,invitation]);
  const [resume, restoring] = useState(!!sessionStorage.getItem(ticket));
  const active = visible || !!room || resume;
  function send(op: string, fields: object = {}) {
    const ws = socket.current;
    if (ws?.readyState !== WebSocket.OPEN) {
      warn("방에 다시 연결하고 있습니다.");
      return false;
    }
    ws.send(JSON.stringify({ op, token: latest.current?.token, ...fields }));
    return true;
  }
  function stop() {
    enabled.current = false;
    stalledAt.current = 0;
    lastTime.current = -1;
    listen(false);
    shared.current?.pause();
    spin(false);
  }
  function start() {
    if (!latest.current || !connected) return;
    deck.audio.current?.pause();
    warn("");
    blocked.current = false;
    enabled.current = true;
    listen(true);
    align();
  }
  function playbackFailure(message: string) {
    stop();
    source.current = "";
    blocked.current = true;
    warn(message);
  }
  function align() {
    const r = latest.current,
      a = shared.current;
    if (
      !a ||
      !enabled.current || awaitingState.current ||
      !r ||
      socket.current?.readyState !== WebSocket.OPEN
    )
      return;
    const song = r.queue[r.index];
    if (!song) {
      a.pause();
      return;
    }
    if (source.current !== r.token) {
      a.pause();
      if (a.src.startsWith("blob:")) URL.revokeObjectURL(a.src);
      source.current = r.token;
      lastTime.current = -1;
      stalledAt.current = 0;
      a.playbackRate = 1;
      blocked.current = false;
      a.src = song.url;
    }
    const pos = stamp(r, offset.current) / 1000;
    const now = performance.now();
    if (!r.playing || a.currentTime !== lastTime.current) {
      lastTime.current = a.currentTime;
      stalledAt.current = now;
    } else if (now - stalledAt.current > 12000) {
      playbackFailure("공유 음원이 멈췄어요. 연결을 확인하고 듣기 시작을 다시 눌러 주세요.");
      return;
    }
    if (a.readyState > 0) {
      const drift = pos - a.currentTime;
      if (!a.seeking && Math.abs(drift) > (r.playing ? 0.24 : 0.035)) {
        const target = Math.min(a.duration || pos, pos);
        let available = false;
        for (let i = 0; i < a.seekable.length; i++) {
          if (a.seekable.start(i) <= target && target <= a.seekable.end(i)) available = true;
        }
        if (available) a.currentTime = target;
        else if (a.readyState >= 3 && Math.abs(drift) > 0.5) {
          playbackFailure("이 음원은 현재 재생 위치로 이동할 수 없어요. 듣기 시작을 다시 누르거나 다른 곡을 선택하세요.");
          return;
        }
      }
      a.playbackRate =
        r.playing && Math.abs(drift) > 0.045 && Math.abs(drift) < 0.24
          ? 1 + drift * 0.2
          : 1;
    }
    if (!r.playing) {
      if (!a.paused) a.pause();
      a.playbackRate = 1;
      return;
    }
    if (a.paused && !blocked.current && !a.ended) {
      const token = r.token;
      a.play().catch((e) => {
        if (
          token !== source.current ||
          e.name === "AbortError" ||
          !enabled.current
        )
          return;
        blocked.current = true;
        stop();
        source.current = "";
        warn(
          e.name === "NotAllowedError"
            ? "브라우저가 자동재생을 막았습니다. 듣기 시작을 눌러 주세요."
            : "공유 음원을 열지 못했습니다. 듣기 시작으로 다시 시도하세요.",
        );
      });
    }
  }
  useEffect(() => {
    const a = shared.current!,
      personal = deck.audio.current!;
    function heard() {
      if (!enabled.current || awaitingState.current || !latest.current?.playing) {
        a.pause();
        return;
      }
      markHeard(source.current);
      spin(true);
      align();
      if (enabled.current) send("started", { token: source.current });
    }
    function still() {
      spin(false);
    }
    function personalPlay() {
      if (enabled.current) stop();
    }
    function volume() {
      a.volume = personal.volume;
      a.muted = personal.muted;
    }
    volume();
    personal.addEventListener("volumechange", volume);
    personal.addEventListener("play", personalPlay);
    a.addEventListener("playing", heard);
    a.addEventListener("loadedmetadata", align);
    const stops = ["waiting", "pause", "ended", "error"];
    stops.forEach((x) => a.addEventListener(x, still));
    const timer = setInterval(align, 450);
    document.addEventListener("visibilitychange", align);
    return () => {
      document.removeEventListener("visibilitychange", align);
      clearInterval(timer);
      personal.removeEventListener("volumechange", volume);
      personal.removeEventListener("play", personalPlay);
      a.removeEventListener("playing", heard);
      a.removeEventListener("loadedmetadata", align);
      stops.forEach((x) => a.removeEventListener(x, still));
      if (a.src.startsWith("blob:")) URL.revokeObjectURL(a.src);
    };
  }, []);
  useEffect(() => {
    if (!active) return;
    let closed = false,
      retry = 0,
      timer = 0,
      last = Date.now(),
      ping = 0;
    function connect() {
      const ws = new WebSocket(
        (location.protocol === "https:" ? "wss://" : "ws://") +
          location.host +
          "/api/ws/listen",
      );
      socket.current = ws;
      ws.onopen = () => {
        if (closed) return ws.close();
        retry = 0;
        online(true);
        last = Date.now();
        best.current = Infinity;
        send("ping", { sent: Date.now() });
        const secret = sessionStorage.getItem(ticket);
        if (secret) send("resume", { ticket: secret });
        ping = window.setInterval(() => {
          if (Date.now() - last > 18000 && !document.hidden) ws.close();
          else send("ping", { sent: Date.now() });
        }, 4000);
      };
      ws.onmessage = (e) => {
        if (closed || ws !== socket.current) return;
        last = Date.now();
        const m = JSON.parse(e.data);
        switch (m.type) {
          case "pong": {
            const rtt = last - m.sent;
            if (rtt >= 0 && (rtt <= best.current + 12 || (rtt < 1000 && Math.abs(m.now - last + rtt/2 - offset.current) > 1000))) {
              offset.current = m.now - last + rtt / 2;
              best.current = Math.min(rtt, best.current);
            }
            break;
          }
          case "rooms":
            rooms(m.list);
            break;
          case "joined":
            sessionStorage.setItem(ticket, m.ticket);
            identify(m.me);
            warn("");
            break;
          case "state":
            awaitingState.current = false;
            latest.current = m;
            setRoom(m);
            restoring(false);
            align();
            break;
          case "notice":
            warn(m.text);
            break;
          case "error":
            warn(m.text);
            wait(false);
            break;
          case "ack":
            write("");
            wait(false);
            break;
          case "left":
            stop();
            latest.current = null;
            setRoom(null);
            wait(false);
            restoring(false);
            identify("");
            write("");
            sessionStorage.removeItem(ticket);
            warn("");
            break;
        }
      };
      ws.onclose = () => {
        clearInterval(ping);
        if (closed) return;
        online(false);
        wait(false);
        awaitingState.current = true;
        lastTime.current = -1;
        shared.current?.pause();
        timer = window.setTimeout(connect, Math.min(8000, 500 * 2 ** retry++));
      };
    }
    connect();
    return () => {
      closed = true;
      clearTimeout(timer);
      clearInterval(ping);
      socket.current?.close();
      socket.current = null;
      online(false);
    };
  }, [active]);
  function chat() {
    if (!draft.trim() || pending) return;
    if (send("chat", { text: draft.trim() })) wait(true);
  }
  return {
    me,
    room,
    list,
    connected,
    send,
    warn,
    error,
    shared,
    heardToken,
    playing,
    listening,
    start,
    stop,
    offset,
    resume,
    invitation,
    clearInvite,
    draft,
    write,
    pending,
    chat,
  };
}
type Hub = ReturnType<typeof useRoom>;
function InviteTools({h,r}:Props) {
  const [result,report]=useState("");
  const link=location.origin+"/#invite="+r.id+"."+r.invite;
  useEffect(()=>report(""),[link]);
  async function copy(){
    try{
      await navigator.clipboard.writeText(link);
      report("초대 링크를 복사했어요.");
    }catch{ report("manual"); }
  }
  return <div className="inviteTools">
    <small>{r.privateRoom ? <><LockKeyhole size={15}/>비공개 · 링크로 입장</> : "공개 음악방"}</small>
    {r.invite && <button disabled={!h.connected} onClick={copy}><span><Link2 size={17}/>초대 링크 복사</span></button>}
    {r.host===h.me && <button disabled={!h.connected} onClick={()=>{
      if(confirm("새 링크를 만들면 이전 링크는 만료됩니다. 현재 참여자는 유지됩니다. 새로 만들까요?")){
        h.send("renewInvite");
      }
    }}><span><RefreshCw size={15}/>링크 재발급</span></button>}
    {r.invite && (result==="manual" ? <input readOnly aria-label="초대 링크" value={link} onFocus={e=>e.target.select()}/> :
      <small role="status">{result}</small>)}
  </div>;
}
export function Together({ h }: { h: Hub }) {
  const [name, nick] = useState(sessionStorage.getItem("room-nick") || ""),
    [title, titleSet] = useState(""),
    [privateRoom, hide] = useState(false);
  function join(id?: string, invite?: string) {
    sessionStorage.setItem("room-nick", name.trim());
    h.warn("");
    h.send(id ? "join" : "create", { id, name, title, invite, privateRoom });
  }
  const r = h.room;
  return (
    <div className="together">
      <div className="roomhead">
        <h2>
          <Users />
          {r?.title || "함께 듣기"}
        </h2>
        <small className={h.connected ? "connected" : ""}>
          {h.connected ? "연결됨" : "연결 중…"}
        </small>
        {r && (
          <button disabled={!h.connected} onClick={() => h.send("leave")}>
            <span>
              <LogOut />
              나가기
            </span>
          </button>
        )}
      </div>
      {h.invitation && !h.resume && (
        <div className="glass inviteCard">
          <strong>{h.invitation==="invalid" ? "올바르지 않은 초대 링크예요." : r ? "다른 방의 초대가 도착했어요. 현재 방에서 나가면 참여할 수 있어요." : "음악방에 초대받았어요"}</strong>
          {!r && h.invitation!=="invalid" && <p>아래에 닉네임을 입력하고 초대받은 방에 입장하세요.</p>}
          <button onClick={h.clearInvite}><span>초대 닫기</span></button>
        </div>
      )}
      {h.error && (
        <button className="roomError" onClick={() => h.warn("")} role="alert">
          {h.error} ×
        </button>
      )}
      {r ? (
        <>
        <InviteTools h={h} r={r}/>
        <div className="roomgrid">
          <Shared h={h} r={r} />
          <Conversation h={h} r={r} />
          <Queue h={h} r={r} />
        </div>
        </>
      ) : h.resume ? (
        <p>방을 복구하는 중입니다.</p>
      ) : (
        <>
          <section className="glass lobby">
            <div>
              <Album d={{ id: -1, catalog: [], recent: [], playing: false }} />
              <h2>같은 음악, 같은 순간.</h2>
              <p>방에 입장한 뒤 듣기 시작을 누르면 공유 음악이 재생됩니다.</p>
            </div>
            <div>
              <label>
                닉네임
                <input
                  placeholder="방에서 사용할 이름"
                  value={name}
                  onChange={(e) => nick(e.target.value)}
                  maxLength={18}
                />
              </label>
              {h.invitation && h.invitation!=="invalid" ?
                <button className="solid" disabled={!name.trim()||!h.connected} onClick={()=>{
                  const [id,invite]=h.invitation.split(".");
                  join(id,invite);
                }}><span><Link2/>초대받은 방 입장</span></button> :
              <>
              <label>
                새 음악방
                <input
                  placeholder="음악방 이름"
                  value={title}
                  onChange={(e) => titleSet(e.target.value)}
                  maxLength={40}
                />
              </label>
              <button className="privateToggle" role="switch" aria-checked={privateRoom} onClick={()=>hide(!privateRoom)}>
                <span><LockKeyhole size={16}/>비공개 방<i/></span>
              </button>
              <p className="privateHint">{privateRoom?"초대 링크가 있는 사람만 입장할 수 있어요.":"열린 음악방 목록에 표시돼요."}</p>
              <button
                className="solid"
                disabled={!name.trim() || !title.trim() || !h.connected}
                onClick={() => join()}
              >
                <span>
                  <Plus />방 만들기
                </span>
              </button>
              </>}
            </div>
          </section>
          <h3>열린 음악방 · {h.list.length}</h3>
          <div className="available">
            {h.list.map((x) => (
              <button
                className="glass"
                key={x.id}
                disabled={!name.trim() || !h.connected}
                onClick={() => join(x.id)}
              >
                <span>
                  <Users />
                  {x.title}
                  <small>{x.count}명 · 입장</small>
                </span>
              </button>
            ))}
          </div>
          {!h.list.length ? (
            <p>열린 방이 없습니다. 첫 음악방을 만들어 보세요.</p>
          ) : (
            !name.trim() && <p>닉네임을 입력하면 참여할 수 있습니다.</p>
          )}
        </>
      )}
    </div>
  );
}
type Props = { r: State; h: Hub };
function Shared({ h, r }: Props) {
  const [pos, set] = useState(0);
  const dragging = useRef(false);
  useEffect(() => {
    dragging.current = false;
  }, [r.token]);
  useEffect(() => {
    const update = () => {
      if (!dragging.current) set(stamp(r, h.offset.current));
    };
    update();
    const t = setInterval(update, 250);
    return () => clearInterval(t);
  }, [r, h.offset]);
  const item = r.queue[r.index],
    can = h.connected && (r.host === h.me || r.all);
  const id = item ? 0 : -1;
  const catalog: Song[] = [];
  if (item) catalog[id] = item;
  function choose(i: number) {
    h.send("choose", { index: i, url: r.queue[i].url });
  }
  return (
    <section className="glass shared">
      <Album
        d={{
          catalog,
          id,
          track: item,
          recent: h.heardToken === r.token ? [id] : [],
          playing: h.playing,
        }}
      />
      <div className="sharedInfo">
        <small>
          {!h.listening
            ? "개인 모드"
            : !h.connected
              ? "재연결 중"
              : h.playing
                ? "함께 듣는 중"
                : r.playing
                  ? "버퍼링 중"
                  : "재생 대기 중"}
        </small>
        <h3>{item?.name || "공유할 곡을 추가하세요"}</h3>
        <p>{item?.artist || "아래 공유 재생목록에서 선택하세요."}</p>
        <button
          className="solid listenNow"
          disabled={!h.connected && !h.listening}
          onClick={h.listening ? h.stop : h.start}
        >
          <span>
            <Headphones />
            {h.listening ? "듣기 중지" : "듣기 시작"}
          </span>
        </button>
      </div>
      <div className="transport">
        <button
          disabled={!can || r.index <= 0}
          aria-label="공유 이전 곡"
          onClick={() => choose(r.index - 1)}
        >
          <span>
            <SkipBack />
          </span>
        </button>
        <button
          disabled={!can || !item}
          aria-label={r.playing ? "공유 일시정지" : "공유 재생"}
          onClick={() => h.send(r.playing ? "pause" : "play")}
        >
          <span>{r.playing ? <Pause /> : <Play />}</span>
        </button>
        <button
          disabled={!can || !item || r.index === r.queue.length - 1}
          aria-label="공유 다음 곡"
          onClick={() => choose(r.index + 1)}
        >
          <span>
            <SkipForward />
          </span>
        </button>
        <small>{time(pos / 1000)}</small>
        <input
          type="range"
          aria-label="공유 재생 위치"
          min={0}
          max={item?.duration || 1}
          step={100}
          value={pos}
          disabled={!can || !item}
          onChange={(e) => set(+e.target.value)}
          onPointerDown={() => (dragging.current = true)}
          onPointerCancel={() => (dragging.current = false)}
          onPointerUp={(e) => {
            if (dragging.current)
              h.send("seek", { pos: +e.currentTarget.value });
            dragging.current = false;
          }}
          onKeyUp={(e) => {
            if (/^(Arrow|Page|End|Home)/.test(e.key))
              h.send("seek", { pos: +e.currentTarget.value });
          }}
        />
        <small>{time((item?.duration || 0) / 1000)}</small>
      </div>
    </section>
  );
}
function Conversation({ h, r }: Props) {
  const box = useRef<HTMLDivElement>(null);
  const dialog=useRef<HTMLDialogElement>(null);
  const [target,choose]=useState<{id:string;name:string;ref?:string;text?:string}>();
  const [reason,selectReason]=useState("");
  const person=r.members.find(x=>x.id===target?.id);
  function open(value:NonNullable<typeof target>){
    choose(value);
    selectReason("");
    dialog.current?.showModal();
  }
  function submit(op:"kick"|"report"|"block"){
    if(!target)return;
    if(op==="kick"&&!confirm(target.name+"님을 내보낼까요? 이 방이 끝날 때까지 같은 계정이나 게스트 식별 정보로 다시 들어올 수 없어요."))return;
    h.warn("");
    if(h.send(op,{target:target.id,ref:target.ref,reason,enabled:!person?.blocked}))dialog.current?.close();
  }
  useEffect(() => {
    const el = box.current!;
    el.scrollTop = el.scrollHeight;
  }, [r.messages.at(-1)?.at]);
  return (
    <section className="glass conversation">
      <h3>
        참여자 {r.members.length}
        <button
          disabled={r.host !== h.me || !h.connected}
          aria-label="재생 권한 변경"
          onClick={() => h.send("control", { all: !r.all })}
        >
          <span>{r.all ? "모두 제어" : "방장만 제어"}</span>
        </button>
      </h3>
      <div className="members">
        {r.members.map((m) => (
          <span key={m.id}>
            {r.host === m.id && <Crown />}
            {m.id===h.me ? m.name+" (나)" :
              <button className="memberTools" aria-label={m.name+" 참여자 관리"} onClick={()=>open(m)}>
                {m.name}{m.blocked?" · 차단됨":""}<Ellipsis/>
              </button>}
            {!m.online && " · 재연결"}
          </span>
        ))}
      </div>
      <div className="log" role="log" ref={box}>
        {!r.messages.length && <p>첫 메시지를 보내 보세요.</p>}
        {r.messages.map((msg, i) => (
          <div key={msg.at + ":" + i}>
            <b>{msg.name}</b>
            {msg.id!==h.me && msg.ref &&
              <button className="reportMessage" aria-label={msg.name+" 메시지 신고"} onClick={()=>open(msg)}><Flag size={14}/></button>}
            <small>
              {new Date(msg.at).toLocaleTimeString("ko-KR", {
                hour: "2-digit",
                minute: "2-digit",
              })}
            </small>
            <div>{msg.text}</div>
          </div>
        ))}
      </div>
      <dialog ref={dialog} className="safetySheet" aria-label="참여자 관리" onClick={e=>{if(e.target===dialog.current)dialog.current.close()}}>
        <h3>{target?.name}</h3>
        {target?.text && <blockquote>{target.text}</blockquote>}
        {person && !target?.ref && <>
          <button onClick={()=>submit("block")} disabled={!h.connected}><span><Ban/>{person.blocked?"채팅 차단 해제":"채팅 차단"}</span></button>
          <p>내 화면에서 이 참여자의 이전 채팅과 새 채팅을 숨겨요. 이름을 다시 눌러 해제할 수 있어요.</p>
          {r.host===h.me && <button className="kick" disabled={!h.connected} onClick={()=>submit("kick")}><span><UserMinus/>강퇴</span></button>}
        </>}
        <label>신고 사유
          <select aria-label="신고 사유" value={reason} onChange={e=>selectReason(e.target.value)}>
            <option value="">사유를 선택하세요</option>
            {["욕설·괴롭힘","스팸·광고","부적절한 콘텐츠","기타"].map(x=><option key={x}>{x}</option>)}
          </select>
        </label>
        <p>관리자에게 방 이름, 대상 참여자 정보, 신고 사유{target?.ref?"와 선택한 메시지":""}를 보냅니다.</p>
        <button className="solid" disabled={!h.connected||!reason} onClick={()=>submit("report")}><span><Flag/>신고 접수</span></button>
        <button onClick={()=>dialog.current?.close()}><span>닫기</span></button>
      </dialog>
      <div className="compose">
        <textarea
          aria-label="채팅"
          placeholder="메시지 입력"
          value={h.draft}
          readOnly={h.pending}
          onChange={(e) => h.write(e.target.value)}
          onKeyDown={(e) => {
            if (
              e.key === "Enter" &&
              !e.shiftKey &&
              !e.nativeEvent.isComposing
            ) {
              e.preventDefault();
              h.chat();
            }
          }}
        />
        <button
          disabled={!h.connected || h.pending || !h.draft.trim()}
          onClick={h.chat}
          aria-label="보내기"
        >
          <span>
            <Send />
          </span>
        </button>
      </div>
    </section>
  );
}
function Queue({ h, r }: Props) {
  const {data, error} = useCollection();
  const [source, setSource] = useState("search");
  const [list, setList] = useState("");
  const [pending, setPending] = useState("");
  const [notice, setNotice] = useState("");
  const folder = data.lists.find(f=>f.id===list) ?? data.lists[0];
  const saved = source==="likes" ? data.likes : folder?.songs ?? [];
  const shared = saved.filter(x=>/^\/api\/stream\/[a-z0-9]+$/i.test(x.url));
  const currentRoom = useRef(r.id);
  currentRoom.current = r.id;
  useEffect(()=>()=>{currentRoom.current=""},[]);
  async function addSaved(x: Song){
    setPending(x.url);
    setNotice("");
    try {
      const res=await fetch("/api/room-track/"+x.url.split("/").pop(),{
        method:"POST",headers:{"X-SyncMusic":"web"}
      });
      if(!res.ok) throw Error();
      if(currentRoom.current===r.id) h.send("add",{url:x.url});
    } catch {setNotice("이 곡을 불러오지 못했어요. 잠시 후 다시 시도하세요.")}
    finally {setPending("")}
  }
  const s = useSearch(),
    [q, type] = useState(""),
    [show, toggle] = useState(!r.queue.length);
  const can = h.connected && (r.host === h.me || r.all);
  return (
    <section className="glass communal">
      <h3>
        <ListMusic />
        공유 재생목록 · {r.queue.length}
        <button onClick={() => toggle(!show)}>
          <span>
            <Plus />
            {show ? "닫기" : "곡 추가"}
          </span>
        </button>
      </h3>
      {show && (
        <div className="addShared">
          <div className="songSources">
            {["검색","좋아요","플레이리스트"].map((label,i)=>{
              const value=["search","likes","lists"][i];
              return <button key={value} aria-pressed={source===value} onClick={()=>{setSource(value);setNotice("")}}>{label}</button>
            })}
          </div>
          {source!=="search" ? <>
            {source==="lists" && folder && <select aria-label="플레이리스트 선택" value={folder.id} onChange={e=>setList(e.target.value)}>
              {data.lists.map(f=><option key={f.id} value={f.id}>{f.name}</option>)}
            </select>}
            <small role="status">{notice || error || (saved.length!==shared.length ? "개인 파일은 공유할 수 없어 공개 곡만 표시해요." : !shared.length ? "저장한 곡이 없어요." : "곡을 누르면 공유 재생목록에 추가돼요.")}</small>
            {shared.map(x=>{
              const added=r.queue.some(y=>y.url===x.url);
              return <button className="candidate" key={x.url} disabled={!!pending||added||!h.connected} onClick={()=>addSaved(x)}>
                <span>{added?"추가됨":pending===x.url?"확인 중…":<Plus/>} {x.name} · {x.artist}</span>
              </button>
            })}
          </> : <>
          <div>
            <input
              placeholder="Audius 곡 검색"
              aria-label="공유 곡 검색"
              value={q}
              onChange={(e) => type(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter" && !e.nativeEvent.isComposing)
                  s.search(q);
              }}
            />
            <button disabled={!q.trim() || s.busy} onClick={() => s.search(q)}>
              <span>
                <Search />
                검색
              </span>
            </button>
          </div>
          <small>
            {s.busy
              ? "검색 중…"
              : s.status ||
                (!s.query
                  ? "Audius에서 함께 들을 음악을 검색하세요."
                  : "공개 검색 결과")}
          </small>
          {s.results.map((x) => (
            <button
              className="candidate"
              key={x.url}
              disabled={!h.connected || r.queue.some((y) => y.url === x.url)}
              onClick={() => h.send("add", { url: x.url })}
            >
              <span>
                <Plus />
                {x.name}
                {"artist" in x ? " · " + x.artist : ""}
              </span>
            </button>
          ))}
          </> }
        </div>
      )}
      {r.queue.map((item, i) => {
        const args = { url: item.url, index: i };
        return (
          <div key={item.url} className="sharedRow" data-active={i === r.index}>
            <button disabled={!can} onClick={() => h.send("choose", args)}>
              <span>
                <Thumb song={item} />
                <div>
                  {item.name}
                  <small>{item.artist}</small>
                </div>
                {i === r.index && r.playing ? <Volume2 /> : <Play />}
              </span>
            </button>
            {can && (
              <Pop label={item.name + " 관리"} trigger={<Ellipsis />}>
                <button
                  disabled={!i}
                  onClick={() => h.send("move", { ...args, to: i - 1 })}
                >
                  <span>
                    <ArrowUp />
                    위로 이동
                  </span>
                </button>
                <button
                  disabled={i === r.queue.length - 1}
                  onClick={() => h.send("move", { ...args, to: i + 1 })}
                >
                  <span>
                    <ArrowDown />
                    아래로 이동
                  </span>
                </button>
                <button
                  className="danger"
                  onClick={() => h.send("remove", args)}
                >
                  <span>
                    <Trash2 />
                    목록에서 제거
                  </span>
                </button>
              </Pop>
            )}
          </div>
        );
      })}
    </section>
  );
}
