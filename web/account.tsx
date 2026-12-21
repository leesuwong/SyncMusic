import {LegalLinks} from "./Legal";
import { Install } from "./Install";
import { useState, useEffect, useRef, type FormEvent } from "react";
import {
  LogIn,
  LogOut,
  Mail,
  ShieldCheck,
  Eye,
  EyeOff,
  ArrowRight,
  UserRound,
  RefreshCw,
  ChevronLeft,
  Check,
} from "lucide-react";
import { Button } from "./Pop";
import { Album } from "./vinyl";
import "./account.css";
export type Mode = "LOGIN" | "REGISTER" | "RESET" | "ENROLL" | "PROFILE";
type Status = {
  profile: null | { nickname: string; username: string; verified: boolean };
  mailConfigured: boolean;
};
type Reply = Status & {
  ok: boolean;
  message: string;
  challenge: string;
  grant: string;
  retryAt: number;
  expiresAt: number;
};
const names = {
  LOGIN: "로그인",
  REGISTER: "회원가입",
  RESET: "비밀번호 재설정",
  ENROLL: "이메일 인증",
  PROFILE: "내 계정",
};
export async function call(route: string, body?: object) {
  const r = await fetch("/api/auth" + route, {
    cache: "no-store",
    method: body ? "POST" : "GET",
    headers: { "X-SyncMusic": "web", "Content-Type": "application/json" },
    body: JSON.stringify(body),
    signal: AbortSignal.timeout(25000),
  });
  const json = (await r.json().catch(() => ({}))) as Reply;
  if (!r.ok || json.ok === false)
    throw Error(
      r.status === 429
        ? "요청이 많습니다. 1분 후 다시 시도하세요."
        : r.status === 503
          ? "지금은 인증 메일을 보낼 수 없어요. 잠시 후 다시 시도해 주세요."
          : json.message ||
            "요청을 처리하지 못했습니다. 잠시 후 다시 시도하세요.",
    );
  return json;
}
export function useAccount() {
  const [status, set] = useState<Status>(),
    [mode, show] = useState<Mode>("LOGIN"),
    [offline, lost] = useState(false);
  const last = useRef<string | undefined>(undefined);
  function enter(data: Status) {
    last.current = data.profile?.username || "";
    history.replaceState(null, "", "/");
    set({ profile: data.profile, mailConfigured: data.mailConfigured });
    lost(false);
  }
  async function check() {
    try {
      const data = await call("");
      const next = data.profile?.username || "";
      if (last.current !== undefined && next !== last.current) {
        sessionStorage.removeItem("sync-room");
        location.reload();
        return;
      }
      last.current = next;
      set(data);
      lost(false);
    } catch {
      lost(true);
    }
  }
  useEffect(() => {
    check();
    const t = setInterval(check, 60000);
    window.addEventListener("focus", check);
    return () => {
      clearInterval(t);
      window.removeEventListener("focus", check);
    };
  }, []);
  return { mode, status, show, offline, check, enter };
}
async function spinIn(panel: HTMLElement | null) {
  const disc = panel?.querySelector<HTMLElement>(".identity .record");
  if (
    !panel ||
    !disc ||
    !disc.animate ||
    matchMedia("(prefers-reduced-motion: reduce)").matches
  )
    return;
  try {
    if (
      JSON.parse(localStorage.getItem("syncmusic.guest.preferences") || "{}")
        ?.animations === false
    )
      return;
  } catch {
    /* Storage may be unavailable. */
  }
  const box = disc.getBoundingClientRect();
  const x = (innerWidth - box.width) / 2 - box.left;
  const y = (innerHeight - box.height) / 2 - box.top;
  panel.inert = true;
  panel.classList.add("entering");
  const duration = 880;
  const frame = (
    offset: number,
    distance: number,
    angle: number,
    size: number,
    opacity = 1,
  ) => ({
    offset,
    opacity,
    transform:
      "translate(" +
      x * distance +
      "px," +
      y * distance +
      "px) rotate(" +
      angle +
      "deg) scale(" +
      size +
      ")",
  });
  const spin = disc.animate(
    [
      frame(0, 0, 0, 1),
      frame(0.18, 0.045, 33, 1.08),
      frame(0.4, 0.39, 175, 0.96),
      frame(0.62, 0.82, 430, 0.68),
      frame(0.8, 0.98, 710, 0.29),
      frame(0.94, 1, 967, 0.06, 0.8),
      frame(1, 1, 1080, 0.001, 0),
    ],
    { duration, fill: "forwards" },
  );
  await Promise.race([
    spin.finished.catch(() => {}),
    new Promise((resolve) => setTimeout(resolve, duration + 120)),
  ]);
}
type Account = ReturnType<typeof useAccount>;
export function AccountView({ a, leave }: { a: Account; leave: () => void }) {
  const panel = useRef<HTMLElement>(null);
  const mode = a.mode,
    p = a.status?.profile,
    login = mode === "LOGIN",
    profile = mode === "PROFILE",
    register = mode === "REGISTER",
    enroll = mode === "ENROLL";
  const [user, id] = useState(p?.username || ""),
    [email, mail] = useState(""),
    [nick, nickname] = useState(""),
    [password, pass] = useState(""),
    [confirm, repeat] = useState(""),
    [code, otp] = useState("");
  const [visible, view] = useState(false),
    [remember, keep] = useState(false),
    [busy, lock] = useState(false),
    [error, warn] = useState(""),
    [note, say] = useState("");
  const [agreed,agree]=useState(false),[read,ack]=useState(false);
  const [challenge, setCode] = useState(""),
    [grant, allow] = useState(""),
    [retry, after] = useState(0),
    [now, tick] = useState(Date.now());
  const waiting = Math.max(0, Math.ceil((retry - now) / 1000));
  useEffect(() => {
    if (!retry) return;
    const t = setInterval(() => tick(Date.now()), 1000);
    return () => clearInterval(t);
  }, [retry]);
  const step = grant ? "FINISH" : challenge ? "VERIFY" : "REQUEST";
  function change(m: Mode) {
    warn("");
    pass("");
    repeat("");
    otp("");
    view(false);
    say("");
    setCode("");
    allow("");
    after(0);
    agree(false);ack(false);
    a.show(m);
  }
  async function submit(e?: FormEvent, again = false) {
    e?.preventDefault();
    if (busy) return;
    lock(true);
    warn("");
    say("");
    try {
      if (login || profile) {
        const result = await call(
          profile ? "/logout" : "/login",
          profile ? {} : { username: user.trim(), password, remember },
        );
        leave();
        sessionStorage.removeItem("sync-room");
        sessionStorage.removeItem("room-nick");
        sessionStorage.removeItem("smGuest");
        if (login && panel.current?.closest(".entry")) {
          pass("");
          await spinIn(panel.current);
          a.enter(result);
        } else location.replace("/");
        return;
      }
      const action = again ? "REQUEST" : step;
      if (action === "FINISH" && !enroll && password !== confirm)
        throw Error("비밀번호가 일치하지 않습니다.");
      const out = await call("/email", {
        action,
        termsVersion:register&&agreed?"review-2026-12-16":undefined,privacyRead:register&&read,
        purpose: mode,
        username: user.trim(),
        email: email.trim(),
        nickname: nick.trim(),
        password:
          action === "FINISH" || (enroll && action === "REQUEST")
            ? password
            : undefined,
        code,
        challenge,
        grant,
      });
      if (action === "REQUEST") {
        setCode(out.challenge);
        after(out.retryAt);
        otp("");
        pass("");
        say(out.message);
      } else if (action === "VERIFY") {
        allow(out.grant);
        otp("");
        say("인증되었습니다. 2분 안에 완료해 주세요.");
      } else if (enroll) {
        await a.check();
        change("PROFILE");
        say("이메일 인증을 완료했습니다.");
      } else {
        change("LOGIN");
        say(
          register
            ? "가입 요청을 처리했습니다. 이미 사용 중인 아이디라면 기존 계정으로 로그인하세요."
            : "비밀번호를 변경했습니다. 다시 로그인하세요.",
        );
      }
    } catch (err) {
      warn(
        err instanceof Error && err.name === "Error"
          ? err.message
          : "연결을 확인하고 다시 시도하세요.",
      );
    } finally {
      lock(false);
    }
  }
  const secret = (label: string) => (
    <label>
      {label}
      <div className="secret">
        <input
          required
          type={visible ? "text" : "password"}
          aria-label={label}
          minLength={login || enroll ? 1 : 8}
          maxLength={128}
          autoComplete={login || enroll ? "current-password" : "new-password"}
          value={password}
          onChange={(e) => pass(e.target.value)}
          placeholder={login || enroll ? "비밀번호 입력" : "비밀번호 8자 이상"}
        />
        <button
          type="button"
          aria-label={visible ? "비밀번호 숨기기" : "비밀번호 보기"}
          onClick={() => view(!visible)}
        >
          {visible ? <EyeOff /> : <Eye />}
        </button>
      </div>
    </label>
  );
  const disabled = !login && !profile && !a.status?.mailConfigured;
  return (
    <section ref={panel} className="glass account">
      <div className="identity">
        <Album d={{ id: -1, catalog: [], recent: [], playing: false }} />
        <h2>같은 음악, 같은 순간.</h2>
        <p>SyncMusic</p>
      </div>
      <form className="authform" onSubmit={(e) => submit(e)}>
        <h2>{names[mode]}</h2>
        {a.offline ? (
          <Button type="button" onClick={a.check}>
            <RefreshCw />
            서버 다시 연결
          </Button>
        ) : profile && p ? (
          <>
            <div className="who">
              <UserRound />
              <div>
                {p.nickname}
                <small>{p.username}</small>
              </div>
            </div>
            <p>
              {p.verified
                ? "이메일 인증 완료"
                : "이메일을 인증하면 비밀번호를 재설정할 수 있습니다."}
            </p>
            {!p.verified && (
              <Button
                type="button"
                onClick={() => {
                  id(p.username);
                  change("ENROLL");
                }}
              >
                <Mail />
                이메일 인증
              </Button>
            )}
            <Button className="full" busy={busy} type="submit">
              <LogOut />
              로그아웃
            </Button>
          </>
        ) : (
          <>
            {disabled && (
              <p className="setup">
                지금은 인증 메일을 보낼 수 없어 이 기능을 이용할 수 없어요.
              </p>
            )}
            {step === "REQUEST" && (
              <>
                {!enroll && (
                  <label>
                    아이디
                    <input
                      name="username"
                      required
                      autoComplete="username"
                      pattern="[a-zA-Z0-9_.\-]{3,32}"
                      title="영문, 숫자, 밑줄, 점, 하이픈 3~32자"
                      placeholder="아이디 입력"
                      value={user}
                      onChange={(e) => id(e.target.value)}
                      maxLength={32}
                    />
                  </label>
                )}
                {!login && (
                  <label>
                    이메일
                    <input
                      required
                      autoComplete="email"
                      type="email"
                      value={email}
                      placeholder="인증 메일을 받을 주소"
                      onChange={(e) => mail(e.target.value)}
                      maxLength={254}
                    />
                  </label>
                )}
                {(login || enroll) && secret("비밀번호")}
                {login && (
                  <div className="options">
                    <label>
                      <input
                        type="checkbox"
                        checked={remember}
                        onChange={(e) => keep(e.target.checked)}
                      />
                      로그인 유지
                    </label>
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() => change("RESET")}
                    >
                      비밀번호 찾기
                    </button>
                  </div>
                )}
              </>
            )}
            {step === "VERIFY" && (
              <>
                <label>
                  인증번호
                  <input
                    type="text"
                    inputMode="numeric"
                    autoComplete="one-time-code"
                    pattern="[0-9]{6}"
                    maxLength={6}
                    value={code}
                    onChange={(e) => otp(e.target.value.replace(/[^0-9]/g, ""))}
                    required
                    placeholder="6자리 숫자"
                  />
                </label>
                <div className="options">
                  <small>5분 동안 유효합니다.</small>
                  <button
                    type="button"
                    disabled={busy || waiting > 0}
                    onClick={() => submit(undefined, true)}
                  >
                    재발송 {waiting > 0 ? waiting + "초" : ""}
                  </button>
                </div>
              </>
            )}
            {step === "FINISH" && (
              <>
                {register && (
                  <label>
                    닉네임
                    <input
                      required
                      autoComplete="nickname"
                      placeholder="1~24자"
                      value={nick}
                      onChange={(e) => nickname(e.target.value)}
                      maxLength={24}
                    />
                  </label>
                )}
                {!enroll && (
                  <>
                    {secret("새 비밀번호")}
                    <label>
                      비밀번호 확인
                      <input
                        required
                        autoComplete="new-password"
                        type={visible ? "text" : "password"}
                        value={confirm}
                        onChange={(e) => repeat(e.target.value)}
                        placeholder="비밀번호 다시 입력"
                        maxLength={128}
                      />
                    </label>
                  </>
                )}
              </>
            )}
            {register && <>
              <div className="consent">
              <label><input required type="checkbox" checked={agreed} onChange={e=>agree(e.target.checked)}/>이용약관에 동의합니다.</label><a href="/legal.html#terms" target="_blank" rel="noopener" aria-label="이용약관 보기">보기</a>
              <label><input required type="checkbox" checked={read} onChange={e=>ack(e.target.checked)}/>개인정보처리방침을 확인했습니다.</label><a href="/legal.html#privacy" target="_blank" rel="noopener" aria-label="개인정보처리방침 보기">보기</a>
              <small>베타 서비스 약관과 개인정보처리방침은 검토 중입니다.</small></div>
            </>}
            <Button
              type="submit"
              className="full"
              busy={busy}
              disabled={disabled || (register && (!agreed || !read)) || (!login && step === "REQUEST" && !!waiting)}
            >
              {login
                ? "로그인"
                : step === "REQUEST"
                  ? "인증번호 받기"
                  : step === "VERIFY"
                    ? "인증번호 확인"
                    : register
                      ? "가입 완료"
                      : enroll
                        ? "인증 완료"
                        : "비밀번호 변경"}
              <ArrowRight />
            </Button>
            {login ? (
              <Button
                type="button"
                className="alternate"
                disabled={busy}
                onClick={() => change("REGISTER")}
              >
                회원가입
              </Button>
            ) : (
              <Button
                type="button"
                className="alternate"
                disabled={busy}
                onClick={() => change(enroll ? "PROFILE" : "LOGIN")}
              >
                <ChevronLeft />
                {enroll ? "내 계정" : "로그인으로 돌아가기"}
              </Button>
            )}
            {login && (
              <small>
                {a.status?.mailConfigured
                  ? "게스트 기록과 회원 보관함은 별도로 유지됩니다."
                  : "지금은 기존 계정 로그인과 게스트 이용만 가능해요. 가입과 비밀번호 재설정에는 이메일 인증이 필요해요."}
              </small>
            )}
          </>
        )}
        {error && (
          <p className="failure" role="alert">
            {error}
          </p>
        )}
        {note && <p role="status">{note}</p>}
        {login && (
          <Button
            type="button"
            className="guestEntry"
            disabled={busy}
            onClick={async () => {
              lock(true);
              await spinIn(panel.current);
              sessionStorage.setItem("smGuest", "yes");
              a.enter({
                profile: null,
                mailConfigured: !!a.status?.mailConfigured,
              });
            }}
          >
            {sessionStorage.getItem("smInvite") ? "게스트로 초대 열기" : "게스트로 계속하기"}
            <ArrowRight />
          </Button>
        )}
        {login && <><Install/><LegalLinks/></>}
      </form>
    </section>
  );
}
