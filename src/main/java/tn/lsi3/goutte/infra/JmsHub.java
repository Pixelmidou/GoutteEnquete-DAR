package tn.lsi3.goutte.infra;

import jakarta.jms.*;
import javax.naming.*;
import tn.lsi3.goutte.domain.Model.Event;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** JNDI réel + JMS. Publication transactionnelle Topic + Queue ; livraison au moins une fois. */
public final class JmsHub implements AutoCloseable {
    private final ConnectionFactory factory;
    private final Topic events;
    private final jakarta.jms.Queue missions;
    private final String username,password;
    private final Consumer<Event> listener;
    private Connection connection;
    public volatile boolean connected;
    public final AtomicLong sent=new AtomicLong(),received=new AtomicLong(),missionCount=new AtomicLong();
    private final Set<String> seen=Collections.synchronizedSet(new LinkedHashSet<>());
    public JmsHub(String url,String username,String password,Consumer<Event> listener) throws NamingException {
        this.username=username;this.password=password;this.listener=listener;
        Properties p=new Properties();
        p.setProperty(Context.INITIAL_CONTEXT_FACTORY,"org.apache.activemq.jndi.ActiveMQInitialContextFactory");
        p.setProperty(Context.PROVIDER_URL,url);
        p.setProperty("connectionFactoryNames","WaterConnectionFactory");
        p.setProperty("topic.WaterEvents","goutte.events");
        p.setProperty("queue.WaterMissions","goutte.missions");
        Context naming=new InitialContext(p);
        try {
            factory=(ConnectionFactory)naming.lookup("WaterConnectionFactory");
            events=(Topic)naming.lookup("WaterEvents");
            missions=(jakarta.jms.Queue)naming.lookup("WaterMissions");
        } finally {naming.close();}
    }
    public synchronized void ensureConnected() throws JMSException {
        if(connected&&connection!=null)return;
        close();
        Connection next=factory.createConnection(username,password);
        try {
            next.setExceptionListener(e->connected=false);
            if(listener!=null) {
                next.setClientID("goutte-web-durable-v1");
                Session topicSession=next.createSession(false,Session.CLIENT_ACKNOWLEDGE);
                MessageConsumer subscriber=topicSession.createDurableSubscriber(events,"dashboard-events");
                subscriber.setMessageListener(message->consume(message,false));
                Session queueSession=next.createSession(false,Session.CLIENT_ACKNOWLEDGE);
                queueSession.createConsumer(missions).setMessageListener(message->consume(message,true));
            }
            next.start();connection=next;connected=true;
        }catch(JMSException e){next.close();throw e;}
    }
    private void consume(Message message,boolean mission) {
        try {
            if(message instanceof TextMessage text) {
                Event event=Json.read(text.getText(),Event.class);
                String key=(mission?"q:":"t:")+event.id();
                synchronized(seen) {
                    if(!seen.contains(key)) {
                        listener.accept(event);
                        seen.add(key);if(seen.size()>2000)seen.remove(seen.iterator().next());
                        if(mission)missionCount.incrementAndGet();else received.incrementAndGet();
                    }
                }
            }
            message.acknowledge();
        }catch(Exception e){org.slf4j.LoggerFactory.getLogger(getClass()).warn("JMS delivery not acknowledged",e);}
    }
    public synchronized void publish(Event event) throws JMSException {
        ensureConnected();
        try(Session session=connection.createSession(true,Session.SESSION_TRANSACTED)) {
            try(MessageProducer producer=session.createProducer(null)) {
                producer.setDeliveryMode(DeliveryMode.PERSISTENT);
                TextMessage message=session.createTextMessage(Json.write(event));
                message.setStringProperty("eventId",event.id());message.setStringProperty("kind",event.kind());
                message.setJMSCorrelationID(event.correlationId());
                // Les mesures sont remplaçables ; leur notification peut expirer, pas les événements métier.
                producer.send(events,message,DeliveryMode.PERSISTENT,4,event.kind().equals("TELEMETRY")?10000:0);
                if(event.kind().equals("START_TEST"))producer.send(missions,message);
                session.commit();sent.incrementAndGet();
            }
        }catch(JMSException e){connected=false;throw e;}
    }
    @Override public synchronized void close(){connected=false;if(connection!=null){try{connection.close();}catch(JMSException ignored){}connection=null;}}
}
