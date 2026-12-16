package com.tracker.finance;

import com.tracker.finance.modules.platform.infrastructure.ObjectCipher;
import com.tracker.finance.modules.support.infrastructure.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;
import static org.assertj.core.api.Assertions.*;

class SupportInfrastructureTest {
    @TempDir Path temp;
    @Test void productionNeedsDedicatedKeysAndDoesNotUseFinancialStorageKeys()throws Exception{
        var beans=new DefaultListableBeanFactory();var local=new ObjectCipher("object",Map.of("object",new byte[32]));beans.registerSingleton("object",local);
        var provider=beans.getBeanProvider(ObjectCipher.class);
        assertThatThrownBy(()->new SupportCipher(new MockEnvironment().withProperty("app.platform.environment","prod"),provider)).isInstanceOf(IllegalStateException.class);
        assertThat(new SupportCipher(new MockEnvironment(),provider).cipher()).isSameAs(local);
        byte[] key=new byte[32];Arrays.fill(key,(byte)42);Path file=temp.resolve("support.properties");Files.writeString(file,"active=support\nsupport="+Base64.getEncoder().encodeToString(key));
        var support=new SupportCipher(new MockEnvironment().withProperty("app.platform.environment","prod").withProperty("app.support.key-file",file.toString()),provider).cipher();
        byte[] encrypted=support.encrypt("support","support:synthetic",new byte[]{1,2,3});assertThat(support.decrypt("support","support:synthetic",encrypted)).containsExactly(1,2,3);
        assertThatThrownBy(()->local.decrypt("object","support:synthetic",encrypted)).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->support.decrypt("support","support:different",encrypted)).isInstanceOf(RuntimeException.class);
    }
    @Test void operatorRejectsUnknownCommandsBeforeDatabaseAccess()throws Exception{
        var out=new java.io.PrintStream(new java.io.ByteArrayOutputStream());
        for(String[] command:List.of(new String[]{},new String[]{"delete","00000000-0000-4000-8000-000000000001"},new String[]{"show","not-an-id"}))
            assertThatThrownBy(()->SupportOperator.execute(null,null,command,out)).isInstanceOf(IllegalArgumentException.class);
    }
}
