package com.inventario.inv.web;

import com.inventario.inv.domain.StockInsuficienteException;
import com.inventario.inv.security.ProhibidoException;
import com.inventario.inv.service.ConflictoException;
import com.inventario.inv.service.NoEncontradoException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {

    private ResponseEntity<Dtos.ErrorResponse> r(HttpStatus s, String m) {
        return ResponseEntity.status(s).body(new Dtos.ErrorResponse(m));
    }

    @ExceptionHandler(StockInsuficienteException.class)
    public ResponseEntity<Dtos.ErrorResponse> stock(StockInsuficienteException e) {
        return r(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(ConflictoException.class)
    public ResponseEntity<Dtos.ErrorResponse> conflicto(ConflictoException e) {
        return r(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Dtos.ErrorResponse> integridad(DataIntegrityViolationException e) {
        return r(HttpStatus.CONFLICT, "Conflicto de datos (registro duplicado)");
    }

    @ExceptionHandler(NoEncontradoException.class)
    public ResponseEntity<Dtos.ErrorResponse> noEncontrado(NoEncontradoException e) {
        return r(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(ProhibidoException.class)
    public ResponseEntity<Dtos.ErrorResponse> prohibido(ProhibidoException e) {
        return r(HttpStatus.FORBIDDEN, e.getMessage());
    }

    @ExceptionHandler({IllegalArgumentException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<Dtos.ErrorResponse> invalido(Exception e) {
        return r(HttpStatus.BAD_REQUEST, e instanceof IllegalArgumentException ? e.getMessage() : "Solicitud invalida");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Dtos.ErrorResponse> validacion(MethodArgumentNotValidException e) {
        return r(HttpStatus.BAD_REQUEST, "Datos invalidos");
    }
}
