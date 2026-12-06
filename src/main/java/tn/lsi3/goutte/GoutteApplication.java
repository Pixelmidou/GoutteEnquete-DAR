package tn.lsi3.goutte;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import java.util.*;

@SpringBootApplication
public class GoutteApplication {
    public static void main(String[] args) {
        String role = System.getenv().getOrDefault("GE_ROLE", "all");
        for (String arg : args) if (arg.startsWith("--ge.role=")) role = arg.substring(10);
        if (!Set.of("all", "core", "web", "broker", "simulator").contains(role))
            throw new IllegalArgumentException("ge.role: all, core, web, broker, simulator");
        SpringApplication app = new SpringApplication(GoutteApplication.class);
        if (!Set.of("all", "web").contains(role)) app.setDefaultProperties(Map.of("spring.main.web-application-type", "none"));
        app.run(args);
    }
}
