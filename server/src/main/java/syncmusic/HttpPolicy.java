package syncmusic;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class HttpPolicy extends OncePerRequestFilter {
    private final Operations ops;
    HttpPolicy(Operations ops){this.ops=ops;}
    private static final class Window { long until;int count; }
    private final Map<String,Window> buckets=new HashMap<>();
    private synchronized boolean allowed(String key,int cap){
        long now=System.currentTimeMillis();
        if(buckets.size()>=4096)buckets.values().removeIf(w->w.until<=now);
        if(!buckets.containsKey(key)&&buckets.size()>=4096)return false;
        Window window=buckets.computeIfAbsent(key,k->new Window());
        if(now>=window.until){window.until=now+60000;window.count=0;}
        return ++window.count<=cap;
    }
    protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)throws ServletException,IOException{
        res.setHeader("X-Content-Type-Options","nosniff");
        res.setHeader("Referrer-Policy","no-referrer");
        res.setHeader("X-Frame-Options","DENY");
        res.setHeader("Content-Security-Policy","default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; font-src 'self' data:; img-src 'self' data: blob: https:; media-src 'self' blob: https:; connect-src 'self' wss: ws:; frame-ancestors 'none'; object-src 'none'; base-uri 'none'");
        if(req.isSecure())res.setHeader("Strict-Transport-Security","max-age=86400");
        String path=req.getRequestURI();
        if(Set.of("/","/login","/admin","/index.html","/sw.js","/manifest.webmanifest").contains(path))
            res.setHeader("Cache-Control","no-cache");
        if(path.startsWith("/api/")||path.startsWith("/ws/")){
            if(ops.read().maintenance() && !path.startsWith("/api/admin/") &&
                !Set.of("/api/status","/api/auth","/api/auth/login","/api/auth/logout").contains(path)){
                res.setHeader("Retry-After","60");
                res.setStatus(503);
                return;
            }
            res.setHeader("Cache-Control","no-store");
            boolean upload="/api/uploads".equals(path)&&"POST".equals(req.getMethod());
            if("POST".equals(req.getMethod())&&!"web".equals(req.getHeader("X-SyncMusic"))){res.sendError(403);return;}
            if("POST".equals(req.getMethod())&&!upload&&req.getContentLengthLong()>65536){res.sendError(413);return;}
            String kind=upload?"upload":path.equals("/api/search")?"search":path.startsWith("/ws/")?"socket":"api";
            int limit=switch(kind){case "upload" -> 30;case "search" -> 40;case "socket" -> 60;default -> 600;};
            if(!allowed(kind+":"+req.getRemoteAddr(),limit)){
                res.setHeader("Retry-After","60");res.sendError(429);return;
            }
        }
        try{
            chain.doFilter(req,res);
            if(res.getStatus()>=500) ops.recordFailure(path,res.getStatus());
        }catch(ServletException|IOException|RuntimeException e){
            ops.recordFailure(path,500);
            throw e;
        }
    }
}
