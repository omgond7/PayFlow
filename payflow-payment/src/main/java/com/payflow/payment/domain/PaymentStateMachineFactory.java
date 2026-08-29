package com.payflow.payment.domain;

import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.statemachine.StateMachine;
import org.springframework.statemachine.StateMachineEventResult;
import org.springframework.statemachine.config.StateMachineFactory;
import org.springframework.statemachine.support.DefaultStateMachineContext;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * Factory and utility service for creating and restoring Payment State Machines from DB state.
 */
@Component
public class PaymentStateMachineFactory {

    private final StateMachineFactory<PaymentStatus, PaymentEvent> stateMachineFactory;

    public PaymentStateMachineFactory(StateMachineFactory<PaymentStatus, PaymentEvent> stateMachineFactory) {
        this.stateMachineFactory = stateMachineFactory;
    }

    /**
     * Builds and initializes a StateMachine for a given Payment entity,
     * restoring its state from the database.
     */
    public StateMachine<PaymentStatus, PaymentEvent> build(Payment payment) {
        String machineId = payment.getId() != null ? payment.getId().toString() : "new-payment";
        StateMachine<PaymentStatus, PaymentEvent> sm = build(machineId, payment.getStatus());
        payment.setStateMachine(sm);
        return sm;
    }

    /**
     * Builds and initializes a StateMachine with a specific machineId and initial status.
     */
    public StateMachine<PaymentStatus, PaymentEvent> build(String machineId, PaymentStatus initialStatus) {
        StateMachine<PaymentStatus, PaymentEvent> sm = stateMachineFactory.getStateMachine(machineId);
        resetState(sm, initialStatus != null ? initialStatus : PaymentStatus.CREATED);
        return sm;
    }

    /**
     * Resets the state machine's internal state to the target status.
     */
    public void resetState(StateMachine<PaymentStatus, PaymentEvent> sm, PaymentStatus targetStatus) {
        sm.stopReactively().block();
        sm.getStateMachineAccessor().doWithAllRegions(accessor -> {
            accessor.resetStateMachineReactively(
                    new DefaultStateMachineContext<>(targetStatus, null, null, null)
            ).block();
        });
        sm.startReactively().block();
    }

    /**
     * Sends an event to the state machine and returns true if the transition was accepted.
     */
    public boolean sendEvent(StateMachine<PaymentStatus, PaymentEvent> sm, PaymentEvent event) {
        Message<PaymentEvent> message = MessageBuilder.withPayload(event).build();
        StateMachineEventResult<PaymentStatus, PaymentEvent> result = sm.sendEvent(Mono.just(message)).blockLast();
        return result != null && result.getResultType() == StateMachineEventResult.ResultType.ACCEPTED;
    }
}
