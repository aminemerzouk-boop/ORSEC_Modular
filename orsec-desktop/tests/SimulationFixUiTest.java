import dz.orsec.core.*;import dz.orsec.core.Domain.*;import dz.orsec.core.Domain.Record;import javafx.application.*;import javafx.scene.*;import javafx.scene.control.*;import javafx.scene.layout.*;import javafx.scene.paint.Color;import javafx.stage.*;import java.nio.file.*;import java.util.*;import java.util.concurrent.*;
public class SimulationFixUiTest{
 static DesktopApp app;static Stage stage;static ServerHost host;static int n;
 static void yes(boolean b,String s){if(!b)throw new AssertionError(s);System.out.println("CHECK "+(++n)+": "+s);}
 static Object call(String method,Class<?>[] t,Object...a)throws Exception{return UiRegression.call(app,method,t,a);}
 static void fx(UiRegression.Throwing r)throws Exception{UiRegression.fx(r);}
 public static void main(String[] args)throws Exception{
 System.setProperty("orsec.demo","true");System.setProperty("user.home",Files.createTempDirectory("fix-ui-").toString());
 host=new ServerHost(AppPaths.data().resolve("state.bin"),"orsec-training-2026");host.start(4178);host.engine().exercise("start","Séisme","");host.engine().exercise("jump","4",Exercise.run(host.engine().snapshot()));
 Record order=Record.of("ORDER","MESSAGE","Ordre initial","PC01","ENVOYÉ","Test","Béjaïa",0,0).put("recipients","PC02,PC03,PC05").put("category","Ordre").put("ackRequired","Oui");host.engine().apply(Operation.create(Role.PC01,order));
 Platform.startup(()->{});Platform.setImplicitExit(false);UiRegression.out=Path.of("work/simulation-fix-ui");Files.createDirectories(UiRegression.out);
 try{
 fx(()->{app=new DesktopApp();stage=new Stage();app.start(stage);var f=DesktopApp.class.getDeclaredField("server");f.setAccessible(true);f.set(app,host);call("openRole",new Class[]{Role.class},Role.PC02);});
 UxRegression.waitFor(()->!(Boolean)UxRegression.getUnchecked(app,"opening"));
 fx(()->{call("refresh",new Class[]{});stage.getScene().getRoot().applyCss();Button nav=stage.getScene().getRoot().lookupAll(".nav-button").stream().filter(x->x instanceof Button b&&!b.getStyleClass().contains("selected")).map(x->(Button)x).findFirst().orElseThrow();yes(((Color)nav.getTextFill()).getBrightness()<.45&&((Color)nav.getBackground().getFills().get(0).getFill()).getBrightness()>.85,"PC02 navigation has dark text on a light surface");yes(stage.getScene().lookup("#exercise-banner").lookupAll(".label").stream().filter(x->x instanceof Label l&&l.getText().startsWith("▣ PC")).count()==7,"all seven PC badges in progress banner");UiRegression.screenshot(stage.getScene(),"01-PC02-contrast");
 call("showSection",new Class[]{String.class},"Carte SIG");stage.getScene().getRoot().applyCss();yes(stage.getScene().getRoot().lookupAll(".check-box").stream().anyMatch(x->x instanceof CheckBox c&&c.getText().equals("Exercice courant uniquement")&&c.isSelected()),"map scope enabled");yes(stage.getScene().getRoot().lookupAll(".check-box").stream().anyMatch(x->x instanceof CheckBox c&&c.getText().equals("Équipe")&&!c.isSelected()&&c.getGraphic()!=null),"inventory opt-in with colour legend");UiRegression.screenshot(stage.getScene(),"02-map-scope");
 call("showSection",new Class[]{String.class},"Communications");stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();yes(stage.getScene().getRoot().lookupAll(".combo-box").stream().anyMatch(x->x instanceof ComboBox<?> c&&"Toutes accessibles".equals(c.getValue())),"communication starts with all accessible transmissions");
 call("showLanding",new Class[]{});call("openRole",new Class[]{Role.class},Role.PC07);});
 UxRegression.waitFor(()->!(Boolean)UxRegression.getUnchecked(app,"opening"));
 fx(()->{call("showSection",new Class[]{String.class},"Simulation");yes(!Sprint4UiTest.find(stage.getScene().getRoot(),"Valider l'étape et continuer").isDisabled(),"PC7 button enabled despite private order");yes(stage.getScene().lookup("#exercise-jump")!=null,"jump control visible for director");UiRegression.screenshot(stage.getScene(),"03-PC07-director");stage.close();});
 ClientService director=(ClientService)UiRegression.get(app,"client");director.exercise("jump","7");director.sync();yes(Exercise.current(director.getState()).number==6,"PC7 HTTP jump updates shared session");ClientService other=new ClientService(Role.PC01);other.configure("127.0.0.1","orsec-training-2026");other.sync();yes(other.exercise("jump","4").contains("403"),"PC1 cannot jump via HTTP");
 System.out.println("ALL "+n+" SIMULATION UI CHECKS PASSED");
 }catch(Throwable e){e.printStackTrace();System.exit(1);}finally{try{((ScheduledExecutorService)UiRegression.get(app,"ticker")).shutdownNow();}catch(Exception ignored){}host.stop();Platform.exit();}
 }}
