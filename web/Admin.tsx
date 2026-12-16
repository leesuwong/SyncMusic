import {useState,useEffect} from "react";
import {AudioLines,RefreshCw,Users,Radio,ListMusic,HardDrive} from "lucide-react";
import "./admin.css";

type Overview={
  state:{notice:string;maintenance:boolean;errors:{time:number;area:string;status:number}[]};today:number;online:number;
  files:{id:string;title:string;username:string;size:number}[];
  total:number;lists:number;uploads:number;bytes:number;
  rooms:{id:string;title:string;count:number}[];
  users:{id:number;username:string;nickname:string;joined:string;self:boolean;suspended:boolean}[];
};
type Report={id:number;title:string;name:string;account:string|null;reason:string;evidence:string|null;at:number;reviewed:boolean};
function Reports(){
  const [page,go]=useState(0);
  const [reviewed,filter]=useState(false);
  const [items,set]=useState<Report[]>([]);
  const [version,refresh]=useState(0);
  const [status,say]=useState("");
  const [busy,lock]=useState(false);
  useEffect(()=>{
    let live=true;
    set([]);say("신고를 불러오는 중…");
    fetch("/api/admin/reports?page="+page+"&reviewed="+reviewed)
      .then(res=>{if(!res.ok)throw Error();return res.json()})
      .then(rows=>{if(live){set(rows);say(rows.length?"":"신고가 없어요.")}})
      .catch(()=>{if(live)say("신고를 불러오지 못했어요.")});
    return ()=>{live=false};
  },[page,reviewed,version]);
  async function review(id:number){
    lock(true);
    try{
      const res=await fetch("/api/admin/review/"+id+"/"+!reviewed,{method:"POST",headers:{"X-SyncMusic":"web"}});
      if(!res.ok)throw Error();
      if(items.length===1&&page)go(page-1);
      refresh(v=>v+1);
    }catch{say("처리하지 못했어요. 다시 시도하세요.")}
    finally{lock(false)}
  }
  return <article><h2>함께듣기 신고</h2>
    <div className="actions">{[false,true].map(done=><button key={String(done)} disabled={busy} aria-pressed={reviewed===done} onClick={()=>{filter(done);go(0)}}>{done?"검토 완료":"미처리"}</button>)}</div>
    <small role="status">{status}</small>
    {items.slice(0,10).map(row=><div className="opsRow" key={row.id}>
      <div><b>{row.reason} · {row.name}</b> {row.account?"@"+row.account:"게스트"}
        <br/><small>{row.title} · {new Date(row.at).toLocaleString("ko-KR")}</small>
        {row.evidence && <blockquote>{row.evidence}</blockquote>}
      </div>
      <button disabled={busy} onClick={()=>review(row.id)}>{reviewed?"다시 열기":"검토 완료 처리"}</button>
    </div>)}
    {(page>0||items.length>10)&&<footer><button disabled={busy||page===0} onClick={()=>go(page-1)}>이전</button>{page+1}<button disabled={busy||items.length<=10} onClick={()=>go(page+1)}>다음</button></footer>}
  </article>
}
export function Admin(){
  const [data,set]=useState<Overview>();
  const [q,query]=useState("");
  const [files,browse]=useState(0);
  const [draft,write]=useState<string>();
  const [page,go]=useState(0);
  const [version,refresh]=useState(0);
  const [message,say]=useState("");
  const [busy,lock]=useState(false);
  useEffect(()=>{
    const c=new AbortController();
    set(undefined);
    const timer=setTimeout(async()=>{
      try{
        const res=await fetch("/api/admin?q="+encodeURIComponent(q)+"&page="+page+"&files="+files,{signal:c.signal});
        if(!res.ok) throw Error(res.status===403?"관리자 이메일 인증을 마친 계정만 접근할 수 있어요.":res.status===401?"로그인이 필요해요.":"운영 정보를 불러오지 못했어요.");
        const value=await res.json();
        if(!c.signal.aborted) set(value);
      }catch(e){if(!c.signal.aborted)say((e as Error).message)}
    },q?250:0);
    return ()=>{clearTimeout(timer);c.abort()};
  },[q,page,version,files]);
  async function act(path:string,prompt:string,text?:string){
    if(!confirm(prompt)) return;
    lock(true);
    try{
      const res=await fetch("/api/admin/"+path,{method:"POST",headers:{"X-SyncMusic":"web","Content-Type":"application/json"},body:text===undefined?undefined:JSON.stringify({text})});
      if(!res.ok)throw Error();
      if(path==="notice")write(undefined);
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
      <article>
        <h2>서비스 관리</h2>
        <p className="health">서버 · DB 연결됨　 오늘 가입 {data.today}명　 최근 75초 접속 탭 {data.online}개</p>
        <label>전체 공지
          <textarea maxLength={300} placeholder="모든 사용자에게 표시할 내용을 입력하세요." value={draft??data.state.notice} onChange={e=>write(e.target.value)}/>
        </label>
        <div className="actions">
          <button disabled={busy||!draft?.trim()} onClick={()=>act("notice","모든 사용자에게 이 공지를 게시할까요?",draft)}>공지 게시</button>
          <button disabled={busy||!data.state.notice} onClick={()=>act("notice","현재 공지를 내릴까요?","")}>공지 내리기</button>
        </div>
        <div className="opsRow">{data.state.maintenance?"점검 중":"정상 운영 중"}
          <button className="warn" disabled={busy} onClick={()=>act("maintenance/"+!data.state.maintenance,data.state.maintenance?"서비스를 다시 열까요?":"서비스 이용과 함께듣기 연결이 중단됩니다. 점검을 시작할까요?")}>{data.state.maintenance?"점검 종료":"점검 시작"}</button>
        </div>
      </article>
      <article>
        <details><summary>최근 서버 오류 · {data.state.errors.length}건</summary>
          <p><small>서버 시작 이후 최근 20건까지 표시해요.</small></p>
          {data.state.errors.map((e,i)=><div className="opsRow" key={i}>{new Date(e.time).toLocaleString("ko-KR")} · {e.area} · HTTP {e.status}</div>)}
        </details>
      </article>
      <Reports/>
      <article><h2>함께듣기 방</h2>
        {data.rooms.map(r=><div className="opsRow" key={r.id}>{r.title} · {r.count}명
          <button disabled={busy} onClick={()=>act("close/"+r.id,r.title+" 방을 종료할까요? 참여자가 모두 나가고 방 기록이 사라집니다.")}>방 종료</button></div>)}
        {!data.rooms.length && <small>현재 열린 방이 없어요.</small>}
      </article>
      <article><h2>회원 업로드</h2>
        {!data.files.length && <small>표시할 업로드가 없어요.</small>}
        {data.files.slice(0,10).map(f=><div key={f.id} className="opsRow">
          <div>{f.title}<br/><small>@{f.username} · {(f.size/1048576).toFixed(1)} MB</small></div>
          <button className="warn" disabled={busy} onClick={()=>act("delete-upload/"+f.id,"@"+f.username+"의 ‘"+f.title+"’ 파일과 관련 재생목록 항목, 좋아요, 재생 기록을 영구 삭제할까요? 복구할 수 없습니다.")}>영구 삭제</button>
        </div>)}
        {(files>0||data.files.length>10)&&<footer><button disabled={!files} onClick={()=>browse(files-1)}>이전</button>{files+1}<button disabled={data.files.length<=10} onClick={()=>browse(files+1)}>다음</button></footer>}
      </article>
    </>}
    <article hidden={!data&&!q&&!page}><h2>회원 관리</h2>
      <input aria-label="회원 검색" placeholder="아이디 또는 닉네임 검색" maxLength={64} value={q} onChange={e=>{query(e.target.value);go(0);say("")}}/>
      {data?.users.slice(0,20).map(u=><div className="opsRow" key={u.id}>
        <div>{u.nickname} · @{u.username}<br/><small>{new Date(u.joined).toLocaleDateString("ko-KR")} 가입</small></div>
        {u.self?<small>내 계정</small>:<div className="actions"><button disabled={busy||u.suspended} onClick={()=>act("logout/"+u.id,"@"+u.username+" 계정의 모든 로그인 세션을 만료할까요?")}>세션 만료</button><button disabled={busy} className="warn" onClick={()=>act("suspend/"+u.id+"/"+!u.suspended,"@"+u.username+(u.suspended?" 계정의 정지를 해제할까요?":" 계정의 세션을 만료하고 로그인을 차단할까요?"))}>{u.suspended?"정지 해제":"이용 정지"}</button></div>}
      </div>)}
      {data&&!data.users.length&&<p>일치하는 회원이 없어요.</p>}
      <footer><button disabled={!page} onClick={()=>go(page-1)}>이전</button>{page+1}<button disabled={!data||data.users.length<=20} onClick={()=>go(page+1)}>다음</button></footer>
    </article>
  </main></div>
}
