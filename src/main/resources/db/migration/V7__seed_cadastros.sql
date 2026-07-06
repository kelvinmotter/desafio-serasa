-- Seed de dados de exemplo (3 registros por entidade) para validação manual.
-- Inserido na ordem de dependência das FKs. Como são INSERTs diretos (fora do JPA), os campos
-- de auditoria/negócio NOT NULL (created_at, started_at) são preenchidos explicitamente.
-- FKs resolvidas por subquery sobre as chaves naturais para não depender de ids fixos.

-- 1) Cadastros sem dependência: Filial e Fornecedor
INSERT INTO branch (code, name, city, state, address, created_at) VALUES
    ('FIL-001', 'Filial Londrina',  'Londrina',  'PR', 'Rod. Celso Garcia Cid, km 380', now()),
    ('FIL-002', 'Filial Maringá',   'Maringá',   'PR', 'Av. Colombo, 5000',            now()),
    ('FIL-003', 'Filial Cascavel',  'Cascavel',  'PR', 'Av. Brasil, 1200',             now());

INSERT INTO supplier (code, name, city, state, address, created_at) VALUES
    ('FOR-001', 'Fazenda Boa Vista',   'Cambé',      'PR', 'Estrada Rural, s/n', now()),
    ('FOR-002', 'Cooperativa Central', 'Rolândia',   'PR', 'Linha 3, km 12',     now()),
    ('FOR-003', 'Produtor São João',   'Ibiporã',    'PR', 'Sítio São João',     now());

-- 2) Cadastros sem dependência: Tipo de Grão e Caminhão (placas já normalizadas)
INSERT INTO grain_type (name, purchase_price_per_ton, created_at) VALUES
    ('Soja',  1250.50, now()),
    ('Milho', 780.00,  now()),
    ('Trigo', 1490.90, now());

INSERT INTO truck (plate, tare, created_at) VALUES
    ('ABC1D23', 14.500, now()),
    ('DEF4G56', 16.200, now()),
    ('GHI7J89', 15.000, now());

-- 3) Balança (FK Filial)
INSERT INTO scale (external_id, branch_id, created_at) VALUES
    ('hash-scale-001', (SELECT id FROM branch WHERE code = 'FIL-001'), now()),
    ('hash-scale-002', (SELECT id FROM branch WHERE code = 'FIL-002'), now()),
    ('hash-scale-003', (SELECT id FROM branch WHERE code = 'FIL-003'), now());

-- 4) Transação de Transporte (FKs truck/grain_type/branch/supplier), cobrindo os 3 estados
INSERT INTO transport_transaction (truck_id, grain_type_id, branch_id, supplier_id, status, started_at, ended_at, created_at) VALUES
    ((SELECT id FROM truck WHERE plate = 'ABC1D23'), (SELECT id FROM grain_type WHERE name = 'Soja'),
     (SELECT id FROM branch WHERE code = 'FIL-001'), (SELECT id FROM supplier WHERE code = 'FOR-001'),
     'OPEN', now(), NULL, now()),

    ((SELECT id FROM truck WHERE plate = 'DEF4G56'), (SELECT id FROM grain_type WHERE name = 'Milho'),
     (SELECT id FROM branch WHERE code = 'FIL-002'), (SELECT id FROM supplier WHERE code = 'FOR-002'),
     'FINISHED', now() - INTERVAL '2 hours', now() - INTERVAL '1 hour', now()),

    ((SELECT id FROM truck WHERE plate = 'GHI7J89'), (SELECT id FROM grain_type WHERE name = 'Trigo'),
     (SELECT id FROM branch WHERE code = 'FIL-003'), (SELECT id FROM supplier WHERE code = 'FOR-003'),
     'CANCELLED', now() - INTERVAL '3 hours', NULL, now());
