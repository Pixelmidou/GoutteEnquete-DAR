package tn.lsi3.goutte.infra;

import org.springframework.stereotype.Component;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ApplicationArguments;
import org.springframework.core.env.Environment;
import org.slf4j.*;
import jakarta.annotation.PreDestroy;
import tn.lsi3.goutte.domain.*;
import tn.lsi3.goutte.domain.Model.*;
import org.apache.activemq.broker.BrokerService;
import org.apache.activemq.broker.BrokerPlugin;
import org.apache.activemq.security.*;
import java.rmi.registry.*;
import java.rmi.server.UnicastRemoteObject;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Modes all / core / web / broker / simulator : même code, frontières réseau identiques. */
@Component
public class RuntimeCluster implements ApplicationRunner {
    private static final Logger log=LoggerFactory.getLogger(RuntimeCluster.class);
    private final Environment env;
    private final ScheduledExecutorService jobs=Executors.newScheduledThreadPool(3);
    private final List<Consumer<Event>> listeners=new CopyOnWriteArrayList<>();
    private BrokerService broker;private StateRepository repository;private InvestigationEngine engine;
    private Registry registry;private WaterService exported;private DatagramSocket receiver,sender;
    private ExecutorService receiverWorker;
    private final RemoteGateway remote;
    private JmsHub hub;
    private String lastError="";
    private volatile boolean ready,closing;
    private long sensorSequence;
    private final String bootId=UUID.randomUUID().toString();
    public RuntimeCluster(Environment env){this.env=env;remote=new RemoteGateway(p("rmi-host"),n("rmi-port"),p("token"));}
    private String p(String key){return env.getRequiredProperty("ge."+key);}
    private int n(String key){return Integer.parseInt(p(key));}
    public RemoteGateway remote(){return remote;}
    public void onEvent(Consumer<Event> listener){listeners.add(listener);}
    @Override public void run(ApplicationArguments args) throws Exception {
        String role=p("role");
        System.setProperty("sun.rmi.transport.tcp.responseTimeout","5000");
        System.setProperty("sun.rmi.transport.connectionTimeout","3000");
        // Limite la désérialisation Java RMI aux DTO et classes JDK réellement nécessaires.
        if(System.getProperty("jdk.serialFilter")==null)
            System.setProperty("jdk.serialFilter","maxdepth=40;maxrefs=40000;maxbytes=8388608;java.base/*;java.rmi/*;tn.lsi3.goutte.domain.*;!*");
        if(role.equals("all")||role.equals("broker"))startBroker();
        // Un broker embarqué utilise des threads daemon ; maintenir explicitement le rôle autonome vivant.
        if(role.equals("broker"))jobs.scheduleWithFixedDelay(()->log.debug("Broker heartbeat: {}",broker.isStarted()),30,30,TimeUnit.SECONDS);
        if(role.equals("all")||role.equals("core"))startCore();
        if(Set.of("all","core","web").contains(role)) {
            hub=new JmsHub(p("broker-url"),p("broker-user"),p("broker-password"),Set.of("all","web").contains(role)?e->listeners.forEach(l->l.accept(e)):null);
            jobs.scheduleWithFixedDelay(this::messagingTick,0,2,TimeUnit.SECONDS);
        }
        if(role.equals("all")||role.equals("simulator")) {
            sender=new DatagramSocket();
            jobs.scheduleWithFixedDelay(this::simulate,1,2,TimeUnit.SECONDS);
        }
        if(engine!=null)jobs.scheduleWithFixedDelay(()->guard(engine::expireLeases),1,1,TimeUnit.SECONDS);
        ready=true;
        log.info("GoutteEnquête ready | role={} | web={} | authors=Yassine Lamouchi, Mohamed Khabou | LSI3 2.1",role,Set.of("all","web").contains(role)?"http://localhost:"+env.getProperty("server.port"):"off");
    }
    private void startBroker() throws Exception {
        broker=new BrokerService();broker.setBrokerName("goutte");broker.setPersistent(true);broker.setUseJmx(false);
        broker.setDataDirectory(Path.of(p("data"),"broker").toString());
        broker.getSystemUsage().getMemoryUsage().setLimit(32L*1024*1024);
        broker.getSystemUsage().getStoreUsage().setLimit(256L*1024*1024);
        broker.getSystemUsage().getTempUsage().setLimit(64L*1024*1024);
        broker.setPlugins(new BrokerPlugin[]{new SimpleAuthenticationPlugin(List.of(new AuthenticationUser(p("broker-user"),p("broker-password"),"water")))});
        broker.addConnector("tcp://0.0.0.0:"+n("broker-port")+"?maximumConnections=30&wireFormat.maxFrameSize=1048576");
        broker.start();broker.waitUntilStarted();
    }
    private void startCore() throws Exception {
        System.setProperty("java.rmi.server.hostname",p("rmi-host"));
        repository=new StateRepository(Path.of(p("data"),"water").toAbsolutePath().toString());
        engine=new InvestigationEngine(repository,p("token"),Clock.systemUTC());
        registry=LocateRegistry.createRegistry(n("rmi-port"));
        exported=(WaterService)UnicastRemoteObject.exportObject(engine,n("rmi-object-port"));registry.rebind("WaterInvestigation",exported);
        receiver=new DatagramSocket(n("udp-port"));receiverWorker=Executors.newSingleThreadExecutor();
        receiverWorker.submit(()->{
            byte[] buffer=new byte[2048];
            while(!closing){
                try{
                    DatagramPacket packet=new DatagramPacket(buffer,buffer.length);receiver.receive(packet);
                    if(packet.getLength()>=buffer.length){engine.rejected.incrementAndGet();continue;}
                    SensorFrame frame=Json.read(new String(packet.getData(),0,packet.getLength(),StandardCharsets.UTF_8),SensorFrame.class);
                    if(SensorSecurity.verify(p("ingest-secret"),frame))engine.ingest(frame);else engine.rejected.incrementAndGet();
                }catch(SocketException e){if(!closing)log.warn("UDP socket interrupted",e);}
                catch(Exception e){engine.rejected.incrementAndGet();log.debug("UDP frame rejected: {}",e.getMessage());}
            }
        });
    }
    private void messagingTick(){
        try {
            hub.ensureConnected();
            if(repository!=null)for(Event e:repository.pending()){hub.publish(e);repository.delivered(e.id());}
            lastError="";
        }catch(Exception e){lastError=e.getClass().getSimpleName();log.debug("JMS retry pending: {}",e.getMessage());}
    }
    private void simulate(){
        try{
            SimulationPlan plan=remote.simulation();if(plan.paused())return;
            InetAddress destination=InetAddress.getByName(p("udp-host"));
            for(SensorPlan s:plan.sensors()) {
                // Profil déterministe et petit bruit ; aucune mesure physique n'est prétendue.
                double rate=s.isolated()?0.08:s.baseline()+s.leak()+0.09*Math.sin(sensorSequence*0.35+s.id().hashCode());
                SensorFrame raw=new SensorFrame(s.id(),bootId,++sensorSequence,System.currentTimeMillis(),Math.max(0,rate),null);
                SensorFrame signed=new SensorFrame(raw.sensorId(),raw.bootId(),raw.sequence(),raw.time(),raw.rate(),SensorSecurity.sign(p("ingest-secret"),raw));
                byte[] bytes=Json.write(signed).getBytes(StandardCharsets.UTF_8);
                sender.send(new DatagramPacket(bytes,bytes.length,destination,n("udp-port")));
            }
        }catch(Exception e){log.debug("Simulator waiting for core: {}",e.getMessage());}
    }
    private void guard(Runnable task){try{task.run();}catch(Exception e){log.error("Scheduled operation failed",e);}}
    public Map<String,Object> diagnostics(){
        Map<String,Object> d=new LinkedHashMap<>();d.put("ready",ready);d.put("role",p("role"));d.put("rmi",remote.ping());d.put("rmiCalls",remote.calls.get());
        d.put("jms",hub!=null&&hub.connected);d.put("jndi",hub!=null);d.put("jmsSent",hub==null?0:hub.sent.get());d.put("jmsReceived",hub==null?0:hub.received.get());d.put("missionsReceived",hub==null?0:hub.missionCount.get());
        d.put("udpAccepted",engine==null?null:engine.accepted.get());d.put("udpRejected",engine==null?null:engine.rejected.get());
        try{d.put("outboxPending",repository==null?null:repository.pendingCount());}catch(Exception e){d.put("outboxPending",-1);}
        try{d.putAll(remote.counters());}catch(Exception ignored){}
        d.put("lastError",lastError);return d;
    }
    @PreDestroy public void close() throws Exception {
        closing=true;ready=false;jobs.shutdownNow();
        if(receiver!=null)receiver.close();if(sender!=null)sender.close();if(receiverWorker!=null)receiverWorker.shutdownNow();
        jobs.awaitTermination(6,TimeUnit.SECONDS);
        if(hub!=null)hub.close();
        if(engine!=null)UnicastRemoteObject.unexportObject(engine,true);
        if(registry!=null)UnicastRemoteObject.unexportObject(registry,true);
        if(repository!=null)repository.close();
        if(broker!=null){broker.stop();broker.waitUntilStopped();}
    }
}
