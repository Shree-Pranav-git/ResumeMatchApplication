package com.resumematch.ai;

import java.util.List;

/**
 * The smallest possible view of "an AI chat model": give it a system prompt and a conversation,
 * get text back. Keeping this as our own interface means the retry/validation logic in
 * {@link StructuredOutputService} can be unit-tested with a fake, no network needed.
 */
@FunctionalInterface
public interface LlmClient {

    String complete(String systemPrompt, List<Turn> conversation);

    /** One message in the conversation. {@code fromUser=false} means the model said it. */
    record Turn(boolean fromUser, String text) {
        public static Turn user(String text) { return new Turn(true, text); }
        public static Turn assistant(String text) { return new Turn(false, text); }
    }
}
