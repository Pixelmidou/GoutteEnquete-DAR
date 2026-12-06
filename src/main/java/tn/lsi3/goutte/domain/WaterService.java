package tn.lsi3.goutte.domain;

import java.rmi.*;
import tn.lsi3.goutte.domain.Model.*;

/** Contrat RMI : l'interface web n'accède jamais directement au dépôt ou au moteur. */
public interface WaterService extends Remote {
    Snapshot snapshot(String token) throws RemoteException;
    Outcome execute(String token, Actor actor, Command command) throws RemoteException;
    SimulationPlan simulation(String token) throws RemoteException;
    java.util.Map<String,Long> counters(String token) throws RemoteException;
    boolean ping(String token) throws RemoteException;
}
