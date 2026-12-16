import { useEffect, useId, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { Download, X } from "lucide-react";
import "./install.css";

type Prompt = Event & {
  prompt(): Promise<void>;
  userChoice: Promise<{outcome:"accepted"|"dismissed"}>;
};
const standalone = matchMedia("(display-mode: standalone)");
const apple = /iPhone|iPad|iPod/.test(navigator.userAgent) ||
  (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1);
let installed = standalone.matches || !!(navigator as Navigator & {standalone?:boolean}).standalone;
let pending: Prompt | undefined;
const update = () => window.dispatchEvent(new Event("sm-install-change"));
window.addEventListener("beforeinstallprompt", event => {
  event.preventDefault();
  pending = event as Prompt;
  update();
});
window.addEventListener("appinstalled", () => {
  installed = true;
  pending = undefined;
  update();
});
if (import.meta.env.PROD && "serviceWorker" in navigator && window.isSecureContext) {
  navigator.serviceWorker.register("/sw.js",{updateViaCache:"none"}).catch(() => {
    console.warn("오프라인 안내 화면을 준비하지 못했습니다.");
  });
}

export function Install({closeMenu}:{closeMenu?:()=>void}) {
  const heading=useId();
  const dialog = useRef<HTMLDialogElement>(null);
  const [, refresh] = useState(0);
  useEffect(() => {
    const changed=()=>refresh(n=>n+1);
    window.addEventListener("sm-install-change",changed);
    return ()=>window.removeEventListener("sm-install-change",changed);
  },[]);
  if(installed || !window.isSecureContext) return null;
  async function start(){
    closeMenu?.();
    const request = pending;
    if(request) {
      pending=undefined;
      update();
      dialog.current?.close();
      try {
        await request.prompt();
        await request.userChoice;
        return;
      } catch { /* Show manual steps when the browser rejects the prompt. */ }
    }
    if (!dialog.current?.open) dialog.current?.showModal();
  }
  return <>
    <button type="button" className="installApp" onClick={start}>
      <span><Download size={18}/>앱 설치</span>
    </button>
    {createPortal(<dialog className="installSheet" ref={dialog} aria-labelledby={heading}
      onClick={e=>{if(e.target===dialog.current)dialog.current.close()}}>
      <button type="button" className="installClose" aria-label="설치 안내 닫기" onClick={()=>dialog.current?.close()}><X size={20}/></button>
      <img src="/app-192.png" alt="" width="74" height="74"/>
      <h2 id={heading}>SyncMusic 설치</h2>
      {apple ? <ol><li>Safari에서 SyncMusic을 열고 <b>공유</b>를 눌러요.</li>
        <li><b>홈 화면에 추가</b>를 선택해요.</li>
        <li>‘웹 앱으로 열기’가 보이면 켜고 <b>추가</b>를 눌러요.</li></ol> :
        <ol><li>Chrome이나 Edge에서 SyncMusic을 열어요.</li>
        <li>주소창의 설치 아이콘이나 브라우저 메뉴에서 <b>앱 설치</b> 또는 <b>홈 화면에 추가</b>를 선택해요.</li>
        <li>확인 창에서 설치를 마무리해요.</li></ol>}
      <p>음악 재생과 함께 듣기에는 인터넷이 필요해요.</p>
      {pending && <button type="button" className="installNow" onClick={start}>지금 설치</button>}
    </dialog>,document.body)}
  </>;
}
