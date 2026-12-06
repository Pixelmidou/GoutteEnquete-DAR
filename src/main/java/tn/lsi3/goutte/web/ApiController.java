package tn.lsi3.goutte.web;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.scheduling.annotation.Scheduled;
import jakarta.servlet.http.HttpServletRequest;
import tn.lsi3.goutte.infra.*;
import tn.lsi3.goutte.domain.Model.*;
import java.rmi.RemoteException;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

@RestController
@RequestMapping("/api")
@ConditionalOnWebApplication(type=ConditionalOnWebApplication.Type.SERVLET)
public class ApiController {
    private final RuntimeCluster runtime;private final WeatherService weather;
    private final List<SseEmitter> emitters=new CopyOnWriteArrayList<>();
    public ApiController(RuntimeCluster runtime,WeatherService weather){
        this.runtime=runtime;this.weather=weather;
        runtime.onEvent(e->broadcast("water-event",e));
    }
    @GetMapping("/auth/csrf") public Map<String,String> csrf(HttpServletRequest req){CsrfToken token=(CsrfToken)req.getAttribute(CsrfToken.class.getName());return Map.of("token",token.getToken(),"headerName",token.getHeaderName());}
    @GetMapping("/health") public Map<String,Object> health(){return Map.of("status","UP","application","GoutteEnquete","version","1.0.0");}
    @GetMapping("/me") public Map<String,String> me(Authentication auth){return Map.of("username",auth.getName(),"role",role(auth));}
    @GetMapping("/snapshot") public Snapshot snapshot() throws RemoteException {return runtime.remote().snapshot();}
    @GetMapping("/diagnostics") public Map<String,Object> diagnostics(){return runtime.diagnostics();}
    @GetMapping("/weather") public Map<String,Object> weather(){return weather.current();}
    @PostMapping("/commands") public ResponseEntity<Outcome> command(@RequestBody Command command,Authentication auth) throws RemoteException {
        Outcome result=runtime.remote().execute(new Actor(auth.getName(),role(auth)),command);
        return ResponseEntity.status(result.ok()?200:result.code().equals("FORBIDDEN")||result.code().equals("NOT_OWNER")?403:409).body(result);
    }
    @GetMapping(value="/events",produces=MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(){
        if(emitters.size()>=100)throw new IllegalStateException("Too many event streams");
        SseEmitter emitter=new SseEmitter(120000L);emitters.add(emitter);
        emitter.onCompletion(()->emitters.remove(emitter));emitter.onTimeout(()->{emitters.remove(emitter);emitter.complete();});emitter.onError(e->emitters.remove(emitter));
        try{emitter.send(SseEmitter.event().name("ready").data(Map.of("connected",true)));}catch(Exception e){emitters.remove(emitter);}
        return emitter;
    }
    @Scheduled(fixedDelay=15000) public void heartbeat(){broadcast("heartbeat",Map.of("time",System.currentTimeMillis()));}
    private void broadcast(String name,Object event){
        for(SseEmitter emitter:emitters)try{emitter.send(SseEmitter.event().name(name).data(event));}
        catch(Exception e){emitters.remove(emitter);emitter.complete();}
    }
    @GetMapping(value="/export/audit.csv",produces="text/csv;charset=UTF-8")
    public ResponseEntity<String> csv() throws RemoteException {
        StringBuilder text=new StringBuilder("\uFEFFtime,actor,action,target,technology,correlationId\r\n");
        for(Audit a:runtime.remote().snapshot().state().audit)text.append(String.join(",",cell(java.time.Instant.ofEpochMilli(a.time()).toString()),cell(a.actor()),cell(a.action()),cell(a.target()),cell(a.technology()),cell(a.correlationId()))).append("\r\n");
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=goutte-audit.csv").body(text.toString());
    }
    @GetMapping(value="/export/state.json",produces="application/json") public ResponseEntity<Snapshot> export() throws RemoteException {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=goutte-enquete.json").body(runtime.remote().snapshot());
    }
    private static String cell(String v){if(v==null)v="";if(v.matches("^[=+@\\-].*"))v="'"+v;return "\""+v.replace("\"","\"\"")+"\"";}
    private static String role(Authentication auth){return auth.getAuthorities().stream().anyMatch(a->a.getAuthority().equals("ROLE_COORDINATOR"))?"COORDINATOR":"AGENT";}
    @ExceptionHandler({org.springframework.web.context.request.async.AsyncRequestNotUsableException.class,org.springframework.web.context.request.async.AsyncRequestTimeoutException.class})
    public void streamClosed(){ /* Déconnexion/expiration SSE normale : aucune réponse JSON à écrire sur un flux fermé. */ }
    @ExceptionHandler(RemoteException.class) public ResponseEntity<Map<String,String>> unavailable(){return ResponseEntity.status(503).body(Map.of("code","SERVICE_UNAVAILABLE"));}
    @ExceptionHandler({IllegalArgumentException.class,org.springframework.http.converter.HttpMessageNotReadableException.class}) public ResponseEntity<Map<String,String>> badRequest(){return ResponseEntity.badRequest().body(Map.of("code","INVALID_COMMAND"));}
    @ExceptionHandler(Exception.class) public ResponseEntity<Map<String,String>> error(Exception e){org.slf4j.LoggerFactory.getLogger(getClass()).error("API operation failed",e);return ResponseEntity.internalServerError().body(Map.of("code","INTERNAL_ERROR"));}
}
