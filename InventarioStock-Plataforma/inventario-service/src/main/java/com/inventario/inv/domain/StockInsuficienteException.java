package com.inventario.inv.domain;

public class StockInsuficienteException extends RuntimeException {
    public StockInsuficienteException(String producto, int disponible, int solicitado) {
        super("Stock insuficiente de '" + producto + "': disponible " + disponible + ", solicitado " + solicitado);
    }
}
