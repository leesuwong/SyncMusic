import syncmusic.db.*;
import syncmusic.infrastructure.database.Migrations;
public class LegacyProbe {
 public static void main(String[] args)throws Exception{
 String name=System.getenv("TEST_DB"),url=System.getenv("SYNC_DB_URL"),pw=System.getenv("TEST_SECRET");
 if(!name.matches("syncmusic_test_[0-9a-f]{8}")||!url.startsWith("jdbc:mysql://127.0.0.1:33764/"+name+"?"))throw new IllegalStateException();
 try(var db=new DBConnection(url,System.getenv("SYNC_DB_USER"),System.getenv("SYNC_DB_PASSWORD"))){
 var users=new UserDAO(db);
 if(args[0].equals("seed")){
 Migrations.migrate(db,false);
 users.registerVerified("bridgeuser",pw,"하늘","bridge@example.invalid");
 users.registerVerified("bridgeother",pw,"바다","other@example.invalid");
 }
 Migrations.validate(db);
 if(users.login("bridgeuser",pw)==null)throw new IllegalStateException();
 }
 }
}
