package com.desafio.transporte.registration.scale.spi;

/**
 * Porta declarada pelo <b>consumidor</b> ({@code registration.scale}, que precisa notificar
 * invalidação) e implementada pelo <b>provedor</b> do cache de autenticação (feature {@code extras},
 * {@code ingestion.component.ScaleAuthComponent}) — mesmo padrão de DIP usado em
 * {@code ingestion.spi.CurrentMarginProvider} (dependência de compilação sempre do provedor para o
 * consumidor, nunca o inverso: {@code ingestion -> registration.scale.spi}, e
 * {@code registration.scale} não depende de {@code ingestion}).
 */
public interface ScaleAuthInvalidationPort {

    /**
     * Invalida qualquer credencial cacheada para a balança de hash externo {@code externalId}.
     * Best-effort: não garante que a invalidação chegue a réplicas do cache antes do TTL natural.
     */
    void evict(String externalId);
}
