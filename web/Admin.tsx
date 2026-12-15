import {useState,useEffect} from "react";
import {AudioLines,RefreshCw,Users,Radio,ListMusic,HardDrive} from "lucide-react";
import "./admin.css";

type Overview={
  total:number;lists:number;uploads:number;bytes:number;
  rooms:{id:string;title:string;count:number}[];
  users:{id:number;username:string;nickname:string;joined:string;self:boolean}[];
};
export function Admin(){
  const [data,set]=useState<Overview>();
  const [q,query]=useState("");
  const [page,go]=useState(0);
  const [version,refresh]=useState(0);
  const [message,say]=useState("");
  const [busy,lock]=useState(false);
  useEffect(()=>{
    const c=new AbortController();
    set(undefined);
    const timer=setTimeout(async()=>{
      try{
        const res=await fetch("/api/admin?q="+encodeURIComponent(q)+"&page="+page,{signal:c.signal});
        if(!res.ok) throw Error(res.status===403?"관리자 이메일 인증을 마친 계정만 접근할 수 있어요.":res.status===401?"로그인이 필요해요.":"운영 정보를 불러오지 못했어요.");
        const value=await res.json();
        if(!c.signal.aborted) set(value);
      }catch(e){if(!c.signal.aborted)say((e as Error).message)}
    },q?250:0);
    return ()=>{clearTimeout(timer);c.abort()};
  },[q,page,version]);
  async function act(path:string,prompt:string){
    if(!confirm(prompt)) return;
    lock(true);
    try{
      const res=await fetch("/api/admin/"+path,{method:"POST",headers:{"X-SyncMusic":"web"}});
      if(!res.ok)throw Error();
      say("처리했어요.");
    }catch{say("처리하지 못했어요. 권한과 연결을 확인하세요.")}
    finally{lock(false);refresh(n=>n+1)}
  }
  return <div className="ops"><main>
    <nav><AudioLines/> SyncMusic <small>ADMIN</small><a href="/">홈으로</a></nav>
    <header><h1>운영 현황</h1><button onClick={()=>{say("");refresh(n=>n+1)}}><RefreshCw size={16}/> 새로고침</button></header>
    <p role="status">{message || (!data?"접근 권한 확인 중…":"")}</p>
    {data && <>
      <div className="metrics">
        <article><Users/>전체 회원<b>{data.total}명</b></article>
        <article><Radio/>함께듣기<b>{data.rooms.length}개</b></article>
        <article><ListMusic/>플레이리스트<b>{data.lists}개</b></article>
        <article><HardDrive/>업로드 {data.uploads}곡<b>{(data.bytes/1048576).toFixed(1)} MB</b></article>
      </div>
      <article><h2>함께듣기 방</h2>
        {data.rooms.map(r=><div className="opsRow" key={r.id}>{r.title} · {r.count}명
          <button disabled={busy} onClick={()=>act("close/"+r.id,r.title+" 방을 종료할까요? 참여자가 모두 나가고 방 기록이 사라집니다.")}>방 종료</button></div>)}
        {!data.rooms.length && <small>현재 열린 방이 없어요.</small>}
      </article>
    </>}
    <article hidden={!data&&!q&&!page}><h2>회원 관리</h2>
      <input aria-label="회원 검색" placeholder="아이디 또는 닉네임 검색" maxLength={64} value={q} onChange={e=>{query(e.target.value);go(0);say("")}}/>
      {data?.users.slice(0,20).map(u=><div className="opsRow" key={u.id}>
        <div>{u.nickname} · @{u.username}<br/><small>{new Date(u.joined).toLocaleDateString("ko-KR")} 가입</small></div>
        {u.self?<small>내 계정</small>:<button disabled={busy} onClick={()=>act("logout/"+u.id,"@"+u.username+" 계정의 모든 로그인 세션을 만료할까요?")}>세션 만료</button>}
      </div>)}
      {data&&!data.users.length&&<p>일치하는 회원이 없어요.</p>}
      <footer><button disabled={!page} onClick={()=>go(page-1)}>이전</button>{page+1}<button disabled={!data||data.users.length<=20} onClick={()=>go(page+1)}>다음</button></footer>
    </article>
  </main></div>
}
