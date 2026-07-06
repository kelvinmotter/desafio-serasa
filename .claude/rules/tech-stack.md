# Tech Stack

- Linguagem/runtime: Java 25 (GraalVM)
- Framework: Spring Boot 4.1.0
- Mapeamento Entity ↔ Record: MapStruct (`@Mapper`) — não confundir com anotações do próprio Spring; é uma lib separada, mas se integra via `componentModel = "spring"`, gerando o mapper como bean injetável
- Banco relacional: PostgreSQL 16 (cadastros e histórico de pesagens)
- Buffer de alta frequência: Redis 7 (janela deslizante de leituras por balança/placa)
- Migrations: Flyway
- Documentação de API: Swagger/OpenAPI
- Empacotamento: Docker + Docker Compose
- Testes: JUnit 5 + Mockito

## Convenções de nomenclatura
- **Campos de Entity/Record em inglês** (ex: `startedAt`, `plate`, `tare`).
- **Nomes de classe e pacote em inglês**; **comentários e documentação em português**.

## Por que Redis
O ESP32 envia leituras a cada 100ms por balança. Redis sustenta essa frequência com latência de ~1ms,
e TTL nativo elimina a necessidade de um scheduler pra limpar buffers órfãos quando o caminhão sai
da balança sem sinalização explícita de fim.

## Camadas e estrutura de pacotes
Separação obrigatória por responsabilidade — sem lógica de negócio no controller nem no repository:

- **Controller** — recebe requisição HTTP, valida entrada (via `@Valid`), delega pro Service, devolve Record de resposta. Sem lógica de negócio aqui. **Nunca recebe nem devolve Entity diretamente** — sempre Record.
- **Record** — DTOs de entrada/saída (request/response), usando `record` do Java. Conversão Entity ↔ Record é feita via **MapStruct**, nunca manualmente dentro do Controller ou Service.
- **Mapper (MapStruct)** — interface anotada com `@Mapper(componentModel = "spring")`, injetável como bean. Campos que não podem ir pro front (ex: dados internos, senha, campos de auditoria sensíveis) são excluídos com `@Mapping(target = "campo", ignore = true)` no mapper — nunca filtrados manualmente depois.
- **Entity** — mapeamento JPA (`@Entity`), representa a tabela. Sem lógica de negócio complexa aqui, só o que for genuinamente do domínio da própria entidade (ex: validações de invariante).
- **Service** — orquestra a lógica de negócio, transações (`@Transactional`), chama Repository e Component.
- **Component** — lógica reutilizável que não é regra de negócio de uma feature específica (ex: algoritmo de estabilização, calculadora de margem, cliente Redis) — injetável via `@Component`, testável isoladamente.
- **Repository** — acesso a dados (`JpaRepository`/`CrudRepository`), sem lógica de negócio, só queries.

Estrutura de pacotes sugerida por feature (não por camada, pra não misturar features num pacote "services" gigante):
```
com.desafio.transporte
├── registration/            # cadastros mestres (CRUD), um sub-pacote por agregado
│   ├── truck/               # cada agregado tem suas camadas: controller/record/mapper/entity/service/repository
│   ├── graintype/
│   ├── branch/
│   ├── supplier/
│   └── scale/
├── transaction/             # TransportTransaction: agregado transacional (máquina de estados OPEN→FINISHED|CANCELLED)
│   ├── controller/          #   módulo top-level próprio, não dentro de registration/, por ser ponto de
│   ├── record/              #   integração de ingestao/ e precificacao/ (WeighingRecord, derivação de estoque)
│   ├── mapper/
│   ├── entity/
│   ├── service/
│   └── repository/
├── ingestao/
│   ├── controller/
│   ├── record/
│   ├── service/
│   └── component/           # ex: EstabilizacaoComponent
└── precificacao/
    ├── service/
    └── component/           # ex: CalculadoraMargemComponent
```

Fluxo de dependência: Controller → Service → (Repository | Component). Nunca o inverso, e Controller nunca chama Repository direto.
