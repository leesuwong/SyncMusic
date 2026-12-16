package syncmusic;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
@Controller
class LoginPage {
 @GetMapping(value="/manifest.webmanifest",produces="application/manifest+json")
 @org.springframework.web.bind.annotation.ResponseBody
 org.springframework.core.io.Resource manifest(){
     return new org.springframework.core.io.ClassPathResource("static/manifest.webmanifest");
 }
 @GetMapping({"/login","/admin"}) String login(){return "forward:/index.html";}
}
