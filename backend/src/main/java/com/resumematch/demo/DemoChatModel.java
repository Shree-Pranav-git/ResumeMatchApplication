package com.resumematch.demo;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

/**
 * OFFLINE DEMO ONLY (profile {@code demo}). Pretends to be an LLM so the whole pipeline can run
 * without an API key: it returns the canned parse of the bundled sample resume / job posting,
 * whatever you upload. To show the repair loop, its first resume answer has a bad date
 * ("Mar 2022"), which validation rejects; the second answer is correct.
 *
 * <p>For tailoring, the first answer adds "Kubernetes", a "40%" figure and "Fortune 500" that are
 * not on the resume, to show {@code TailoringGuard} rejecting it; the second answer is clean.
 *
 * <p>Because the canned resume is checked against the file you actually upload, uploading any
 * other resume in demo mode shows the grounding checker removing bullets that are not in it.
 */
public class DemoChatModel implements ChatModel {

    private final String resumeJson = load("/demo/resume.json");
    private final String jobJson = load("/demo/job.json");
    private final String tailoredJson = load("/demo/tailored.json");

    @Override
    public ChatResponse call(Prompt prompt) {
        List<Message> messages = prompt.getInstructions();
        String system = messages.stream().filter(m -> m.getMessageType() == MessageType.SYSTEM)
                .map(Message::getText).findFirst().orElse("");
        long previousAnswers = messages.stream().filter(m -> m.getMessageType() == MessageType.ASSISTANT).count();

        String answer;
        if (system.contains("tailor a resume")) {
            // First answer "helpfully" invents things the job wants; the guard must reject it.
            answer = previousAnswers > 0 ? tailoredJson : tailoredJson
                    .replace("\"Docker\", \"REST\"", "\"Docker\", \"Kubernetes\", \"REST\"")
                    .replace("automated deploys with GitHub Actions pipelines", "automated deploys to Kubernetes with GitHub Actions pipelines")
                    .replace("process 1.2 million card payments per day\",", "process 1.2 million card payments per day, cutting costs by 40%\",")
                    .replace("Backend engineer building", "Backend engineer at a Fortune 500 company building");
        } else if (system.contains("job posting")) {
            answer = jobJson;
        } else if (previousAnswers == 0) {
            answer = "```json\n" + resumeJson.replace("\"2022-03\"", "\"Mar 2022\"") + "\n```";
        } else {
            answer = resumeJson;
        }
        return new ChatResponse(List.of(new Generation(new AssistantMessage(answer))));
    }

    private static String load(String path) {
        try (InputStream in = DemoChatModel.class.getResourceAsStream(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
