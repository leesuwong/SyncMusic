package syncmusic;

import jakarta.servlet.http.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import syncmusic.model.ChartPeriod;
import syncmusic.online.AudiusClient;
import java.security.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

@RestController
@RequestMapping("/api/music")
public class CollectionApi {
    final JdbcTemplate db;
    private final Accounts accounts; private final AudioStore audio; private final RoomHub rooms;
    public CollectionApi(JdbcTemplate db,Accounts accounts,AudioStore audio,RoomHub rooms){this.rooms=rooms;this.audio=audio;this.db=db;this.accounts=accounts;}
    record Track(String url,String name,String artist,String cover,long count,long duration){
        Track(String url,String name,String artist,String cover,long count){this(url,name,artist,cover,count,0);}
    }
    record Folder(String id,String name,List<Track> songs){}
    record State(List<Track> likes,List<Track> recent,List<Folder> lists,Map<ChartPeriod,List<Track>> charts){}
    record Action(String op,String list,String name,String url,int dir,String token){}
    record Ticket(String owner,long song){}
    static final String COL="s.src,s.title,s.artist,s.art";
    static String key(String raw){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}
    }
    static void valid(boolean ok){if(!ok)throw new ResponseStatusException(HttpStatus.BAD_REQUEST);}
    String owner(HttpServletRequest req,HttpServletResponse res){ var account=accounts.current(req); if(account!=null){
            if("POST".equals(req.getMethod()) && db.queryForList("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,account.user().id()).isEmpty())
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
            return key("member:"+account.user().id());
        }
        if(req.getCookies()!=null)for(Cookie c:req.getCookies())
            if("sm4".equals(c.getName())&&c.getValue().matches("[a-f0-9-]{36}"))return Privacy.guest(db,key(c.getValue()));
        Cookie c=new Cookie("sm4",UUID.randomUUID().toString());
        c.setHttpOnly(true);c.setPath("/api");c.setMaxAge(60*60*24*90);c.setSecure(req.isSecure());
        c.setAttribute("SameSite","Strict");res.addCookie(c);
        return Privacy.guest(db,key(c.getValue()));
    }
    @GetMapping
    @Transactional
    State read(HttpServletRequest req,HttpServletResponse res){
        res.setHeader("Cache-Control","no-store");
        String user=owner(req,res);
        var durations=rooms.durations();
        RowMapper<Track> ROW=(r,i)->new Track(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getLong(5),durations.getOrDefault(r.getString(1),0L));
        var likes=db.query("SELECT "+COL+",0 FROM sm4_song s JOIN sm4_heart h ON s.id=h.song_id WHERE h.owner_key=? AND s.src NOT LIKE 'demo:%' ORDER BY h.id DESC",ROW,user);
        var recent=db.query("SELECT "+COL+",0 FROM sm4_song s JOIN (SELECT song_id,MAX(id) latest FROM sm4_play WHERE owner_key=? AND song_id NOT IN (SELECT id FROM sm4_song WHERE src LIKE 'demo:%') GROUP BY song_id ORDER BY latest DESC LIMIT 6) p ON s.id=p.song_id ORDER BY p.latest DESC",ROW,user);
        var lists=db.query("SELECT id,title FROM sm4_list WHERE owner_key=? ORDER BY created_ms,id",
            (r,i)->new Folder(r.getString(1),r.getString(2),new ArrayList<>()),user);
        Map<String,Folder> byId=new HashMap<>();lists.forEach(l->byId.put(l.id,l));
        db.query("SELECT "+COL+",0,i.list_id FROM sm4_song s JOIN sm4_item i ON i.song_id=s.id JOIN sm4_list l ON l.id=i.list_id WHERE l.owner_key=? AND s.src NOT LIKE 'demo:%' ORDER BY i.pos,i.item_id",
            (RowCallbackHandler) r->byId.get(r.getString(6)).songs.add(ROW.mapRow(r,0)),user);
        var charts=new EnumMap<ChartPeriod,List<Track>>(ChartPeriod.class);
        Instant now=Instant.now();
        for(var period:ChartPeriod.values()){
            charts.put(period,db.query("SELECT "+COL+",p.total FROM sm4_song s JOIN (SELECT song_id,COUNT(*) total FROM sm4_play WHERE played_ms BETWEEN ? AND ? GROUP BY song_id) p ON s.id=p.song_id WHERE s.public_track=TRUE ORDER BY p.total DESC,s.id LIMIT 10",ROW,period.start(now).toEpochMilli(),now.toEpochMilli()));
        }
        return new State(likes,recent,lists,charts);
    }

    static class Sources extends LinkedHashMap<String,Track>{
        protected boolean removeEldestEntry(Map.Entry<String,Track> e){return size()>300;}
    }
    static synchronized Sources sources(HttpSession session){
        if(session.getAttribute("songs")==null)session.setAttribute("songs",new Sources());
        return (Sources)session.getAttribute("songs");
    }
    static void cache(HttpSession session,List<AudiusClient.Result> rows){
        var sources=sources(session);
        synchronized(sources){for(var row:rows){
            var s=row.song();String url="/api/stream/"+s.externalId();
            sources.put(url,new Track(url,s.title(),s.artist(),row.cover().startsWith("https://")?row.cover():null,0));
        }}
    }
    long song(HttpSession session,String url){
        valid(url!=null&&!url.startsWith("demo:"));
        var found=db.queryForList("SELECT id FROM sm4_song WHERE src=?",Long.class,url);
        if(!found.isEmpty())return found.get(0);
        var sources=sources(session);Track track;
        synchronized(sources){track=sources.get(url);}

        valid(track!=null);
        try{db.update("INSERT INTO sm4_song(src,title,artist,art,public_track) VALUES(?,?,?,?,?)",url,track.name,track.artist,track.cover,url.startsWith("/api/stream/"));}
        catch(DuplicateKeyException ignored){}
        return db.queryForObject("SELECT id FROM sm4_song WHERE src=? FOR UPDATE",Long.class,url);
    }
    @PostMapping
    @Transactional
    public Map<String,String> change(@RequestHeader("X-SyncMusic") String marker,@RequestBody Action a,HttpServletRequest req,HttpServletResponse res){
        valid("web".equals(marker)&&a.op!=null);
        String user=owner(req,res);
        var session=req.getSession();
        if(Set.of("like","add","prepare").contains(a.op))audio.authorize(req,a.url);
        if(a.op.equals("prepare")){
            String token=UUID.randomUUID().toString();
            synchronized(session){
                String last=(String)session.getAttribute("latest");
                if(last!=null)session.removeAttribute("ticket:"+last);
                session.setAttribute("ticket:"+token,new Ticket(user,song(session,a.url)));
                session.setAttribute("latest",token);
            }
            return Map.of("token",token);
        }
        if(a.op.equals("started")){
            Ticket t=(Ticket)session.getAttribute("ticket:"+a.token);
            valid(t!=null&&user.equals(t.owner));
            try{db.update("INSERT INTO sm4_play(token,owner_key,song_id,played_ms) VALUES(?,?,?,?)",a.token,user,t.song,System.currentTimeMillis());}
            catch(DuplicateKeyException ignored){}
            return Map.of();
        }
        String name=a.name==null?"":a.name.strip();
        if(a.op.equals("create")||a.op.equals("rename"))valid(!name.isBlank()&&name.length()<=80);
        if(a.op.equals("create")){
            String id=UUID.randomUUID().toString();
            db.update("INSERT INTO sm4_list VALUES(?,?,?,?)",id,user,name,System.currentTimeMillis());
            return Map.of("id",id);
        }
        if(a.op.equals("like")||a.op.equals("unlike")){
            long id=song(session,a.url);
            if(a.op.equals("like")){
                try{db.update("INSERT INTO sm4_heart(owner_key,song_id) VALUES(?,?)",user,id);}catch(DuplicateKeyException ignored){}
            }else db.update("DELETE FROM sm4_heart WHERE owner_key=? AND song_id=?",user,id);
            return Map.of();
        }
        if(db.queryForList("SELECT id FROM sm4_list WHERE owner_key=? AND id=? FOR UPDATE",user,a.list).isEmpty())
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        switch(a.op){
            case "rename" -> db.update("UPDATE sm4_list SET title=? WHERE id=?",name,a.list);
            case "delete" -> db.update("DELETE FROM sm4_list WHERE id=?",a.list);
            case "add","remove","move","reorder" -> {
                long id=song(session,a.url);
                var ids=db.queryForList("SELECT i.song_id FROM sm4_item i JOIN sm4_song s ON s.id=i.song_id WHERE i.list_id=? AND s.src NOT LIKE 'demo:%' ORDER BY i.pos,i.item_id",Long.class,a.list);
                int removed=db.queryForObject("SELECT COUNT(*) FROM sm4_item WHERE list_id=?",Integer.class,a.list)-ids.size();
                if(removed>0)for(int k=0;k<ids.size();k++)db.update("UPDATE sm4_item SET pos=? WHERE list_id=? AND song_id=? AND pos<>?",k,a.list,ids.get(k),k);int i=ids.indexOf(id);
                if(a.op.equals("add")&&i<0)db.update("INSERT INTO sm4_item(list_id,song_id,pos) VALUES(?,?,?)",a.list,id,ids.size());
                if(a.op.equals("remove")&&i>=0){
                    db.update("DELETE FROM sm4_item WHERE list_id=? AND song_id=?",a.list,id);
                    db.update("UPDATE sm4_item SET pos=pos-1 WHERE list_id=? AND pos>?",a.list,i);
                }
                if(a.op.equals("reorder")){
                    valid(i>=0 && a.dir>=0 && a.dir<ids.size());
                    if(i!=a.dir){
                        db.update("UPDATE sm4_item SET pos=pos+? WHERE list_id=? AND pos BETWEEN ? AND ? AND song_id<>?",
                            i<a.dir?-1:1,a.list,Math.min(i,a.dir),Math.max(i,a.dir),id);
                        db.update("UPDATE sm4_item SET pos=? WHERE list_id=? AND song_id=?",a.dir,a.list,id);
                    }
                }
                if(a.op.equals("move")){
                    int j=i+a.dir;valid(i>=0&&Math.abs(a.dir)==1&&j>=0&&j<ids.size());
                    db.update("UPDATE sm4_item SET pos=? WHERE list_id=? AND song_id=?",j,a.list,id);
                    db.update("UPDATE sm4_item SET pos=? WHERE list_id=? AND song_id=?",i,a.list,ids.get(j));
                }
            }
            default -> valid(false);
        }
        return Map.of();
    }
    @ExceptionHandler(DuplicateKeyException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    void duplicate(){}
}
