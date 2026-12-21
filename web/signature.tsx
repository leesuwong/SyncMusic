import {useEffect,useRef,useState, type CSSProperties} from "react";
import type {Song} from "./library";
import {AudioLines} from "lucide-react";

// Same File as the upload, never fetch the stream again to draw a waveform.
const files = new WeakMap<Song,File>();
const peaks = new WeakMap<Song,number[]>();
export function rememberSource(song:Song,file:File){
  if(file.size<=12*1024*1024)files.set(song,file);
}
const bars=136;
const pattern=Array.from({length:bars},(_,i)=>.11+.75*Math.abs(.5*Math.sin(.24*i)+.28*Math.cos(.81*i)+.2*Math.sin(11*i)+.18*Math.cos(.056*i)));
async function analyse(song:Song, file:File){
  const ctx=new OfflineAudioContext(1,1,8000);
  const buffer=await ctx.decodeAudioData(await file.arrayBuffer());
  const pcm=buffer.getChannelData(0);
  const levels=pattern.map((_,i)=>{
    let sum=0;
    const a=Math.floor(i*pcm.length/bars),b=Math.floor((i+1)*pcm.length/bars);
    for(let j=a;j<b;j++)sum+=pcm[j]*pcm[j];
    return Math.sqrt(sum/Math.max(1,b-a));
  });
  const max=Math.max(.001,...levels);
  const result=levels.map(n=>.09+.91*n/max);
  peaks.set(song,result);
  return result;
}
export type Marker={id:string;name:string;time:number;host?:boolean;self?:boolean};
type Props={song?:Song;value:number;length:number;label:string;disabled?:boolean;seek:(seconds:number)=>void;markers?:Marker[]};
const clock=(v:number)=>Math.floor(v/60)+":"+String(Math.floor(v%60)).padStart(2,"0");
export function Rail({song,value,length,label,disabled,seek,markers=[]}:Props){
  const [drag,setDrag]=useState<number|null>(null),[hint,setHint]=useState<number|null>(null);
  const down=useRef(false);
  const [data,ready]=useState<number[]>();
  useEffect(()=>{
    setDrag(null);down.current=false;setHint(null);
    const file=song&&files.get(song);
    const cached=song&&peaks.get(song);
    ready(cached);
    if(!song||cached||!file||!length||length>600||!window.OfflineAudioContext)return;
    let live=true;
    const timer=setTimeout(()=>{analyse(song,file).then(v=>{if(live)ready(v)}).catch(()=>{});},350);
    return ()=>{live=false;clearTimeout(timer)};
  },[song?.url,!!length]);
  const now=Math.max(0,Math.min(length,drag??value)),fraction=length?now/length:0;
  const pointer=(el:HTMLInputElement,x:number)=>{
    const b=el.getBoundingClientRect();
    return Math.min(1,Math.max(0,(x-b.left)/Math.max(1,b.width)));
  };
  const [detail,inspect]=useState(""),[width,resize]=useState(320);
  const bar=useRef<HTMLDivElement>(null);
  useEffect(()=>{const observer=new ResizeObserver(([e])=>resize(e.contentRect.width));observer.observe(bar.current!);return()=>observer.disconnect()},[]);
  const groups:{x:number,items:Marker[]}[]=[];
  if(length)for(const m of [...markers].sort((a,b)=>a.time-b.time)){
    const x=Math.max(0,Math.min(1,m.time/length)),last=groups.at(-1);
    if(last&&(x-last.x)*width<30)last.items.push(m);
    else groups.push({x,items:[m]});
  }
  return <div className="progress sigProgress"><time>{clock(now)}</time>
   <div ref={bar} className="sigRail" style={{"--progress":fraction*100+"%"} as CSSProperties}>
   <div className="bars" aria-hidden="true">{(data||pattern).map((h,j)=><i key={j} className={j/bars<fraction?"done":""} style={{height:(length?h*95:10)+"%"}}/>)}</div>
   {!!length&&<div className="needle"/>}
   {groups.map(g=>{
     const key=g.items.map(m=>m.id).sort().join(","),info=g.items.map(m=>(m.host?"♛ ":"")+m.name+(m.self?" (나)":"")+" "+clock(m.time)+" · "+(m.time>=value?"+":"")+Math.round((m.time-value)*1000)+"ms"+(value-m.time>1.5?" · 재생 위치가 뒤처짐":"")).join(" / ");
     return <button type="button" className="markers" key={key} aria-label={info} style={{left:g.x*100+"%"}} onMouseEnter={()=>inspect(key)} onMouseLeave={()=>inspect("")} onFocus={()=>inspect(key)} onBlur={()=>inspect("")} onClick={()=>inspect(key)}>
       <b data-late={g.items.some(m=>value-m.time>1.5)}>{g.items.length>1?g.items.length:Array.from(g.items[0].name)[0]}</b>
       {detail===key&&<span className="markerInfo" style={{transform:g.x<.35?"none":g.x>.65?"translateX(-90%)":"translateX(-45%)"}}>{info}</span>}
     </button>
   })}
   {hint!==null&&!!length&&<output style={{left:Math.max(5,Math.min(95,hint*100))+"%"}}>{clock(hint*length)}</output>}
   <input type="range" min="0" max={length||1} step="0.01" value={now} disabled={disabled||!length} aria-label={label}
    aria-valuetext={clock(now)+" / "+clock(length)} aria-description={markers.map(m=>m.name+" "+clock(m.time)).join(", ")||undefined} title={data?"음원 파형":"재생 위치 · 장식 파형"}
    onPointerMove={e=>{const x=pointer(e.currentTarget,e.clientX);setHint(x);if(down.current)setDrag(x*length)}}
    onPointerLeave={()=>setHint(null)} onPointerDown={e=>{down.current=true;setDrag(length*pointer(e.currentTarget,e.clientX));e.currentTarget.setPointerCapture(e.pointerId)}}
    onPointerUp={e=>{if(down.current)seek(length*pointer(e.currentTarget,e.clientX))}}
    // Chromium dispatches the range change after pointerup. Ignore that stale value until capture ends.
    onLostPointerCapture={()=>{down.current=false;setDrag(null);setHint(null)}}
    onKeyDown={e=>{if(e.key==="ArrowLeft"||e.key==="ArrowRight"){e.preventDefault();seek(Math.min(length,Math.max(0,now+(e.key==="ArrowRight"?1:-1)*(e.shiftKey?5:1))))}}}
    onChange={e=>{if(!down.current)seek(+e.target.value)}}/>
   </div><time>{clock(length)}</time></div>
}

