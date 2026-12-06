package tn.lsi3.goutte.domain;

import java.io.Serializable;
import java.util.*;

/** DTO explicites partagés par RMI, JSON et le stockage. Aucun objet HTTP/JMS dans le domaine. */
public final class Model {
    private Model() {}
    public static class Sector implements Serializable {
        public String id, building, nameKey;
        public double baseline, rate, leak;
        public long lastSeen, repairedAt;
        public List<Sample> samples = new ArrayList<>();
        public Sector() {}
        public Sector(String id, String building, String nameKey, double baseline) {
            this.id=id; this.building=building; this.nameKey=nameKey; this.baseline=baseline;
        }
    }
    public record Sample(long time, double rate) implements Serializable {}
    public static class Incident implements Serializable {
        public String id, sectorId, status="OPEN", severity="HIGH";
        public long createdAt, resolvedAt;
        public Incident() {}
        public Incident(String id,String sectorId,long now) {this.id=id;this.sectorId=sectorId;this.createdAt=now;}
    }
    public static class Investigation implements Serializable {
        public String id, sectorId, building, actor, status="ACTIVE", result="PENDING";
        public long startedAt, endedAt, expiresAt;
        public double beforeRate, duringRate, reduction;
        public Investigation() {}
    }
    public record Audit(String id,long time,String actor,String action,String target,String technology,String correlationId) implements Serializable {}
    public record Trend(long time,double rate,double expected) implements Serializable {}
    public record Receipt(String requestId,String fingerprint,String target,long time) implements Serializable {}
    public static class State implements Serializable {
        public long revision;
        public List<Sector> sectors = new ArrayList<>();
        public List<Incident> incidents = new ArrayList<>();
        public List<Investigation> investigations = new ArrayList<>();
        public List<Audit> audit = new ArrayList<>();
        public List<Trend> trend = new ArrayList<>();
        public LinkedHashMap<String,Receipt> receipts = new LinkedHashMap<>();
        public boolean simulatorPaused;
        public long lastTrend;
        public State() {}
        public static State initial() {
            State s=new State();
            s.sectors.add(new Sector("A1","A","sector.A1",1.2));
            s.sectors.add(new Sector("A2","A","sector.A2",0.8));
            s.sectors.add(new Sector("A3","A","sector.A3",1.6));
            s.sectors.add(new Sector("B1","B","sector.B1",1.0));
            s.sectors.add(new Sector("B2","B","sector.B2",0.6));
            s.sectors.add(new Sector("B3","B","sector.B3",1.4));
            return s;
        }
    }
    public record Snapshot(long serverTime,State state) implements Serializable {}
    public record Actor(String username,String role) implements Serializable {}
    public record Command(String requestId,String action,String sectorId,String testId) implements Serializable {}
    public record Outcome(boolean ok,String code,String target) implements Serializable {}
    public record Event(String id,long time,String kind,String target,String correlationId) implements Serializable {}
    public record SensorFrame(String sensorId,String bootId,long sequence,long time,double rate,String signature) {}
    public record SensorPlan(String id,double baseline,double leak,boolean isolated) implements Serializable {}
    public record SimulationPlan(boolean paused,List<SensorPlan> sensors) implements Serializable {}
}
