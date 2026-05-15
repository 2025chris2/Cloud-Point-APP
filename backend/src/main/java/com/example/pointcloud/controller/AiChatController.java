package com.example.pointcloud.controller;

import com.example.pointcloud.service.DeepSeekChatService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

@RestController
public class AiChatController {
    private final DeepSeekChatService chatService;

    public AiChatController(DeepSeekChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping("/api/ai/chat")
    public ResponseEntity<ChatResponse> chat(@Valid @RequestBody ChatRequest request) {
        List<DeepSeekChatService.ChatMessage> messages = normalizeMessages(request.messages());
        if (messages.isEmpty()) {
            return ResponseEntity.badRequest().build();
        }
        String content = chatService.chat(messages);
        return ResponseEntity.ok(new ChatResponse(content));
    }

    private List<DeepSeekChatService.ChatMessage> normalizeMessages(List<ChatMessage> input) {
        List<DeepSeekChatService.ChatMessage> output = new ArrayList<>();
        if (input == null) {
            return output;
        }
        for (ChatMessage item : input) {
            if (item == null || item.content() == null || item.content().isBlank()) {
                continue;
            }
            output.add(new DeepSeekChatService.ChatMessage(item.role(), item.content().trim()));
        }
        return output;
    }

    public record ChatRequest(@NotEmpty List<ChatMessage> messages) {}

    public record ChatMessage(String role, String content) {}

    public record ChatResponse(String content) {}
}
