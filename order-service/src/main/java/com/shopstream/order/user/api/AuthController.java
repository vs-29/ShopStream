package com.shopstream.order.user.api;

import com.shopstream.order.user.application.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AuthController {

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/api/auth/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthService.Login signUp(@Valid @RequestBody SignUpRequest request) {
        return auth.signUp(request.name(), request.email(), request.phone(), request.password());
    }

    @PostMapping("/api/auth/login")
    public AuthService.Login logIn(@Valid @RequestBody LogInRequest request) {
        return auth.logIn(request.email(), request.password());
    }

    public record SignUpRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Email @Size(max = 200) String email,
            @NotNull @Pattern(regexp = "\\+?[0-9]{10,15}", message = "must be 10 to 15 digits") String phone,
            @NotNull @Size(min = 8, max = 72) String password) {
    }

    public record LogInRequest(@NotBlank String email, @NotBlank String password) {
    }
}
