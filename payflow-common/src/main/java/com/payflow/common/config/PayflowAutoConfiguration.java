package com.payflow.common.config;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Auto-configuration for PayFlow shared configuration properties.
 */
@AutoConfiguration
@EnableConfigurationProperties(PayflowProperties.class)
public class PayflowAutoConfiguration {
}
