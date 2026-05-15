package com.example.pointcloud.config;

import com.example.pointcloud.ws.TaskCompatWebSocketHandler;
import com.example.pointcloud.ws.TaskProgressWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {
    private final TaskProgressWebSocketHandler handler;
    private final TaskCompatWebSocketHandler compatHandler;

    public WebSocketConfig(TaskProgressWebSocketHandler handler, TaskCompatWebSocketHandler compatHandler) {
        this.handler = handler;
        this.compatHandler = compatHandler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/ws").setAllowedOrigins("*");
        registry.addHandler(compatHandler, "/ws/tasks/*").setAllowedOrigins("*");
    }
}
