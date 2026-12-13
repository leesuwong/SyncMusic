package syncmusic;
import static org.junit.jupiter.api.Assertions.*;
import static syncmusic.DesktopSmokeTest.*;
import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.stage.Stage;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import syncmusic.ui.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

@EnabledIfSystemProperty(named="syncmusic.lpMenu", matches="true")
class LpMenuTest {
 @Test @Timeout(130) void circularLpAndMenusSurviveUpdates() throws Exception {
  Path out=Files.createDirectories(Path.of("target", "desktop-smoke"));
  TestDatabase db=new TestDatabase(); db.reset();
  var user=db.store.register("lp_menu_test", "TestPassword9!", "메뉴 검증");
  var song=db.song(out, 1, 60000);
  db.store.addPersonal(user.id(),db.store.collections(user.id()).get(0).id(),List.of(song.id()));
  var room=db.store.rooms().create("LP 메뉴 검증",user.id());
  db.store.rooms().add(room.id(),List.of(song),user.id());
  CountDownLatch started=new CountDownLatch(1); Platform.startup(started::countDown);
  assertTrue(started.await(10,TimeUnit.SECONDS));
  Platform.setImplicitExit(false);
  System.setProperty("syncmusic.data",Files.createTempDirectory(out,"menu-profile-").toAbsolutePath().toString());
  System.setProperty("syncmusic.cache",Files.createTempDirectory(out,"menu-cache-").toAbsolutePath().toString());
  SyncMusicApp app=fx(SyncMusicApp::new); Stage stage=fx(Stage::new);
  try(MusicServer server=new MusicServer("127.0.0.1",0,db.store)) {
   fx(()->{ app.start(stage); stage.setWidth(1440); stage.setHeight(1000); return null; });
   double angle=fx(()->((LpView)stage.getScene().lookup("#authLp")).angle());
   waitFor(()->Math.abs(((LpView)stage.getScene().lookup("#authLp")).angle()-angle)>8);
   fx(()->{ capture(stage,"lp-menu-login.png"); field(stage,"portField").setText(""+server.port()); field(stage,"usernameField").setText("lp_menu_test"); field(stage,"passwordField").setText("TestPassword9!"); button(stage,"connectButton").fire(); return null; });
   waitFor(()->value(app,"files")!=null && !((javafx.scene.Node)value(app,"authView")).isVisible());
   fx(()->{ button(stage,"roomsPageButton").fire(); return null; });
   waitFor(()->!((ListView<?>)stage.getScene().lookup("#roomList")).getItems().isEmpty());
   fx(()->{ ((ListView<?>)stage.getScene().lookup("#roomList")).getSelectionModel().selectFirst(); button(stage,"joinRoomButton").fire(); return null; });
   waitFor(()->value(app,"roomId")!=null && !table(stage,"sharedPlaylist").getItems().isEmpty());
   Thread.sleep(500);
   System.out.println("LP_MENU_CHECK_START");
   PlaylistMenuChecks.verify(app,stage);
   System.out.println("LP_MENU_CHECK_DONE");
   LpViewChecks.verify();
   System.out.println("LP_ROTATION_CHECK_DONE");
  } finally { fx(()->{app.stop();stage.close();return null;});Platform.exit();db.db.close(); }
 }
}
