package syncmusic;

import com.fasterxml.jackson.databind.*;
import java.io.IOException;
import java.util.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.*;
import org.springframework.web.socket.*;
import org.springframework.web.socket.config.annotation.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import syncmusic.online.AudiusClient; import org.springframework.jdbc.core.JdbcTemplate;

@Configuration(proxyBeanMethods=false)
@EnableWebSocket
@EnableScheduling
public class RoomHub extends TextWebSocketHandler implements WebSocketConfigurer {
    private final ObjectMapper json;
    private final JdbcTemplate db;
    private final Map<String,Room> rooms=new LinkedHashMap<>();
    private final Map<String,Peer> peers=new HashMap<>();
    private final Map<String,Member> tickets=new HashMap<>();
    private final RoomSafety safety;
    RoomHub(ObjectMapper json,JdbcTemplate db,RoomSafety safety){this.safety=safety;this.json=json;this.db=db;}
    @Override public void registerWebSocketHandlers(WebSocketHandlerRegistry registry){
        registry.addHandler(this,"/api/ws/listen").addInterceptors(safety);
    }
    static String uid(){return UUID.randomUUID().toString();}
    static long now(){return System.currentTimeMillis();}
    static void check(boolean ok,String msg){if(!ok)throw new IllegalArgumentException(msg);}
    static String field(JsonNode n,String key,int size){
        String s=n.path(key).asText("").strip();
        check(!s.isBlank()&&s.codePointCount(0,s.length())<=size,"입력 길이를 확인하세요.");
        return s;
    }
    record Song(String url,String name,String artist,String cover,long duration,long key){}
    record Chat(String id,String name,String text,long at,RoomSafety.Identity author,String ref){}
    record Message(String id,String name,String text,long at,String ref){}
    record Person(String id,String name,boolean online,boolean blocked){}
    record Sample(String id, String token, long base, boolean playing, long position, long at) {}
    record Summary(String id,String title,int count){}
    static class Peer {
        final WebSocketSession socket;
        final RoomSafety.Identity identity;
        Set<String> blocked=Set.of();
        Member member;
        long seen=now(),window=now();int requests;
        Peer(WebSocketSession socket){this.socket=socket;identity=(RoomSafety.Identity)socket.getAttributes().get("identity");}
    }
    static class Member {
        final String id,name; String proof;
        RoomSafety.Identity identity;
        final Room room;
        Peer peer;
        long lost;
        // Ephemeral player samples never enter room snapshots, chat or playback control.
        Sample sample;
        Member(String name,Room room){this(uid(),name,room);} Member(String id,String name,Room room){this.id=id;this.name=name;this.room=room;}
    }
    static class Room {
        final String id,title;long saved;
        final Set<String> banned=new HashSet<>();
        boolean privateRoom;
        String invite=uid();
        final List<Member> members=new ArrayList<>();
        final List<Song> queue=new ArrayList<>();
        final List<Chat> messages=new ArrayList<>();
        Member host;
        boolean all,playing,counted;
        int index=-1;
        long pos,base;
        String token=uid();
        Room(String title){this(uid(),title);} Room(String id,String title){this.id=id;this.title=title;}
        long position(){return pos+(playing?Math.max(0,now()-base):0);}
        Song song(){return index<0?null:queue.get(index);}
        void choose(int i,boolean play){index=i;pos=0;base=now();playing=play&&i>=0;token=uid();counted=false;}
        void advance(){if(index+1<queue.size())choose(index+1,true);else choose(index,false);}
    }
    @Override public synchronized void afterConnectionEstablished(WebSocketSession ws){
        ws.setTextMessageSizeLimit(8192);
        Peer p=new Peer(ws);
        if(p.identity.account()!=null && db.queryForList("SELECT id FROM users WHERE id=?",Long.class,p.identity.account()).isEmpty()){
            try{ws.close();}catch(IOException ignored){}
            return;
        }
        p.blocked=safety.blocks(p.identity.key()); peers.put(ws.getId(),p);lobby(p);
    }
    private void send(Peer p,Object value){
        if(p==null||!p.socket.isOpen())return;
        try{p.socket.sendMessage(new TextMessage(json.writeValueAsString(value)));}
        catch(IOException|IllegalStateException ex){try{p.socket.close();}catch(IOException ignored){}}
    }
    void lobby(Peer p){
        send(p,Map.of("type","rooms","list",rooms.values().stream().filter(r->!r.privateRoom).map(r->new Summary(r.id,r.title,r.members.size())).toList()));
    }
    void listings(){for(Peer p:List.copyOf(peers.values()))if(p.member==null)lobby(p);}
    record SavedMember(String id,String name,String proof,RoomSafety.Identity identity){}
    record Snapshot(String id,String title,String host,List<SavedMember> members,List<Song> queue,List<Chat> messages,
                    boolean all,int index,long position,String token,boolean counted,boolean privateRoom,String invite,Set<String> banned){}
    private void save(Room r){
        try{
            Snapshot copy=new Snapshot(r.id,r.title,r.host.id,
                r.members.stream().map(m->new SavedMember(m.id,m.name,m.proof,m.identity)).toList(),
                r.queue,r.messages,r.all,r.index,r.position(),r.token,r.counted,r.privateRoom,r.invite,r.banned);
            String value=json.writeValueAsString(copy);
            long time=now();
            if(r.saved==0)db.update("INSERT INTO sm8_room(id,snapshot_data,saved_ms) VALUES(?,?,?)",r.id,value,time);
            else db.update("UPDATE sm8_room SET snapshot_data=?,saved_ms=? WHERE id=?",value,time,r.id);
            r.saved=time;
        }catch(com.fasterxml.jackson.core.JsonProcessingException ex){throw new IllegalStateException("Room snapshot serialization failed",ex);}
    }
    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    public synchronized void restore(){
        long cutoff=now()-300000;
        db.update("DELETE FROM sm8_room WHERE saved_ms<?",cutoff);
        db.query("SELECT snapshot_data,saved_ms FROM sm8_room WHERE saved_ms>=?",(org.springframework.jdbc.core.RowCallbackHandler)rs->{
            try{
                Snapshot snap=json.readValue(rs.getString(1),Snapshot.class);
                Room r=new Room(snap.id,snap.title);r.saved=rs.getLong(2);
                r.privateRoom=snap.privateRoom;
                if(snap.banned!=null)r.banned.addAll(snap.banned);
                if(snap.invite!=null)r.invite=snap.invite;
                r.index=snap.index;r.queue.addAll(snap.queue);r.messages.addAll(snap.messages);
                r.pos=snap.position;r.token=snap.token;r.counted=snap.counted;r.all=snap.all;
 Song selected=r.song();
 if(r.queue.removeIf(song->song.url.startsWith("demo:"))){
 int index=r.queue.indexOf(selected);
 if(index<0)r.choose(r.queue.isEmpty()?-1:0,false);else r.index=index;
 }
                for(SavedMember saved:snap.members){
                    Member m=new Member(saved.id,saved.name,r);m.identity=saved.identity;m.proof=saved.proof;m.lost=now();
                    if(m.id.equals(snap.host))r.host=m;
                    r.members.add(m);tickets.put(m.proof,m);
                }
                rooms.put(r.id,r);
            }catch(IOException ex){throw new java.sql.SQLException("Invalid room snapshot",ex);}
        },cutoff);
    }
    void broadcast(Room r){
        save(r);
        var data=new HashMap<String,Object>();
        data.put("type","state");data.put("id",r.id);data.put("title",r.title);
        data.put("host",r.host.id);data.put("all",r.all);
        data.put("queue",r.queue);data.put("index",r.index);
        data.put("pos",r.pos);data.put("base",r.base);data.put("playing",r.playing);data.put("token",r.token);
        data.put("now",now());
        data.put("privateRoom",r.privateRoom);
        for(Member m:r.members){
            if(m.peer==null)continue;
            Set<String> blocked=m.peer.blocked;
            data.put("members",r.members.stream().map(x->new Person(x.id,x.name,x.peer!=null,
                x.identity!=null && blocked.contains(x.identity.key()))).toList());
            data.put("messages",r.messages.stream().filter(c->c.author==null||!blocked.contains(c.author.key()))
                .map(c->new Message(c.id,c.name,c.text,c.at,c.ref)).toList());
            if(!r.privateRoom||r.host==m)data.put("invite",r.invite);
            else data.remove("invite");
            send(m.peer,data);
        }
    }
    void attach(Peer p,Member m){
        m.identity=p.identity;
        m.sample=null;
        if(m.peer!=null&&m.peer!=p){m.peer.member=null;send(m.peer,Map.of("type","left"));}
        if(m.proof!=null)tickets.remove(m.proof);String ticket=uid();m.proof=CollectionApi.key(ticket);m.peer=p;p.member=m;tickets.put(m.proof,m);
        send(p,Map.of("type","joined","me",m.id,"ticket",ticket));
        broadcast(m.room);listings();
    }
    void leave(Member m){
        Room r=m.room;r.members.remove(m);tickets.remove(m.proof);
        if(m.peer!=null){m.peer.member=null;send(m.peer,Map.of("type","left"));m.peer=null;}
        if(r.members.isEmpty()){rooms.remove(r.id);db.update("DELETE FROM sm8_room WHERE id=?",r.id);}
        else{
            if(r.host==m)r.host=r.members.stream().filter(x->x.peer!=null).findFirst().orElse(r.members.get(0));
            broadcast(r);
        }
        listings();
    }
    @Override public synchronized void afterConnectionClosed(WebSocketSession ws,CloseStatus status){
        Peer p=peers.remove(ws.getId());if(p==null||p.member==null)return;
        Member m=p.member;m.peer=null;m.lost=now();broadcast(m.room);
    }
    @Scheduled(fixedDelay=400)
    public synchronized void tick(){
        for(Peer p:List.copyOf(peers.values()))if(now()-p.seen>85000)try{p.socket.close();}catch(IOException ignored){}
        for(Member m:List.copyOf(tickets.values()))if(m.peer==null&&now()-m.lost>45000)leave(m);
        for(Room r:rooms.values()){
            if(r.playing&&r.position()>=r.song().duration){r.advance();broadcast(r);}
            else if(now()-r.saved>(r.playing?3000:60000))save(r);
        }
    }
    private void pong(Peer peer, JsonNode n) {
        long time = now();
        long sent = n.path("sent").asLong();
        Member m = peer.member;
        if (m == null || !n.path("rail").asBoolean()) {
            send(peer, Map.of("type","pong","sent",sent,"now",time));
            return;
        }
        Room r = m.room;
        m.sample = null;
        long position = n.path("position").asLong(-1);
        long at = n.path("at").asLong(-1);
        if (r.song() != null && r.token.equals(n.path("token").asText())
                && r.base == n.path("base").asLong(-1) && r.playing == n.path("playing").asBoolean()
                && position >= 0 && position <= r.song().duration && at >= time - 3000 && at <= time + 500) {
            m.sample = new Sample(m.id, r.token, r.base, r.playing, position, at);
        }
        var samples = r.members.stream().filter(x -> x.peer != null && x.sample != null)
                .filter(x -> x.identity == null || !peer.blocked.contains(x.identity.key()))
                .map(x -> x.sample)
                .filter(s -> s.token.equals(r.token) && s.base == r.base && s.playing == r.playing && time - s.at < 5000)
                .toList();
        send(peer, Map.of("type","pong","sent",sent,"now",time,"samples",samples));
    }