const angles=new Map<string,{at:number,angle:number,running:boolean}>();
export function useSpin(playing:boolean,src?:string){
 const ref=useRef<HTMLDivElement>(null);
 const motion=useRef<Animation|undefined>(undefined);
 useEffect(()=>{
   const node=ref.current!;
   const a=node.animate([{transform:"rotate(0deg)"},{transform:"rotate(360deg)"}],{duration:10800,iterations:Infinity});
   a.pause();a.playbackRate=0;motion.current=a;
   const saved=src&&angles.get(src);
   if(saved)a.currentTime=(saved.angle+(saved.running?performance.now()-saved.at:0))%10800;
   return ()=>{
     if(src){
       angles.delete(src);angles.set(src,{at:performance.now(),angle:Number(a.currentTime),running:a.playState==="running"});
       if(angles.size>12)angles.delete(angles.keys().next().value!);
     }
     a.cancel();
   };
 },[src]);
 useEffect(()=>{
   const a=motion.current!,node=ref.current!;
   const media=matchMedia("(prefers-reduced-motion: reduce)");
   let frame=0;
   function change(){
     cancelAnimationFrame(frame);
     if(media.matches||node.closest('[data-motion="off"]')){a.pause();a.playbackRate=0;return}
     const from=a.playbackRate,to=playing?1:0,t=performance.now();
     if(from===to)return;
     a.play();
     function ramp(at:number){
       const x=Math.min(1,Math.max(0,(at-t)/1200));
       a.updatePlaybackRate(from+(to-from)*x*x*(3-2*x));
       if(x<1)frame=requestAnimationFrame(ramp);
       else if(!playing)a.pause();
     }
     frame=requestAnimationFrame(ramp);
   }
   change();media.addEventListener("change",change);
   const observer=new MutationObserver(change),shell=node.closest(".shell");
   if(shell)observer.observe(shell,{attributes:true,attributeFilter:["data-motion"]});
   return ()=>{observer.disconnect();media.removeEventListener("change",change);cancelAnimationFrame(frame)};
 },[playing,src]);
 return ref;
}
const palette=new Map<string,string>();
export function useTone(song?:Song){
 const [color,set]=useState("#d8cde9");
 useEffect(()=>{
   const fallback=song?.color&&/^#[0-9a-f]{6}$/i.test(song.color)?song.color:"#d8cde9";
   if(!song?.cover){set(fallback);return}
   if((failedImages.get(song.cover)??0)>Date.now()){set(fallback);return}
   const url=song.cover,known=palette.get(url);
   if(known){set(known);return}
   const image=new Image();
   image.crossOrigin="anonymous";
   image.referrerPolicy="no-referrer";
   image.onload=()=>{
     try{
       const ctx=document.createElement("canvas").getContext("2d")!;
       ctx.drawImage(image,0,0,12,12);
       const pixels=ctx.getImageData(0,0,12,12).data;
       let sz=0,r=0,g=0,b=0;
       for(let k=0;k<pixels.length;k+=4){
         const [x,y,z]=[pixels[k],pixels[k+1],pixels[k+2]];
         const w=pixels[k+3]*(1+Math.max(x,y,z)-Math.min(x,y,z));
         sz+=w;r+=x*w;g+=y*w;b+=z*w;
       }
       if(!sz){set(fallback);return}
       const rgb=[r/sz,g/sz,b/sz],mid=(Math.min(...rgb)+Math.max(...rgb))/2;
       const tone="rgb("+rgb.map(n=>Math.round(Math.min(223,Math.max(48,146+(mid-128)*.35+(n-mid)*1.55)))).join(" ")+")";
       palette.set(url,tone);if(palette.size>80)palette.delete(palette.keys().next().value!);set(tone);
     }catch{set(fallback)}
   };
   image.onerror=()=>set(fallback);
   image.src=song.cover;
   return ()=>{image.onload=image.onerror=null};
 },[song?.cover,song?.color]);
 return {"--album-tone":color} as CSSProperties;
}
// A broken display URL must not cause repeated requests on every player surface.
// A CORS-only failure from colour sampling does not mark a display URL as broken.
const failedImages=new Map<string,number>();
export function AlbumImage({src,lazy=false}:{src?:string;lazy?:boolean}){
 const [broken,hide]=useState("");
 if(!src||src===broken||(failedImages.get(src)??0)>Date.now())return null;
 return <img key={src} alt="" decoding="async" loading={lazy?"lazy":"eager"} src={src}
   onLoad={()=>failedImages.delete(src)}
   onError={()=>{
     failedImages.set(src,Date.now()+60000);
     if(failedImages.size>80)failedImages.delete(failedImages.keys().next().value!);
     hide(src);
   }}/>;
}
export function Artwork({song}:{song?:Song}){
 return <i className="sigArt"><AudioLines/><AlbumImage key={song?.cover} lazy src={song?.cover}/></i>
}
