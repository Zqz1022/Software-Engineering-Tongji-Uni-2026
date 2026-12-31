package cn.edu.tongji.campusforum.auth;

import cn.edu.tongji.campusforum.user.UserAccount;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Service;

@Service
public class SessionLoginService {
    private final SecurityContextRepository contexts;
    private final CsrfTokenRepository csrfTokens;
    public SessionLoginService(SecurityContextRepository contexts, CsrfTokenRepository csrfTokens) {
        this.contexts = contexts; this.csrfTokens = csrfTokens;
    }
    public UserAccount login(UserAccount user, Long credentialVersion, HttpServletRequest request, HttpServletResponse response) {
        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                Long.toString(user.id()), null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        // A version check also revokes login requests racing with a password reset.
        authentication.setDetails(credentialVersion);
        new ChangeSessionIdAuthenticationStrategy().onAuthentication(authentication, request, response);
        new CsrfAuthenticationStrategy(csrfTokens).onAuthentication(authentication, request, response);
        csrfTokens.loadDeferredToken(request, response).get();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        return user;
    }
}
