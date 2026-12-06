package tn.lsi3.goutte.infra;
import tn.lsi3.goutte.domain.Model.SensorFrame;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

public final class SensorSecurity {
    private SensorSecurity(){}
    public static String sign(String secret,SensorFrame f){
        try {
            String text=f.sensorId()+"|"+f.bootId()+"|"+f.sequence()+"|"+f.time()+"|"+Double.toString(f.rate());
            Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
        }catch(Exception e){throw new IllegalStateException(e);}
    }
    public static boolean verify(String secret,SensorFrame f){
        return f!=null&&f.signature()!=null&&MessageDigest.isEqual(sign(secret,f).getBytes(StandardCharsets.UTF_8),f.signature().getBytes(StandardCharsets.UTF_8));
    }
}
