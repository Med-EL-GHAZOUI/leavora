package com.leavora.common;

import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Les contraintes de la base restent le dernier rempart : elles répondent 409, pas 500. */
@RestControllerAdvice
class ApiErrors {

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail integrity(DataIntegrityViolationException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "Cette donnée existe déjà ou référence un élément inconnu");
    }

    @ExceptionHandler(ConcurrencyFailureException.class)
    ProblemDetail concurrency(ConcurrencyFailureException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "Une autre opération était en cours, réessayez");
    }
}
