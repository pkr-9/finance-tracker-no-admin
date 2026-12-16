package com.tracker.finance.modules.support.infrastructure;
import com.tracker.finance.modules.platform.infrastructure.ObjectCipher;
import com.tracker.finance.config.SecretFiles;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
@Component
public final class SupportCipher {
    private final ObjectCipher dedicated;private final ObjectProvider<ObjectCipher> local;
    public SupportCipher(Environment env,ObjectProvider<ObjectCipher> local){
        this.local=local;String path=env.getProperty("app.support.key-file");boolean prod="prod".equals(env.getProperty("app.platform.environment"));
        if(path==null||path.isBlank()){if(prod)throw new IllegalStateException("A separate support encryption key file is required");dedicated=null;}
        else{
            var properties=SecretFiles.properties(path);var keys=new HashMap<String,byte[]>();
            for(String key:properties.stringPropertyNames())if(!key.equals("active"))keys.put(key,Base64.getDecoder().decode(properties.getProperty(key)));
            dedicated=new ObjectCipher(properties.getProperty("active"),keys);
        }
    }
    public ObjectCipher cipher(){return dedicated==null?local.getObject():dedicated;}
}
