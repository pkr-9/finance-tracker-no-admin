package com.tracker.finance.modules.privacy.application;
import com.tracker.finance.modules.platform.application.RuntimeFence;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
@Component public final class PrivacyFence implements RuntimeFence {
    private volatile boolean ready;
    public PrivacyFence(Environment env){ready=!env.getProperty("app.privacy.enabled",Boolean.class,false);}
    public boolean ready(){return ready;}
    public void close(){ready=false;}
    public void open(){ready=true;}
}
