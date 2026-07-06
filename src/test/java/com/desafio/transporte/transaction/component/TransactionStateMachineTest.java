package com.desafio.transporte.transaction.component;

import com.desafio.transporte.common.exception.ConflictException;
import com.desafio.transporte.transaction.entity.TransactionStatus;
import com.desafio.transporte.transaction.entity.TransportTransaction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Testa as transições da máquina de estados isoladamente (válidas e inválidas). */
class TransactionStateMachineTest {

    private final TransactionStateMachine stateMachine = new TransactionStateMachine();

    private static TransportTransaction comStatus(TransactionStatus status) {
        TransportTransaction tx = new TransportTransaction();
        tx.setStatus(status);
        return tx;
    }

    @Test
    void finalizaDeOpenParaFinishedPreenchendoEndedAt() {
        TransportTransaction tx = comStatus(TransactionStatus.OPEN);

        stateMachine.finish(tx);

        assertThat(tx.getStatus()).isEqualTo(TransactionStatus.FINISHED);
        assertThat(tx.getEndedAt()).isNotNull();
    }

    @Test
    void cancelaDeOpenParaCancelledSemEndedAt() {
        TransportTransaction tx = comStatus(TransactionStatus.OPEN);

        stateMachine.cancel(tx);

        assertThat(tx.getStatus()).isEqualTo(TransactionStatus.CANCELLED);
        assertThat(tx.getEndedAt()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = TransactionStatus.class, names = {"FINISHED", "CANCELLED"})
    void naoFinalizaTransacaoEmEstadoTerminal(TransactionStatus terminal) {
        TransportTransaction tx = comStatus(terminal);

        assertThatThrownBy(() -> stateMachine.finish(tx))
                .isInstanceOf(ConflictException.class);
        assertThat(tx.getStatus()).isEqualTo(terminal);
    }

    @ParameterizedTest
    @EnumSource(value = TransactionStatus.class, names = {"FINISHED", "CANCELLED"})
    void naoCancelaTransacaoEmEstadoTerminal(TransactionStatus terminal) {
        TransportTransaction tx = comStatus(terminal);

        assertThatThrownBy(() -> stateMachine.cancel(tx))
                .isInstanceOf(ConflictException.class);
        assertThat(tx.getStatus()).isEqualTo(terminal);
    }
}
