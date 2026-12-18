package com.resumematch.ai;

import java.util.ArrayList;
import java.util.List;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Component;

/** {@link LlmClient} backed by Spring AI's {@link ChatClient}, so the provider is just configuration. */
@Component
public class SpringAiLlmClient implements LlmClient {

    private final ChatClient chatClient;

    public SpringAiLlmClient(ChatClient.Builder builder) {
        this.chatClient = builder.build();
    }

    @Override
    public String complete(String systemPrompt, List<Turn> conversation) {
        List<Message> messages = new ArrayList<>();
        for (Turn turn : conversation) {
            messages.add(turn.fromUser() ? new UserMessage(turn.text()) : new AssistantMessage(turn.text()));
        }
        return chatClient.prompt()
                .system(systemPrompt)
                .messages(messages)
                .call()
                .content();
    }
}
