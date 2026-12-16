package com.tracker.finance.config;
import com.tracker.finance.modules.privacy.application.*;import com.tracker.finance.modules.privacy.infrastructure.FileDeletionManifest;
import com.tracker.finance.modules.platform.infrastructure.ObjectCipher;
import java.nio.file.Path;import java.util.*;
import org.springframework.boot.autoconfigure.condition.*;import org.springframework.context.annotation.*;import org.springframework.core.env.Environment;
import tools.jackson.databind.json.JsonMapper;
@Configuration(proxyBeanMethods=false) public class PrivacyConfiguration {
 @Bean @ConditionalOnProperty(name="app.privacy.enabled",havingValue="true") @ConditionalOnMissingBean(DeletionManifest.class)
 DeletionManifest deletionManifest(Environment env,JsonMapper json){
  var properties=SecretFiles.properties(env.getRequiredProperty("app.privacy.key-file"));var keys=new HashMap<String,byte[]>();
  for(String key:properties.stringPropertyNames())if(!key.equals("active"))keys.put(key,Base64.getDecoder().decode(properties.getProperty(key)));
  return new FileDeletionManifest(Path.of(env.getRequiredProperty("app.privacy.manifest-dir")),new ObjectCipher(properties.getProperty("active"),keys),json);
 }
 @Bean("privacyRecovery") org.springframework.boot.health.contributor.HealthIndicator privacyRecoveryHealth(PrivacyFence fence){return ()->fence.ready()?org.springframework.boot.health.contributor.Health.up().build():org.springframework.boot.health.contributor.Health.down().build();}
}
