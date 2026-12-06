package tn.lsi3.goutte;

import org.junit.jupiter.api.*;
import tn.lsi3.goutte.domain.*;
import tn.lsi3.goutte.domain.Model.*;
import tn.lsi3.goutte.infra.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class InvestigationEngineTest {
    StateRepository repository;InvestigationEngine engine;MutableClock clock;long sequence;
    final Actor coordinator=new Actor("coordinateur","COORDINATOR"), yassine=new Actor("yassine","AGENT"),mohamed=new Actor("mohamed","AGENT");
    @BeforeEach void setup() throws Exception {clock=new MutableClock();repository=new StateRepository("mem:"+UUID.randomUUID());engine=new InvestigationEngine(repository,"secret",clock);}
    @AfterEach void close() throws Exception {repository.close();}
    Outcome command(Actor actor,String action,String sector,String test){return engine.execute("secret",actor,new Command(UUID.randomUUID().toString(),action,sector,test));}
    void frame(String id,double rate){assertTrue(engine.ingest(new SensorFrame(id,"boot-123456",++sequence,clock.millis(),rate,null)));}
    void warm(String id,double rate){for(int i=0;i<3;i++){frame(id,rate);clock.tick(2000);}}
    State state(){return engine.snapshot("secret").state();}
    @Test void invalidServiceTokenIsDenied(){assertThrows(SecurityException.class,()->engine.snapshot("wrong"));}
    @Test void agentCannotInject(){assertEquals("FORBIDDEN",command(yassine,"INJECT","B2",null).code());assertEquals(0,state().sectors.get(4).leak);}
    @Test void threeConsecutiveMeasurementsTriggerOneIncident(){warm("B2",9);assertEquals(1,state().incidents.size());frame("B2",10);assertEquals(1,state().incidents.size());}
    @Test void nonConsecutiveAbnormalReadingsDoNotTrigger(){frame("B2",9);clock.tick(2000);frame("B2",.6);clock.tick(2000);frame("B2",9);assertTrue(state().incidents.isEmpty());}
    @Test void staleSensorCannotStartTest(){warm("A1",1.2);clock.tick(9000);assertEquals("STALE_SENSOR",command(yassine,"START_TEST","A1",null).code());}
    @Test void sameBuildingIsLockedOtherBuildingIsAvailable(){for(int i=0;i<3;i++){frame("B2",9);frame("B1",1);frame("A1",1.2);clock.tick(2000);}assertTrue(command(yassine,"START_TEST","B2",null).ok());assertEquals("SECTOR_LOCKED",command(mohamed,"START_TEST","B1",null).code());assertTrue(command(mohamed,"START_TEST","A1",null).ok());}
    @Test void concurrentRequestsHaveOneWinner() throws Exception {
        warm("B2",9);ExecutorService pool=Executors.newFixedThreadPool(8);
        try{List<Callable<Outcome>> calls=new ArrayList<>();for(int i=0;i<8;i++)calls.add(()->command(yassine,"START_TEST","B2",null));
            long winners=0;for(Future<Outcome> result:pool.invokeAll(calls))if(result.get().ok())winners++;assertEquals(1,winners);assertEquals(1,state().investigations.size());
        }finally{pool.shutdownNow();}
    }
    @Test void idempotencyReplaysWithoutRepeatingMutation(){
        warm("B2",9);Command request=new Command(UUID.randomUUID().toString(),"START_TEST","B2",null);
        Outcome first=engine.execute("secret",yassine,request),second=engine.execute("secret",yassine,request);
        assertTrue(first.ok());assertEquals("REPLAYED",second.code());assertEquals(first.target(),second.target());assertEquals(1,state().investigations.size());
    }
    @Test void reusedKeyWithDifferentPayloadIsRejected(){String id=UUID.randomUUID().toString();engine.execute("secret",coordinator,new Command(id,"INJECT","B2",null));assertEquals("IDEMPOTENCY_CONFLICT",engine.execute("secret",coordinator,new Command(id,"INJECT","A1",null)).code());}
    @Test void nonOwnerCannotCancel(){warm("B2",9);String id=command(yassine,"START_TEST","B2",null).target();assertEquals("NOT_OWNER",command(mohamed,"CANCEL_TEST",null,id).code());assertTrue(command(coordinator,"CANCEL_TEST",null,id).ok());}
    @Test void analysisNeedsSettledSamples(){warm("B2",9);String id=command(yassine,"START_TEST","B2",null).target();assertEquals("OBSERVATION_PENDING",command(yassine,"COMPLETE_TEST",null,id).code());}
    @Test void validAnalysisCalculatesDecrease(){
        warm("B2",9);String id=command(yassine,"START_TEST","B2",null).target();
        for(int i=0;i<5;i++){clock.tick(2000);frame("B2",.08);}
        assertTrue(command(yassine,"COMPLETE_TEST",null,id).ok());Investigation test=state().investigations.get(0);assertEquals("SIGNIFICANT_DROP",test.result);assertEquals(8.92,test.reduction,.01);
    }
    @Test void expiredLeaseRestoresSimulationAndUnlocks(){warm("B2",9);command(yassine,"START_TEST","B2",null);clock.tick(91000);engine.expireLeases();assertEquals("EXPIRED",state().investigations.get(0).status);assertFalse(engine.simulation("secret").sensors().get(4).isolated());}
    @Test void resolutionRequiresRepairAndThreeNewNormalSamples(){
        command(coordinator,"INJECT","B2",null);warm("B2",9);assertEquals("VERIFICATION_PENDING",command(coordinator,"RESOLVE","B2",null).code());
        command(coordinator,"REPAIR","B2",null);clock.tick(2000);frame("B2",.6);assertEquals("VERIFICATION_PENDING",command(coordinator,"RESOLVE","B2",null).code());
        clock.tick(2000);frame("B2",.6);clock.tick(2000);frame("B2",.6);assertTrue(command(coordinator,"RESOLVE","B2",null).ok());assertEquals("RESOLVED",state().incidents.get(0).status);
    }
    @Test void duplicatesOldFramesAndInvalidValuesAreRejected(){
        SensorFrame f=new SensorFrame("A1","boot-123456",1,clock.millis(),1,null);assertTrue(engine.ingest(f));assertFalse(engine.ingest(f));
        assertFalse(engine.ingest(new SensorFrame("A1","boot-123456",2,clock.millis()-20000,1,null)));
        assertFalse(engine.ingest(new SensorFrame("A1","boot-123456",3,clock.millis(),Double.NaN,null)));
        assertFalse(engine.ingest(new SensorFrame("unknown","boot-123456",4,clock.millis(),1,null)));
    }
    @Test void hmacDetectsTampering(){SensorFrame f=new SensorFrame("A1","boot-123456",1,clock.millis(),1,null);String signature=SensorSecurity.sign("key",f);assertTrue(SensorSecurity.verify("key",new SensorFrame(f.sensorId(),f.bootId(),f.sequence(),f.time(),f.rate(),signature)));assertFalse(SensorSecurity.verify("key",new SensorFrame(f.sensorId(),f.bootId(),f.sequence(),f.time(),99,signature)));}
    @Test void stateAndOutboxAreCommittedTogether() throws Exception {command(coordinator,"INJECT","B2",null);assertEquals(7.8,repository.load().sectors.get(4).leak);assertEquals(1,repository.pendingCount());repository.delivered(repository.pending().get(0).id());assertEquals(0,repository.pendingCount());}
    @Test void restartReloadsCommittedState() throws Exception {command(coordinator,"INJECT","B2",null);InvestigationEngine restarted=new InvestigationEngine(repository,"secret",clock);assertEquals(7.8,restarted.snapshot("secret").state().sectors.get(4).leak);}
    @Test void returnedStateIsDefensiveCopy(){State copy=state();copy.sectors.clear();assertEquals(6,state().sectors.size());}
    @Test void resetPreservesAuditAndIdempotency(){command(coordinator,"INJECT","B2",null);Command reset=new Command(UUID.randomUUID().toString(),"RESET",null,null);assertTrue(engine.execute("secret",coordinator,reset).ok());command(coordinator,"INJECT","A1",null);assertEquals("REPLAYED",engine.execute("secret",coordinator,reset).code());assertEquals(7.8,state().sectors.get(0).leak);assertTrue(state().audit.size()>=3);}
    @Test void resetIsRejectedDuringActiveTest(){warm("B2",9);command(yassine,"START_TEST","B2",null);assertEquals("ACTIVE_TEST",command(coordinator,"RESET",null,null).code());}
    static class MutableClock extends Clock {
        long time=1800000000000L;void tick(long delta){time+=delta;}
        @Override public ZoneId getZone(){return ZoneOffset.UTC;}@Override public Clock withZone(ZoneId zone){return this;}@Override public Instant instant(){return Instant.ofEpochMilli(time);}@Override public long millis(){return time;}
    }
}
