package com.payflow.payment.domain;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.statemachine.config.EnableStateMachineFactory;
import org.springframework.statemachine.config.EnumStateMachineConfigurerAdapter;
import org.springframework.statemachine.config.builders.StateMachineConfigurationConfigurer;
import org.springframework.statemachine.config.builders.StateMachineStateConfigurer;
import org.springframework.statemachine.config.builders.StateMachineTransitionConfigurer;
import org.springframework.statemachine.listener.StateMachineListener;
import org.springframework.statemachine.listener.StateMachineListenerAdapter;
import org.springframework.statemachine.state.State;

import java.util.EnumSet;

/**
 * Spring Statemachine configuration for Payment lifecycle state transitions.
 */
@Configuration
@EnableStateMachineFactory
public class PaymentStateMachineConfig extends EnumStateMachineConfigurerAdapter<PaymentStatus, PaymentEvent> {

    private static final Logger log = LoggerFactory.getLogger(PaymentStateMachineConfig.class);

    @Override
    public void configure(StateMachineConfigurationConfigurer<PaymentStatus, PaymentEvent> config) throws Exception {
        config
            .withConfiguration()
            .autoStartup(false)
            .listener(listener());
    }

    @Override
    public void configure(StateMachineStateConfigurer<PaymentStatus, PaymentEvent> states) throws Exception {
        states
            .withStates()
            .initial(PaymentStatus.CREATED)
            .states(EnumSet.allOf(PaymentStatus.class))
            .end(PaymentStatus.COMPLETED)
            .end(PaymentStatus.COMPENSATED);
    }

    @Override
    public void configure(StateMachineTransitionConfigurer<PaymentStatus, PaymentEvent> transitions) throws Exception {
        transitions
            // Happy path transitions (Task 17: 6 transitions)
            .withExternal()
                .source(PaymentStatus.CREATED)
                .target(PaymentStatus.VALIDATING)
                .event(PaymentEvent.VALIDATE)
                .and()
            .withExternal()
                .source(PaymentStatus.VALIDATING)
                .target(PaymentStatus.HOLDING)
                .event(PaymentEvent.PASS_VALIDATION)
                .and()
            .withExternal()
                .source(PaymentStatus.HOLDING)
                .target(PaymentStatus.DEBITING)
                .event(PaymentEvent.HOLD_FUNDS)
                .and()
            .withExternal()
                .source(PaymentStatus.DEBITING)
                .target(PaymentStatus.CREDITING)
                .event(PaymentEvent.DEBIT)
                .and()
            .withExternal()
                .source(PaymentStatus.CREDITING)
                .target(PaymentStatus.CONFIRMING)
                .event(PaymentEvent.CREDIT)
                .and()
            .withExternal()
                .source(PaymentStatus.CONFIRMING)
                .target(PaymentStatus.COMPLETED)
                .event(PaymentEvent.CONFIRM)
                .and()

            // Failure transitions from in-flight states to FAILED
            .withExternal()
                .source(PaymentStatus.VALIDATING)
                .target(PaymentStatus.FAILED)
                .event(PaymentEvent.FAIL)
                .and()
            .withExternal()
                .source(PaymentStatus.HOLDING)
                .target(PaymentStatus.FAILED)
                .event(PaymentEvent.FAIL)
                .and()
            .withExternal()
                .source(PaymentStatus.DEBITING)
                .target(PaymentStatus.FAILED)
                .event(PaymentEvent.FAIL)
                .and()
            .withExternal()
                .source(PaymentStatus.CREDITING)
                .target(PaymentStatus.FAILED)
                .event(PaymentEvent.FAIL)
                .and()
            .withExternal()
                .source(PaymentStatus.CONFIRMING)
                .target(PaymentStatus.FAILED)
                .event(PaymentEvent.FAIL)
                .and()

            // Compensation transitions
            .withExternal()
                .source(PaymentStatus.FAILED)
                .target(PaymentStatus.COMPENSATING)
                .event(PaymentEvent.START_COMPENSATION)
                .and()
            .withExternal()
                .source(PaymentStatus.COMPENSATING)
                .target(PaymentStatus.COMPENSATED)
                .event(PaymentEvent.COMPENSATED);
    }

    @Bean
    public StateMachineListener<PaymentStatus, PaymentEvent> listener() {
        return new StateMachineListenerAdapter<PaymentStatus, PaymentEvent>() {
            @Override
            public void stateChanged(State<PaymentStatus, PaymentEvent> from, State<PaymentStatus, PaymentEvent> to) {
                if (from != null && to != null) {
                    log.info("Payment state transitioned from {} to {}", from.getId(), to.getId());
                }
            }
        };
    }
}
