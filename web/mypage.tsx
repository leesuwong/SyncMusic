import {LegalLinks,Withdraw} from "./Legal";
import { MyMusic } from "./library";
import { useEffect, useState, useRef, type FormEvent } from "react";
import {
  ChevronRight,
  Palette,
  AudioLines,
  Heart,
  History,
  ListMusic,
  Music2,
  Settings2,
  UserRoundPen,
  KeyRound,
  Check,
  Upload,
  ShieldCheck,
  UserRound,
  ArrowRight,
  Bell,
  RotateCcw,
} from "lucide-react";
import { Rows, useCollection } from "./collection";
import { call, type useAccount } from "./account";
import { type Settings, defaults, themes, fromJava } from "./preferences";
import type { Deck } from "./vinyl";
import { Button } from "./Pop";
import "./mypage.css";
type Account = ReturnType<typeof useAccount>;
export function MyPage({
  a,
  d,
  go,
}: {
  a: Account;
  d: Deck;
  go: (i: number) => void;
}) {
  const p = a.status?.profile,
    { data } = useCollection();
  const [owner, setOwner] = useState("");
  useEffect(() => {
    setOwner("");
    if (!p?.verified) return;
    const controller = new AbortController();
    fetch("/api/admin/access", { signal: controller.signal })
      .then(res => res.ok ? res.json() : false)
      .then(ok => {
        if (ok === true && !controller.signal.aborted) setOwner(p.username);
      })
      .catch(() => {});
    return () => controller.abort();
  }, [p?.username, p?.verified]);
  const [tab, choose] = useState(0),
    [edit, mode] = useState(""),
    [name, setName] = useState(p?.nickname || ""),
    [msg, say] = useState(""),
    [busy, lock] = useState(false);
  const dialog = useRef<HTMLDialogElement>(null);
  function open(value: string) {
    mode(value);
    say("");
    setName(p?.nickname || "");
    dialog.current?.showModal();
  }
  async function save(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (busy) return;
    const form = new FormData(e.currentTarget);
    if (edit === "password" && form.get("next") !== form.get("confirm")) {
      say("새 비밀번호가 일치하지 않습니다.");
      return;
    }
    lock(true);
    say("");
    try {
      await call(
        "/" + edit,
        edit === "nickname"
          ? { nickname: name.trim() }
          : { current: form.get("current"), next: form.get("next") },
      );
      await a.check();
      dialog.current?.close();
      mode("");
      say(
        edit === "nickname"
          ? "닉네임을 저장했습니다."
          : "비밀번호를 변경했습니다. 다른 로그인 세션은 종료됐습니다.",
      );
    } catch (e) {
      say((e as Error).message);
    } finally {
      lock(false);
    }
  }
  const rows = tab === 1 ? data.likes : data.recent;
  return (
    <div className="mypage">
      <section className="glass person">
        <div className="portrait">
          {p ? Array.from(p.nickname)[0] : <UserRound />}
        </div>
        <div className="profiletext">
          <h2>{p?.nickname ?? "게스트"}</h2>
          {p ? (
            <small>
              @{p.username} ·{" "}
              {p.verified ? "이메일 인증 완료" : "이메일 미인증"}
            </small>
          ) : (
            <small>
              로그인하면 다른 브라우저에서도 내 보관함을 이용할 수 있어요.
            </small>
          )}
        </div>
        <div className="profileActions">
          {p && (
            <>
              <Button onClick={() => open("nickname")}>
                <UserRoundPen />
                닉네임 변경
              </Button>
              <Button onClick={() => open("password")}>
                <KeyRound />
                비밀번호 변경
              </Button>
            </>
          )}
          <Button
            onClick={() => {
              if (!p) {
                sessionStorage.removeItem("smGuest");
                location.assign("/login");
                return;
              }
              a.show("PROFILE");
              go(7);
            }}
          >
            <ShieldCheck />
            {p ? "계정 관리" : "로그인"}
          </Button>
          {p?.verified && owner === p.username && (
            <Button onClick={() => location.assign("/admin")}>
              <AudioLines />
              관리자 페이지
            </Button>
          )}
          <Button aria-label="설정 열기" onClick={() => go(6)}>
            <Settings2 />
          </Button>
        </div>
      </section>
      {!edit && msg && <p role="status">{msg}</p>}
      <div className="mytabs">
        {[ListMusic, Heart, History, Music2].map((Icon, i) => (
          <Button
            key={i}
            className="glass"
            aria-pressed={tab === i}
            onClick={() => choose(i)}
          >
            <Icon />
            {["재생목록", "좋아요", "최근 들은 음악", "내 음악"][i]}
            {i < 3 && <b>{[data.lists, data.likes, data.recent][i].length}</b>}
          </Button>
        ))}
      </div>
      {tab === 3 ? (
        <MyMusic d={d} member={!!p} />
      ) : (
        <section className="glass mylibrary">
          <h3>
            {["내 재생목록", "좋아요한 음악", "최근 들은 음악"][tab]}
            <Button onClick={() => go(tab + 3)}>
              전체 보기
              <ChevronRight />
            </Button>
          </h3>
          {tab === 0 ? (
            data.lists.length ? (
              data.lists.map((f) => (
                <div className="personalList" key={f.id}>
                  <ListMusic />
                  <div>
                    {f.name}
                    <small>{f.songs.length}곡</small>
                  </div>
                  <Button
                    disabled={!f.songs.length}
                    onClick={() => d.playList(f.songs)}
                  >
                    전체 재생
                  </Button>
                </div>
              ))
            ) : (
              <Button onClick={() => go(3)}>
                첫 재생목록 만들기
                <ArrowRight />
              </Button>
            )
          ) : rows.length ? (
            <Rows d={d} rows={rows.slice(0, 6)} />
          ) : (
            <p>
              {tab === 1
                ? "하트를 누른 음악이 여기에 표시됩니다."
                : "아직 재생한 음악이 없습니다."}
            </p>
          )}
        </section>
      )}
      <dialog
        className="editor accountedit"
        ref={dialog}
        onCancel={() => {
          mode("");
          say("");
        }}
      >
        {edit && (
          <form onSubmit={save}>
            <h2>{edit === "nickname" ? "닉네임 변경" : "비밀번호 변경"}</h2>
            {edit === "nickname" ? (
              <label>
                닉네임
                <input
                  required
                  maxLength={24}
                  value={name}
                  onChange={(e) => setName(e.target.value)}
                />
              </label>
            ) : (
              <>
                {["current", "next", "confirm"].map((x, i) => (
                  <label key={x}>
                    {["현재 비밀번호", "새 비밀번호", "새 비밀번호 확인"][i]}
                    <input
                      type="password"
                      required
                      minLength={i === 0 ? 1 : 8}
                      placeholder={i === 1 ? "비밀번호 8자 이상" : undefined}
                      maxLength={128}
                      autoComplete={
                        i === 0 ? "current-password" : "new-password"
                      }
                      name={x}
                    />
                  </label>
                ))}
                <small>
                  변경 후 현재 창은 로그인 상태를 유지하고 다른 세션은
                  종료됩니다.
                </small>
              </>
            )}
            {msg && <p role="alert">{msg}</p>}
            <Button className="primary" type="submit" busy={busy}>
              저장
            </Button>
            <Button
              disabled={busy}
              type="button"
              onClick={() => {
                dialog.current?.close();
                mode("");
                say("");
              }}
            >
              취소
            </Button>
          </form>
        )}
      </dialog>
    </div>
  );
}
export function Preferences({ s, guest }: { s: Settings; guest: boolean }) {
  const [tab, select] = useState(0),
    [note, say] = useState("");
  const { values: v, change } = s;
  const input = useRef<HTMLInputElement>(null);
  function toggle(
    k: keyof typeof defaults,
    label: string,
    desc: string,
    disabled = false,
  ) {
    return (
      <div className="prefline">
        <div>
          {label}
          <small>{desc}</small>
        </div>
        <button
          type="button"
          className="switch"
          role="switch"
          aria-label={label}
          aria-checked={!!v[k]}
          disabled={disabled}
          onClick={() => change({ [k]: !v[k] })}
        >
          <i />
        </button>
      </div>
    );
  }
  async function restore(file: File) {
    try {
      if (file.size > 65536) throw Error();
      const patch = fromJava(await file.text());
      change(patch);
      const next = { ...v, ...patch };
      s.setVolume(next.rememberVolume ? next.lastVolume : next.defaultVolume);
      say("호환되는 화면·재생·알림 설정을 적용했습니다.");
    } catch {
      say("JavaFX 설정 파일을 확인하세요.");
    }
  }
  return (
    <section className="glass preferences">
      <div className="prefstatus">
        <div>
          {guest ? "게스트 설정" : "내 설정"} <small>SyncMusic 3.0.0</small>
          <small role="status">{s.state}</small>
        </div>
        {(s.state.includes("실패") || s.state.includes("못했")) && (
          <Button onClick={s.retry}>다시 시도</Button>
        )}
      </div>
      <div className="prefnav">
        {[Palette, AudioLines, Bell].map((Icon, i) => (
          <Button key={i} aria-pressed={tab === i} onClick={() => select(i)}>
            <Icon />
            {["화면", "재생", "알림"][i]}
          </Button>
        ))}
      </div>
      <fieldset disabled={!s.ready}>
        {tab === 0 ? (
          <>
            <h3>화면 모드</h3>
            <div className="swatches">
              {["Pearl","Midnight"].map((t) => (
                <Button
                  className="swatch"
                  key={t}
                  aria-pressed={(v.theme === "Pearl") === (t === "Pearl")}
                  onClick={() => change({ theme: t })}
                >
                  <div data-theme={t}>
                    <i />
                    <i />
                    <i />
                  </div>
                  {t==="Pearl"?"라이트":"다크 · 미드나잇"} {(v.theme === "Pearl") === (t === "Pearl") && <Check />}
                </Button>
              ))}
            </div>
            {toggle(
              "animations",
              "애니메이션",
              "LP 회전과 화면 전환 효과를 사용합니다. 기기의 동작 줄이기 설정이 우선합니다.",
            )}
            <div className="prefline import">
              <input
                type="file"
                hidden
                ref={input}
                accept=".properties"
                onChange={(e) => {
                  const f = e.target.files?.[0];
                  if (f) restore(f);
                  e.target.value = "";
                }}
              />
              <Button onClick={() => input.current?.click()}>
                <Upload />
                JavaFX 설정 가져오기
              </Button>
              <Button
                onClick={() => {
                  change({ theme: defaults.theme, animations: true });
                  say("화면 설정을 초기화했습니다.");
                }}
              >
                <RotateCcw />
                화면 초기화
              </Button>
            </div>
            {note && <p role="status">{note}</p>}
          </>
        ) : tab === 1 ? (
          <>
            <div className="prefline">
              <div>
                기본 음량
                <small>마지막 음량 기억을 끄면 시작할 때 적용됩니다.</small>
              </div>
              <input
                aria-label="기본 음량"
                type="range"
                min="0"
                max="100"
                value={Math.round(v.defaultVolume * 100)}
                onChange={(e) =>
                  change({ defaultVolume: +e.target.value / 100 }, true)
                }
              />
              <b>{Math.round(v.defaultVolume * 100)}%</b>
            </div>
            {toggle(
              "rememberVolume",
              "마지막 음량 기억",
              "다음 접속 때 플레이어 음량을 복원합니다.",
            )}
            {toggle(
              "autoNext",
              "다음 곡 자동 재생",
              "개인 대기열에서 곡이 끝나면 다음 곡으로 넘어갑니다.",
            )}
            {toggle("shuffle", "셔플", "개인 대기열을 무작위로 재생합니다.")}
            <div className="prefline">
              <div>반복</div>
              <select
                aria-label="반복 설정"
                value={v.repeat}
                onChange={(e) => change({ repeat: +e.target.value })}
              >
                <option value="0">반복 안 함</option>
                <option value="1">전체 반복</option>
                <option value="2">한 곡 반복</option>
              </select>
            </div>
            {toggle(
              "rememberSong",
              "마지막 곡 기억",
              "공개 곡만 정지 상태로 복원합니다.",
            )}
            {toggle(
              "rememberPosition",
              "재생 위치 기억",
              "마지막으로 들은 지점부터 이어 들을 수 있습니다.",
              !v.rememberSong,
            )}
          </>
        ) : (
          <>
            {toggle(
              "doNotDisturb",
              "방해 금지",
              "음악방 알림을 일시적으로 끕니다. 오류 안내는 계속 표시됩니다.",
            )}
            {toggle(
              "chat",
              "새 채팅 알림",
              "다른 화면에 있을 때 새 메시지를 앱 안에서 알려줍니다.",
              v.doNotDisturb,
            )}
            {toggle(
              "membership",
              "입장·퇴장 알림",
              "참여자가 음악방에 들어오거나 나가면 표시합니다.",
              v.doNotDisturb,
            )}
          </>
        )}
      </fieldset>
      <div><LegalLinks/>{!guest && <Withdraw/>}</div>
    </section>
  );
}
