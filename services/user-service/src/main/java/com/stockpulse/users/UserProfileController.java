package com.stockpulse.users;

import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import static com.stockpulse.users.UserDtos.UserProfile;

@RestController
@RequestMapping("/api/users")
public class UserProfileController {
    private final UserApplicationService service;

    public UserProfileController(UserApplicationService service) {
        this.service = service;
    }

    @GetMapping("/me")
    public UserProfile me(@AuthenticationPrincipal Jwt principal) {
        return service.profile(UUID.fromString(principal.getSubject()));
    }
}
