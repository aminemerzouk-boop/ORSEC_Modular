package dz.orsec.core;

import com.sun.net.httpserver.*;
import dz.orsec.core.Domain.*;
import dz.orsec.core.Domain.Record;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.concurrent.*;

/** PC07-integrated lightweight LAN HTTP server. Training/demo only: no production authentication. */
public final class ServerHost {
    private HttpServer http;
    private ExecutorService executor;
    private final ServerEngine engine;
    private final String secret;private Discovery.Responder discovery;
    public ServerHost(Path data, String secret){this.engine=new ServerEngine(data);this.secret=secret;}
    public boolean running(){return http!=null;}
    public synchronized void start(int port)throws IOException{
        if(http!=null)return;
        http=HttpServer.create(new InetSocketAddress("0.0.0.0",port),0);
        http.createContext("/api/health",ex->{if(!auth(ex))return;answer(ex,200,"OK".getBytes());});
        http.createContext("/api/snapshot",ex->{if(!auth(ex))return;if(!ex.getRequestMethod().equals("GET")){answer(ex,405,new byte[0]);return;}answer(ex,200,Codec.state(engine.snapshotFor(Role.valueOf(ex.getRequestHeaders().getFirst("X-ORSEC-ROLE")))));});
        http.createContext("/api/apply",ex->{if(!auth(ex))return;String run=Exercise.run(engine.snapshot());if(!run.equals(java.util.Objects.toString(ex.getRequestHeaders().getFirst("X-ORSEC-RUN"),""))){answer(ex,409,"Exercice différent; synchronisez".getBytes());return;}if(!ex.getRequestMethod().equals("POST")){answer(ex,405,new byte[0]);return;}byte[] body=ex.getRequestBody().readNBytes(150000);try{Operation o=Codec.operation(body);String agent=ex.getRequestHeaders().getFirst("X-ORSEC-ROLE");if(!o.actor.equals(agent)){answer(ex,403,Codec.result(new Result("FORBIDDEN","Role mismatch",0,0)));return;}Result result=engine.apply(o);answer(ex,200,Codec.result(result));}catch(Exception err){answer(ex,400,Codec.result(new Result("INVALID",err.getMessage()==null?"Invalid request":err.getMessage(),0,0)));}});
        http.createContext("/api/reset",ex->{if(!auth(ex))return;if(!"PC07".equals(ex.getRequestHeaders().getFirst("X-ORSEC-ROLE"))||!"POST".equals(ex.getRequestMethod())){answer(ex,403,new byte[0]);return;}if(Exercise.current(engine.snapshot())!=null){answer(ex,409,"Utiliser Simulation pour recommencer une session".getBytes());return;}engine.reset();answer(ex,200,"RESET".getBytes());});
        http.createContext("/api/exercise",ex->{if(!auth(ex))return;if(!"POST".equals(ex.getRequestMethod())||!"PC07".equals(ex.getRequestHeaders().getFirst("X-ORSEC-ROLE"))){answer(ex,403,new byte[0]);return;}java.util.Map<String,String> q=new java.util.HashMap<>();for(String part:java.util.Objects.toString(ex.getRequestURI().getRawQuery(),"").split("&")){String[] kv=part.split("=",2);if(kv.length==2)q.put(kv[0],java.net.URLDecoder.decode(kv[1],java.nio.charset.StandardCharsets.UTF_8));}answer(ex,200,Codec.result(engine.exercise(q.getOrDefault("action",""),q.getOrDefault("scenario",""),java.util.Objects.toString(ex.getRequestHeaders().getFirst("X-ORSEC-RUN"),""))));});
        executor=Executors.newFixedThreadPool(8,r->{Thread t=new Thread(r,"orsec-http");t.setDaemon(true);return t;});http.setExecutor(executor);
        http.start();try{discovery=new Discovery.Responder(port);discovery.start();}catch(Exception ignored){}
    }
    private boolean auth(HttpExchange ex)throws IOException{if(!secret.equals(ex.getRequestHeaders().getFirst("X-ORSEC-DEMO-KEY"))||!java.util.Arrays.stream(Role.values()).anyMatch(r->r.name().equals(ex.getRequestHeaders().getFirst("X-ORSEC-ROLE")))){answer(ex,403,"Invalid demo key".getBytes());return false;}return true;}
    private static void answer(HttpExchange ex,int status,byte[] bytes)throws IOException{ex.getResponseHeaders().set("Content-Type","application/octet-stream");ex.sendResponseHeaders(status,bytes.length);try(OutputStream out=ex.getResponseBody()){out.write(bytes);}}
    public synchronized void stop(){if(discovery!=null){discovery.close();discovery=null;}if(http!=null){http.stop(0);http=null;if(executor!=null)executor.shutdownNow();}}
    public ServerEngine engine(){return engine;}
}
