package com.deepsight.config;

import com.alibaba.cloud.ai.dashscope.api.DashScopeHttpTransport;
import io.netty.resolver.DefaultAddressResolverGroup;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.http.client.reactive.ClientHttpConnectorBuilder;
import org.springframework.boot.restclient.RestClientCustomizer;
import org.springframework.boot.webclient.WebClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ReactorClientHttpRequestFactory;
import reactor.netty.http.client.HttpClient;

import java.lang.reflect.Field;
import java.time.Duration;

/**
 * HTTP 客户端底层调优配置：
 * Spring AI Alibaba 2.1.0.1 的 DashScopeHttpTransport 内部自建了 Reactor Netty HttpClient 并覆盖了 RestClient 的 RequestFactory，
 * 默认使用 Netty 异步 UDP DNS 解析器，在路由器或云容器高频并发下偶发 5 秒 DnsNameResolverTimeoutException。
 * 此处统一将其切换为操作系统原生 DNS 缓存（DefaultAddressResolverGroup.INSTANCE），保留其原有连接池与超时控制。
 */
@Slf4j
@Configuration
public class HttpClientConfig {

    /**
     * 共享 Reactor Netty HttpClient（供 Embedding 等未走 DashScopeHttpTransport 的客户端复用）。
     */
    @Bean
    public HttpClient sharedReactorHttpClient() {
        return HttpClient.create()
                .resolver(DefaultAddressResolverGroup.INSTANCE)
                .responseTimeout(Duration.ofSeconds(90));
    }

    /**
     * 为默认 RestClient 注入启用 OS DNS 缓存的连接工厂。
     */
    @Bean
    public RestClientCustomizer reactorDnsRestClientCustomizer(HttpClient sharedReactorHttpClient) {
        return builder -> builder.requestFactory(new ReactorClientHttpRequestFactory(sharedReactorHttpClient));
    }

    /**
     * 为默认 WebClient 注入启用 OS DNS 缓存的连接器。
     */
    @Bean
    public WebClientCustomizer reactorDnsWebClientCustomizer(HttpClient sharedReactorHttpClient) {
        return builder -> builder.clientConnector(
                ClientHttpConnectorBuilder.reactor().withHttpClientCustomizer(h -> sharedReactorHttpClient).build()
        );
    }

    /**
     * 针对 DashScopeHttpTransport Bean 内置的私有 HttpClient 注入 DefaultAddressResolverGroup.INSTANCE。
     */
    @Bean
    public static BeanPostProcessor dashScopeTransportDnsPostProcessor() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
                if (bean instanceof DashScopeHttpTransport) {
                    try {
                        Field field = DashScopeHttpTransport.class.getDeclaredField("httpClient");
                        field.setAccessible(true);
                        HttpClient original = (HttpClient) field.get(bean);
                        if (original != null) {
                            field.set(bean, original.resolver(DefaultAddressResolverGroup.INSTANCE));
                            log.info("已为 DashScopeHttpTransport({}) 启用操作系统原生 DNS 解析缓存", beanName);
                        }
                    } catch (Exception ex) {
                        log.warn("定制 DashScopeHttpTransport DNS 解析器失败: {}", ex.getMessage());
                    }
                }
                return bean;
            }
        };
    }
}
