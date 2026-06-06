package org.example.rag.generate;

import dev.langchain4j.model.anthropic.AnthropicChatModel;
import dev.langchain4j.model.chat.ChatModel;

/**
 * Production {@link Generator} backed by Anthropic Claude via LangChain4j.
 *
 * <p>Requires the {@code ANTHROPIC_API_KEY} environment variable. The model name and the exact
 * {@code chat(...)} signature can vary across LangChain4j versions — verify both against the version
 * pinned in {@code pom.xml} if you upgrade.
 */
public class ClaudeGenerator implements Generator {

    private final ChatModel model; // LangChain4j chat client, configured once at construction

    public ClaudeGenerator(String apiKey, String modelName) {
        // Build the Anthropic client. Temperature is pinned to 0.0 because this is a grounded,
        // extractive task: we want deterministic, faithful answers from the supplied context,
        // not creative variation. modelName is e.g. "claude-sonnet-4-5".
        this.model = AnthropicChatModel.builder()
                .apiKey(apiKey)
                .modelName(modelName)
                .temperature(0.0)
                .build();
    }

    @Override
    public String generate(String prompt) {
        // Single-shot completion: hand the fully-built grounded prompt to the model and return its text.
        return model.chat(prompt);
    }
}
