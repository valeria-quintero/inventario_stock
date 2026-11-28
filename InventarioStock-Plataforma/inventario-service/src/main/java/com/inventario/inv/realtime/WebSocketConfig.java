package com.inventario.inv.realtime;

import com.inventario.inv.config.CorsConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

/** Registra /ws/eventos. nginx lo publica con las cabeceras Upgrade/Connection. */
@Configuration
@EnableWebSocket
@EnableScheduling
public class WebSocketConfig implements WebSocketConfigurer {

    private final EventosHandler handler;
    private final HandshakeAuth autenticacion;
    private final String[] origenes;

    public WebSocketConfig(EventosHandler handler, HandshakeAuth autenticacion,
                           @Value("${app.cors.origenes}") String origenes) {
        this.handler = handler;
        this.autenticacion = autenticacion;
        this.origenes = CorsConfig.origenes(origenes).toArray(new String[0]);
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // Un navegador de otro origen no puede abrir el socket (proteccion contra secuestro entre sitios).
        // Los clientes moviles no envian Origin y se autentican con su token.
        registry.addHandler(handler, "/ws/eventos")
                .addInterceptors(autenticacion)
                .setAllowedOrigins(origenes);
    }

    @Bean
    public ServletServerContainerFactoryBean contenedorWebSocket() {
        ServletServerContainerFactoryBean c = new ServletServerContainerFactoryBean();
        c.setMaxTextMessageBufferSize(1024);          // el cliente solo envia "ping"
        c.setMaxSessionIdleTimeout(90_000L);          // los clientes envian latido cada 25 s
        return c;
    }
}
