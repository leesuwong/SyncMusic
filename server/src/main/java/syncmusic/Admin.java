package syncmusic;

import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import syncmusic.db.UserDAO;

@RestController
class Admin {
    private final Accounts accounts;
    private final JdbcTemplate db;
    private final RoomHub rooms;
    private final String owner;
    private final Operations ops;
    private final RoomSafety safety;

    Admin(Accounts accounts, JdbcTemplate db, RoomHub rooms, Operations ops, RoomSafety safety, @Value("${SYNC_ADMIN_EMAIL:}") String owner){
        this.accounts=accounts;
        this.db=db;
        this.rooms=rooms;
        this.ops=ops;
        this.safety=safety;
        this.owner=owner.strip().toLowerCase(Locale.ROOT);
    }
    boolean isOwner(UserDAO.Account user){
        return user!=null && user.verified() && !owner.isEmpty() && owner.equals(db.queryForObject(
            "SELECT email FROM users WHERE id=? AND email_verified_at IS NOT NULL",String.class,user.user().id()));
    }
    @GetMapping("/api/admin/access")
    boolean access(HttpServletRequest request){
        return isOwner(accounts.current(request));
    }
    private long requireOwner(HttpServletRequest request){
        var user=accounts.current(request);
        if(user==null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        if(!isOwner(user)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return user.user().id();
    }
    record Member(long id,String username,String nickname,String joined,boolean self,boolean suspended){}
    @GetMapping("/api/admin")
    Map<String,Object> overview(HttpServletRequest request,@RequestParam(defaultValue="") String q,
                                @RequestParam(defaultValue="0") int files,
                                @RequestParam(defaultValue="0") int page){
        long me=requireOwner(request);
        if(q.length()>64 || page<0 || page>100000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var users=db.query("""
            SELECT id,username,nickname,created_at,EXISTS(SELECT 1 FROM sm9_suspended b WHERE b.user_id=users.id) FROM users
            WHERE LOCATE(LOWER(?),LOWER(username))>0 OR LOCATE(LOWER(?),LOWER(nickname))>0
            ORDER BY id DESC LIMIT 21 OFFSET ?
            """,(rs,i)->new Member(rs.getLong(1),rs.getString(2),rs.getString(3),
              rs.getTimestamp(4).toInstant().toString(),me==rs.getLong(1),rs.getBoolean(5)),q,q,page*20);
        return Map.of("state",Map.of("notice",ops.read().notice(),"maintenance",ops.read().maintenance(),"errors",ops.failures()),"online",ops.online(null),"today",ops.today(),"files",ops.uploads(files),"users",users,"rooms",rooms.overview(),
            "total",db.queryForObject("SELECT COUNT(*) FROM users",Long.class),
            "lists",db.queryForObject("SELECT COUNT(*) FROM sm4_list",Long.class),
            "uploads",db.queryForObject("SELECT COUNT(*) FROM sm8_audio",Long.class),
            "bytes",db.queryForObject("SELECT COALESCE(SUM(bytes_total),0) FROM sm8_audio",Long.class));
    }
    @GetMapping("/api/status")
    Operations.State status(@RequestHeader(value="X-SyncMusic-Tab",required=false) String tab){
        ops.online(tab);
        return ops.read();
    }
    record Notice(String text){}
    @PostMapping("/api/admin/notice")
    void notice(HttpServletRequest request,@RequestBody Notice body){
        requireOwner(request);
        ops.publish(body.text());
    }
    @PostMapping("/api/admin/maintenance/{enabled}")
    void maintenance(HttpServletRequest request,@PathVariable boolean enabled){
        requireOwner(request);
        ops.maintenance(enabled);
        if(enabled) rooms.disconnectAll();
    }
    @PostMapping("/api/admin/suspend/{id}/{enabled}")
    void suspend(HttpServletRequest request,@PathVariable long id,@PathVariable boolean enabled){
        if(requireOwner(request)==id) throw new ResponseStatusException(HttpStatus.CONFLICT);
        ops.suspend(id,enabled);
    }
    @PostMapping("/api/admin/delete-upload/{id}")
    void delete(HttpServletRequest request,@PathVariable UUID id){
        requireOwner(request);
        ops.deleteUpload(id);
    }
    @GetMapping("/api/admin/reports")
    List<RoomSafety.Report> reports(HttpServletRequest request,@RequestParam(defaultValue="0") int page,
                                    @RequestParam(defaultValue="false") boolean reviewed){
        requireOwner(request);
        return safety.reports(page,reviewed);
    }
    @PostMapping("/api/admin/review/{id}/{reviewed}")
    void review(HttpServletRequest request,@PathVariable long id,@PathVariable boolean reviewed){
        requireOwner(request);
        db.update("UPDATE sm10_reports SET reviewed=?, reviewed_ms=? WHERE id=?",reviewed,reviewed?System.currentTimeMillis():null,id);
    }
    @PostMapping("/api/admin/logout/{id}")
    void revoke(HttpServletRequest request,@PathVariable long id){
        if(requireOwner(request)==id) throw new ResponseStatusException(HttpStatus.CONFLICT);
        db.update("DELETE FROM sm6_sessions WHERE user_id=?",id);
    }
    @PostMapping("/api/admin/close/{id}")
    void close(HttpServletRequest request,@PathVariable String id){
        requireOwner(request);
        rooms.closeRoom(id);
    }
}
