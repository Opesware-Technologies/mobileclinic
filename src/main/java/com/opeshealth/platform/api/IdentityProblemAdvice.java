package com.opeshealth.platform.api;

import com.opeshealth.platform.application.RoleException;
import com.opeshealth.platform.application.identity.IdentityAdminException;
import com.opeshealth.platform.application.identity.IdentityException;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** RFC 9457 mapping for the identity endpoints only. Token failures get one fixed body per status: the reason is never disclosed. */
@RestControllerAdvice(assignableTypes = {IdentityController.class, TokenExchangeController.class})
public class IdentityProblemAdvice {
    @ExceptionHandler(IdentityAdminException.class)
    ProblemDetail handle(IdentityAdminException e) {
        HttpStatus s = switch (e.kind()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case INVALID -> HttpStatus.BAD_REQUEST;
            case CONFLICT -> HttpStatus.CONFLICT;
        };
        return problem(s, e.kind().name(), e.getMessage());
    }

    @ExceptionHandler(RoleException.class)
    ProblemDetail handle(RoleException e) { return problem(HttpStatus.FORBIDDEN, "FORBIDDEN", "role not permitted"); }

    @ExceptionHandler(IdentityException.class)
    ProblemDetail handle(IdentityException e) {
        return e.kind() == IdentityException.Kind.FORBIDDEN ? problem(HttpStatus.FORBIDDEN, "FORBIDDEN", "this account has no access")
                : problem(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "invalid or expired token");
    }

    private static ProblemDetail problem(HttpStatus s, String title, String detail) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(s, detail);
        p.setType(URI.create("https://opeshealth.example/problems/" + title.toLowerCase().replace('_', '-')));
        p.setTitle(title);
        return p;
    }
}
