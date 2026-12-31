package cn.edu.tongji.campusforum.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public class EmailSessionVersionFilter extends OncePerRequestFilter {
    private final EmailAuthService auth;
    public EmailSessionVersionFilter(EmailAuthService auth) { this.auth = auth; }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var current = SecurityContextHolder.getContext().getAuthentication();
        if (current != null && current.getDetails() instanceof Long version
                && !auth.currentVersion(Long.parseLong(current.getName()), version)) {
            SecurityContextHolder.clearContext();
            var session = request.getSession(false);
            if (session != null) session.invalidate();
            response.setStatus(401);
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"code\":\"UNAUTHENTICATED\",\"message\":\"密码已变更，请重新登录\",\"status\":401}");
            return;
        }
        chain.doFilter(request, response);
    }
}
