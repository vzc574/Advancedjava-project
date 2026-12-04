package et.epl.config;

import jakarta.persistence.EntityManagerFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * DEV ONLY: logs the number of SQL statements of every page ("GET /director/wages -> 7 queries") and warns above
 * {@link #WARN_ABOVE}, which usually means an N+1 problem (one query per row). Needs
 * spring.jpa.properties.hibernate.generate_statistics=true (application-dev.properties). The counter is global,
 * so the numbers are exact only while one request runs at a time.
 */
@Component
@Profile("dev")
public class QueryCountInterceptor implements HandlerInterceptor, WebMvcConfigurer {

    private static final Logger log = LoggerFactory.getLogger(QueryCountInterceptor.class);
    public static final long WARN_ABOVE = 30;
    private static final String START = QueryCountInterceptor.class.getName() + ".start";

    private final Statistics statistics;

    public QueryCountInterceptor(EntityManagerFactory emf) {
        this.statistics = emf.unwrap(SessionFactory.class).getStatistics();
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).excludePathPatterns("/css/**", "/js/**", "/images/**", "/uploads/**", "/favicon.ico");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        request.setAttribute(START, statistics.getPrepareStatementCount());
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        Object start = request.getAttribute(START);
        if (start instanceof Long s && statistics.isStatisticsEnabled()) {
            long n = statistics.getPrepareStatementCount() - s;
            String page = request.getMethod() + " " + request.getRequestURI();
            if (n > WARN_ABOVE) {
                log.warn("{} -> {} queries (N+1?)", page, n);
            } else {
                log.info("{} -> {} queries", page, n);
            }
        }
    }
}
