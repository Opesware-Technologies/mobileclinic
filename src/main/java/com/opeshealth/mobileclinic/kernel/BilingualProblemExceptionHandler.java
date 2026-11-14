package com.opeshealth.mobileclinic.kernel;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;
import java.time.Instant;
import java.util.Map;

/**
 * RFC 9457 Problem Details Exception Handler (Part 7.2)
 * Provides bilingual French/English structured error responses across all APIs.
 */
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.legacy.enabled", havingValue = "true", matchIfMissing = true)
@RestControllerAdvice
public class BilingualProblemExceptionHandler {

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ProblemDetail> handleIllegalArgument(IllegalArgumentException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        problem.setTitle("Validation Error / Erreur de validation");
        problem.setType(URI.create("https://opeshealth.com/problems/validation-error"));
        problem.setProperty("messageEn", ex.getMessage());
        problem.setProperty("messageFr", "Requête invalide : " + ex.getMessage());
        problem.setProperty("timestamp", Instant.now().toString());
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(MethodArgumentNotValidException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Field validation failed");
        problem.setTitle("Schema Validation Error / Erreur de schéma");
        problem.setType(URI.create("https://opeshealth.com/problems/schema-error"));
        problem.setProperty("messageEn", "One or more fields failed validation.");
        problem.setProperty("messageFr", "Un ou plusieurs champs sont invalides.");
        problem.setProperty("timestamp", Instant.now().toString());
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<Map<String, Object>> handleSecurity(SecurityException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
            "error", ex.getMessage(),
            "messageEn", ex.getMessage(),
            "messageFr", "Accès refusé : " + ex.getMessage(),
            "timestamp", Instant.now().toString()
        ));
    }
}
