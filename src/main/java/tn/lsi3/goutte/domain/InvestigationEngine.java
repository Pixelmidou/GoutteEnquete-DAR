package tn.lsi3.goutte.domain;

import tn.lsi3.goutte.domain.Model.*;
import tn.lsi3.goutte.infra.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

/** Invariants métier sous un verrou unique (instance centrale), commit H2 atomique avant publication. */
public final class InvestigationEngine implements WaterService {
    private State state;
    private final StateRepository repository;
    private final String secret;
    private final Clock clock;
    private final Map<String,Long> sequences = new LinkedHashMap<>();
    public final AtomicLong accepted = new AtomicLong(), rejected = new AtomicLong(), calls = new AtomicLong();
    public InvestigationEngine(StateRepository repository,String secret,Clock clock) throws Exception {
        this.repository=repository;this.secret=secret;this.clock=clock;this.state=repository.load();
    }
    private void authorize(String token) {
        calls.incrementAndGet();
        if(token==null || !MessageDigest.isEqual(secret.getBytes(StandardCharsets.UTF_8),token.getBytes(StandardCharsets.UTF_8)))
            throw new SecurityException("Invalid service token");
    }
    @Override public java.util.Map<String,Long> counters(String token) { authorize(token); try {return java.util.Map.of("udpAccepted",accepted.get(),"udpRejected",rejected.get(),"outboxPending",(long)repository.pendingCount());}catch(Exception e){throw new IllegalStateException(e);} }
    private long now(){return clock.millis();}
    @Override public synchronized Snapshot snapshot(String token) {authorize(token);return new Snapshot(now(),copy(state));}
    @Override public boolean ping(String token){authorize(token);return true;}
    @Override public synchronized SimulationPlan simulation(String token) {
        authorize(token);
        return new SimulationPlan(state.simulatorPaused,state.sectors.stream().map(s->new SensorPlan(s.id,s.baseline,s.leak,
            state.investigations.stream().anyMatch(t->t.sectorId.equals(s.id)&&t.status.equals("ACTIVE")))).toList());
    }
    @Override public synchronized Outcome execute(String token,Actor actor,Command c) {
        authorize(token);
        if(actor==null || actor.username()==null || !Set.of("COORDINATOR","AGENT").contains(actor.role())) return fail("FORBIDDEN");
        if(c==null||c.requestId()==null||!c.requestId().matches("[A-Za-z0-9-]{8,64}")||c.action()==null) return fail("INVALID_COMMAND");
        String key=actor.username()+":"+c.requestId();
        String fingerprint=c.action()+":"+c.sectorId()+":"+c.testId();
        Receipt existing=state.receipts.get(key);
        if(existing!=null) return existing.fingerprint().equals(fingerprint)?new Outcome(true,"REPLAYED",existing.target()):fail("IDEMPOTENCY_CONFLICT");
        State previous=copy(state);
        try {
            boolean admin=actor.role().equals("COORDINATOR");
            if(Set.of("INJECT","REPAIR","RESOLVE","RESET","PAUSE","RESUME").contains(c.action())&&!admin) throw new Rule("FORBIDDEN");
            String target;
            switch(c.action()) {
                case "START_TEST" -> target=start(actor,c.sectorId());
                case "COMPLETE_TEST" -> target=finish(actor,c.testId(),false);
                case "CANCEL_TEST" -> target=finish(actor,c.testId(),true);
                case "INJECT" -> {
                    Sector s=sector(c.sectorId());
                    if(state.simulatorPaused) throw new Rule("SIMULATOR_PAUSED");
                    if(s.leak>0) throw new Rule("ALREADY_INJECTED");
                    s.leak=7.8;s.repairedAt=0;target=s.id;
                }
                case "REPAIR" -> {
                    Sector s=sector(c.sectorId());
                    if(s.leak==0) throw new Rule("NO_SIMULATED_LEAK");
                    if(state.investigations.stream().anyMatch(t->t.sectorId.equals(s.id)&&t.status.equals("ACTIVE"))) throw new Rule("ACTIVE_TEST");
                    s.leak=0;s.repairedAt=now();target=s.id;
                }
                case "RESOLVE" -> {
                    Sector s=sector(c.sectorId());
                    Incident incident=state.incidents.stream().filter(i->i.sectorId.equals(s.id)&&!i.status.equals("RESOLVED")).findFirst().orElseThrow(()->new Rule("NO_INCIDENT"));
                    List<Sample> checks=s.samples.stream().filter(v->v.time()>s.repairedAt && v.time()>now()-15000).toList();
                    if(s.repairedAt==0||now()-s.lastSeen>8000||checks.size()<3||checks.stream().anyMatch(v->v.rate()>s.baseline+2)) throw new Rule("VERIFICATION_PENDING");
                    incident.status="RESOLVED";incident.resolvedAt=now();target=incident.id;
                }
                case "PAUSE" -> {state.simulatorPaused=true;target="sensors";}
                case "RESUME" -> {state.simulatorPaused=false;target="sensors";}
                case "RESET" -> {
                    if(state.investigations.stream().anyMatch(t->t.status.equals("ACTIVE"))) throw new Rule("ACTIVE_TEST");
                    long revision=state.revision;
                    // Conserver les reçus évite qu'un retry de RESET efface une deuxième fois le scénario.
                    LinkedHashMap<String,Receipt> receipts=state.receipts;
                    List<Audit> audit=state.audit;
                    state=State.initial();state.revision=revision;state.receipts=receipts;state.audit=audit;sequences.clear();target="campus";
                }
                default -> throw new Rule("INVALID_COMMAND");
            }
            state.receipts.put(key,new Receipt(c.requestId(),fingerprint,target,now()));
            while(state.receipts.size()>1000) state.receipts.remove(state.receipts.keySet().iterator().next());
            audit(actor.username(),c.action(),target,"RMI",c.requestId());
            commit(new Event(UUID.randomUUID().toString(),now(),c.action(),target,c.requestId()));
            return new Outcome(true,"OK",target);
        } catch(Rule e) {state=previous;return fail(e.getMessage());}
        catch(RuntimeException e) {state=previous;throw e;}
    }
    private String start(Actor actor,String sectorId) {
        Sector s=sector(sectorId);
        if(now()-s.lastSeen>8000) throw new Rule("STALE_SENSOR");
        // Les secteurs d'un même bâtiment partagent le compteur de référence : tests incompatibles.
        if(state.investigations.stream().anyMatch(t->t.building.equals(s.building)&&t.status.equals("ACTIVE"))) throw new Rule("SECTOR_LOCKED");
        List<Sample> baseline=s.samples.stream().filter(v->v.time()>now()-15000).toList();
        if(baseline.size()<3) throw new Rule("OBSERVATION_PENDING");
        Investigation t=new Investigation();t.id="T-"+UUID.randomUUID().toString().substring(0,8).toUpperCase(Locale.ROOT);
        t.sectorId=s.id;t.building=s.building;t.actor=actor.username();t.startedAt=now();t.expiresAt=now()+90000;
        t.beforeRate=baseline.stream().mapToDouble(Sample::rate).average().orElse(0);
        state.investigations.add(0,t);
        trimTests();
        state.incidents.stream().filter(i->i.sectorId.equals(s.id)&&!i.status.equals("RESOLVED")).forEach(i->i.status="INVESTIGATING");
        return t.id;
    }
    private String finish(Actor actor,String testId,boolean cancel) {
        Investigation t=state.investigations.stream().filter(v->v.id.equals(testId)).findFirst().orElseThrow(()->new Rule("TEST_NOT_FOUND"));
        if(!t.actor.equals(actor.username())&&!actor.role().equals("COORDINATOR")) throw new Rule("NOT_OWNER");
        if(!t.status.equals("ACTIVE")) throw new Rule("TEST_CLOSED");
        if(now()>t.expiresAt) throw new Rule("TEST_EXPIRED");
        if(cancel){t.status="CANCELLED";t.result="CANCELLED";}
        else {
            Sector s=sector(t.sectorId);
            List<Sample> during=s.samples.stream().filter(v->v.time()>t.startedAt+2000).toList();
            if(now()-s.lastSeen>8000) throw new Rule("STALE_SENSOR");
            if(now()-t.startedAt<8000||during.size()<3) throw new Rule("OBSERVATION_PENDING");
            t.duringRate=during.stream().mapToDouble(Sample::rate).average().orElse(0);
            t.reduction=Math.max(0,t.beforeRate-t.duringRate);
            t.result=t.reduction>2?"SIGNIFICANT_DROP":"INCONCLUSIVE";t.status="COMPLETED";
        }
        t.endedAt=now();
        state.incidents.stream().filter(i->i.sectorId.equals(t.sectorId)&&!i.status.equals("RESOLVED")).forEach(i->i.status="OPEN");
        return t.id;
    }
    /** Appelé uniquement après vérification HMAC de la trame UDP. */
    public synchronized boolean ingest(SensorFrame f) {
        if(f==null||f.bootId()==null||!f.bootId().matches("[A-Za-z0-9-]{8,64}")||f.sequence()<0||!Double.isFinite(f.rate())||f.rate()<0||f.rate()>10000||Math.abs(now()-f.time())>15000) {rejected.incrementAndGet();return false;}
        Sector s=state.sectors.stream().filter(v->v.id.equals(f.sensorId())).findFirst().orElse(null);
        if(s==null){rejected.incrementAndGet();return false;}
        String key=f.sensorId()+":"+f.bootId();
        if(f.sequence()<=sequences.getOrDefault(key,-1L)){rejected.incrementAndGet();return false;}
        State previous=copy(state);
        try {
            s.rate=Math.round(f.rate()*100)/100d;s.lastSeen=now();s.samples.add(new Sample(now(),s.rate));
            if(s.samples.size()>90)s.samples.remove(0);
            boolean isolated=state.investigations.stream().anyMatch(t->t.sectorId.equals(s.id)&&t.status.equals("ACTIVE"));
            Event event=null;
            List<Sample> recent=s.samples.subList(Math.max(0,s.samples.size()-3),s.samples.size());
            if(!isolated&&recent.size()==3&&recent.stream().allMatch(v->v.rate()>s.baseline+2)&&state.incidents.stream().noneMatch(i->i.sectorId.equals(s.id)&&!i.status.equals("RESOLVED"))) {
                Incident i=new Incident("I-"+UUID.randomUUID().toString().substring(0,8).toUpperCase(Locale.ROOT),s.id,now());state.incidents.add(0,i);
                while(state.incidents.size()>100) {int ix=state.incidents.size()-1;if(state.incidents.get(ix).status.equals("RESOLVED"))state.incidents.remove(ix);else break;}
                audit("sensor:"+s.id,"ANOMALY",i.id,"UDP",i.id);
                event=new Event(UUID.randomUUID().toString(),now(),"ANOMALY",s.id,i.id);
            }
            if(state.sectors.stream().allMatch(v->now()-v.lastSeen<=8000 && v.lastSeen>0) && now()-state.lastTrend>=1800) {
                state.lastTrend=now();
                state.trend.add(new Trend(now(),state.sectors.stream().mapToDouble(v->now()-v.lastSeen<=8000?v.rate:0).sum(),state.sectors.stream().mapToDouble(v->v.baseline).sum()));
                if(state.trend.size()>120)state.trend.remove(0);
                if(event==null)event=new Event(UUID.randomUUID().toString(),now(),"TELEMETRY",s.id,"udp");
            }
            commit(event);
            sequences.put(key,f.sequence());while(sequences.size()>1024)sequences.remove(sequences.keySet().iterator().next());
            accepted.incrementAndGet();return true;
        } catch(RuntimeException e){state=previous;throw e;}
    }
    public synchronized void expireLeases() {
        if(state.investigations.stream().noneMatch(t->t.status.equals("ACTIVE")&&now()>t.expiresAt))return;
        State previous=copy(state);
        try {
            for(Investigation t:state.investigations) if(t.status.equals("ACTIVE")&&now()>t.expiresAt){
                t.status="EXPIRED";t.result="EXPIRED";t.endedAt=now();audit("system","LEASE_EXPIRED",t.id,"RMI",t.id);
                state.incidents.stream().filter(i->i.sectorId.equals(t.sectorId)&&i.status.equals("INVESTIGATING")).forEach(i->i.status="OPEN");
            }
            commit(new Event(UUID.randomUUID().toString(),now(),"LEASE_EXPIRED","tests","system"));
        } catch(RuntimeException e){state=previous;throw e;}
    }
    private Sector sector(String id){return state.sectors.stream().filter(v->v.id.equals(id)).findFirst().orElseThrow(()->new Rule("SECTOR_NOT_FOUND"));}
    private void audit(String actor,String action,String target,String technology,String correlation){
        state.audit.add(0,new Audit(UUID.randomUUID().toString(),now(),actor,action,target,technology,correlation));
        if(state.audit.size()>250)state.audit.remove(state.audit.size()-1);
    }
    private void trimTests(){while(state.investigations.size()>100){int remove=-1;for(int i=state.investigations.size()-1;i>=0;i--)if(!state.investigations.get(i).status.equals("ACTIVE")){remove=i;break;}if(remove<0)break;state.investigations.remove(remove);}}
    private void commit(Event e){state.revision++;try{repository.save(state,e);}catch(Exception ex){throw new IllegalStateException("Persistence unavailable; command not committed",ex);}}
    private static State copy(State s){return Json.read(Json.write(s),State.class);}
    private static Outcome fail(String code){return new Outcome(false,code,null);}
    private static class Rule extends RuntimeException{Rule(String code){super(code);}}
}
