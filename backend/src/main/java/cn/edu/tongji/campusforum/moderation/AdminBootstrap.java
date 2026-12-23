package cn.edu.tongji.campusforum.moderation;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

/** Opt-in deployment command; never an HTTP endpoint. Closes the temporary application afterwards. */
@Component
@ConditionalOnProperty(name="app.admin-bootstrap.enabled",havingValue="true")
public class AdminBootstrap implements ApplicationRunner {
    private final AdminService admin; private final ConfigurableApplicationContext context;
    private final long userId; private final String operator;
    public AdminBootstrap(AdminService admin,ConfigurableApplicationContext context,
            @Value("${app.admin-bootstrap.user-id}") long userId,@Value("${app.admin-bootstrap.operator}") String operator) {
        this.admin=admin; this.context=context; this.userId=userId; this.operator=operator;
    }
    @Override public void run(ApplicationArguments args) {
        admin.initialize(userId,operator); context.close();
    }
}
