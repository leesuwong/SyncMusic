package syncmusic;

import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Service
class Operations {
    record State(String notice,boolean maintenance){}
    record Upload(String id,String title,String username,long size){}
    private final JdbcTemplate db;
    private volatile State state;
    private final Map<String,Long> visitors=new HashMap<>();

    record Failure(long time,String area,int status){}
    private final Deque<Failure> errors=new ArrayDeque<>();
    synchronized void recordFailure(String path,int status){
        String area=path.startsWith("/api/auth")?"계정":path.startsWith("/api/admin")?"관리":
            path.startsWith("/api/music")?"보관함":path.startsWith("/api/search")?"검색":
            path.startsWith("/api/stream")?"스트리밍":path.startsWith("/api/ws/")?"함께듣기":"기타";
        errors.addFirst(new Failure(System.currentTimeMillis(),area,status));
        if(errors.size()>20)errors.removeLast();
    }
    synchronized List<Failure> failures(){return List.copyOf(errors);}

    Operations(JdbcTemplate db){this.db=db;}
    State read(){
        State current=state;
        return current!=null?current:load();
    }
    private synchronized State load(){
        state=db.queryForObject("SELECT notice,maintenance FROM sm9_operations WHERE id=1",
            (rs,i)->new State(rs.getString(1),rs.getBoolean(2)));
        return state;
    }
    synchronized void publish(String text){
        if(text==null||text.length()>300) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        db.update("UPDATE sm9_operations SET notice=? WHERE id=1",text.strip());
        load();
    }
    synchronized void maintenance(boolean enabled){
        db.update("UPDATE sm9_operations SET maintenance=? WHERE id=1",enabled);
        load();
    }
    synchronized int online(String tab){
        long now=System.currentTimeMillis();
        visitors.values().removeIf(at->at<now-75000);
        if(tab!=null && tab.matches("[a-f0-9-]{36}") && visitors.size()<10000) visitors.put(tab,now);
        return visitors.size();
    }
    long today(){
        ZoneId zone=ZoneId.of("Asia/Seoul");
        return db.queryForObject("SELECT COUNT(*) FROM users WHERE created_at>=?",Long.class,
            java.sql.Timestamp.from(LocalDate.now(zone).atStartOfDay(zone).toInstant()));
    }
    @Transactional
    public void suspend(long id,boolean enabled){
        db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,id);
        db.update("DELETE FROM sm9_suspended WHERE user_id=?",id);
        if(enabled){
            db.update("INSERT INTO sm9_suspended(user_id) VALUES(?)",id);
            db.update("DELETE FROM sm6_sessions WHERE user_id=?",id);
        }
    }
    List<Upload> uploads(int page){
        if(page<0||page>100000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return db.query("SELECT a.id,a.title,u.username,a.bytes_total FROM sm8_audio a JOIN users u ON a.user_id=u.id ORDER BY a.created_ms DESC,a.id LIMIT 11 OFFSET ?",
            (rs,i)->new Upload(rs.getString(1),rs.getString(2),rs.getString(3),rs.getLong(4)),page*10);
    }
    @Transactional
    public void deleteUpload(UUID id){
        String src="/api/audio/"+id;
        for(Long song:db.queryForList("SELECT id FROM sm4_song WHERE src=? AND public_track=FALSE FOR UPDATE",Long.class,src)){
            db.update("DELETE FROM sm4_item WHERE song_id=?",song);
            db.update("DELETE FROM sm4_heart WHERE song_id=?",song);
            db.update("DELETE FROM sm4_play WHERE song_id=?",song);
            db.update("DELETE FROM sm4_song WHERE id=?",song);
        }
        if(db.update("DELETE FROM sm8_audio WHERE id=?",id.toString())!=1)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
