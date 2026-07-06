package com.desafio.transporte.ingestion.service;

import com.desafio.transporte.ingestion.spi.CurrentMargin;
import com.desafio.transporte.ingestion.spi.CurrentMarginProvider;
import com.desafio.transporte.registration.graintype.entity.GrainType;
import com.desafio.transporte.registration.graintype.repository.GrainTypeRepository;
import com.desafio.transporte.registration.scale.entity.Scale;
import com.desafio.transporte.registration.scale.repository.ScaleRepository;
import com.desafio.transporte.registration.truck.entity.Truck;
import com.desafio.transporte.registration.truck.repository.TruckRepository;
import com.desafio.transporte.transaction.component.TransactionStateMachine;
import com.desafio.transporte.transaction.entity.TransactionStatus;
import com.desafio.transporte.transaction.entity.TransportTransaction;
import com.desafio.transporte.transaction.entity.WeighingRecord;
import com.desafio.transporte.transaction.repository.TransportTransactionRepository;
import com.desafio.transporte.transaction.repository.WeighingRecordRepository;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

/**
 * Finaliza uma pesagem estabilizada: resolve o contexto (balança, caminhão, transação OPEN), valida a
 * filial, cria o {@code WeighingRecord} (peso bruto, tara, líquido, custo-base, snapshot de margem/preço,
 * grão, balança, timestamp) e finaliza a transação (OPEN → FINISHED), tudo em uma transação. Anomalias
 * (balança/placa desconhecida, sem transação OPEN, filial divergente, líquido não-positivo) são
 * <b>descartadas</b> e registradas em log — nunca geram vínculo errado. A persistência é única (checagem
 * + constraint UNIQUE). O snapshot de precificação é obrigatório: se o cálculo da margem falhar, a
 * pesagem inteira é abortada por rollback (<b>fail-fast</b>) — registro fiscal sem snapshot é pior que
 * a ausência do registro.
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class WeighingFinalizationService implements WeighingFinalizer {

    private static final Logger log = LoggerFactory.getLogger(WeighingFinalizationService.class);

    ScaleRepository scaleRepository;
    TruckRepository truckRepository;
    TransportTransactionRepository transactionRepository;
    GrainTypeRepository grainTypeRepository;
    WeighingRecordRepository weighingRecordRepository;
    TransactionStateMachine stateMachine;
    CurrentMarginProvider currentMarginProvider;

    @Override
    @Transactional
    public void finalize(String scaleExternalId, String plate, BigDecimal grossStabilizedWeight) {
        Scale scale = scaleRepository.findByExternalIdAndDeletedAtIsNull(scaleExternalId).orElse(null);
        if (scale == null) {
            log.warn("Pesagem descartada: balança desconhecida [scale={}, plate={}]", scaleExternalId, plate);
            return;
        }

        Truck truck = truckRepository.findByPlateAndDeletedAtIsNull(plate).orElse(null);
        if (truck == null) {
            log.warn("Pesagem descartada: caminhão desconhecido [scale={}, plate={}]", scaleExternalId, plate);
            return;
        }

        TransportTransaction transaction = transactionRepository
                .findByTruckIdAndStatusAndDeletedAtIsNull(truck.getId(), TransactionStatus.OPEN)
                .orElse(null);
        if (transaction == null) {
            log.warn("Pesagem descartada: caminhão sem transação OPEN [scale={}, plate={}]", scaleExternalId, plate);
            return;
        }

        // A filial da balança precisa bater com a filial-destino da transação: divergência é erro de
        // cadastro/configuração — descarta em vez de gravar um vínculo errado.
        if (!scale.getBranchId().equals(transaction.getBranchId())) {
            log.warn("Pesagem descartada: filial da balança ({}) difere da filial-destino da transação ({}) [plate={}]",
                    scale.getBranchId(), transaction.getBranchId(), plate);
            return;
        }

        // Persistência única: a checagem aqui + a constraint UNIQUE(transport_transaction_id) no banco.
        // Numa corrida entre duas estabilizações da mesma transação, a UNIQUE dispara no commit e a
        // DataIntegrityViolationException é apanhada pelo tratamento de erro do executor (T4.3).
        if (weighingRecordRepository.existsByTransportTransactionId(transaction.getId())) {
            log.warn("Pesagem ignorada: transação {} já possui pesagem [scale={}, plate={}]",
                    transaction.getId(), scaleExternalId, plate);
            return;
        }

        GrainType grain = grainTypeRepository.findByIdAndDeletedAtIsNull(transaction.getGrainTypeId()).orElse(null);
        if (grain == null) {
            log.warn("Pesagem descartada: tipo de grão inativo [id={}, scale={}, plate={}]",
                    transaction.getGrainTypeId(), scaleExternalId, plate);
            return;
        }

        // Escala defensiva (3 casas = toneladas): não depende da escala que a strategy devolveu.
        BigDecimal grossWeight = grossStabilizedWeight.setScale(3, RoundingMode.HALF_UP);
        BigDecimal tare = truck.getTare();
        BigDecimal netWeight = grossWeight.subtract(tare).setScale(3, RoundingMode.HALF_UP);
        if (netWeight.signum() <= 0) {
            log.warn("Pesagem descartada: peso líquido não-positivo (bruto={}, tara={}) [scale={}, plate={}]",
                    grossWeight, tare, scaleExternalId, plate);
            return;
        }
        // Custo-base = peso líquido × preço de compra por tonelada; a margem entra na feature pricing.
        BigDecimal loadCost = netWeight.multiply(grain.getPurchasePricePerTon()).setScale(2, RoundingMode.HALF_UP);

        // Snapshot de precificação congelado (FAIL-FAST): a margem vigente vem da porta (impl em
        // pricing), calculada sobre o estoque da filial ANTES desta carga — a transação ainda está
        // OPEN, então seu peso não entra no SUM de FINISHED. Se o cálculo falhar, a exceção propaga e a
        // @Transactional faz rollback de tudo: não se grava pesagem sem o snapshot fiscal obrigatório.
        CurrentMargin margem = currentMarginProvider.currentMargin(
                transaction.getGrainTypeId(), transaction.getBranchId());

        WeighingRecord record = new WeighingRecord();
        record.setTransportTransactionId(transaction.getId());
        record.setScaleId(scale.getId());
        record.setGrainTypeId(transaction.getGrainTypeId());
        record.setPlate(plate);
        record.setGrossWeight(grossWeight);
        record.setTare(tare);
        record.setNetWeight(netWeight);
        record.setLoadCost(loadCost);
        record.setAppliedMarginPercent(margem.appliedMarginPercent());
        record.setSellingPricePerTon(margem.sellingPricePerTon());
        record.setWeighedAt(Instant.now());
        weighingRecordRepository.save(record);

        // Gatilho automático de finalização: OPEN → FINISHED, endedAt preenchido pela máquina de estados.
        stateMachine.finish(transaction);
        transactionRepository.save(transaction);

        log.info("Pesagem finalizada [plate={}, tx={}, net={}, cost={}, margin%={}, sellPrice/t={}]",
                plate, transaction.getId(), netWeight, loadCost,
                margem.appliedMarginPercent(), margem.sellingPricePerTon());
    }
}
