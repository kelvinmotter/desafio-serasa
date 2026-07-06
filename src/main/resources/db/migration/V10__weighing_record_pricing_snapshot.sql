-- Snapshot de precificação congelado na pesagem (feature precificacao).
-- Gravado UMA vez na estabilização, junto do load_cost, e imutável depois (updatable=false na entity).
-- É o valor fiscal/auditável da carga: não muda se o estoque (e portanto a margem) mudar no futuro.
-- NULL-able de propósito: pesagens históricas anteriores a esta feature não têm snapshot e não são
-- reprocessadas (reprecificar exigiria o estoque histórico daquele instante, não reconstruível).
ALTER TABLE weighing_record
    ADD COLUMN applied_margin_percent NUMERIC(5,2),   -- margem aplicada em % (ex.: 12.34 = 12,34%)
    ADD COLUMN selling_price_per_ton  NUMERIC(15,2);  -- preço de venda/ton = compra × (1 + margem)
