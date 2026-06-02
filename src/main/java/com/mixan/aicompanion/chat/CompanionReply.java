package com.mixan.aicompanion.chat;

import java.util.List;

/**
 * The companion's parsed reply: a line to {@code say} plus an ordered list of {@link CompanionCommand}s
 * to execute (usually 0–1, capped at a few). Built by {@link CompanionActionParser}.
 */
public record CompanionReply(String say, List<CompanionCommand> commands) {
}
