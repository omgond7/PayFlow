package com.payflow.common.error;

import net.devh.boot.grpc.server.advice.GrpcAdvice;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.http.ProblemDetail;

/**
 * Auto-configuration for PayFlow global exception handling across REST and gRPC endpoints.
 */
@AutoConfiguration
public class PayflowErrorAutoConfiguration {

    @Bean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnClass(ProblemDetail.class)
    @ConditionalOnMissingBean(GlobalExceptionHandler.class)
    public GlobalExceptionHandler globalExceptionHandler() {
        return new GlobalExceptionHandler();
    }

    @Bean
    @ConditionalOnClass(GrpcAdvice.class)
    @ConditionalOnMissingBean(PayFlowGrpcExceptionHandler.class)
    public PayFlowGrpcExceptionHandler payFlowGrpcExceptionHandler() {
        return new PayFlowGrpcExceptionHandler();
    }
}
