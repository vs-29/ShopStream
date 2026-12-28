package com.shopstream.order.user.application;

import com.shopstream.order.user.domain.Role;
import com.shopstream.order.user.domain.User;
import com.shopstream.order.user.infrastructure.UserRepository;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Runs once at start-up and creates the admin from .env, if that account does not exist yet. */
@Component
public class FirstAdmin implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(FirstAdmin.class);

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final Clock clock;
    private final String email;
    private final String password;

    public FirstAdmin(UserRepository users, PasswordEncoder passwords, Clock clock,
                      @Value("${shopstream.admin.email}") String email,
                      @Value("${shopstream.admin.password}") String password) {
        this.users = users;
        this.passwords = passwords;
        this.clock = clock;
        this.email = AuthService.clean(email);
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email.isBlank() || password.isBlank()) {
            log.warn("No admin created: set ADMIN_EMAIL and ADMIN_PASSWORD in .env");
            return;
        }
        if (users.existsByEmail(email)) {
            return;
        }
        users.save(new User("Admin", email, null, passwords.encode(password), Role.ADMIN, clock.instant()));
        log.info("Created the first admin");
    }
}
