package tn.lsi3.goutte;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import tn.lsi3.goutte.infra.*;
import tn.lsi3.goutte.domain.Model.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.awaitility.Awaitility.await;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={"ge.rmi-port=21099","ge.rmi-object-port=21100","ge.udp-port=29876","ge.broker-port=61626","ge.broker-url=tcp://127.0.0.1:61626","ge.weather=false"})
@AutoConfigureMockMvc
class DistributedIntegrationTest {
    @Autowired MockMvc mvc;@Autowired RuntimeCluster runtime;
    @DynamicPropertySource static void data(DynamicPropertyRegistry registry){registry.add("ge.data",()->{try{return Files.createTempDirectory("goutte-test-").toString();}catch(Exception e){throw new RuntimeException(e);}});}
    @Test void healthIsPublic() throws Exception {mvc.perform(get("/api/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));}
    @Test void snapshotRequiresAuthentication() throws Exception {mvc.perform(get("/api/snapshot")).andExpect(status().isUnauthorized());}
    @Test void csrfIsRequired() throws Exception {mvc.perform(post("/api/commands").with(user("coordinateur").roles("COORDINATOR")).contentType(MediaType.APPLICATION_JSON).content("{}" )).andExpect(status().isForbidden());}
    @Test void credentialsReallyAuthenticate() throws Exception {mvc.perform(formLogin("/api/auth/login").user("coordinateur").password("Goutte2027!")).andExpect(status().isOk());}
    @Test void badCredentialsAreRejected() throws Exception {mvc.perform(formLogin("/api/auth/login").user("coordinateur").password("wrong")).andExpect(status().isUnauthorized());}
    @Test void agentCannotBypassRoleThroughApi() throws Exception {
        mvc.perform(post("/api/commands").with(user("yassine").roles("AGENT")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content(Json.write(new Command(UUID.randomUUID().toString(),"INJECT","B2",null)))).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }
    @Test void rmiUdpJmsAndJndiActuallyWork() throws Exception {
        await().atMost(Duration.ofSeconds(18)).until(()->runtime.remote().snapshot().state().sectors.stream().allMatch(s->s.lastSeen>0));
        assertTrue(runtime.remote().ping());assertEquals(6,runtime.remote().snapshot().state().sectors.size());
        await().atMost(Duration.ofSeconds(10)).until(()->((Number)runtime.diagnostics().get("jmsReceived")).longValue()>0);
        assertEquals(true,runtime.diagnostics().get("jndi"));assertTrue(((Number)runtime.diagnostics().get("udpAccepted")).longValue()>=6);
    }
    @Test void exportAndOfflineWeatherWork() throws Exception {
        mvc.perform(get("/api/export/audit.csv").with(user("yassine").roles("AGENT"))).andExpect(status().isOk()).andExpect(header().string("Content-Disposition","attachment; filename=goutte-audit.csv"));
        mvc.perform(get("/api/weather").with(user("yassine"))).andExpect(status().isOk()).andExpect(jsonPath("$.available").value(false)).andExpect(jsonPath("$.disabled").value(true));
    }
}
