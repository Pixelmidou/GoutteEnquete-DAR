package tn.lsi3.goutte.infra;
import com.fasterxml.jackson.databind.*;
public final class Json {
    public static final ObjectMapper MAPPER = new ObjectMapper().findAndRegisterModules();
    private Json() {}
    public static String write(Object value) {
        try { return MAPPER.writeValueAsString(value); } catch(Exception e) { throw new IllegalStateException("JSON encoding failed",e); }
    }
    public static <T> T read(String value,Class<T> type) {
        try { return MAPPER.readValue(value,type); } catch(Exception e) { throw new IllegalArgumentException("Invalid JSON",e); }
    }
}
