package com.mixan.aicompanion.llm;

import java.util.List;

/**
 * Common interface for an LLM backend. Implementations talk to the model over local HTTP.
 */
public interface LlmClient {

    /** Human-readable backend name, for logs and the in-game status indicator. */
    String name();

    /**
     * Lightweight reachability/health check. Must not be called on the main game thread.
     *
     * @return true if the backend responded successfully.
     */
    boolean ping();

    /**
     * Sends a chat conversation to the model and returns the assistant's reply text.
     * Blocking network call — must be invoked off the main game thread.
     *
     * @param system the system prompt (persona/instructions); may be empty.
     * @param turns  the conversation so far, ending with the latest user turn.
     * @return the assistant reply text.
     * @throws Exception if the request fails.
     */
    String chat(String system, List<ChatTurn> turns) throws Exception;
}
