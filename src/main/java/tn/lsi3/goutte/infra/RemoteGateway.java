package tn.lsi3.goutte.infra;
import tn.lsi3.goutte.domain.*;
import tn.lsi3.goutte.domain.Model.*;
import java.rmi.*;
import java.rmi.registry.LocateRegistry;
import java.util.concurrent.atomic.AtomicLong;

/** Même le mode local passe par le stub et le réseau RMI. Pas de retry automatique des mutations. */
public final class RemoteGateway {
    private final String host,token;private final int port;
    private volatile WaterService stub;
    public final AtomicLong calls=new AtomicLong();
    public RemoteGateway(String host,int port,String token){this.host=host;this.port=port;this.token=token;}
    private WaterService service() throws RemoteException {
        WaterService current=stub;
        if(current==null) synchronized(this) {
            if(stub==null)try{stub=(WaterService)LocateRegistry.getRegistry(host,port).lookup("WaterInvestigation");}
            catch(NotBoundException e){throw new RemoteException("RMI service not registered",e);}
            current=stub;
        }
        return current;
    }
    public Snapshot snapshot() throws RemoteException {try{calls.incrementAndGet();return service().snapshot(token);}catch(RemoteException e){stub=null;throw e;}}
    public Outcome execute(Actor actor,Command command) throws RemoteException {try{calls.incrementAndGet();return service().execute(token,actor,command);}catch(RemoteException e){stub=null;throw e;}}
    public SimulationPlan simulation() throws RemoteException {try{calls.incrementAndGet();return service().simulation(token);}catch(RemoteException e){stub=null;throw e;}}
    public java.util.Map<String,Long> counters() throws RemoteException {try{return service().counters(token);}catch(RemoteException e){stub=null;throw e;}}
    public boolean ping(){try{calls.incrementAndGet();return service().ping(token);}catch(Exception e){stub=null;return false;}}
}
