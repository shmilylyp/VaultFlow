package com.vaultflow.entitlement;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class EntitlementWebConfig implements WebMvcConfigurer {

    private final EntitlementInterceptor interceptor;

    public EntitlementWebConfig(EntitlementInterceptor interceptor) {
        this.interceptor = interceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(interceptor).addPathPatterns("/api/sync/**");
    }
}
