package org.jugbd.shopassist.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * Collects "what happened behind the scenes" so the demo UI can show it.
 * Not needed in production; this exists to make the hidden steps visible to the audience.
 */
@Component
public class TraceRecorder {

    public record Event(String type, String title, String detail) {
    }

    private final Map<String, List<Event>> events = new ConcurrentHashMap<>();

    public void record(String conversationId, String type, String title, String detail) {
        events.computeIfAbsent(conversationId, k -> new ArrayList<>()).add(new Event(type, title, detail));
    }

    /** RAG retrieval happens before the model is called, so show it first. */
    public void recordFirst(String conversationId, String type, String title, String detail) {
        events.computeIfAbsent(conversationId, k -> new ArrayList<>()).addFirst(new Event(type, title, detail));
    }

    public List<Event> drain(String conversationId) {
        List<Event> drained = events.remove(conversationId);
        return drained == null ? List.of() : drained;
    }
}
