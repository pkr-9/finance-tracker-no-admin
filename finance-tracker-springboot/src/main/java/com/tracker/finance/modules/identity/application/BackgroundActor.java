package com.tracker.finance.modules.identity.application;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;

/** Internal job scope only. IdentityService rechecks status, verification and the
 * confirmed security version inside every financial command transaction. */
public final class BackgroundActor {
    private BackgroundActor() {}
    public static final class Principal extends AbstractAuthenticationToken {
        private final UUID user;private final long version;
        private Principal(UUID user,long version){super(List.of());this.user=user;this.version=version;setAuthenticated(true);}
        public Object getCredentials(){return "";}
        public Object getPrincipal(){return user.toString();}
        public UUID user(){return user;}
        public long version(){return version;}
    }
    public static <T> T run(UUID user,long version,Supplier<T> action) {
        if(RequestContextHolder.getRequestAttributes()!=null)throw new IllegalStateException("Background actor cannot replace an HTTP session");
        var previous=SecurityContextHolder.getContext();var context=SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new Principal(user,version));SecurityContextHolder.setContext(context);
        try{return action.get();}finally{SecurityContextHolder.setContext(previous);}
    }
}
