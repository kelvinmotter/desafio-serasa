-- Chave de autenticação da Balança (feature extras: autenticação de balança na ingestão).
-- Gerada pelo servidor no create; nunca escolhida pelo emissor. Adicionada nullable para permitir
-- backfill das linhas já existentes (seed de cadastros) antes de travar NOT NULL + UNIQUE.
ALTER TABLE scale ADD COLUMN api_key VARCHAR(64);

-- Backfill: gera uma chave única por linha sem depender da extensão pgcrypto.
UPDATE scale
SET api_key = md5(random()::text || clock_timestamp()::text || id::text)
WHERE api_key IS NULL;

ALTER TABLE scale ALTER COLUMN api_key SET NOT NULL;
ALTER TABLE scale ADD CONSTRAINT uq_scale_api_key UNIQUE (api_key);
