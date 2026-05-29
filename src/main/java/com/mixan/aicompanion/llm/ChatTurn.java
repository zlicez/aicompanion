package com.mixan.aicompanion.llm;

/** One turn in a conversation. role is "user" or "assistant". */
public record ChatTurn(String role, String content) {

    public static ChatTurn user(String content) {
        return new ChatTurn("user", content);
    }

    public static ChatTurn assistant(String content) {
        return new ChatTurn("assistant", content);
    }
}