    @Override protected synchronized void handleTextMessage(WebSocketSession ws,TextMessage message){
        Peer p=peers.get(ws.getId());if(p==null)return;
        try{
            p.seen=now();if(p.seen-p.window>1000){p.window=p.seen;p.requests=0;}
            check(++p.requests<=24,"잠시 후 다시 시도하세요.");
            JsonNode n=json.readTree(message.getPayload());
            String op=field(n,"op",20);
            if(op.equals("ping")){pong(p,n);return;}
            if(p.member==null){
                if(op.equals("resume")){
                    Member old=tickets.get(CollectionApi.key(n.path("ticket").asText()));
                    if(old==null || old.room.banned.contains(p.identity.key()) || (old.identity!=null&&!old.identity.equals(p.identity))){send(p,Map.of("type","left"));lobby(p);}else attach(p,old);
                    return;
                }
                check(op.equals("create")||op.equals("join"),"먼저 방에 입장하세요.");
                String name=field(n,"name",18);
                Room r;
                if(op.equals("create")){
                    check(rooms.size()<50,"방 수 제한에 도달했습니다.");
                    r=new Room(field(n,"title",40));
                    r.privateRoom=n.path("privateRoom").asBoolean(false);
                    rooms.put(r.id,r);
                }else{
                    r=rooms.get(n.path("id").asText());
                    String invite=n.path("invite").asText("");
                    check(r!=null && ((!r.privateRoom && invite.isEmpty()) || r.invite.equals(invite)),
                        "초대 링크가 유효하지 않거나 종료된 방입니다.");
                    check(!r.banned.contains(p.identity.key()),"강퇴된 방에는 다시 입장할 수 없어요.");
                    check(r.members.size()<20,"방이 가득 찼습니다.");
                    check(r.members.stream().noneMatch(m->m.name.equalsIgnoreCase(name)),"이미 사용 중인 닉네임입니다.");
                }
                Member m=new Member(name,r);r.members.add(m);if(r.host==null)r.host=m;attach(p,m);return;
            }
            Member m=p.member;Room r=m.room;
            if(op.equals("leave")){leave(m);return;}
            if(op.equals("renewInvite")){
                check(r.host==m,"방장만 초대 링크를 변경할 수 있습니다.");
                r.invite=uid();
                broadcast(r);
                return;
            }
            if(op.equals("report")||op.equals("block")||op.equals("kick")){
                moderate(p,m,r,n,op);
                return;
            }
            if(op.equals("chat")){
                String text=field(n,"text",1000);
                r.messages.add(new Chat(m.id,m.name,text,now(),m.identity,uid()));
                if(r.messages.size()>500)r.messages.remove(0);
                broadcast(r);send(p,Map.of("type","ack"));return;
            }
            if(op.equals("started")){
                if(!r.playing||r.counted||!r.token.equals(n.path("token").asText()))return;
                if(r.song().key>0){
                    try{db.update("INSERT INTO sm4_play(token,owner_key,song_id,played_ms) VALUES(?,?,?,?)",
                        r.token,CollectionApi.key("room:"+r.id),r.song().key,now());}catch(DuplicateKeyException ignored){}
                }
                r.counted=true;save(r);return;
            }
            int i=n.path("index").asInt(-1);
            if(op.equals("control")){
                check(m==r.host,"방장만 권한을 변경할 수 있습니다.");r.all=n.path("all").asBoolean();
            }else if(op.equals("add")){
                check(r.queue.size()<40,"공유 목록은 40곡까지 가능합니다.");
                String url=field(n,"url",100);
                check(r.queue.stream().noneMatch(s->s.url.equals(url)),"이미 추가된 곡입니다.");
                Song song=lookup(url);r.queue.add(song);
                if(r.index<0)r.choose(0,false);
            }else{
                check(m==r.host||r.all,"방장만 재생과 목록을 제어할 수 있습니다.");
                check(r.song()!=null,"먼저 음악을 추가하세요.");
                check(r.token.equals(n.path("token").asText()),"곡이 변경되었습니다. 다시 시도하세요.");
                switch(op){
                    case "play" -> {if(!r.playing){r.base=now();r.playing=true;}}
                    case "pause" -> {r.pos=r.position();r.playing=false;}
                    case "seek" -> {r.pos=Math.max(0,Math.min(r.song().duration-1,n.path("pos").asLong()));r.base=now();}
                    case "choose","remove","move" -> {
                        check(i>=0&&i<r.queue.size()&&r.queue.get(i).url.equals(n.path("url").asText()),"목록이 변경되었습니다.");
                        if(op.equals("choose"))r.choose(i,true);
                        else if(op.equals("remove")){
                            r.queue.remove(i);if(i==r.index)r.choose(Math.min(i,r.queue.size()-1),r.playing);else if(i<r.index)r.index--;
                        }else{
                            int j=n.path("to").asInt(-1);check(j>=0&&j<r.queue.size(),"순서 오류");
                            Song current=r.song();r.queue.add(j,r.queue.remove(i));r.index=r.queue.indexOf(current);
                        }
                    }
                    default -> throw new IllegalArgumentException("지원하지 않는 동작입니다.");
                }
            }
            broadcast(r);
        }catch(IllegalArgumentException e){send(p,Map.of("type","error","text",e.getMessage()));}
        catch(Exception e){org.slf4j.LoggerFactory.getLogger(RoomHub.class).warn("Room action failed: {}",e.getClass().getSimpleName());send(p,Map.of("type","error","text","요청을 처리하지 못했습니다."));}
    }
    private void moderate(Peer p,Member actor,Room r,JsonNode n,String op){
        String id=field(n,"target",36);
        Member other=r.members.stream().filter(m->m.id.equals(id)).findFirst().orElse(null);
        if(op.equals("kick")){
            check(actor==r.host,"방장만 강퇴할 수 있어요.");
            check(other!=null && other!=actor && other.identity!=null && !other.identity.equals(p.identity),"강퇴할 수 없는 참여자예요.");
            RoomSafety.Identity target=other.identity;
            r.banned.add(target.key());
            for(Member m:List.copyOf(r.members))if(target.equals(m.identity)){
                Peer removed=m.peer;
                leave(m);
                send(removed,Map.of("type","error","text","방장이 회원님을 내보냈어요. 이 방에는 다시 입장할 수 없어요."));
            }
            send(p,Map.of("type","notice","text","참여자를 강퇴했어요."));
            return;
        }
        String ref=n.path("ref").asText("");
        Chat selected=ref.isEmpty()?null:r.messages.stream().filter(c->c.id.equals(id)&&ref.equals(c.ref)).findFirst().orElse(null);
        check(ref.isEmpty()?other!=null:selected!=null,"참여자나 메시지를 찾을 수 없어요.");
        RoomSafety.Identity target=selected==null?other.identity:selected.author;
        check(target!=null&&!target.equals(p.identity),"본인 또는 확인할 수 없는 참여자예요.");
        if(op.equals("report")){
            safety.report(r,p.identity.key(),target,selected==null?other.name:selected.name,
                field(n,"reason",40),selected==null?null:selected.text);
            send(p,Map.of("type","notice","text","관리자에게 신고를 접수했어요."));
        }else{
            boolean enabled=n.path("enabled").asBoolean();
            safety.block(p.identity.key(),target.key(),enabled);
            Set<Room> changed=new HashSet<>();
            for(Peer peer:peers.values())if(peer.identity.equals(p.identity)){
                if(enabled)peer.blocked.add(target.key());else peer.blocked.remove(target.key());
                if(peer.member!=null)changed.add(peer.member.room);
            }
            changed.forEach(this::broadcast);
            send(p,Map.of("type","notice","text",enabled?"이 참여자의 채팅을 차단했어요.":"채팅 차단을 해제했어요."));
        }
    }
    private final Map<String,Song> catalog=new LinkedHashMap<>();
    private Map<String,Long> cachedDurations;
    synchronized void register(List<AudiusClient.Result> rows){
        cachedDurations=null;
        for(var item:rows){
            var s=item.song();String url="/api/stream/"+s.externalId();
            catalog.put(url,new Song(url,s.title(),s.artist(),item.cover().startsWith("https://")?item.cover():null,s.durationMs(),0));
        }
        while(catalog.size()>3000)catalog.remove(catalog.keySet().iterator().next());
    }
    synchronized List<Summary> overview(){
        return rooms.values().stream().map(r->new Summary(r.id,r.title,
            (int)r.members.stream().filter(m->m.peer!=null).count())).toList();
    }
    synchronized void forget(String key){
        for(Room r:List.copyOf(rooms.values())){
            boolean changed=r.banned.remove(key);
            changed|=r.messages.removeIf(c->c.author!=null && key.equals(c.author.key()));
            for(Member m:List.copyOf(r.members))
                if(m.identity!=null && key.equals(m.identity.key()))leave(m);
            if(changed && !r.members.isEmpty())broadcast(r);
        }
        for(Peer p:List.copyOf(peers.values())){
            p.blocked.remove(key);
            if(key.equals(p.identity.key())){
                peers.remove(p.socket.getId());
                try{p.socket.close();}catch(IOException ignored){}
            }
        }
    }
    synchronized void disconnectAll(){
        for(Peer p:List.copyOf(peers.values())){
            try{p.socket.close(CloseStatus.SERVICE_RESTARTED);}catch(IOException ignored){}
        }
    }
    synchronized void closeRoom(String id){
        Room r=rooms.get(id);
        if(r!=null) for(Member m:List.copyOf(r.members)) leave(m);
    }
    void registerSaved(syncmusic.model.Song song){
        var art=db.queryForList("SELECT art FROM sm4_song WHERE src=? AND public_track=TRUE",
            String.class,"/api/stream/"+song.externalId());
        register(List.of(new AudiusClient.Result(song,art.isEmpty()?"":Objects.toString(art.get(0),""))));
    }
    synchronized Map<String,Long> durations(){
        if(cachedDurations!=null)return cachedDurations;
        Map<String,Long> result=new HashMap<>();
        catalog.forEach((url,s)->result.put(url,s.duration()));
        return cachedDurations=Collections.unmodifiableMap(result);
    }
    synchronized boolean known(String url){return catalog.containsKey(url);}
    private Song lookup(String url){

        Song s=catalog.get(url);check(s!=null,"방에서 공개 곡을 다시 검색하세요.");
        try{db.update("INSERT INTO sm4_song(src,title,artist,art,public_track) VALUES(?,?,?,?,TRUE)",url,s.name,s.artist,s.cover);}
        catch(DuplicateKeyException ignored){}
        long key=db.queryForObject("SELECT id FROM sm4_song WHERE src=?",Long.class,url);
        return new Song(url,s.name,s.artist,s.cover,s.duration,key);
    }
}
