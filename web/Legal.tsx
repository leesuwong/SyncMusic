import {useRef,useState} from "react";
import {call} from "./account";
import "./legal.css";

export function LegalLinks(){
  return <nav className="legalLinks" aria-label="서비스 정책">
    <a target="_blank" rel="noopener" href="/legal.html#terms">이용약관</a>
    <a target="_blank" rel="noopener" href="/legal.html#privacy">개인정보처리방침</a>
    <span>검토본</span>
  </nav>
}

export function Withdraw(){
  const dialog=useRef<HTMLDialogElement>(null);
  const [error,setError]=useState(""),[busy,lock]=useState(false);
  return <>
    <button className="withdraw" type="button" onClick={()=>dialog.current?.showModal()}>회원 탈퇴</button>
    <dialog ref={dialog} className="withdrawBox" aria-labelledby="withdrawTitle"
      onCancel={e=>{if(busy)e.preventDefault()}}
      onClose={()=>{dialog.current?.querySelector("form")?.reset();setError("")}}>
      <form onSubmit={async e=>{
        e.preventDefault();
        if(busy)return;
        const f=new FormData(e.currentTarget);
        lock(true);setError("");
        try{
          await call("/withdraw",{current:f.get("current"),confirm:f.get("confirm")});
          for(const key of ["sync-room","room-nick","smGuest","smInvite"])sessionStorage.removeItem(key);
          location.replace("/login");
        }catch(err){setError((err as Error).message);lock(false)}
      }}>
        <h2 id="withdrawTitle">회원 탈퇴</h2>
        <p>계정, 업로드한 음악, 보관함, 설정, 관련 신고와 약관 확인 기록이 삭제됩니다. 모든 기기에서 로그아웃되며 복구할 수 없습니다. 게스트 기록은 유지됩니다.</p>
        <label>현재 비밀번호<input name="current" required type="password" maxLength={128} autoComplete="current-password"/></label>
        <label>확인을 위해 ‘탈퇴’를 입력하세요<input name="confirm" required pattern="탈퇴" autoComplete="off"/></label>
        {error&&<p role="alert">{error}</p>}
        <button type="button" disabled={busy} onClick={()=>dialog.current?.close()}>취소</button>
        <button type="submit" className="withdraw" disabled={busy}>계정 영구 삭제</button>
      </form>
    </dialog>
  </>
}
