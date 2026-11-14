package com.opeshealth.platform.api;

import com.opeshealth.platform.application.identity.BackendTokens.Issued;
import com.opeshealth.platform.application.identity.IdentityException;
import com.opeshealth.platform.application.identity.TokenExchangeService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Option B only ({@code opes.security.identity.exchange.enabled=true} in firebase mode; the bean does not exist otherwise). The one route that is called
 * without a backend token: the caller authenticates with the upstream ID token in the body, which is verified exactly as in option A,
 * and the subject must hold an active membership. Answers a 5-minute bearer; nothing is stored.
 */
@RestController
@RequestMapping(TokenExchangeController.PATH)
@ConditionalOnProperty(name = "opes.security.identity.exchange.enabled", havingValue = "true")
public class TokenExchangeController {
    public static final String PATH = "/api/v1/platform/identity/token-exchange";

    public record ExchangeRequest(String subjectToken) {}
    public record ExchangeResponse(String accessToken, String tokenType, long expiresIn) {}

    private final TokenExchangeService service;

    public TokenExchangeController(TokenExchangeService service) { this.service = service; }

    @PostMapping
    public ExchangeResponse exchange(@RequestBody(required = false) ExchangeRequest in) {
        if (in == null || in.subjectToken() == null) throw new IdentityException(IdentityException.Reason.MALFORMED);
        Issued t = service.exchange(in.subjectToken());
        return new ExchangeResponse(t.token(), "Bearer", t.expiresInSeconds());
    }
}
