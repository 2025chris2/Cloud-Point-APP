package com.example.pointcloud.ws;

import com.example.pointcloud.model.Task;
import com.example.pointcloud.model.enums.TaskStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Component
public class TaskCompatWebSocketHandler extends TextWebSocketHandler {
    private final ObjectMapper mapper = new ObjectMapper();
    private final ConcurrentMap<Long, Set<WebSocketSession>> taskSessions = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Long> sessionToTask = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        Long taskId = resolveTaskId(session);
        if (taskId == null) {
            session.close(CloseStatus.BAD_DATA);
            return;
        }
        sessionToTask.put(session.getId(), taskId);
        taskSessions.computeIfAbsent(taskId, key -> ConcurrentHashMap.newKeySet()).add(session);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        removeSession(session);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        removeSession(session);
    }

    public void publish(Task task) {
        if (task == null || task.getId() == null) {
            return;
        }
        Set<WebSocketSession> sessions = taskSessions.get(task.getId());
        if (sessions == null || sessions.isEmpty()) {
            return;
        }

        CompatTaskEvent payload = new CompatTaskEvent(
                String.valueOf(task.getId()),
                mapType(task.getStatus()),
                task.getProgress() == null ? 0 : task.getProgress(),
                task.getMessage(),
                task.getResultDatasetId() == null ? null : String.valueOf(task.getResultDatasetId()),
                null,
                null
        );
        try {
            TextMessage message = new TextMessage(mapper.writeValueAsString(payload));
            for (WebSocketSession session : sessions) {
                if (!session.isOpen()) {
                    continue;
                }
                session.sendMessage(message);
            }
        } catch (Exception ignored) {
        }
    }

    private String mapType(TaskStatus status) {
        if (status == null) {
            return "TASK_PROGRESS";
        }
        if (status == TaskStatus.COMPLETED) {
            return "TASK_COMPLETED";
        }
        if (status == TaskStatus.FAILED || status == TaskStatus.CANCELLED) {
            return "TASK_FAILED";
        }
        return "TASK_PROGRESS";
    }

    private Long resolveTaskId(WebSocketSession session) {
        if (session.getUri() == null) {
            return null;
        }
        String path = session.getUri().getPath();
        if (path == null) {
            return null;
        }
        int idx = path.lastIndexOf('/');
        if (idx < 0 || idx >= path.length() - 1) {
            return null;
        }
        String value = path.substring(idx + 1);
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void removeSession(WebSocketSession session) {
        Long taskId = sessionToTask.remove(session.getId());
        if (taskId == null) {
            return;
        }
        Set<WebSocketSession> sessions = taskSessions.get(taskId);
        if (sessions == null) {
            return;
        }
        sessions.remove(session);
        if (sessions.isEmpty()) {
            taskSessions.remove(taskId);
        }
    }

    public record CompatTaskEvent(
            String taskId,
            String type,
            int progress,
            String message,
            String resultPointCloudId,
            double[] transformMatrix,
            String reportUrl
    ) {}
}
