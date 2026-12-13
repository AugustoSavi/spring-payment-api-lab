# spring-payment-api-lab

Payment API mínima com ledger append-only, construída sobre o mesmo
contrato do `spring-app-ping-lab` (Java 21, `/ping` → `pong`,
`/whoami` → `pong from <pod>`, UID 65532, Actuator/Micrometer).

## Ledger

Uma tabela só (`ledger_entries`, Flyway `V1__ledger_entries.sql`):

| coluna            | tipo       | nota                                             |
| ----------------- | ---------- | ------------------------------------------------ |
| `id`              | BIGSERIAL  | PK                                               |
| `user_hash`       | CHAR(64)   | SHA-256 hex do userId (servidor calcula; o id puro nunca é gravado) |
| `direction`       | TEXT       | `in` \| `out` (CHECK)                            |
| `amount_cents`    | BIGINT     | sempre > 0 (CHECK); o sinal vem da direção       |
| `idempotency_key` | UUID       | UNIQUE — replay devolve a linha original         |
| `created_at`      | TIMESTAMPTZ| DEFAULT now()                                    |

Saldo = `Σ(in) − Σ(out)` por usuário. A app só faz INSERT/SELECT.
Saldo pode ficar negativo (ledger é registro, não conta com regra de negócio).

## API

```sh
# lança crédito
curl -X POST http://localhost:8080/ledger/entries -H 'Content-Type: application/json' \
  -d '{"userId":"alice","direction":"in","amountCents":10000,"idempotencyKey":"'$(uuidgen)'"}'
# saldo (cache Redis 30s, invalidado a cada POST)
curl 'http://localhost:8080/ledger/balance?userId=alice'
# extrato recente
curl 'http://localhost:8080/ledger/entries?userId=alice&limit=50'
```

Repetir o mesmo `idempotencyKey` não duplica o lançamento (retorna a linha
original com o mesmo `id`).

## Infra (k3s, namespace `apps`)

- MariaDB 11: StatefulSet 1 réplica (PVC local-path 512Mi) — `deploy/k8s/mariadb.yaml`.
  *Postgres não roda no A50*: o kernel tem `# CONFIG_SYSVIPC is not set` e o
  servidor morre com `could not create shared memory segment` (verificado no
  aparelho). O MariaDB/InnoDB usa mmap anônimo e funciona. Probes generosos
  nos manifestos: init frio no A50 é lento e o timeout default de 1s do probe
  matava o container no meio do init.
- Redis 7: cache de saldo, sem persistência — `deploy/k8s/redis.yaml`
- App: chart `spring-app` (repo charts) com `deploy/values.yaml`
  (NodePort 30082). Credenciais do banco vêm do Secret `payment-db`
  (chaves `POSTGRES_USER`, `POSTGRES_DB`, `POSTGRES_PASSWORD`), criado fora
  do Git.
- Na tailnet, NodePort não é alcançável (restrição do aparelho): usar
  `ssh -p 8022 -fN -L 8082:127.0.0.1:30082 u0_a260@galaxy-a50` e
  `curl localhost:8082/...` (validado), ou um forwarder socat dedicado.

## Testes

```sh
mvn test -s maven-settings.xml
```

Todos os testes `@SpringBootTest` sobem MariaDB/Redis reais via
Testcontainers (`LedgerTestBase`), incluindo Flyway. Com Docker muito novo
(≥29, API mínima 1.40), o docker-java antigo quebra com
`client version 1.32 is too old` — rode com `-DargLine="-Dapi.version=1.44"`.
