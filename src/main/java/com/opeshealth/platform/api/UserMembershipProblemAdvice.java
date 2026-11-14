package com.opeshealth.platform.api;

import com.opeshealth.platform.application.UserMembershipException;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** RFC 9457 mapping for the membership endpoints only. */
@RestControllerAdvice(assignableTypes = UserMembershipsController.class)
public class UserMembershipProblemAdvice {
    @ExceptionHandler(UserMembershipException.class)
    ProblemDetail handle(UserMembershipException e) {
        HttpStatus s = switch (e.kind()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case INVALID -> HttpStatus.BAD_REQUEST;
            case CONFLICT -> HttpStatus.CONFLICT;
        };
        ProblemDetail p = ProblemDetail.forStatusAndDetail(s, e.getMessage());
        p.setType(URI.create("https://opeshealth.example/problems/" + e.kind().name().toLowerCase().replace('_', '-')));
        p.setTitle(e.kind().name());
        return p;
    }
}
