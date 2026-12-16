package com.tracker.finance.modules.support.application;
import com.tracker.finance.modules.identity.application.ActorContext;
import com.tracker.finance.modules.platform.application.RateLimiter;
import com.tracker.finance.shared.errors.PlatformException;
import jakarta.servlet.http.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
@Service
public final class SupportService {
    private final ActorContext actors;private final SupportStore store;private final ObjectProvider<RateLimiter> limits;private final Clock clock;private final TransactionTemplate tx;
    public SupportService(ActorContext actors,SupportStore store,ObjectProvider<RateLimiter> limits,Clock clock,PlatformTransactionManager manager){
        this.actors=actors;this.store=store;this.limits=limits;this.clock=clock;tx=new TransactionTemplate(manager);tx.setTimeout(10);
    }
    private void limit(String action,String subject,int count,Duration window,HttpServletResponse response){
        var result=limits.getObject().acquire(action,subject,count,window);
        if(!result.allowed()){response.setHeader("Retry-After",Long.toString(result.retryAfterSeconds()));throw new PlatformException(429,"RATE_LIMITED","Too many support requests. Please try again later.");}
    }
    public SupportViews.Receipt create(SupportViews.Create input,HttpServletRequest request,HttpServletResponse response){
        if(input.message().codePoints().anyMatch(c->Character.isISOControl(c)&&c!='\n'&&c!='\r'&&c!='\t'))throw PlatformException.invalid("INVALID_REQUEST");
        limit("SUPPORT_IP_HOUR",request.getRemoteAddr(),5,Duration.ofHours(1),response);
        limit("SUPPORT_IP_DAY",request.getRemoteAddr(),20,Duration.ofDays(1),response);
        limit("SUPPORT_APPLICATION","application",200,Duration.ofDays(1),response);
        UUID user=tx.execute(status->{try{return actors.requireUser();}catch(PlatformException ex){if(ex.status()==401)return null;throw ex;}});
        if(user!=null)limit("SUPPORT_USER_DAY",user.toString(),3,Duration.ofDays(1),response);
        if(input.contactEmail()!=null&&!input.contactEmail().isBlank())limit("SUPPORT_CONTACT",input.contactEmail().strip().toLowerCase(Locale.ROOT),3,Duration.ofDays(1),response);
        UUID id=UUID.randomUUID();
        tx.executeWithoutResult(status->{if(user!=null&&!actors.requireUser().equals(user))throw new IllegalStateException("Identity changed");store.create(id,user,input,clock.instant());});
        return new SupportViews.Receipt(id,"Your request was recorded. We aim to acknowledge routine requests within two business days, Monday to Friday in Asia/Kolkata. We can reply only when a contact email is available. Keep the support request ID shown with this response.");
    }
}
