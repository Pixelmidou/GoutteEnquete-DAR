package tn.lsi3.goutte.web;

import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import tn.lsi3.goutte.infra.Json;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

/** API externe facultative, URL fixe, timeout court, cache, repli explicite sans données inventées. */
@Service
public class WeatherService {
    private final boolean enabled;
    private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private Map<String,Object> cached=Map.of("available",false,"source","Open-Meteo","city","Sousse");
    private long nextAttempt;
    public WeatherService(@Value("${ge.weather}") boolean enabled){this.enabled=enabled;}
    public synchronized Map<String,Object> current(){
        long now=System.currentTimeMillis();
        if(!enabled)return Map.of("available",false,"disabled",true,"source","Open-Meteo","city","Sousse");
        if(now<nextAttempt)return cached;
        try {
            URI uri=URI.create("https://api.open-meteo.com/v1/forecast?latitude=35.83&longitude=10.64&current=temperature_2m,relative_humidity_2m,weather_code&timezone=Africa%2FTunis");
            HttpResponse<String> response=client.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(3)).GET().build(),HttpResponse.BodyHandlers.ofString());
            if(response.statusCode()!=200)throw new IllegalStateException("Weather response not OK");
            var current=Json.MAPPER.readTree(response.body()).path("current");
            if(!current.path("temperature_2m").isNumber()||!current.path("relative_humidity_2m").isNumber())throw new IllegalStateException("Incomplete weather data");
            Map<String,Object> data=new LinkedHashMap<>();data.put("available",true);data.put("source","Open-Meteo");data.put("city","Sousse");
            data.put("temperature",current.path("temperature_2m").asDouble());data.put("humidity",current.path("relative_humidity_2m").asDouble());
            data.put("fetchedAt",now);data.put("observedAt",current.path("time").asText());cached=data;nextAttempt=now+600000;
        }catch(Exception e){
            if(e instanceof InterruptedException)Thread.currentThread().interrupt();
            Map<String,Object> fallback=new LinkedHashMap<>(cached);fallback.put("available",false);fallback.put("reason","OFFLINE");cached=fallback;nextAttempt=now+60000;
        }
        return cached;
    }
}
