import { useRef, useEffect, useState } from "react";
import type { useAccount } from "./account";
export const themes = [
  "Midnight",
  "Lavender",
  "Sunset",
  "Ocean",
  "Aurora",
  "Pearl",
];
export const defaults = {
  theme: "Pearl",
  animations: true,
  shuffle: false,
  repeat: 0,
  autoNext: true,
  rememberVolume: true,
  defaultVolume: 0.7,
  lastVolume: 0.7,
  rememberSong: false,
  rememberPosition: false,
  lastSong: "",
  lastPosition: 0,
  chat: true,
  membership: true,
  doNotDisturb: false,
};
export type Prefs = typeof defaults;
const localKey = "syncmusic.guest.preferences";
export function usePrefs(account: ReturnType<typeof useAccount>) {
  const [values, render] = useState(()=>({...defaults,theme:localStorage.getItem("sm-signature-mode")==="dark"?"Midnight":"Pearl"})),
    [volume, level] = useState(0.7),
    [state, status] = useState("불러오는 중"),
    [ready, enable] = useState(false);
  const username = account.status?.profile?.username;
  const active = useRef(defaults),
    writing = useRef(false),
    delta = useRef<Partial<Prefs>>({}),
    timer = useRef(0);
  async function load() {
    if (!account.status) return;
    try {
      let data;
      if (username) {
        const r = await fetch("/api/settings", { cache: "no-store" });
        if (!r.ok) throw Error();
        data = await r.json();
      } else
        data = JSON.parse(localStorage.getItem(localKey) || "null") ?? {
          theme: localStorage.getItem("glass") || "Pearl",
        };
      const init = { ...defaults, ...data };
      init.theme = themes.includes(init.theme) && init.theme!=="Pearl" ? "Midnight" : "Pearl";
      active.current = init;
      render(init);
      localStorage.setItem("sm-signature-mode",init.theme==="Pearl"?"light":"dark");
      level(init.rememberVolume ? init.lastVolume : init.defaultVolume);
      enable(true);
      status(username ? "계정에 저장됨" : "이 브라우저에 저장됨");
    } catch {
      status("설정을 불러오지 못했습니다");
    }
  }
  useEffect(() => {
    load();
  }, [username, !!account.status]);
  async function flush() {
    if (writing.current || !Object.keys(delta.current).length) return;
    const body = delta.current;
    delta.current = {};
    writing.current = true;
    try {
      if (!username) {
        localStorage.setItem(localKey, JSON.stringify(active.current));
        localStorage.setItem("glass", active.current.theme);
      } else {
        const r = await fetch("/api/settings", {
          method: "POST",
          headers: { "Content-Type": "application/json", "X-SyncMusic": "web" },
          body: JSON.stringify(body),
          keepalive: true,
        });
        if (!r.ok) throw Error();
      }
      status(username ? "계정에 저장됨" : "이 브라우저에 저장됨");
    } catch {
      delta.current = { ...body, ...delta.current };
      status("저장 실패");
      return;
    } finally {
      writing.current = false;
    }
    if (Object.keys(delta.current).length) flush();
  }
  function change(patch: Partial<Prefs>, slow = false) {
    if (!ready) return;
    const next = { ...active.current, ...patch };
    if (!next.rememberSong) {
      patch.lastSong = "";
      patch.lastPosition = 0;
      patch.rememberPosition = false;
    } else if (!next.rememberPosition) patch.lastPosition = 0;
    if (
      !Object.entries(patch).some(
        ([k, v]) => active.current[k as keyof Prefs] !== v,
      )
    )
      return;
    active.current = { ...active.current, ...patch };
    render(active.current);
    if(patch.theme)localStorage.setItem("sm-signature-mode",patch.theme==="Pearl"?"light":"dark");
    delta.current = { ...delta.current, ...patch };
    status("저장 중…");
    clearTimeout(timer.current);
    if (slow) timer.current = window.setTimeout(flush, 250);
    else flush();
  }
  function setVolume(n: number) {
    level(n);
    if (active.current.rememberVolume) change({ lastVolume: n }, true);
  }
  useEffect(() => {
    function exit() {
      flush();
    }
    window.addEventListener("pagehide", exit);
    return () => window.removeEventListener("pagehide", exit);
  }, [username]);
  return {
    values,
    volume,
    setVolume,
    state,
    ready,
    change,
    active,
    retry: ready ? flush : load,
  };
}
export type Settings = ReturnType<typeof usePrefs>;
export function fromJava(text: string) {
  const patch: Partial<Prefs> = {};
  for (const line of text.split(/\r?\n/)) {
    const [k, v] = line.trim().split(/\s*[=:]\s*/, 2);
    if (!Object.hasOwn(defaults, k) || !v) continue;
    const key = k as keyof Prefs;
    if (typeof defaults[key] === "boolean" && /^(true|false)$/i.test(v))
      Object.assign(patch, { [key]: v === "true" });
    if (k === "theme") {
      const theme = themes.find((x) => x.toUpperCase() === v.toUpperCase());
      if (theme) patch.theme = theme==="Pearl"?"Pearl":"Midnight";
    }
    if (k === "repeat" && ["OFF", "ALL", "ONE"].includes(v))
      patch.repeat = ["OFF", "ALL", "ONE"].indexOf(v);
    if ((k === "defaultVolume" || k === "lastVolume") && +v >= 0 && +v <= 1)
      patch[k] = +v;
  }
  if (!Object.keys(patch).length) throw Error();
  return patch;
}
