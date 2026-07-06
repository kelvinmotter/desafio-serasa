-- Seed de Registros de Pesagem (WeighingRecord) para validação manual dos relatórios administrativos.
-- V7 já semeava Filial/Fornecedor/Tipo de Grão/Caminhão/Balança/Transação, mas WeighingRecord só
-- passou a existir em V9 — nenhuma pesagem ficou associada às transações de V7, então os relatórios
-- (volume por filial, margem média por grão, ranking de fornecedores) voltavam vazios, já que todos
-- filtram por WeighingRecord + transação FINISHED.
--
-- Aqui: finaliza mais 2 transações históricas (para os caminhões ABC1D23 e GHI7J89, que em V7 ficaram
-- OPEN/CANCELLED — essas continuam como estavam, só adicionamos transações FINISHED novas para eles) e
-- grava as 3 pesagens correspondentes, já com o snapshot de margem/preço (colunas de V10) preenchido.

-- 1) Transação FINISHED histórica extra para o truck ABC1D23 (Soja / FIL-001 / FOR-001).
INSERT INTO transport_transaction (truck_id, grain_type_id, branch_id, supplier_id, status, started_at, ended_at, created_at) VALUES
    ((SELECT id FROM truck WHERE plate = 'ABC1D23'), (SELECT id FROM grain_type WHERE name = 'Soja'),
     (SELECT id FROM branch WHERE code = 'FIL-001'), (SELECT id FROM supplier WHERE code = 'FOR-001'),
     'FINISHED', now() - INTERVAL '5 hours', now() - INTERVAL '4 hours', now() - INTERVAL '5 hours');

-- 2) Transação FINISHED extra para o truck GHI7J89 (Trigo / FIL-003 / FOR-003).
INSERT INTO transport_transaction (truck_id, grain_type_id, branch_id, supplier_id, status, started_at, ended_at, created_at) VALUES
    ((SELECT id FROM truck WHERE plate = 'GHI7J89'), (SELECT id FROM grain_type WHERE name = 'Trigo'),
     (SELECT id FROM branch WHERE code = 'FIL-003'), (SELECT id FROM supplier WHERE code = 'FOR-003'),
     'FINISHED', now() - INTERVAL '6 hours', now() - INTERVAL '5 hours', now() - INTERVAL '6 hours');

-- 3) Pesagens: a transação FINISHED original de V7 (Milho/DEF4G56) + as 2 criadas acima.
INSERT INTO weighing_record (transport_transaction_id, scale_id, grain_type_id, plate,
                              gross_weight, tare, net_weight, load_cost, weighed_at,
                              applied_margin_percent, selling_price_per_ton, created_at)
VALUES
    -- Milho / FIL-002 / DEF4G56 — transação FINISHED original de V7
    ((SELECT tt.id FROM transport_transaction tt JOIN truck t ON t.id = tt.truck_id
      WHERE t.plate = 'DEF4G56' AND tt.status = 'FINISHED' ORDER BY tt.ended_at DESC LIMIT 1),
     (SELECT id FROM scale WHERE external_id = 'hash-scale-002'),
     (SELECT id FROM grain_type WHERE name = 'Milho'),
     'DEF4G56', 31.700, 16.200, 15.500, 12090.00, now() - INTERVAL '1 hour', 15.00, 897.00, now()),

    -- Soja / FIL-001 / ABC1D23 — transação FINISHED criada neste seed
    ((SELECT tt.id FROM transport_transaction tt JOIN truck t ON t.id = tt.truck_id
      WHERE t.plate = 'ABC1D23' AND tt.status = 'FINISHED' ORDER BY tt.ended_at DESC LIMIT 1),
     (SELECT id FROM scale WHERE external_id = 'hash-scale-001'),
     (SELECT id FROM grain_type WHERE name = 'Soja'),
     'ABC1D23', 28.000, 14.500, 13.500, 16881.75, now() - INTERVAL '4 hours', 8.50, 1356.79, now() - INTERVAL '4 hours'),

    -- Trigo / FIL-003 / GHI7J89 — transação FINISHED criada neste seed
    ((SELECT tt.id FROM transport_transaction tt JOIN truck t ON t.id = tt.truck_id
      WHERE t.plate = 'GHI7J89' AND tt.status = 'FINISHED' ORDER BY tt.ended_at DESC LIMIT 1),
     (SELECT id FROM scale WHERE external_id = 'hash-scale-003'),
     (SELECT id FROM grain_type WHERE name = 'Trigo'),
     'GHI7J89', 30.000, 15.000, 15.000, 22363.50, now() - INTERVAL '5 hours', 20.00, 1789.08, now() - INTERVAL '5 hours');
