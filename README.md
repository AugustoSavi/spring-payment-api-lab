# spring-payment-api-lab

![coverage](https://img.shields.io/endpoint?url=https://raw.githubusercontent.com/AugustoSavi/spring-payment-api-lab/main/coverage-badge.json)

Payment API mínima com ledger append-only, construída sobre o mesmo
contrato do `spring-app-ping-lab` (Java 21, `/ping` → `pong`,
`/whoami` → `pong from <pod>`, UID 65532, Actuator/Micrometer).

> **Repos irmãos (extraídos em 2026-12-13):**
> - **Schema/DML + infra de dados:** [`ddl-dml-payment-api-lab`](../ddl-dml-payment-api-lab)
>   — DDL `ledger_entries`, exemplos DML e manifestos MariaDB/Redis.
>   Este repo **não** tem Flyway nem `deploy/k8s/`: o schema é aplicado
>   externamente (ver README de lá) antes do deploy da app.
> - **Testes Karate (QA):** [`karate-payment-api-lab`](../karate-payment-api-lab)
>   — features contra a URL do pod em execução; este repo não tem mais
>   dependência Karate.

## Ledger

Uma tabela só (`ledger_entries`, DDL em `ddl-dml-payment-api-lab/db/migration/V1__ledger_entries.sql`):

| coluna            | tipo       | nota                                             |
| ----------------- | ---------- | ------------------------------------------------ |
| `id`              | BIGINT     | PK AUTO_INCREMENT                                |
| `user_hash`       | CHAR(64)   | SHA-256 hex do userId (servidor calcula; o id puro nunca é gravado) |
| `direction`       | VARCHAR(16)| `in` \| `out` (CHECK)                            |
| `amount_cents`    | BIGINT     | sempre > 0 (CHECK); o sinal vem da direção       |
| `idempotency_key` | CHAR(36)   | UNIQUE — replay devolve a linha original         |
| `created_at`      | TIMESTAMP(6)| DEFAULT CURRENT_TIMESTAMP(6)                    |

Saldo = `Σ(in) − Σ(out)` por usuário. A app só faz INSERT/SELECT.
Saldo pode ficar negativo (ledger é registro, não conta com regra de negócio).

## API

Todos os endpoints `/ledger/**` exigem a chave de API no header
`X-API-Key` (Spring Security stateless; chave ausente/errada → HTTP 401
`{"error":"invalid_api_key"}`). A aplicação guarda apenas o SHA-256 da(s)
chave(s) aceita(s) em `PAYMENT_API_KEY_SHA256` (Secret `payment-api`,
sincronizado do Vault KV pelo ESO — ver `home-server/vault/`); a chave
crua fica só com o cliente/operador. `/ping` e `/whoami` seguem públicos
(contrato dos probes); o restante é negado por padrão.

```sh
export API_KEY=<chave-fornecida-pelo-operador>   # nunca versionar
# lança crédito
curl -X POST http://localhost:8080/ledger/entries \
  -H "X-API-Key: $API_KEY" -H 'Content-Type: application/json' \
  -d '{"userId":"alice","direction":"in","amountCents":10000,"idempotencyKey":"'$(uuidgen)'"}'
# saldo (cache Redis 30s, invalidado a cada POST)
curl -H "X-API-Key: $API_KEY" 'http://localhost:8080/ledger/balance?userId=alice'
# extrato recente
curl -H "X-API-Key: $API_KEY" 'http://localhost:8080/ledger/entries?userId=alice&limit=50'
```

Repetir o mesmo `idempotencyKey` não duplica o lançamento (retorna a linha
original com o mesmo `id`).

## Infra (k3s, namespace `apps`)

- MariaDB 11 + Redis 7 são provisionados pelo repo
  **ddl-dml-payment-api-lab** (`k8s/mariadb.yaml`, `k8s/redis.yaml` lá) —
  *Postgres não roda no A50*: o kernel tem `# CONFIG_SYSVIPC is not set`.
  O MariaDB/InnoDB usa mmap anônimo e funciona. Probes generosos nos
  manifestos: init frio no A50 é lento e o timeout default de 1s do probe
  matava o container no meio do init.
- App: chart `spring-app` (repo charts) com `deploy/values.yaml`
  (NodePort 30082). Credenciais do banco vêm do Secret `payment-db`
  (chaves `DB_USER`, `DB_NAME`, `DB_PASSWORD`), criado fora do Git.
  O usuário `payment` do MariaDB tem apenas `SELECT, INSERT` em
  `payment.*` (DDL `V2__app_least_privilege.sql` do ddl-dml, aplicada
  como root). Hash da chave de API (`payment-api`) e senha do Redis
  (`redis-auth`) também vêm do Vault via ESO; o Redis exige AUTH.
- Pré-requisito de deploy: schema aplicado (README do ddl-dml) — sem ele
  a app sobe, mas as rotas `/ledger/*` falham (não há mais Flyway aqui).
- Na tailnet, NodePort não é alcançável (restrição do aparelho): usar
  `ssh -p 8022 -fN -L 8082:127.0.0.1:30082 u0_a260@galaxy-a50` e
  `curl localhost:8082/...` (validado), ou um forwarder socat dedicado.

## Testes

```sh
mvn test -s maven-settings.xml
```

Todos os testes `@SpringBootTest` sobem MariaDB/Redis reais via
Testcontainers (`LedgerTestBase`, que aplica o DDL de teste via JDBC —
espelho do `V1` do ddl-dml). Com Docker muito novo
(≥29, API mínima 1.40), o docker-java antigo quebra com
`client version 1.32 is too old` — rode com `-DargLine="-Dapi.version=1.44"`.

Os testes Karate E2E moram no repo **karate-payment-api-lab** e rodam
contra o pod em execução (`mvn test -DbaseUrl=http://localhost:8082`
após abrir o túnel SSH acima) — para o time de QA.

## Arquitetura (DDD + Clean Architecture, com ArchUnit)

O código é organizado em camadas com dependências apontando para dentro
(`domain → application → adapters`), e testes de arquitetura
([ArchUnit](https://www.archunit.org/), `archunit/ArchitectureTest`)
falham o build se alguma regra for violada:

| camada | pacote | o que vive nela |
| --- | --- | --- |
| **domain** | `com.example.demo.domain` | Java puro: `LedgerEntry` (record com invariantes no compact constructor), `LedgerDirection` (`in`/`out` + sinal), `LedgerRules` (validações), `UserHash` (SHA-256), `InvalidLedgerEntryException`. Sem Spring, JDBC ou web. |
| **application** | `com.example.demo.application` | Casos de uso (`PostLedgerEntry`, `GetBalance`, `GetRecentEntries`) + `DefaultLedgerApplicationService` orquestrando as **ports** `LedgerRepository`/`BalanceCache`. Sem anotações Spring, sem HTTP/JDBC. |
| **adapters** | `com.example.demo.adapters.{web,persistence,cache}` | `LedgerController`/`PingController` (REST), `JdbcLedgerRepository` (JdbcTemplate/MariaDB), `RedisBalanceCache` (TTL 30s). Únicas classes com anotações de framework. |
| **infrastructure** | `com.example.demo.infrastructure` | Composition root: `LedgerSpringConfig` (wiring ports→adapters, 1 bean por use-case), `TransactionalPostLedgerEntry` (boundary transacional do post, substitui o `@Transactional` antigo) e `security/` (Spring Security stateless: `SecurityConfig` + filtro `X-API-Key` por hash SHA-256). |

Regras garantidas pelo ArchUnit:

- domínio **não** depende de `org.springframework..`, `jakarta..`,
  `java.sql..`, Micrometer ou SLF4J — só do JDK e de si mesmo;
- domínio não conhece `application`/`adapters`/`infrastructure`;
- aplicação não depende de `adapters`, web ou JDBC;
- `@Service`/`@Repository`/`@Component`/`@RestController` proibidos em
  `domain`/`application`;
- `@RestController` só em `adapters.web`.

Testes que provam a separação sem subir container:

- `domain/LedgerRulesTest` — invariantes e `LedgerDirection`;
- `application/LedgerApplicationServiceTest` — casos de uso sobre
  fakes em memória das ports (idempotência, cache, validações);
- `archunit/ArchitectureTest` — as regras acima.

Resultado da validação local (2026-12-14): `Tests run: 25, Failures: 0`
(integração com MariaDB/Redis via Testcontainers incluída).

Segurança da aplicação (validação local 2026-12-15): `Tests run: 30,
Failures: 0` — incluindo 401 sem/com chave errada, 200 com chave válida
e Redis com `--requirepass` nos Testcontainers; cobertura de linhas
93,3% (badge regenerado com `coverage_badge.py`).

Validação ao vivo no A50 (2026-12-15, imagem
`localhost:5000/payment-api:local-security-20261215` publicada no Zot e
implantada com o chart): `/ping` e `/whoami` públicos (200);
`/ledger/balance` sem chave e com chave errada → 401
`{"error":"invalid_api_key"}`; com a chave do operador → 200. O Karate
do repo `karate-payment-api-lab` rodou **11/11 cenários verdes** contra
esse pod via túnel SSH (incluindo POSTs com o MariaDB em least-privilege
e o Redis exigindo AUTH).

## Observabilidade: logs JSON + tracing (item 4)

- **Logs estruturados:** `logback-spring.xml` usa o
  `LogstashEncoder` — uma linha JSON por evento com `@timestamp`,
  `level`, `logger_name`, `message` e **todo o MDC**: `correlationId`
  (header `X-Correlation-Id` ou UUID gerado, via `CorrelationIdFilter`)
  e, com o agent ativo, `trace_id`/`span_id`. Nível via
  `LOGGING_LEVEL_ROOT`. O lançamento registra um `INFO` por POST com
  `userHash`/`idempotencyKey` (nunca o `userId` bruto).
- **Tracing:** o jar do OpenTelemetry (`opentelemetry-javaagent`)
  entra na imagem buscado do Maven Central no stage de build e só é
  anexado com `OTEL_ENABLED=true` — em repouso no A50 o custo é zero.
  Com o agent ligado, Tomcat/JDBC(MariaDB)/Lettuce(Redis) são
  instrumentados sem mudança de código; spans vão via OTLP HTTP para
  o **Tempo** (`OTEL_EXPORTER_OTLP_ENDPOINT`), logs de telemetria
  desligados (`OTEL_LOGS_EXPORTER=none` — log vai para o Loki pelo
  stdout, via Fluent Bit).
- **Backends (opt-in no A50):** perfis `tracing`/`logs` do
  `monitoring/compose.yaml` no repo `home-server`
  (`grafana/tempo:2.6.1` + `grafana/loki`, datasources provisionados
  no Grafana). Para ativar no aparelho: subir os perfis, setar
  `OTEL_ENABLED=true` + endpoint para o IP do aparelho nos values e
  elevar o limite de memória (overhead do agent) — ver comentários em
  `deploy/values.yaml`. O DaemonSet do Fluent Bit
  (`home-server/monitoring/k8s/fluent-bit.yaml`) aguarda validação do
  caminho de logs do k3s/Android antes de ser aplicado.

Validação local ponta-a-ponta (2026-12-14, estação de trabalho):
`Tests run: 25, Failures: 0`; stack compose com MariaDB+Redis+Tempo+Loki
e a app com `OTEL_ENABLED=true` — POST `/ledger/entries` com
`X-Correlation-Id` gerou linha JSON com `correlationId` + `trace_id`,
trace `POST /ledger/entries → SELECT/INSERT ledger_entries` consultável
na API do Tempo, e a linha localizada no Loki por LogQL
(`{app="spring-payment-api"} |= "corr-item4-42"`). Ativação no aparelho
pendente de autorização explícita.
