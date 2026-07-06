-- Invariante de negócio: no máximo UMA transação OPEN por caminhão simultaneamente
-- (o caminhão só recebe nova demanda depois de descarregar/finalizar a anterior).
-- Índice único PARCIAL: vale apenas para linhas OPEN e não deletadas — permite várias
-- transações FINISHED/CANCELLED para o mesmo caminhão e recadastro após soft delete.
-- É a garantia na origem (agregado transaction) de que a ingestão consegue vincular uma
-- leitura (placa) a uma única transação OPEN, sem ambiguidade em runtime.
CREATE UNIQUE INDEX ux_transport_transaction_open_per_truck
    ON transport_transaction (truck_id)
    WHERE status = 'OPEN' AND deleted_at IS NULL;
