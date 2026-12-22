package com.deepsight.service;

import com.alibaba.cloud.ai.graph.agent.interceptor.ModelCallHandler;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelInterceptor;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelRequest;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelResponse;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 会话级大模型调用计量与安全熔断器：
 * 1) 支持包装直接 ChatModel 调用（planner / critic / writer）；
 * 2) 提供 Spring AI Alibaba 原生 ModelInterceptor（供 ReactAgent 挂载，保留 DashScopeChatModel 原生类型以兼容 DashScopeChatOptions）；
 * 3) 实时同步记账至 Redis（QuotaService），并在触达单会话上限时优雅熔断。
 */
public class SessionMeteredChatModel implements ChatModel {

    private final ChatModel delegate;
    private final Long userId;
    private final String clientIp;
    private final int maxCallCap;
    private final QuotaService quotaService;
    private final AtomicInteger callCounter;
    private final AtomicLong tokenCounter;

    public SessionMeteredChatModel(
            ChatModel delegate,
            Long userId,
            String clientIp,
            int maxCallCap,
            QuotaService quotaService,
            int initialCalls,
            long initialTokens) {
        this.delegate = delegate;
        this.userId = userId;
        this.clientIp = clientIp;
        this.maxCallCap = Math.max(4, maxCallCap);
        this.quotaService = quotaService;
        this.callCounter = new AtomicInteger(initialCalls);
        this.tokenCounter = new AtomicLong(initialTokens);
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        int current = callCounter.incrementAndGet();
        if (current > maxCallCap) {
            callCounter.decrementAndGet();
            return new ChatResponse(List.of(new Generation(
                    new AssistantMessage("已达到单次调研大模型调用次数安全上限，请基于现有证据直接给出结论。")
            )));
        }
        ChatResponse response = delegate.call(prompt);
        long tokens = extractTokens(response, prompt.getContents(), null);
        tokenCounter.addAndGet(tokens);
        quotaService.recordModelUsage(userId, clientIp, tokens);
        return response;
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        int current = callCounter.incrementAndGet();
        if (current > maxCallCap) {
            callCounter.decrementAndGet();
            return Flux.just(new ChatResponse(List.of(new Generation(
                    new AssistantMessage("\n\n> 已触达单次会话模型调用安全上限，停止增量输出。")
            ))));
        }
        AtomicLong streamMaxTokens = new AtomicLong(0);
        StringBuilder outChars = new StringBuilder();
        return delegate.stream(prompt)
                .doOnNext(chunk -> {
                    if (chunk != null) {
                        long u = readUsageTokens(chunk);
                        if (u > streamMaxTokens.get()) {
                            streamMaxTokens.set(u);
                        }
                        if (chunk.getResult() != null && chunk.getResult().getOutput() != null
                                && chunk.getResult().getOutput().getText() != null) {
                            outChars.append(chunk.getResult().getOutput().getText());
                        }
                    }
                })
                .doOnComplete(() -> {
                    long tokens = streamMaxTokens.get();
                    if (tokens <= 0) {
                        tokens = estimateTokens(prompt.getContents(), outChars.toString());
                    }
                    tokenCounter.addAndGet(tokens);
                    quotaService.recordModelUsage(userId, clientIp, tokens);
                });
    }

    @Override
    @SuppressWarnings("removal")
    public ChatOptions getDefaultOptions() {
        return delegate.getDefaultOptions();
    }

    /**
     * 生成挂载于 Spring AI Alibaba ReactAgent 的原生 ModelInterceptor，
     * 在保持底层 DashScopeChatModel 原生类型不被代理擦除的前提下拦截每次模型请求记账与熔断。
     */
    public ModelInterceptor asModelInterceptor() {
        return new ModelInterceptor() {
            @Override
            public String getName() {
                return "deepsight_session_quota_interceptor";
            }

            @Override
            public ModelResponse interceptModel(ModelRequest request, ModelCallHandler handler) {
                int current = callCounter.incrementAndGet();
                if (current > maxCallCap) {
                    callCounter.decrementAndGet();
                    return ModelResponse.of(new AssistantMessage("已达到单次调研大模型调用上限，停止继续调用工具并总结现有证据。"));
                }
                ModelResponse resp = handler.call(request);
                long tokens = 0;
                if (resp != null && resp.getChatResponse() != null) {
                    tokens = readUsageTokens(resp.getChatResponse());
                }
                if (tokens <= 0) {
                    String out = (resp != null && resp.getMessage() instanceof AssistantMessage am) ? am.getText() : "";
                    tokens = estimateTokens(request.getMessages() == null ? "" : request.getMessages().toString(), out);
                }
                tokenCounter.addAndGet(tokens);
                quotaService.recordModelUsage(userId, clientIp, tokens);
                return resp;
            }
        };
    }

    public int getTotalCalls() {
        return callCounter.get();
    }

    public long getTotalTokens() {
        return tokenCounter.get();
    }

    public boolean isNearCap() {
        return callCounter.get() >= maxCallCap - 2;
    }

    private long extractTokens(ChatResponse response, String promptText, String fallbackOut) {
        long u = readUsageTokens(response);
        if (u > 0) {
            return u;
        }
        String outText = fallbackOut;
        if (outText == null && response != null && response.getResult() != null
                && response.getResult().getOutput() != null) {
            outText = response.getResult().getOutput().getText();
        }
        return estimateTokens(promptText, outText);
    }

    private long readUsageTokens(ChatResponse response) {
        if (response == null || response.getMetadata() == null) {
            return 0;
        }
        Usage usage = response.getMetadata().getUsage();
        if (usage == null || usage.getTotalTokens() == null) {
            return 0;
        }
        return usage.getTotalTokens();
    }

    private long estimateTokens(String in, String out) {
        int inLen = in == null ? 0 : in.length();
        int outLen = out == null ? 0 : out.length();
        return Math.max(10, (inLen + outLen) / 2);
    }
}
