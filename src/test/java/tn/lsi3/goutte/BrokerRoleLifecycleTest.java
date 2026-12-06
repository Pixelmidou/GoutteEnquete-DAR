package tn.lsi3.goutte;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le rôle broker ne doit pas s'arrêter quand main retourne (threads internes daemon). */
class BrokerRoleLifecycleTest {
    @TempDir Path temporary;
    @Test void standaloneBrokerStaysAliveAfterStartup() throws Exception {
        int port;try(ServerSocket socket=new ServerSocket(0)){port=socket.getLocalPort();}
        Path log=temporary.resolve("broker.log");
        String executable=Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").toLowerCase().contains("win")?"java.exe":"java").toString();
        Process process=new ProcessBuilder(executable,"-Xmx128m","-cp",System.getProperty("java.class.path"),
            "tn.lsi3.goutte.GoutteApplication","--ge.role=broker","--ge.broker-port="+port,"--ge.data="+temporary.resolve("data"))
            .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            await().atMost(Duration.ofSeconds(25)).until(()->Files.exists(log)&&Files.readString(log).contains("ready | role=broker"));
            // Laisse au JVM le temps de sortir si aucun thread non-daemon ne reste vivant.
            assertTrue(!process.waitFor(1200,TimeUnit.MILLISECONDS),()->"Broker exited unexpectedly:\n"+read(log));
        } finally {process.destroy();if(!process.waitFor(6,TimeUnit.SECONDS))process.destroyForcibly();}
    }
    private static String read(Path path){try{return Files.readString(path);}catch(Exception e){return e.toString();}}
}
