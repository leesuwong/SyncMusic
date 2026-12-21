package syncmusic;

import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.*;
import java.security.SecureRandom;
import java.util.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import org.springframework.web.server.ResponseStatusException;
import syncmusic.db.UserDAO;
import syncmusic.model.*;
import syncmusic.auth.*;

@RestController
@RequestMapping("/api/auth")
public class Accounts {
    private final UserDAO users;
    private final SecureRandom random=new SecureRandom();
    private final EmailService email;
    private final VerificationMail mail;
    private final Map<String,ArrayDeque<Long>> limits=new HashMap<>();
    private static final String COOKIE="sm6";
    public Accounts(UserDAO users, org.springframework.core.env.Environment env){
        this.users=users;
        boolean temporary = env.acceptsProfiles(org.springframework.core.env.Profiles.of("render"))
            && env.getRequiredProperty("spring.datasource.url").startsWith("jdbc:h2:mem:");
        mail=new VerificationMail(System.getenv(), !temporary);
        if(!mail.configured()) org.slf4j.LoggerFactory.getLogger(Accounts.class)
            .warn("Email verification unavailable: {}",temporary?"temporary Render database":"check Brevo sender/key or SMTP configuration");
        email=new EmailService(users,mail,bytes(),System::currentTimeMillis,id->{});
    }
    private byte[] bytes(){byte[] b=new byte[32];random.nextBytes(b);return b;}
    @PreDestroy void close(){email.close();}
    @Scheduled(fixedDelay=3600000) public void clean(){users.cleanup();}
    private synchronized void limit(String scope,int max){
        long now=System.currentTimeMillis();
        limits.entrySet().removeIf(e->e.getValue().isEmpty()||e.getValue().peekLast()<now-60000);
        var times=limits.computeIfAbsent(scope,k->new ArrayDeque<>());
        while(!times.isEmpty()&&times.peekFirst()<now-60000)times.removeFirst();
        if(times.size()>=max)throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        times.add(now);
    }
    record Profile(String username,String nickname,boolean verified){}
    record Status(Profile profile,boolean mailConfigured){}
    record Login(String username,String password,boolean remember){
        public String toString(){return "[private]";}
    }
    private Status status(UserDAO.Account a){
        return new Status(a==null?null:new Profile(a.user().username(),a.user().nickname(),a.verified()),mail.configured());
    }
    private static String token(HttpServletRequest req){
        if(req.getCookies()!=null)for(Cookie c:req.getCookies())if(COOKIE.equals(c.getName()))return c.getValue();
        return null;
    }
    private static void cookie(HttpServletRequest req,HttpServletResponse res,String token,int age){
        Cookie c=new Cookie(COOKIE,token);c.setHttpOnly(true);c.setSecure(req.isSecure());c.setPath("/api");
        c.setAttribute("SameSite","Strict");c.setMaxAge(age);res.addCookie(c);
    }
    UserDAO.Account current(HttpServletRequest req){return users.resolve(token(req));}
    private void end(HttpServletRequest req){
        users.revoke(token(req));
        HttpSession s=req.getSession(false);if(s!=null)s.invalidate();
    }
    @GetMapping
    Status me(HttpServletRequest req,HttpServletResponse res){
        res.setHeader("Cache-Control","no-store");
        var user=current(req);
        if(user==null&&token(req)!=null)cookie(req,res,"",0);
        return status(user);
    }
    @PostMapping(value="/login",headers="X-SyncMusic=web")
    Status login(@RequestBody Login input,HttpServletRequest req,HttpServletResponse res){
        limit("login:"+req.getRemoteAddr(),20);
        String name=Objects.toString(input.username,"").strip();
        if(!name.matches("[a-zA-Z0-9_.-]{3,32}")||input.password==null||input.password.length()>128)
            throw new IllegalArgumentException("아이디 또는 비밀번호를 확인하세요.");
        limit("name:"+UserDAO.tag(name.toLowerCase(Locale.ROOT)),8);
        var user=users.authenticate(name,input.password);
        end(req);
        String t=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes());
        int seconds=input.remember?2592000:43200;
        users.issue(t,user,System.currentTimeMillis()+1000L*seconds);
        cookie(req,res,t,input.remember?seconds:-1);
        return status(user);
    }
    @PostMapping(value="/logout",headers="X-SyncMusic=web")
    Status logout(HttpServletRequest req,HttpServletResponse res){
        end(req);cookie(req,res,"",0);return status(null);
    }
    @PostMapping(value="/email",headers="X-SyncMusic=web")
    EmailResult verification(@RequestBody EmailAction action,HttpServletRequest req,HttpServletResponse res)throws Exception{
        res.setHeader("Cache-Control","no-store");
        limit("email:"+req.getRemoteAddr(),45);
        if(!mail.configured())throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        if("REQUEST".equals(action.action())){
            limit("send:"+req.getRemoteAddr(),10);
            limit("to:"+UserDAO.tag(EmailService.email(action.email())),5);
        }
        var user=current(req);
        return email.handle(action,user==null?null:user.user());
    }
    record Edit(String nickname,String current,String next){
        public String toString(){return "[private]";}
    }
    private UserDAO.Account required(HttpServletRequest req){
        var user=current(req);
        if(user==null)throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return user;
    }
    @PostMapping(value="/nickname",headers="X-SyncMusic=web")
    Status rename(@RequestBody Edit e,HttpServletRequest req){
        var user=required(req);
        limit("nickname:"+user.user().id(),10);
        users.rename(user.user().id(),e.nickname());
        return status(current(req));
    }
    @PostMapping(value="/password",headers="X-SyncMusic=web")
    Status change(@RequestBody Edit e,HttpServletRequest req,HttpServletResponse res){
        var user=required(req);
        limit("password:"+user.user().id(),5);
        String fresh=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes());
        users.replacePassword(user,e.current(),e.next(),fresh,System.currentTimeMillis()+43200000L);
        cookie(req,res,fresh,-1);
        return status(user);
    }
    @org.springframework.beans.factory.annotation.Autowired @org.springframework.context.annotation.Lazy RoomHub hub;
    @org.springframework.beans.factory.annotation.Autowired Privacy privacy;
    @org.springframework.beans.factory.annotation.Autowired @org.springframework.context.annotation.Lazy Admin admin;

    record Withdrawal(String current,String confirm){
        public String toString(){return "[private]";}
    }
    @PostMapping(value="/withdraw",headers="X-SyncMusic=web")
    Status withdraw(@RequestBody Withdrawal e,HttpServletRequest req,HttpServletResponse res){
        var user=required(req);
        limit("withdraw:"+user.user().id(),5);
        if(admin.isOwner(user))throw new IllegalArgumentException("관리자 계정은 먼저 관리자 권한을 이전하세요.");
        if(!"탈퇴".equals(e.confirm()) || e.current()==null || e.current().length()>128)
            throw new IllegalArgumentException("현재 비밀번호와 탈퇴 문구를 확인하세요.");
        var checked=users.authenticate(user.user().username(),e.current());
        if(user.user().id()!=checked.user().id() || !user.hash().equals(checked.hash()))throw new ResponseStatusException(HttpStatus.CONFLICT);
        privacy.erase(user);
        hub.forget(CollectionApi.key("member:"+user.user().id()));
        end(req);cookie(req,res,"",0);
        return status(null);
    }
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String,String> invalid(IllegalArgumentException ex){return Map.of("message",ex.getMessage());}
}
