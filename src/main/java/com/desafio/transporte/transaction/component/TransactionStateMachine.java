package com.desafio.transporte.transaction.component;

import com.desafio.transporte.common.exception.ConflictException;
import com.desafio.transporte.transaction.entity.TransactionStatus;
import com.desafio.transporte.transaction.entity.TransportTransaction;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Máquina de estados da Transação de Transporte. Transições válidas:
 * {@code OPEN → FINISHED} e {@code OPEN → CANCELLED}. Qualquer transição a partir de um estado
 * terminal (FINISHED/CANCELLED) é inválida e resulta em conflito (409).
 */
@Component
public class TransactionStateMachine {

    /** Finaliza a pesagem: OPEN → FINISHED, preenchendo {@code endedAt}. */
    public void finish(TransportTransaction transaction) {
        requireOpen(transaction, "finalizar");
        transaction.setStatus(TransactionStatus.FINISHED);
        transaction.setEndedAt(Instant.now());
    }

    /** Cancela a transação: OPEN → CANCELLED (sem {@code endedAt}). */
    public void cancel(TransportTransaction transaction) {
        requireOpen(transaction, "cancelar");
        transaction.setStatus(TransactionStatus.CANCELLED);
    }

    private void requireOpen(TransportTransaction transaction, String acao) {
        if (transaction.getStatus() != TransactionStatus.OPEN) {
            throw new ConflictException(
                    "Não é possível %s uma transação com status %s".formatted(acao, transaction.getStatus()));
        }
    }
}
