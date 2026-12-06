package tn.lsi3.goutte.infra;

import tn.lsi3.goutte.domain.Model.*;
import java.sql.*;
import java.nio.file.*;
import java.util.*;

/** Snapshot + transactional outbox : un événement métier n'est pas perdu si JMS tombe. */
public final class StateRepository implements AutoCloseable {
    private final Connection db;
    public StateRepository(String path) throws Exception {
        if (!path.startsWith("mem:")) Files.createDirectories(Path.of(path).toAbsolutePath().getParent());
        db=DriverManager.getConnection("jdbc:h2:"+path+";DB_CLOSE_ON_EXIT=FALSE", "sa", "");
        try(Statement s=db.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS app_state(id INT PRIMARY KEY, payload CLOB NOT NULL)");
            s.execute("CREATE TABLE IF NOT EXISTS outbox(id VARCHAR(64) PRIMARY KEY, payload CLOB NOT NULL)");
        }
    }
    public synchronized State load() throws SQLException {
        try(Statement s=db.createStatement();ResultSet r=s.executeQuery("SELECT payload FROM app_state WHERE id=1")) {
            return r.next()?Json.read(r.getString(1),State.class):State.initial();
        }
    }
    public synchronized void save(State state,Event event) throws SQLException {
        db.setAutoCommit(false);
        try {
            try(PreparedStatement p=db.prepareStatement("MERGE INTO app_state KEY(id) VALUES(1,?)")) {
                p.setString(1,Json.write(state));p.executeUpdate();
            }
            if(event!=null) try(PreparedStatement p=db.prepareStatement("INSERT INTO outbox VALUES(?,?)")) {
                p.setString(1,event.id());p.setString(2,Json.write(event));p.executeUpdate();
            }
            db.commit();
        } catch(Exception e) {db.rollback();throw new SQLException("State transaction failed",e);}
        finally {db.setAutoCommit(true);}
    }
    public synchronized List<Event> pending() throws SQLException {
        List<Event> events=new ArrayList<>();
        try(Statement s=db.createStatement();ResultSet r=s.executeQuery("SELECT payload FROM outbox LIMIT 100")) {
            while(r.next()) events.add(Json.read(r.getString(1),Event.class));
        }
        return events;
    }
    public synchronized void delivered(String id) throws SQLException {
        try(PreparedStatement p=db.prepareStatement("DELETE FROM outbox WHERE id=?")) {p.setString(1,id);p.executeUpdate();}
    }
    public synchronized int pendingCount() throws SQLException {
        try(Statement s=db.createStatement();ResultSet r=s.executeQuery("SELECT COUNT(*) FROM outbox")) {r.next();return r.getInt(1);}
    }
    @Override public synchronized void close() throws SQLException {db.close();}
}
