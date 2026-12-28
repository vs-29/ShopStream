package com.shopstream.order.user.application;

import com.shopstream.order.user.domain.Role;
import com.shopstream.order.user.domain.User;
import com.shopstream.order.user.infrastructure.UserRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final TokenService tokens;
    private final Clock clock;

    public AuthService(UserRepository users, PasswordEncoder passwords, TokenService tokens, Clock clock) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        this.clock = clock;
    }

    /** Sign-up always makes a CUSTOMER. Nobody can ask to be an admin. */
    @Transactional
    public Login signUp(String name, String email, String phone, String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            // BCrypt cannot read more than 72 bytes
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password is too long");
        }
        String cleanEmail = clean(email);
        if (users.existsByEmail(cleanEmail)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This email already has an account");
        }
        if (users.existsByPhone(phone)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This phone already has an account");
        }
        User user = users.save(new User(name, cleanEmail, phone,
                passwords.encode(password), Role.CUSTOMER, clock.instant()));
        return new Login(tokens.tokenFor(user), user.getName(), user.getRole());
    }

    /** The same message for a wrong email and a wrong password, so nobody can find out who has an account. */
    public Login logIn(String email, String password) {
        User user = users.findByEmail(clean(email))
                .filter(u -> passwords.matches(password, u.getPasswordHash()))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Wrong email or password"));
        return new Login(tokens.tokenFor(user), user.getName(), user.getRole());
    }

    static String clean(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public record Login(String token, String name, Role role) {
    }
}
